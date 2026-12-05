package com.pcgame.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class RuntimeManifestTest {
    private val validJson = """
        {
          "id": "wine-arm64",
          "version": "11.0",
          "url": "https://example.invalid/runtime.zip",
          "archiveSha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
          "archiveSize": 4096,
          "abi": "arm64-v8a",
          "format": "zip",
          "signature": "AQ=="
        }
    """.trimIndent()

    @Test
    fun parsesValidManifestAndBuildsStableSignedPayload() {
        val manifest = RuntimeManifest.parse(validJson)

        assertEquals("wine-arm64", manifest.id)
        assertEquals("11.0", manifest.version)
        assertEquals(
            "wine-arm64\n11.0\nhttps://example.invalid/runtime.zip\naaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\n4096\narm64-v8a\nzip",
            manifest.signedPayload().toString(Charsets.UTF_8)
        )
    }

    @Test
    fun rejectsNonHttpsArchiveUrl() {
        assertInvalid(validJson.replace("https://", "http://"))
    }

    @Test
    fun rejectsUrlWithEmbeddedCredentials() {
        assertInvalid(validJson.replace("https://example.invalid", "https://user:pass@example.invalid"))
    }

    @Test
    fun rejectsMalformedSha256() {
        assertInvalid(validJson.replace("a".repeat(64), "xyz"))
    }

    @Test
    fun rejectsZeroOrOversizedArchive() {
        assertInvalid(validJson.replace("\"archiveSize\": 4096", "\"archiveSize\": 0"))
        assertInvalid(validJson.replace("\"archiveSize\": 4096", "\"archiveSize\": 2147483649"))
    }

    @Test
    fun rejectsUnsupportedAbiAndArchiveFormat() {
        assertInvalid(validJson.replace("arm64-v8a", "x86_64"))
        assertInvalid(validJson.replace("\"format\": \"zip\"", "\"format\": \"tar\""))
    }

    @Test
    fun rejectsBlankSignature() {
        assertInvalid(validJson.replace("\"signature\": \"AQ==\"", "\"signature\": \"\""))
    }

    private fun assertInvalid(json: String) {
        try {
            RuntimeManifest.parse(json)
            fail("Expected manifest validation to fail")
        } catch (_: IllegalArgumentException) {
            // Expected validation failure.
        }
    }
}
