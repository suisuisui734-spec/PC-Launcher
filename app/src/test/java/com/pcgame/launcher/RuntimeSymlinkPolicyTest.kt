package com.pcgame.launcher

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RuntimeSymlinkPolicyTest {
    @Test
    fun reconstructsRelativeAndAbsoluteSymlinks() {
        val root = Files.createTempDirectory("pcgame-links").toFile()
        try {
            File(root, "usr/bin").mkdirs()
            File(root, "usr/bin/bash").writeText("binary")
            File(root, "etc").mkdirs()
            File(root, "etc/hosts").writeText("hosts")
            File(root, "bin").writeText("")
            File(root, "hosts-link").writeText("")

            val metadata = JSONObject().put("symlinks", JSONArray()
                .put(JSONObject().put("path", "bin").put("target", "usr/bin"))
                .put(JSONObject().put("path", "hosts-link").put("target", "/etc/hosts")))

            RuntimeSymlinkPolicy.apply(root, metadata)

            assertTrue(Files.isSymbolicLink(File(root, "bin").toPath()))
            assertEquals("usr/bin", Files.readSymbolicLink(File(root, "bin").toPath()).toString())
            assertEquals("/etc/hosts", Files.readSymbolicLink(File(root, "hosts-link").toPath()).toString())
            assertTrue(File(root, "usr/bin/bash").isFile)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsSymlinkTargetEscapingRoot() {
        val root = Files.createTempDirectory("pcgame-links").toFile()
        try {
            File(root, "escape").writeText("")
            val metadata = JSONObject().put("symlinks", JSONArray().put(
                JSONObject().put("path", "escape").put("target", "../../outside")
            ))
            try {
                RuntimeSymlinkPolicy.apply(root, metadata)
                throw AssertionError("Expected escaping symlink rejection")
            } catch (_: IllegalArgumentException) {
                assertFalse(Files.isSymbolicLink(File(root, "escape").toPath()))
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsSymlinkAncestorCollision() {
        val root = Files.createTempDirectory("pcgame-links").toFile()
        try {
            File(root, "usr").mkdirs()
            File(root, "usr/bin").writeText("")
            File(root, "usr").deleteRecursively()
            File(root, "usr").writeText("")
            File(root, "bin").writeText("")
            val metadata = JSONObject().put("symlinks", JSONArray()
                .put(JSONObject().put("path", "usr").put("target", "bin"))
                .put(JSONObject().put("path", "usr/bin").put("target", "bin")))
            try {
                RuntimeSymlinkPolicy.apply(root, metadata)
                throw AssertionError("Expected ancestor collision rejection")
            } catch (_: IllegalArgumentException) {
                assertFalse(Files.isSymbolicLink(File(root, "usr").toPath()))
            }
        } finally {
            root.deleteRecursively()
        }
    }
}
