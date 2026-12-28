package com.antigravity.mobile.core

import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.hardware.HardwareBuffer
import android.os.IBinder
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.lang.reflect.Method
import java.nio.charset.StandardCharsets
import kotlin.math.min
import kotlin.system.exitProcess

/**
 * Root-only single-layer task screenshot utility invoked via `/system/bin/app_process`.
 * Captures the underlying app TaskSnapshot directly from ActivityTaskManager / ITaskSnapshotManager
 * so top overlays (floating sheets, heads-up notifications, system windows) are completely excluded.
 *
 * Modes:
 * - One-shot: `TaskLayerCapture <taskId> <outPath> <maxW>`
 * - Persistent daemon: `TaskLayerCapture --daemon`
 *   Protocol (UTF-8 lines over stdin/stdout):
 *     -> `PING`                             <- `PONG`
 *     -> `CAPTURE <taskId> <maxW> <outPath>` <- `OK path=... taskId=... size=WxH image=WxH` or `ERR <reason>`
 *     -> `QUIT`                             (exits 0)
 */
object TaskLayerCapture {

    private class CaptureSession {
        private val atm: Any
        private val tsm: Any?
        private val getTasksMethod: Method?
        private val getTasksArity: Int
        private val takeMethod: Method?
        private val takeTarget: Any?
        private val getMethod: Method?
        private val getTarget: Any?

        init {
            val smClass = Class.forName("android.os.ServiceManager")
            val getService = smClass.getMethod("getService", String::class.java)
            val atmBinder = getService.invoke(null, "activity_task") as? IBinder
                ?: error("activity_task service unavailable")
            val stubClass = Class.forName("android.app.IActivityTaskManager\$Stub")
            atm = stubClass.getMethod("asInterface", IBinder::class.java).invoke(null, atmBinder)
                ?: error("failed to bind IActivityTaskManager")

            val resolvedTasks = atm.javaClass.methods.firstOrNull {
                it.name == "getTasks" && it.parameterTypes.size == 4
            } ?: atm.javaClass.methods.firstOrNull {
                it.name == "getTasks" && it.parameterTypes.size == 3
            } ?: atm.javaClass.methods.firstOrNull {
                it.name == "getTasks" && it.parameterTypes.size == 2
            } ?: atm.javaClass.methods.firstOrNull {
                it.name == "getTasks" && it.parameterTypes.size == 1 && it.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            getTasksMethod = resolvedTasks
            getTasksArity = resolvedTasks?.parameterTypes?.size ?: 0

            tsm = runCatching {
                atm.javaClass.methods.firstOrNull {
                    it.name == "getTaskSnapshotManager" && it.parameterTypes.isEmpty()
                }?.invoke(atm)
            }.getOrNull()

            if (tsm != null) {
                val tm = tsm.javaClass.methods.firstOrNull { it.name == "takeTaskSnapshot" }
                val gm = tsm.javaClass.methods.firstOrNull { it.name == "getTaskSnapshot" }
                if (tm != null) {
                    takeMethod = tm
                    takeTarget = tsm
                } else {
                    takeMethod = atm.javaClass.methods.firstOrNull { it.name == "takeTaskSnapshot" }
                    takeTarget = atm
                }
                if (gm != null) {
                    getMethod = gm
                    getTarget = tsm
                } else {
                    getMethod = atm.javaClass.methods.firstOrNull { it.name == "getTaskSnapshot" }
                    getTarget = atm
                }
            } else {
                takeMethod = atm.javaClass.methods.firstOrNull { it.name == "takeTaskSnapshot" }
                takeTarget = atm
                getMethod = atm.javaClass.methods.firstOrNull { it.name == "getTaskSnapshot" }
                getTarget = atm
            }
        }

        fun capture(reqTaskId: Int, outPath: String, maxW: Int, quality: Int = 78): String {
            val clampedW = maxW.coerceIn(240, 1200)
            val taskId = if (reqTaskId > 0) reqTaskId else resolveTargetTaskId()
            require(taskId > 0) { "no visible non-overlay app task found" }

            val snapshot = captureTaskSnapshot(taskId)
                ?: error("task snapshot returned null (taskId=$taskId)")

            val hwBuf = extractHardwareBuffer(snapshot)
                ?: error("TaskSnapshot HardwareBuffer is null")
            val colorSpace = extractColorSpace(snapshot)

            val hwBmp = try {
                Bitmap.wrapHardwareBuffer(hwBuf, colorSpace)
            } finally {
                hwBuf.close()
            } ?: error("Bitmap.wrapHardwareBuffer failed")

            val softBmp = try {
                hwBmp.copy(Bitmap.Config.ARGB_8888, false)
                    ?: error("bitmap copy failed")
            } finally {
                hwBmp.recycle()
            }

            val origW = softBmp.width
            val origH = softBmp.height
            val targetW = min(clampedW, origW).coerceAtLeast(1)
            val targetH = ((origH.toDouble() / origW.toDouble()) * targetW)
                .toInt()
                .coerceAtLeast(1)
            val scaled = if (origW != targetW || origH != targetH) {
                try {
                    Bitmap.createScaledBitmap(softBmp, targetW, targetH, true)
                } finally {
                    softBmp.recycle()
                }
            } else {
                softBmp
            }

            val outFile = File(outPath)
            try {
                outFile.parentFile?.mkdirs()
                FileOutputStream(outFile).use { fos ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, quality, fos)
                }
                outFile.setReadable(true, false)
            } finally {
                scaled.recycle()
            }

            return "OK path=${outFile.absolutePath} taskId=$taskId size=${origW}x${origH} image=${targetW}x${targetH}"
        }

