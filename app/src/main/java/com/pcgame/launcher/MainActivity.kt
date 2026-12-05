package com.pcgame.launcher

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val status = try {
            NativeBridge.engineStatus()
        } catch (error: UnsatisfiedLinkError) {
            "Native bridge unavailable: ${error.message ?: "library not loaded"}"
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
            setBackgroundColor(0xFF10141C.toInt())
        }

        val title = TextView(this).apply {
            text = "PC GAME"
            textSize = 28f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "Next-generation Android PC compatibility"
            textSize = 14f
            setTextColor(0xFFB8C4D6.toInt())
            gravity = Gravity.CENTER
        }

        val state = TextView(this).apply {
            text = "\nPrototype shell • v0.1.0\n\n$status\n\nNo Windows runtime is integrated yet."
            textSize = 14f
            setTextColor(0xFFE2E8F0.toInt())
            gravity = Gravity.CENTER
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(state)
        setContentView(root)
    }
}

object NativeBridge {
    init {
        System.loadLibrary("pcgame_core")
    }

    external fun engineStatus(): String
}
