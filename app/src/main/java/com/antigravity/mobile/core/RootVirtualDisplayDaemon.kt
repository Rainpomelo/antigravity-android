package com.antigravity.mobile.core

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.hardware.display.VirtualDisplayConfig
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import kotlin.math.min
import kotlin.system.exitProcess

/**
 * Root-only trusted virtual display daemon invoked via `/system/bin/app_process`.
 * Running as `uid=0` allows creating a `VIRTUAL_DISPLAY_FLAG_TRUSTED` + `DESTROY_CONTENT_ON_REMOVAL`
 * display so AccessibilityService.windowsOnAllDisplays can read live UI trees from background apps.
 *
 * Invocation:
 *   `RootVirtualDisplayDaemon <width> <height> <dpi>`
 *
 * Protocol (UTF-8 lines over stdin/stdout):
 *   Startup: `READY <displayId> <width> <height> <trusted>` or `ERR <reason>`
 *   -> `PING`                             <- `PONG`
 *   -> `SHOT <outPath> <maxW> <quality>`  <- `OK path=... displayId=... size=WxH image=WxH` or `ERR <reason>`
 *   -> `QUIT` (or stdin EOF)              (releases display and exits 0)
 */
object RootVirtualDisplayDaemon {

    private const val VD_NAME = "AgyAgentVD"

    // DisplayManager flag constants (some are @SystemApi/@hide)
    private const val FLAG_PUBLIC = 1 shl 0
    private const val FLAG_OWN_CONTENT_ONLY = 1 shl 3
    private const val FLAG_SUPPORTS_TOUCH = 1 shl 6
    private const val FLAG_ROTATES_WITH_CONTENT = 1 shl 7
    private const val FLAG_DESTROY_CONTENT_ON_REMOVAL = 1 shl 8
    private const val FLAG_TRUSTED = 1 shl 10
    private const val FLAG_STEAL_TOP_FOCUS_DISABLED = 1 shl 16

    private val frameLock = Object()
    private var latestImage: android.media.Image? = null

    @SuppressLint("PrivateApi")
    private fun obtainSystemContext(): Context {
        val atClass = Class.forName("android.app.ActivityThread")
        val systemMain = atClass.getDeclaredMethod("systemMain").apply { isAccessible = true }
        val thread = systemMain.invoke(null) ?: error("ActivityThread.systemMain returned null")
        val getSysCtx = atClass.getDeclaredMethod("getSystemContext").apply { isAccessible = true }
        return getSysCtx.invoke(thread) as? Context ?: error("getSystemContext returned null")
    }