        private fun resolveTargetTaskId(): Int {
            val m = getTasksMethod ?: return 0
            val tasksObj: Any? = runCatching {
                when (getTasksArity) {
                    4 -> m.invoke(atm, 12, false, false, 0)
                    3 -> m.invoke(atm, 12, false, false)
                    2 -> m.invoke(atm, 12, false)
                    1 -> m.invoke(atm, 12)
                    else -> null
                }
            }.getOrNull()

            val list = tasksObj as? List<*> ?: return 0
            for (item in list) {
                if (item == null) continue
                val cls = item.javaClass
                val topPkg = runCatching {
                    val top = cls.getField("topActivity").get(item)
                    top?.javaClass?.getMethod("getPackageName")?.invoke(top) as? String
                }.getOrNull() ?: runCatching {
                    val real = cls.getField("realActivity").get(item)
                    real?.javaClass?.getMethod("getPackageName")?.invoke(real) as? String
                }.getOrNull() ?: runCatching {
                    val base = cls.getField("baseActivity").get(item)
                    base?.javaClass?.getMethod("getPackageName")?.invoke(base) as? String
                }.getOrNull().orEmpty()

                if (topPkg == "com.antigravity.mobile" || topPkg == "com.android.systemui") continue

                val taskId = runCatching { cls.getField("taskId").getInt(item) }.getOrNull()
                    ?: runCatching { cls.getField("id").getInt(item) }.getOrNull()
                    ?: 0
                if (taskId > 0) return taskId
            }
            return 0
        }

        private fun captureTaskSnapshot(taskId: Int): Any? {
            val tm = takeMethod
            val tt = takeTarget
            if (tm != null && tt != null) {
                val snap = runCatching {
                    when (tm.parameterTypes.size) {
                        4 -> tm.invoke(tt, taskId, false, false, false)
                        3 -> tm.invoke(tt, taskId, false, false)
                        2 -> tm.invoke(tt, taskId, false)
                        else -> tm.invoke(tt, taskId)
                    }
                }.getOrNull()
                if (snap != null) return snap
            }

            val gm = getMethod
            val gt = getTarget
            if (gm != null && gt != null) {
                val snap = runCatching {
                    when (gm.parameterTypes.size) {
                        3 -> if (gt === tsm) {
                            gm.invoke(gt, taskId, 0L, 1)
                        } else {
                            gm.invoke(gt, taskId, false, false)
                        }
                        2 -> gm.invoke(gt, taskId, false)
                        else -> null
                    }
                }.getOrNull()
                if (snap != null) return snap
            }
            return null
        }

