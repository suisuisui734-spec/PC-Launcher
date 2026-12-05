package com.pcgame.launcher

import android.app.Activity
import android.app.AlertDialog
import android.app.ActivityManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.StatFs
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 28)
            setBackgroundColor(0xFF10141C.toInt())
        }

        root.addView(textView("PC GAME", 28f, 0xFFFFFFFF.toInt(), true))
        root.addView(textView("Device diagnostics • M1  |  Runtime core • M3", 14f, 0xFFB8C4D6.toInt()))

        val diagnostics = buildString {
            appendLine("ANDROID")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Supported ABIs: ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine()

            val activityManager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
            val memory = ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(memory)
            appendLine("MEMORY")
            appendLine("Total RAM: ${formatBytes(memory.totalMem)}")
            appendLine("Available RAM: ${formatBytes(memory.availMem)}")
            appendLine("Low-memory state: ${if (memory.lowMemory) "yes" else "no"}")
            appendLine()

            val storage = StatFs(filesDir.absolutePath)
            appendLine("APP STORAGE VOLUME")
            appendLine("Available: ${formatBytes(storage.availableBytes)}")
            appendLine()

            appendLine("VULKAN / GPU")
            appendLine(
                try {
                    NativeBridge.engineStatus()
                } catch (error: UnsatisfiedLinkError) {
                    "Native diagnostics unavailable: ${error.message ?: "library not loaded"}"
                } catch (error: Exception) {
                    "Diagnostics error: ${error.message ?: error.javaClass.simpleName}"
                }
            )
            appendLine()
            appendLine("LIMITATIONS")
            appendLine("This screen reports Android and Vulkan capabilities only. Runtime package handling is scaffolding, not a Windows execution environment.")
            appendLine("PRoot Android library is packaged. Debian rootfs is not installed yet, so the Linux smoke test cannot run.")
            appendLine("Windows games still need Box64 integration, Wine, graphics translation, and containers.")
        }

        val report = textView(diagnostics, 13f, 0xFFE2E8F0.toInt()).apply {
            setPadding(0, 24, 0, 16)
            typeface = android.graphics.Typeface.MONOSPACE
            gravity = Gravity.START
        }
        val scroll = ScrollView(this).apply {
            addView(report, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        root.addView(Button(this).apply {
            text = "TEST DEBIAN LINUX RUNTIME"
            setOnClickListener {
                startService(Intent(this@MainActivity, ProotRuntimeService::class.java).apply {
                    action = ProotRuntimeService.ACTION_ROOTFS_SMOKE_TEST
                })
                Toast.makeText(this@MainActivity, "PRoot smoke test requested. Check the runtime log.", Toast.LENGTH_LONG).show()
            }
        })
        root.addView(Button(this).apply {
            text = "VIEW LINUX TEST LOG"
            setOnClickListener {
                val logFile = java.io.File(filesDir, "logs/proot-smoke.log")
                val logText = if (logFile.isFile) {
                    runCatching { logFile.readText().takeLast(16000) }
                        .getOrElse { "Gagal membaca log: ${it.message ?: it.javaClass.simpleName}" }
                } else {
                    "Belum ada log pengujian. Tekan TEST DEBIAN LINUX RUNTIME terlebih dahulu.\\n\\nLokasi log: ${logFile.absolutePath}"
                }
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Linux Test Log")
                    .setMessage(logText)
                    .setPositiveButton("TUTUP", null)
                    .show()
            }
        })
        setContentView(root)
    }

    private fun textView(value: String, size: Float, color: Int, centered: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (centered) gravity = Gravity.CENTER
        }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = -1
        do {
            value /= 1024.0
            unit++
        } while (value >= 1024.0 && unit < units.lastIndex)
        return String.format(Locale.US, "%.2f %s", value, units[unit])
    }
}

object NativeBridge {
    init {
        System.loadLibrary("pcgame_core")
    }

    external fun engineStatus(): String
    external fun runProot(args: Array<String>, logPath: String, hostTmp: String, libraryPath: String): Int
}
