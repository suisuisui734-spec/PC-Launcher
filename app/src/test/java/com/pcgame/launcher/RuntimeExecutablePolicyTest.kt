package com.pcgame.launcher

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RuntimeExecutablePolicyTest {
    @Test
    fun marksOnlyDeclaredRegularFilesExecutable() {
        val root = Files.createTempDirectory("pcgame-runtime").toFile()
        try {
            val binary = File(root, "bin/box64")
            assertTrue(binary.parentFile!!.mkdirs())
            binary.writeText("test-binary")
            val ordinaryFile = File(root, "readme.txt")
            ordinaryFile.writeText("documentation")

            RuntimeExecutablePolicy.apply(
                root,
                JSONObject().put("executables", JSONArray().put("bin/box64"))
            )

            assertTrue(binary.canRead())
            assertTrue(binary.canExecute())
            assertFalse(ordinaryFile.canExecute())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsPathTraversal() {
        val root = Files.createTempDirectory("pcgame-runtime").toFile()
        try {
            expectInvalid(root, "../outside")
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsMissingExecutable() {
        val root = Files.createTempDirectory("pcgame-runtime").toFile()
        try {
            expectInvalid(root, "bin/box64")
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsDirectoryAsExecutable() {
        val root = Files.createTempDirectory("pcgame-runtime").toFile()
        try {
            assertTrue(File(root, "bin").mkdirs())
            expectInvalid(root, "bin")
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsDuplicateExecutablePaths() {
        val root = Files.createTempDirectory("pcgame-runtime").toFile()
        try {
            File(root, "box64").writeText("test-binary")
            val metadata = JSONObject().put(
                "executables",
                JSONArray().put("box64").put("box64")
            )
            try {
                RuntimeExecutablePolicy.apply(root, metadata)
                throw AssertionError("Expected duplicate path rejection")
            } catch (_: IllegalArgumentException) {
                // Expected.
            }
        } finally {
            root.deleteRecursively()
        }
    }

    private fun expectInvalid(root: File, path: String) {
        try {
            RuntimeExecutablePolicy.apply(
                root,
                JSONObject().put("executables", JSONArray().put(path))
            )
            throw AssertionError("Expected unsafe executable path rejection")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }
}