        private fun extractHardwareBuffer(snapshot: Any): HardwareBuffer? {
            return runCatching {
                snapshot.javaClass.methods.firstOrNull { it.name == "getHardwareBuffer" }?.invoke(snapshot) as? HardwareBuffer
            }.getOrNull() ?: runCatching {
                val f = snapshot.javaClass.getDeclaredField("mSnapshot").apply { isAccessible = true }
                f.get(snapshot) as? HardwareBuffer
            }.getOrNull()
        }

        private fun extractColorSpace(snapshot: Any): ColorSpace? {
            return runCatching {
                snapshot.javaClass.methods.firstOrNull { it.name == "getColorSpace" }?.invoke(snapshot) as? ColorSpace
            }.getOrNull() ?: runCatching {
                val f = snapshot.javaClass.getDeclaredField("mColorSpace").apply { isAccessible = true }
                f.get(snapshot) as? ColorSpace
            }.getOrNull()
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.firstOrNull() == "--daemon") {
            runDaemon()
            return
        }
        val reqTaskId = args.getOrNull(0)?.toIntOrNull() ?: 0
        val outPath = args.getOrNull(1)?.ifBlank { null } ?: "/data/adb/agy-root/tmp/screen.jpg"
        val maxW = (args.getOrNull(2)?.toIntOrNull() ?: 600).coerceIn(240, 1200)

        runCatching {
            val session = CaptureSession()
            println(session.capture(reqTaskId, outPath, maxW, quality = 80))
        }.onFailure { e ->
            System.err.println("ERROR: ${e.message ?: e.javaClass.simpleName}")
            exitProcess(1)
        }
        exitProcess(0)
    }

    private fun runDaemon() {
        val session = runCatching { CaptureSession() }.getOrElse { e ->
            System.err.println("ERR init: ${e.message ?: e.javaClass.simpleName}")
            System.err.flush()
            exitProcess(1)
        }
        println("READY")
        System.out.flush()

        val reader = BufferedReader(InputStreamReader(System.`in`, StandardCharsets.UTF_8))
        while (true) {
            val line = reader.readLine() ?: break
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            when {
                trimmed == "PING" -> {
                    println("PONG")
                    System.out.flush()
                }
                trimmed == "QUIT" -> {
                    break
                }
                trimmed.startsWith("CAPTURE ") -> {
                    val rest = trimmed.substring(8).trim()
                    val sp1 = rest.indexOf(' ')
                    val sp2 = if (sp1 > 0) rest.indexOf(' ', sp1 + 1) else -1
                    if (sp1 <= 0 || sp2 <= sp1) {
                        println("ERR bad CAPTURE args")
                        System.out.flush()
                        continue
                    }
                    val reqTaskId = rest.substring(0, sp1).trim().toIntOrNull() ?: 0
                    val maxW = rest.substring(sp1 + 1, sp2).trim().toIntOrNull() ?: 600
                    val outPath = rest.substring(sp2 + 1).trim()
                    if (outPath.isEmpty()) {
                        println("ERR empty outPath")
                        System.out.flush()
                        continue
                    }
                    val resp = runCatching {
                        session.capture(reqTaskId, outPath, maxW, quality = 78)
                    }.getOrElse { e ->
                        val msg = (e.message ?: e.javaClass.simpleName).replace('\n', ' ').replace('\r', ' ')
                        "ERR $msg"
                    }
                    println(resp)
                    System.out.flush()
                }
                else -> {
                    println("ERR unknown cmd")
                    System.out.flush()
                }
            }
        }
        exitProcess(0)
    }
}
