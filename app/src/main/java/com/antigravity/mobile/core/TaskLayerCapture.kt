package com.antigravity.mobile.core

import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.hardware.HardwareBuffer
import android.os.IBinder
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min
import kotlin.system.exitProcess

/**
 * Root-only single-layer task screenshot utility invoked via `/system/bin/app_process`.
 * Captures the underlying app TaskSnapshot directly from ActivityTaskManager / ITaskSnapshotManager
 * so top overlays (floating sheets, heads-up notifications, system windows) are completely excluded.
 */
object TaskLayerCapture {

    @JvmStatic
    fun main(args: Array<String>) {
        val reqTaskId = args.getOrNull(0)?.toIntOrNull() ?: 0
        val outPath = args.getOrNull(1)?.ifBlank { null } ?: "/data/adb/agy-root/tmp/screen.jpg"
        val maxW = (args.getOrNull(2)?.toIntOrNull() ?: 600).coerceIn(240, 1200)

        runCatching {
            val smClass = Class.forName("android.os.ServiceManager")
            val getService = smClass.getMethod("getService", String::class.java)
            val atmBinder = getService.invoke(null, "activity_task") as? IBinder
                ?: error("activity_task service unavailable")
            val stubClass = Class.forName("android.app.IActivityTaskManager\$Stub")
            val atm = stubClass.getMethod("asInterface", IBinder::class.java).invoke(null, atmBinder)
                ?: error("failed to bind IActivityTaskManager")

            val taskId = if (reqTaskId > 0) reqTaskId else resolveTargetTaskId(atm)
            require(taskId > 0) { "no visible non-overlay app task found" }

            val snapshot = captureTaskSnapshot(atm, taskId)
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
            val targetW = min(maxW, origW).coerceAtLeast(1)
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
                    scaled.compress(Bitmap.CompressFormat.JPEG, 80, fos)
                }
                outFile.setReadable(true, false)
            } finally {
                scaled.recycle()
            }

            println("OK path=${outFile.absolutePath} taskId=$taskId size=${origW}x${origH} image=${targetW}x${targetH}")
        }.onFailure { e ->
            System.err.println("ERROR: ${e.message ?: e.javaClass.simpleName}")
            exitProcess(1)
        }
        exitProcess(0)
    }

    private fun resolveTargetTaskId(atm: Any): Int {
        val tasksObj: Any? = runCatching {
            val m = atm.javaClass.methods.firstOrNull {
                it.name == "getTasks" && it.parameterTypes.size == 4
            }
            m?.invoke(atm, 12, false, false, 0)
        }.getOrNull() ?: runCatching {
            val m = atm.javaClass.methods.firstOrNull {
                it.name == "getTasks" && it.parameterTypes.size == 3
            }
            m?.invoke(atm, 12, false, false)
        }.getOrNull() ?: runCatching {
            val m = atm.javaClass.methods.firstOrNull {
                it.name == "getTasks" && it.parameterTypes.size == 2
            }
            m?.invoke(atm, 12, false)
        }.getOrNull() ?: runCatching {
            val m = atm.javaClass.methods.firstOrNull {
                it.name == "getTasks" && it.parameterTypes.size == 1 && it.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            m?.invoke(atm, 12)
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

    private fun captureTaskSnapshot(atm: Any, taskId: Int): Any? {
        // Android 16/17: IActivityTaskManager.getTaskSnapshotManager() -> ITaskSnapshotManager
        val tsm = runCatching {
            atm.javaClass.methods.firstOrNull {
                it.name == "getTaskSnapshotManager" && it.parameterTypes.isEmpty()
            }?.invoke(atm)
        }.getOrNull()

        if (tsm != null) {
            val takeMethod = tsm.javaClass.methods.firstOrNull { it.name == "takeTaskSnapshot" }
            if (takeMethod != null) {
                val snap = runCatching {
                    when (takeMethod.parameterTypes.size) {
                        4 -> takeMethod.invoke(tsm, taskId, false, false, false)
                        3 -> takeMethod.invoke(tsm, taskId, false, false)
                        2 -> takeMethod.invoke(tsm, taskId, false)
                        else -> takeMethod.invoke(tsm, taskId)
                    }
                }.getOrNull()
                if (snap != null) return snap
            }

            // Fallback to getTaskSnapshot on ITaskSnapshotManager (IJI) -> (taskId, 0L, RESOLUTION_HIGH=1)
            val getMethod = tsm.javaClass.methods.firstOrNull { it.name == "getTaskSnapshot" }
            if (getMethod != null) {
                val snap = runCatching {
                    when (getMethod.parameterTypes.size) {
                        3 -> getMethod.invoke(tsm, taskId, 0L, 1)
                        2 -> getMethod.invoke(tsm, taskId, false)
                        else -> null
                    }
                }.getOrNull()
                if (snap != null) return snap
            }
        }

        // Legacy fallback: Android 11-15 IActivityTaskManager direct methods
        val takeAtm = atm.javaClass.methods.firstOrNull { it.name == "takeTaskSnapshot" }
        if (takeAtm != null) {
            val snap = runCatching {
                when (takeAtm.parameterTypes.size) {
                    2 -> takeAtm.invoke(atm, taskId, false)
                    3 -> takeAtm.invoke(atm, taskId, false, false)
                    else -> null
                }
            }.getOrNull()
            if (snap != null) return snap
        }

        val getAtm = atm.javaClass.methods.firstOrNull { it.name == "getTaskSnapshot" }
        if (getAtm != null) {
            return runCatching {
                when (getAtm.parameterTypes.size) {
                    2 -> getAtm.invoke(atm, taskId, false)
                    3 -> getAtm.invoke(atm, taskId, false, false)
                    else -> null
                }
            }.getOrNull()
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
