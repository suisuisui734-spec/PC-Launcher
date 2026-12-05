package com.pcgame.launcher

import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths

/** Reconstructs rootfs symlinks only after the signed ZIP has been extracted. */
internal object RuntimeSymlinkPolicy {
    private const val MAX_SYMLINKS = 4096

    fun apply(stage: File, metadata: JSONObject) {
        val links = metadata.optJSONArray("symlinks") ?: return
        require(links.length() <= MAX_SYMLINKS) {
            "Runtime package declares too many symlinks"
        }

        val root = stage.canonicalFile
        val rootPrefix = root.path + File.separator
        val entries = LinkedHashMap<String, String>()

        for (index in 0 until links.length()) {
            val item = links.getJSONObject(index)
            val path = normalizeRelative(item.getString("path"))
            val target = item.getString("target")
            require(target.isNotEmpty() && !target.contains('\u0000') &&
                !target.contains('\\')) { "Unsafe symlink target: $path" }
            validateTarget(path, target)
            require(entries.put(path, target) == null) { "Duplicate symlink path: $path" }
        }

        val linkPaths = entries.keys
        for (path in linkPaths) {
            val parts = path.split('/')
            for (index in 1 until parts.size) {
                val parent = parts.take(index).joinToString("/")
                require(parent !in linkPaths) {
                    "A symlink cannot be an ancestor of another packaged path: $parent"
                }
            }
        }

        // All ZIP entries are regular files/directories at this point. Replacing
        // placeholders only after validating the complete link table avoids
        // archive-order symlink traversal.
        for ((relativePath, target) in entries) {
            val output = File(root, relativePath)
            val parent = output.parentFile
                ?: throw IllegalArgumentException("Symlink has no parent: $relativePath")
            val canonicalParent = parent.canonicalFile
            require(canonicalParent.path == root.path ||
                canonicalParent.path.startsWith(rootPrefix)) {
                "Symlink parent escapes runtime staging directory"
            }
            require(output.isFile && !Files.isSymbolicLink(output.toPath())) {
                "Symlink placeholder is missing or has an unsafe type: $relativePath"
            }
            require(output.delete()) { "Could not replace symlink placeholder: $relativePath" }
            Files.createSymbolicLink(output.toPath(), Paths.get(target))
        }
    }

    private fun normalizeRelative(value: String): String {
        require(value.isNotBlank() && !value.startsWith("/") &&
            !value.startsWith("\\") && !value.contains('\\') &&
            !value.contains('\u0000')) { "Unsafe symlink path" }
        val segments = value.split('/')
        require(segments.none { it.isBlank() || it == "." || it == ".." }) {
            "Symlink path contains an unsafe segment"
        }
        return segments.joinToString("/")
    }

    private fun validateTarget(linkPath: String, target: String) {
        val combined = if (target.startsWith("/")) {
            target.removePrefix("/")
        } else {
            val parent = linkPath.substringBeforeLast('/', "")
            if (parent.isEmpty()) target else "$parent/$target"
        }
        val stack = ArrayDeque<String>()
        for (part in combined.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> {
                    require(stack.isNotEmpty()) { "Symlink escapes runtime root: $linkPath -> $target" }
                    stack.removeLast()
                }
                else -> stack.addLast(part)
            }
        }
    }
}