    private fun tryCreateVirtualDisplay(
        ctx: Context,
        width: Int,
        height: Int,
        dpi: Int,
        surface: android.view.Surface,
        flags: Int
    ): VirtualDisplay? {
        val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val config = runCatching {
                VirtualDisplayConfig.Builder(VD_NAME, width, height, dpi)
                    .setFlags(flags)
                    .setSurface(surface)
                    .build()
            }.getOrNull()
            if (config != null) {
                if (dm != null) {
                    val vd = runCatching {
                        val m = DisplayManager::class.java.getMethod(
                            "createVirtualDisplay",
                            VirtualDisplayConfig::class.java
                        )
                        m.invoke(dm, config) as? VirtualDisplay
                    }.getOrNull()
                    if (vd != null) return vd

                    val vd2 = runCatching {
                        val m = DisplayManager::class.java.getMethod(
                            "createVirtualDisplay",
                            VirtualDisplayConfig::class.java,
                            Handler::class.java,
                            VirtualDisplay.Callback::class.java
                        )
                        m.invoke(dm, config, null, null) as? VirtualDisplay
                    }.getOrNull()
                    if (vd2 != null) return vd2
                }
                val dmgVd = runCatching {
                    val dmgClass = Class.forName("android.hardware.display.DisplayManagerGlobal")
                    val dmg = dmgClass.getMethod("getInstance").invoke(null)
                    val methods = dmgClass.methods.filter { it.name == "createVirtualDisplay" }
                    var created: VirtualDisplay? = null
                    for (m in methods) {
                        val pt = m.parameterTypes
                        created = runCatching {
                            when (pt.size) {
                                5 -> m.invoke(dmg, ctx, null, config, null, null) as? VirtualDisplay
                                6 -> m.invoke(dmg, ctx, null, config, null, null, null) as? VirtualDisplay
                                else -> null
                            }
                        }.getOrNull()
                        if (created != null) break
                    }
                    created
                }.getOrNull()
                if (dmgVd != null) return dmgVd
            }
        }
        return runCatching {
            dm?.createVirtualDisplay(VD_NAME, width, height, dpi, surface, flags)
        }.getOrNull()
    }

    private fun saveLatestFrame(
        width: Int,
        height: Int,
        displayId: Int,
        outPath: String,
        maxW: Int,
        quality: Int
    ): String {
        val cropped: Bitmap
        val deadline = System.currentTimeMillis() + 1200L
        synchronized(frameLock) {
            while (latestImage == null && System.currentTimeMillis() < deadline) {
                val left = (deadline - System.currentTimeMillis()).coerceIn(1L, 60L)
                runCatching { frameLock.wait(left) }
            }
            val img = latestImage ?: error("no frame rendered yet on virtual display $displayId")
            val plane = img.planes[0]
            val buf = plane.buffer
            buf.rewind()
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val rowPad = rowStride - pixelStride * width
            val rawBmp = Bitmap.createBitmap(
                width + rowPad / pixelStride,
                height,
                Bitmap.Config.ARGB_8888
            )
            rawBmp.copyPixelsFromBuffer(buf)
            cropped = if (rawBmp.width != width || rawBmp.height != height) {
                try {
                    Bitmap.createBitmap(rawBmp, 0, 0, width, height)
                } finally {
                    rawBmp.recycle()
                }
            } else {
                rawBmp
            }
        }
        val clampedW = maxW.coerceIn(240, 1200)
        val targetW = min(clampedW, width).coerceAtLeast(1)
        val targetH = ((height.toDouble() / width.toDouble()) * targetW).toInt().coerceAtLeast(1)
        val scaled = if (cropped.width != targetW || cropped.height != targetH) {
            try {
                Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
            } finally {
                cropped.recycle()
            }
        } else {
            cropped
        }
        val outFile = File(outPath)
        try {
            outFile.parentFile?.mkdirs()
            FileOutputStream(outFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(45, 95), fos)
            }
            outFile.setReadable(true, false)
        } finally {
            scaled.recycle()
        }
        return "OK path=${outFile.absolutePath} displayId=$displayId size=${width}x${height} image=${targetW}x${targetH}"
    }

    @SuppressLint("PrivateApi")
    private fun focusRootTask(taskId: Int): String {
        val atmErr = runCatching {
            val atmClass = Class.forName("android.app.ActivityTaskManager")
            val svc = atmClass.getMethod("getService").invoke(null)
                ?: error("ActivityTaskManager.getService() returned null")
            val method = svc.javaClass.methods.firstOrNull {
                (it.name == "setFocusedRootTask" || it.name == "setFocusedStack") &&
                    it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType
            } ?: error("setFocusedRootTask not found")
            method.invoke(svc, taskId)
            return "OK focused taskId=$taskId"
        }.exceptionOrNull()?.let { it.cause?.message ?: it.message ?: it.javaClass.simpleName }

        val amErr = runCatching {
            val amClass = Class.forName("android.app.ActivityManager")
            val svc = amClass.getMethod("getService").invoke(null)
                ?: error("ActivityManager.getService() returned null")
            val method = svc.javaClass.methods.firstOrNull {
                it.name == "moveTaskToFront" && it.parameterTypes.size >= 4
            } ?: error("moveTaskToFront not found")
            val args = arrayOfNulls<Any?>(method.parameterTypes.size)
            for (i in method.parameterTypes.indices) {
                args[i] = when (method.parameterTypes[i]) {
                    Int::class.javaPrimitiveType -> if (i == 1) taskId else 0
                    Boolean::class.javaPrimitiveType -> false
                    else -> null
                }
            }
            // Typical signature: (IApplicationThread, String, int taskId, int flags, Bundle)
            val taskIdx = method.parameterTypes.indexOfLast { it == Int::class.javaPrimitiveType }
                .let { last -> if (method.parameterTypes.size == 5) 2 else last.coerceAtLeast(0) }
            args[taskIdx] = taskId
            method.invoke(svc, *args)
            return "OK focused taskId=$taskId (moveTaskToFront)"
        }.exceptionOrNull()?.let { it.cause?.message ?: it.message ?: it.javaClass.simpleName }

        return "ERR focus failed taskId=$taskId atm=$atmErr am=$amErr"
    }

    @SuppressLint("PrivateApi")
    private fun listRootTasks(): List<String> {
        return runCatching {
            val atmClass = Class.forName("android.app.ActivityTaskManager")
            val svc = atmClass.getMethod("getService").invoke(null)
                ?: error("ActivityTaskManager.getService() returned null")
            val method = svc.javaClass.methods.firstOrNull {
                it.name == "getAllRootTaskInfos" && it.parameterTypes.isEmpty()
            } ?: error("getAllRootTaskInfos not found")
            val list = method.invoke(svc) as? List<*> ?: return@runCatching emptyList()
            val out = mutableListOf<String>()
            for (item in list) {
                if (item == null) continue
                val cls = item.javaClass
                val taskId = runCatching { cls.getField("taskId").getInt(item) }.getOrDefault(-1)
                val displayId = runCatching { cls.getField("displayId").getInt(item) }.getOrDefault(-1)
                val visible = runCatching { cls.getField("visible").getBoolean(item) }.getOrDefault(false)
                val topComp = runCatching {
                    (cls.getField("topActivity").get(item) as? android.content.ComponentName)?.flattenToShortString()
                }.getOrNull()
                val baseComp = runCatching {
                    (cls.getField("baseActivity").get(item) as? android.content.ComponentName)?.flattenToShortString()
                }.getOrNull()
                val intentComp = runCatching {
                    (cls.getField("baseIntent").get(item) as? android.content.Intent)?.component?.flattenToShortString()
                }.getOrNull()
                val comp = (topComp ?: baseComp ?: intentComp).orEmpty().trim()
                if (taskId <= 0 || displayId < 0 || comp.isBlank()) continue
                out.add("TASK $taskId $displayId $visible $comp")
            }
            out
        }.getOrElse { e ->
            listOf("ERR listRootTasks: ${e.cause?.message ?: e.message ?: e.javaClass.simpleName}")
        }
    }

    @SuppressLint("PrivateApi")
    private fun moveRootTaskToDisplay(taskId: Int, displayId: Int): String {
        return runCatching {
            val atmClass = Class.forName("android.app.ActivityTaskManager")
            val svc = atmClass.getMethod("getService").invoke(null)
                ?: error("ActivityTaskManager.getService() returned null")
            val method = svc.javaClass.methods.firstOrNull {
                (it.name == "moveRootTaskToDisplay" || it.name == "moveStackToDisplay") &&
                    it.parameterTypes.size == 2 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    it.parameterTypes[1] == Int::class.javaPrimitiveType
            } ?: error("moveRootTaskToDisplay not found")
            method.invoke(svc, taskId, displayId)
            "OK moved taskId=$taskId displayId=$displayId"
        }.getOrElse { e ->
            "ERR moveRootTaskToDisplay failed taskId=$taskId displayId=$displayId: ${e.cause?.message ?: e.message ?: e.javaClass.simpleName}"
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val width = (args.getOrNull(0)?.toIntOrNull() ?: 720).coerceIn(320, 1800)
        val height = (args.getOrNull(1)?.toIntOrNull() ?: 1560).coerceIn(480, 3800)
        val dpi = (args.getOrNull(2)?.toIntOrNull() ?: 320).coerceIn(120, 640)

        if (Looper.getMainLooper() == null) {
            @Suppress("DEPRECATION")
            Looper.prepareMainLooper()
        }

        val frameThread = HandlerThread("AgyVdFrame").apply { start() }
        val frameHandler = Handler(frameThread.looper)
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
        reader.setOnImageAvailableListener({ r ->
            val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            synchronized(frameLock) {
                runCatching { latestImage?.close() }
                latestImage = img
                frameLock.notifyAll()
            }
        }, frameHandler)

        val sysCtx = runCatching { obtainSystemContext() }.getOrElse { e ->
            System.out.println("ERR sysctx: ${e.message ?: e.javaClass.simpleName}")
            System.out.flush()
            runCatching { reader.close() }
            runCatching { frameThread.quitSafely() }
            exitProcess(1)
        }

        val flagCandidates = intArrayOf(
            FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY or FLAG_SUPPORTS_TOUCH or FLAG_ROTATES_WITH_CONTENT or
                FLAG_DESTROY_CONTENT_ON_REMOVAL or FLAG_TRUSTED or FLAG_STEAL_TOP_FOCUS_DISABLED,
            FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY or FLAG_SUPPORTS_TOUCH or FLAG_ROTATES_WITH_CONTENT or
                FLAG_DESTROY_CONTENT_ON_REMOVAL or FLAG_TRUSTED,
            FLAG_OWN_CONTENT_ONLY or FLAG_SUPPORTS_TOUCH or FLAG_DESTROY_CONTENT_ON_REMOVAL or FLAG_TRUSTED,
            FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY or FLAG_SUPPORTS_TOUCH
        )

        var createdVd: VirtualDisplay? = null
        var appliedFlags = 0
        for (candidate in flagCandidates) {
            val vd = tryCreateVirtualDisplay(sysCtx, width, height, dpi, reader.surface, candidate)
            if (vd != null) {
                createdVd = vd
                appliedFlags = candidate
                break
            }
        }

        val vd = createdVd ?: run {
            System.out.println("ERR createVirtualDisplay returned null")
            System.out.flush()
            runCatching { reader.close() }
            runCatching { frameThread.quitSafely() }
            exitProcess(1)
        }

        val displayId = vd.display.displayId
        val trusted = (appliedFlags and FLAG_TRUSTED) != 0
        System.out.println("READY $displayId $width $height $trusted")
        System.out.flush()

        val cmdThread = Thread({
            val br = BufferedReader(InputStreamReader(System.`in`, StandardCharsets.UTF_8))
            try {
                while (true) {
                    val line = br.readLine() ?: break
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) continue
                    when {
                        trimmed == "PING" -> {
                            System.out.println("PONG")
                            System.out.flush()
                        }
                        trimmed == "QUIT" -> {
                            break
                        }
                        trimmed.startsWith("SHOT ") -> {
                            val parts = trimmed.split(Regex("\\s+"), limit = 4)
                            val outPath = parts.getOrNull(1).orEmpty()
                            val maxW = parts.getOrNull(2)?.toIntOrNull() ?: width
                            val quality = parts.getOrNull(3)?.toIntOrNull() ?: 80
                            val resp = runCatching {
                                require(outPath.isNotBlank()) { "missing outPath" }
                                saveLatestFrame(width, height, displayId, outPath, maxW, quality)
                            }.getOrElse { e ->
                                "ERR ${e.message ?: e.javaClass.simpleName}"
                            }
                            System.out.println(resp)
                            System.out.flush()
                        }
                        trimmed.startsWith("FOCUS_TASK ") -> {
                            val tid = trimmed.removePrefix("FOCUS_TASK ").trim().toIntOrNull()
                            val resp = if (tid != null && tid > 0) focusRootTask(tid) else "ERR invalid taskId"
                            System.out.println(resp)
                            System.out.flush()
                        }
                        trimmed == "LIST_TASKS" -> {
                            val lines = listRootTasks()
                            if (lines.firstOrNull()?.startsWith("ERR ") == true) {
                                System.out.println(lines.first())
                            } else {
                                for (l in lines) System.out.println(l)
                                System.out.println("END")
                            }
                            System.out.flush()
                        }
                        trimmed.startsWith("MOVE_TASK ") -> {
                            val parts = trimmed.split(Regex("\\s+"))
                            val tid = parts.getOrNull(1)?.toIntOrNull()
                            val did = parts.getOrNull(2)?.toIntOrNull()
                            val resp = if (tid != null && tid > 0 && did != null && did >= 0) {
                                moveRootTaskToDisplay(tid, did)
                            } else {
                                "ERR invalid MOVE_TASK args"
                            }
                            System.out.println(resp)
                            System.out.flush()
                        }
                        else -> {
                            System.out.println("ERR unknown command")
                            System.out.flush()
                        }
                    }
                }
            } finally {
                runCatching { vd.release() }
                runCatching { reader.setOnImageAvailableListener(null, null) }
                synchronized(frameLock) {
                    runCatching { latestImage?.close() }
                    latestImage = null
                }
                runCatching { reader.close() }
                runCatching { frameThread.quitSafely() }
                runCatching { Looper.getMainLooper()?.quitSafely() }
                exitProcess(0)
            }
        }, "AgyVdCmd").apply {
            isDaemon = true
            start()
        }

        Looper.loop()
        runCatching { cmdThread.interrupt() }
    }
}
