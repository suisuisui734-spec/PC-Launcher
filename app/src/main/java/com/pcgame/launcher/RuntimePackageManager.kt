package com.pcgame.launcher

import android.content.Context
import android.os.StatFs
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Installs signed ARM64 runtime ZIPs outside the APK.
 *
 * The trusted key is deliberately empty until the project owner provisions a
 * real release-signing key. Installation fails closed while it is empty.
 */
class RuntimePackageManager(
    context: Context,
    private val trustedPublicKeyX509Base64: String = RuntimeTrust.PUBLIC_KEY_X509_BASE64
) {
    private val appContext = context.applicationContext
    private val runtimeRoot = File(appContext.filesDir, "runtimes")
    private val prefs = appContext.getSharedPreferences("runtime-manager", Context.MODE_PRIVATE)

    fun statusSummary(): String {
        val active = prefs.all
            .filterKeys { it.startsWith("active:") }
            .entries
            .sortedBy { it.key }
        if (active.isEmpty()) return "Runtime packages: none installed."
        return buildString {
            appendLine("Runtime packages:")
            active.forEach { (key, value) ->
                val id = key.removePrefix("active:")
                val version = value as? String ?: return@forEach
                val installed = File(File(runtimeRoot, id), version).isDirectory
                appendLine("- $id / $version (${if (installed) "ready" else "missing"})")
            }
        }.trim()
    }

    /**
     * Fetches a JSON manifest, verifies its ECDSA signature, downloads the
     * archive with a strict byte limit, verifies SHA-256, safely extracts it,
     * then atomically switches the active-version pointer.
     */
    @Synchronized
    fun installFromManifestUrl(manifestUrl: String): String {
        require(trustedPublicKeyX509Base64.isNotBlank()) {
            "Runtime installation is locked: trusted release public key has not been configured."
        }
        val manifestText = fetchText(manifestUrl, MAX_MANIFEST_BYTES)
        val manifest = RuntimeManifest.parse(manifestText)
        verifyManifestSignature(manifest)

        if (!runtimeRoot.exists() && !runtimeRoot.mkdirs()) {
            throw IllegalStateException("Cannot create runtime storage directory")
        }
        val freeBytes = StatFs(runtimeRoot.absolutePath).availableBytes
        require(freeBytes > manifest.archiveSize + MIN_FREE_SPACE_BYTES) {
            "Insufficient free storage for archive staging and extraction"
        }

        val archive = File(appContext.cacheDir, "runtime-${UUID.randomUUID()}.zip")
        val stage = File(runtimeRoot, ".stage-${manifest.id}-${UUID.randomUUID()}")
        val destinationParent = File(runtimeRoot, manifest.id)
        val destination = File(destinationParent, manifest.version)

        try {
            downloadVerifiedArchive(manifest, archive)
            extractZipSafely(archive, stage)
            validateExtractedRuntime(stage, manifest)

            if (!destinationParent.exists() && !destinationParent.mkdirs()) {
                throw IllegalStateException("Cannot create runtime destination")
            }

            require(!destination.exists()) {
                "This runtime version is already installed; install a new version instead of overwriting it"
            }
            require(stage.renameTo(destination)) {
                "Atomic runtime activation failed"
            }

            val previous = prefs.getString("active:${manifest.id}", null)
            val editor = prefs.edit()
                .putString("active:${manifest.id}", manifest.version)
            if (previous != null && previous != manifest.version) {
                editor.putString("previous:${manifest.id}", previous)
            }
            if (!editor.commit()) {
                destination.deleteRecursively()
                throw IllegalStateException("Could not persist active runtime pointer")
            }

            return "Installed ${manifest.id} ${manifest.version} (SHA-256 verified)."
        } finally {
            archive.delete()
            stage.deleteRecursively()
        }
    }

    /** Switches to the previously active installed version without deleting either version. */
    @Synchronized
    fun rollback(runtimeId: String): String {
        require(runtimeId.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}"))) {
            "Invalid runtime id"
        }
        val previous = prefs.getString("previous:$runtimeId", null)
            ?: throw IllegalStateException("No previous runtime version is recorded")
        val current = prefs.getString("active:$runtimeId", null)
        require(File(File(runtimeRoot, runtimeId), previous).isDirectory) {
            "Previous runtime files are missing"
        }
        val editor = prefs.edit().putString("active:$runtimeId", previous)
        if (current != null) editor.putString("previous:$runtimeId", current)
        check(editor.commit()) { "Could not persist rollback selection" }
        return "Active runtime changed to $runtimeId $previous."
    }

    fun activeRuntimeDirectory(runtimeId: String): File? {
        val version = prefs.getString("active:$runtimeId", null) ?: return null
        val directory = File(File(runtimeRoot, runtimeId), version)
        return directory.takeIf { it.isDirectory }
    }

    private fun verifyManifestSignature(manifest: RuntimeManifest) {
        val encodedKey = Base64.getDecoder().decode(trustedPublicKeyX509Base64)
        val publicKey = KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(encodedKey))
        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(publicKey)
        verifier.update(manifest.signedPayload())
        val signatureBytes = Base64.getDecoder().decode(manifest.signatureBase64)
        require(verifier.verify(signatureBytes)) { "Runtime manifest signature is invalid" }
    }

    private fun fetchText(url: String, maxBytes: Int): String {
        val bytes = fetchBytes(url, maxBytes.toLong())
        return bytes.toString(Charsets.UTF_8)
    }

    private fun fetchBytes(initialUrl: String, maxBytes: Long): ByteArray {
        var current = requireHttpsUrl(initialUrl)
        repeat(MAX_REDIRECTS + 1) { redirectCount ->
            val connection = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = connection.responseCode
                if (code in REDIRECT_CODES) {
                    require(redirectCount < MAX_REDIRECTS) { "Too many HTTPS redirects" }
                    val location = connection.getHeaderField("Location")
                        ?: throw IllegalStateException("Redirect did not include a location")
                    current = requireHttpsUrl(URI(current).resolve(location).toString())
                    return@repeat
                }
                require(code in 200..299) { "Download failed with HTTP $code" }
                val declared = connection.contentLengthLong
                require(declared <= maxBytes) { "Response exceeds allowed size" }
                val output = java.io.ByteArrayOutputStream()
                connection.inputStream.use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= maxBytes) { "Response exceeds allowed size" }
                        output.write(buffer, 0, count)
                    }
                }
                return output.toByteArray()
            } finally {
                connection.disconnect()
            }
        }
        throw IllegalStateException("Could not fetch URL")
    }

    private fun downloadVerifiedArchive(manifest: RuntimeManifest, target: File) {
        var current = requireHttpsUrl(manifest.url)
        var connection: HttpURLConnection? = null
        try {
            repeat(MAX_REDIRECTS + 1) { redirectCount ->
                connection = (URL(current).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/zip")
                }
                val activeConnection = connection!!
                val code = activeConnection.responseCode
                if (code in REDIRECT_CODES) {
                    require(redirectCount < MAX_REDIRECTS) { "Too many HTTPS redirects" }
                    val location = activeConnection.getHeaderField("Location")
                        ?: throw IllegalStateException("Redirect did not include a location")
                    current = requireHttpsUrl(URI(current).resolve(location).toString())
                    activeConnection.disconnect()
                    connection = null
                    return@repeat
                }
                require(code in 200..299) { "Runtime download failed with HTTP $code" }
                val declared = activeConnection.contentLengthLong
                require(declared == -1L || declared == manifest.archiveSize) {
                    "Downloaded archive size does not match signed manifest"
                }
                FileOutputStream(target).use { fileOut ->
                    BufferedOutputStream(fileOut).use { output ->
                        activeConnection.inputStream.use { input ->
                            val digest = MessageDigest.getInstance("SHA-256")
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                require(total <= manifest.archiveSize) {
                                    "Archive is larger than the signed size"
                                }
                                digest.update(buffer, 0, count)
                                output.write(buffer, 0, count)
                            }
                            require(total == manifest.archiveSize) {
                                "Archive size does not match signed manifest"
                            }
                            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                            require(actualHash.equals(manifest.archiveSha256, ignoreCase = true)) {
                                "Runtime archive SHA-256 mismatch"
                            }
                        }
                    }
                }
                return
            }
            require(target.isFile) { "Runtime archive download did not complete" }
        } finally {
            connection?.disconnect()
        }
    }

    private fun extractZipSafely(archive: File, stage: File) {
        require(stage.mkdirs()) { "Cannot create extraction staging directory" }
        val canonicalRoot = stage.canonicalFile
        val seen = HashSet<String>()
        var entryCount = 0
        var totalBytes = 0L

        ZipInputStream(BufferedInputStream(archive.inputStream())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                require(entryCount <= MAX_ENTRIES) { "Archive contains too many entries" }

                val rawName = entry.name
                require(rawName.isNotBlank() && !rawName.startsWith("/") &&
                    !rawName.startsWith("\\") && !rawName.contains('\\') &&
                    !rawName.contains('\u0000') && !Regex("^[A-Za-z]:").containsMatchIn(rawName)) {
                    "Unsafe archive entry path"
                }
                val segments = rawName.removeSuffix("/").split('/')
                require(segments.isNotEmpty() && segments.none { it.isBlank() || it == "." || it == ".." }) {
                    "Archive entry contains an unsafe path segment"
                }
                val normalized = segments.joinToString("/")
                require(seen.add(normalized)) { "Duplicate archive entry: $normalized" }

                val output = File(canonicalRoot, normalized).canonicalFile
                val rootPrefix = canonicalRoot.path + File.separator
                require(output.path.startsWith(rootPrefix)) { "Archive entry escapes staging directory" }

                val isDirectory = entry.isDirectory
                if (isDirectory) {
                    require(!output.exists() || output.isDirectory) { "Conflicting archive entry type" }
                    require(output.isDirectory || output.mkdirs()) { "Cannot create archive directory" }
                } else {
                    val parent = output.parentFile
                        ?: throw IllegalStateException("Archive file has no parent")
                    require(parent.isDirectory || parent.mkdirs()) { "Cannot create archive parent" }
                    require(!output.exists()) { "Duplicate output file" }
                }

                // Drain every entry through the bounded reader. Calling closeEntry()
                // without consuming a directory entry would let ZipInputStream inflate
                // its remaining data internally, outside our expanded-size accounting.
                val buffer = ByteArray(32 * 1024)
                var entryBytes = 0L
                val outputStream = if (isDirectory) null else BufferedOutputStream(FileOutputStream(output))
                try {
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        entryBytes += count
                        totalBytes += count
                        require(entryBytes <= MAX_ENTRY_BYTES && totalBytes <= MAX_EXPANDED_BYTES) {
                            "Expanded runtime exceeds safety limits"
                        }
                        if (isDirectory) {
                            throw IllegalArgumentException("Directory entries must not contain file data")
                        }
                        require(StatFs(runtimeRoot.absolutePath).availableBytes > MIN_FREE_SPACE_BYTES) {
                            "Runtime extraction stopped to preserve minimum free storage"
                        }
                        outputStream!!.write(buffer, 0, count)
                    }
                } finally {
                    outputStream?.close()
                }
                zip.closeEntry()
            }
        }
    }

    private fun validateExtractedRuntime(stage: File, manifest: RuntimeManifest) {
        val children = stage.list()
        require(!children.isNullOrEmpty()) { "Runtime archive extracted no files" }
        val marker = File(stage, "runtime.json")
        require(marker.isFile) {
            "Runtime package is missing runtime.json metadata"
        }
        val metadata = JSONObject(marker.readText(Charsets.UTF_8))
        require(metadata.optString("abi") == "arm64-v8a") {
            "Extracted runtime metadata ABI mismatch"
        }
        require(metadata.optString("id") == manifest.id &&
            metadata.optString("version") == manifest.version) {
            "Runtime metadata id/version does not match the signed manifest"
        }

        // ZIP does not reliably preserve Unix executable bits through Android's
        // ZipInputStream API. Packages must declare executable paths explicitly.
        val executables = metadata.optJSONArray("executables")
        val executableCount = executables?.length() ?: 0
        require(executableCount <= MAX_EXECUTABLES) {
            "Runtime package declares too many executable files"
        }
        val seenExecutables = HashSet<String>()
        for (index in 0 until executableCount) {
            val relativePath = executables!!.getString(index)
            require(relativePath.isNotBlank() &&
                !relativePath.startsWith("/") &&
                !relativePath.startsWith("\\") &&
                !relativePath.contains('\\') &&
                !relativePath.contains('\u0000') &&
                !Regex("^[A-Za-z]:").containsMatchIn(relativePath)) {
                "Unsafe executable path in runtime metadata"
            }
            val segments = relativePath.split('/')
            require(segments.none { it.isBlank() || it == "." || it == ".." }) {
                "Executable path contains an unsafe segment"
            }
            val normalized = segments.joinToString("/")
            require(seenExecutables.add(normalized)) {
                "Duplicate executable path in runtime metadata"
            }
            val executable = File(stage, normalized).canonicalFile
            val rootPrefix = stage.canonicalFile.path + File.separator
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

    private fun requireHttpsUrl(value: String): String {
        val uri = URI(value)
        require(uri.scheme.equals("https", ignoreCase = true) &&
            !uri.host.isNullOrBlank() && uri.userInfo == null) {
            "Only HTTPS URLs without embedded credentials are allowed"
        }
        return uri.toString()
    }

    companion object {
        private const val MAX_MANIFEST_BYTES = 256 * 1024
        private const val MAX_REDIRECTS = 4
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val MAX_ENTRIES = 100_000
        private const val MAX_EXECUTABLES = 512
        private const val MAX_ENTRY_BYTES = 2L * 1024L * 1024L * 1024L
        private const val MAX_EXPANDED_BYTES = 6L * 1024L * 1024L * 1024L
        private const val MIN_FREE_SPACE_BYTES = 128L * 1024L * 1024L
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}

/** Provision a real offline release key before publishing runtime manifests. */
internal object RuntimeTrust {
    const val PUBLIC_KEY_X509_BASE64 = ""
}
