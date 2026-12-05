package com.pcgame.launcher

import org.json.JSONObject
import java.net.URI
import java.util.Locale

internal data class RuntimeManifest(
    val id: String,
    val version: String,
    val url: String,
    val archiveSha256: String,
    val archiveSize: Long,
    val abi: String,
    val format: String,
    val signatureBase64: String
) {
    fun signedPayload(): ByteArray {
        val canonical = listOf(
            id, version, url, archiveSha256.lowercase(Locale.US),
            archiveSize.toString(), abi, format
        ).joinToString("\n")
        return canonical.toByteArray(Charsets.UTF_8)
    }

    companion object {
        fun parse(json: String): RuntimeManifest {
            val obj = JSONObject(json)
            val result = RuntimeManifest(
                id = obj.getString("id"),
                version = obj.getString("version"),
                url = obj.getString("url"),
                archiveSha256 = obj.getString("archiveSha256"),
                archiveSize = obj.getLong("archiveSize"),
                abi = obj.optString("abi", "arm64-v8a"),
                format = obj.optString("format", "zip"),
                signatureBase64 = obj.getString("signature")
            )
            require(result.id.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}"))) {
                "Invalid runtime id"
            }
            require(result.version.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9.+_-]{0,63}"))) {
                "Invalid runtime version"
            }
            require(result.archiveSha256.matches(Regex("[a-fA-F0-9]{64}"))) {
                "Invalid SHA-256 value"
            }
            require(result.archiveSize in 1..MAX_ARCHIVE_BYTES) {
                "Archive size is outside the allowed limit"
            }
            require(result.abi == "arm64-v8a") { "Unsupported runtime ABI: ${result.abi}" }
            require(result.format == "zip") { "Only ZIP runtime packages are supported" }
            val uri = URI(result.url)
            require(uri.scheme.equals("https", ignoreCase = true) &&
                !uri.host.isNullOrBlank() && uri.userInfo == null) {
                "Runtime archive URL must use HTTPS and cannot contain user credentials"
            }
            require(result.signatureBase64.isNotBlank()) { "Manifest signature is missing" }
            return result
        }

        const val MAX_ARCHIVE_BYTES = 2L * 1024L * 1024L * 1024L
    }
}
