package com.pcgame.launcher

import org.json.JSONObject
import java.io.File

/**
 * Applies the executable allowlist declared inside a hash-verified runtime package.
 * ZIP entry mode bits are not trusted or relied upon.
 */
internal object RuntimeExecutablePolicy {
    private const val MAX_EXECUTABLES = 512

    fun apply(stage: File, metadata: JSONObject) {
        val executables = metadata.optJSONArray("executables") ?: return
        require(executables.length() <= MAX_EXECUTABLES) {
            "Runtime package declares too many executable files"
        }

        val canonicalRoot = stage.canonicalFile
        val rootPrefix = canonicalRoot.path + File.separator
        val seen = HashSet<String>()

        for (index in 0 until executables.length()) {
            val relativePath = executables.getString(index)
            require(relativePath.isNotBlank() &&
                !relativePath.startsWith("/") &&
                !relativePath.startsWith("\\\\") &&
                !relativePath.contains('\\\\') &&
                !relativePath.contains('\\u0000') &&
                !Regex("^[A-Za-z]:").containsMatchIn(relativePath)) {
                "Unsafe executable path in runtime metadata"
            }

            val segments = relativePath.split('/')
            require(segments.none { it.isBlank() || it == "." || it == ".." }) {
                "Executable path contains an unsafe segment"
            }
            val normalized = segments.joinToString("/")
            require(seen.add(normalized)) {
                "Duplicate executable path in runtime metadata"
            }

            val executable = File(canonicalRoot, normalized).canonicalFile
            require(executable.path.startsWith(rootPrefix) &&
                executable.isFile && !executable.isDirectory) {
                "Declared executable is missing or is not a regular file: $normalized"
            }
            require(executable.setReadable(true, true)) {
                "Could not set executable file readable: $normalized"
            }
            require(executable.setExecutable(true, true) && executable.canExecute()) {
                "Could not set executable permission: $normalized"
            }
        }
    }
}
