package com.pcgame.launcher

import android.app.Service
import android.content.Intent
import android.os.IBinder
import java.io.File

/**
 * Isolated process for PRoot. Upstream PRoot may call exit(), so it must never
 * run inside the launcher UI process.
 */
class ProotRuntimeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_ROOTFS_SMOKE_TEST) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        Thread {
            val logs = File(filesDir, "logs")
            logs.mkdirs()
            val logFile = File(logs, "proot-smoke.log")
            try {
                val rootfs = RuntimePackageManager(this)
                    .activeRuntimeDirectory(ROOTFS_ID)
                    ?: throw IllegalStateException("Debian ARM64 rootfs is not installed")
                val prootLibrary = File(applicationInfo.nativeLibraryDir, "libproot.so")
                require(prootLibrary.isFile) { "PRoot native library is not packaged in this APK" }

                val hostTmp = File(filesDir, "proot-tmp")
                hostTmp.mkdirs()
                val command = arrayOf(
                    "-0",
                    "-r", rootfs.absolutePath,
                    "-b", "/dev:/dev",
                    "-b", "/proc:/proc",
                    "-b", "/sys:/sys",
                    "/bin/sh", "-c",
                    "printf 'PCGAME_ROOTFS_OK\\n'; uname -m; getconf GNU_LIBC_VERSION"
                )
                NativeBridge.runProot(
                    command,
                    logFile.absolutePath,
                    hostTmp.absolutePath,
                    prootLibrary.absolutePath
                )
            } catch (error: Throwable) {
                logFile.writeText("PRoot smoke test could not start: \${error.message ?: error.javaClass.simpleName}\n")
            } finally {
                stopSelf(startId)
            }
        }.start()
        return START_NOT_STICKY
    }

    companion object {
        const val ACTION_ROOTFS_SMOKE_TEST = "com.pcgame.launcher.action.ROOTFS_SMOKE_TEST"
        const val ROOTFS_ID = "debian13-arm64-glibc"
    }
}
