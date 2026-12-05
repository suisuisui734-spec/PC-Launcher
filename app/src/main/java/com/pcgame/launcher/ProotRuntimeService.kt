package com.pcgame.launcher

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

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
                logFile.writeText(
                    "PC GAME PRoot diagnostic\n" +
                        "Started: ${System.currentTimeMillis()}\n" +
                        "Native library directory: ${applicationInfo.nativeLibraryDir}\n"
                )

                // Load via Android's linker/classloader; nativeLibraryDir may not
                // expose the APK's packaged library as an extracted file.
                try {
                    System.loadLibrary("proot")
                    logFile.appendText("PRoot library: loaded by Android linker (libproot.so)\\n")
                } catch (error: UnsatisfiedLinkError) {
                    throw IllegalStateException(
                        "Android could not load packaged libproot.so: ${error.message ?: error.javaClass.simpleName}",
                        error
                    )
                }
                val prootLibrary = File(applicationInfo.nativeLibraryDir, "libproot.so")

                val rootfs = RuntimePackageManager(this).activeRuntimeDirectory(ROOTFS_ID)
                    ?: throw IllegalStateException(
                        "Debian ARM64 rootfs is not installed. Install the signed '$ROOTFS_ID' runtime first."
                    )
                if (!File(rootfs, "bin/sh").exists()) {
                    throw IllegalStateException("Debian rootfs is incomplete: bin/sh is missing at ${rootfs.absolutePath}")
                }
                logFile.appendText("Debian rootfs: ${rootfs.absolutePath}\n")
                logFile.appendText("Starting PRoot smoke test...\n")

                val hostTmp = File(filesDir, "proot-tmp")
                if (!hostTmp.exists() && !hostTmp.mkdirs()) {
                    throw IllegalStateException("Cannot create PRoot temporary directory: ${hostTmp.absolutePath}")
                }
                val command = arrayOf(
                    "-0",
                    "-r", rootfs.absolutePath,
                    "-b", "/dev:/dev",
                    "-b", "/proc:/proc",
                    "-b", "/sys:/sys",
                    "/bin/sh", "-c",
                    "printf 'PCGAME_ROOTFS_OK\\n'; uname -m; getconf GNU_LIBC_VERSION"
                )
                val exitCode = NativeBridge.runProot(
                    command,
                    logFile.absolutePath,
                    hostTmp.absolutePath,
                    prootLibrary.absolutePath
                )
                logFile.appendText("\nPRoot returned with code: $exitCode\n")
                Log.i(TAG, "PRoot smoke test returned $exitCode; log=$logFile")
            } catch (error: Throwable) {
                val trace = StringWriter().also { writer ->
                    error.printStackTrace(PrintWriter(writer))
                }.toString()
                val message = "PRoot smoke test failed: ${error.message ?: error.javaClass.simpleName}"
                runCatching {
                    logFile.appendText("\n$message\n$trace")
                }
                Log.e(TAG, message, error)
            } finally {
                stopSelf(startId)
            }
        }.start()
        return START_NOT_STICKY
    }

    companion object {
        private const val TAG = "PCGamePRoot"
        const val ACTION_ROOTFS_SMOKE_TEST = "com.pcgame.launcher.action.ROOTFS_SMOKE_TEST"
        const val ROOTFS_ID = "debian13-arm64-glibc"
    }
}
