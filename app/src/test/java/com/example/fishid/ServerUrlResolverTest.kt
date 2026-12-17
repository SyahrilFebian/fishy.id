package com.example.fishid

import com.example.fishid.data.remote.ServerUrlResolver
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerUrlResolverTest {

    @Test
    fun normalizeBaseUrlAppendsApiPathWhenMissing() {
        assertEquals("http://192.168.1.24:8000/api/", ServerUrlResolver.normalizeApiBaseUrl("192.168.1.24:8000"))
        assertEquals("http://192.168.1.24:8000/api/", ServerUrlResolver.normalizeApiBaseUrl("http://192.168.1.24:8000/"))
        assertEquals("http://192.168.1.24:8000/api/", ServerUrlResolver.normalizeApiBaseUrl("http://192.168.1.24:8000/api"))
        assertEquals("https://api.fishy.id/api/", ServerUrlResolver.normalizeApiBaseUrl("https://api.fishy.id"))
        assertEquals(
            "http://192.168.1.24/fishyid/public/api/",
            ServerUrlResolver.normalizeApiBaseUrl("http://192.168.1.24/fishyid/public/api")
        )
    }

    @Test
    fun physicalDeviceCandidatesNeverIncludeEmulatorLoopback() {
        val candidates = ServerUrlResolver.resolveCandidateBaseUrls(
            isEmulator = false,
            explicitSavedUrl = null,
            lastWorkingUrl = "http://10.0.2.2:8000/api/",
            emulatorUrl = "http://10.0.2.2:8000/api/",
            usbUrl = "http://127.0.0.1:8000/api/",
            lanUrl = "http://192.168.1.24:8000/api/",
            onlineUrl = "https://api.fishy.id/api/"
        )

        assertFalse(candidates.any { it.contains("10.0.2.2") })
        assertEquals(
            listOf(
                "http://127.0.0.1:8000/api/",
                "http://192.168.1.24:8000/api/",
                "https://api.fishy.id/api/"
            ),
            candidates
        )
    }

    @Test
    fun explicitSavedUrlIsRespectedWithoutFallback() {
        val candidates = ServerUrlResolver.resolveCandidateBaseUrls(
            isEmulator = false,
            explicitSavedUrl = "http://192.168.1.24:8000/api/",
            lastWorkingUrl = "http://127.0.0.1:8000/api/",
            emulatorUrl = "http://10.0.2.2:8000/api/",
            usbUrl = "http://127.0.0.1:8000/api/",
            lanUrl = "",
            onlineUrl = ""
        )
        assertEquals(listOf("http://192.168.1.24:8000/api/"), candidates)
    }

    @Test
    fun rewriteRequestUrlPreservesSubpathAndQuery() {
        val template = "http://10.0.2.2:8000/api/".toHttpUrl()
        val original = "http://10.0.2.2:8000/api/biaya-produksi?id_siklus=5&cari=pakan".toHttpUrl()
        val target = "https://example.com/fishyid/public/api/".toHttpUrl()

        val rewritten = ServerUrlResolver.rewriteRequestUrl(original, template, target)
        assertEquals("https://example.com/fishyid/public/api/biaya-produksi?id_siklus=5&cari=pakan", rewritten.toString())
    }

    @Test
    fun redactSensitiveLogTextMasksPasswordAndToken() {
        val rawBody = """{"nama":"Budi","email":"budi@fishy.id","kata_sandi":"Rahasia123!","token":"jwt.secret.token"}"""
        val sanitized = ServerUrlResolver.redactSensitiveLogText(rawBody)

        assertFalse(sanitized.contains("Rahasia123!"))
        assertFalse(sanitized.contains("jwt.secret.token"))
        assertTrue(sanitized.contains("\"kata_sandi\":\"***\""))
        assertTrue(sanitized.contains("\"token\":\"***\""))

        val authHeader = ServerUrlResolver.redactSensitiveLogText("Authorization: Bearer eyJhbGciOi...")
        assertEquals("Authorization: Bearer ***", authHeader)
    }
}
