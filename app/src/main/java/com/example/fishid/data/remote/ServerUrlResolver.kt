package com.example.fishid.data.remote

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Resolusi URL server API per lingkungan (Emulator, Perangkat Fisik USB/LAN, Server Online)
 * serta sanitasi log agar kata sandi dan token tidak pernah tercetak di log.
 */
object ServerUrlResolver {

    private val SENSITIVE_JSON_FIELD_REGEX = Regex(
        pattern = """("(?:kata_sandi|kata_sandi_konfirmasi|kata_sandi_lama|kata_sandi_baru|kata_sandi_baru_confirmation|kata_sandi_hash|password|password_confirmation|token|access_token|refresh_token)"\s*:\s*)"([^"\\]*(?:\\.[^"\\]*)*)${'"'}""",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val BEARER_TOKEN_REGEX = Regex(
        pattern = """\bBearer\s+[A-Za-z0-9\-_=]+\.[A-Za-z0-9\-_=]+\.[A-Za-z0-9\-_=]+\b""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun isLegacyNodeUrl(url: String): Boolean =
        url.contains(":3000") || url.contains("/api/v1")

    fun isEmulatorOnlyHost(url: String): Boolean {
        val host = url.toHttpUrlOrNull()?.host ?: return url.contains("10.0.2.2")
        return host == "10.0.2.2"
    }

    fun isLocalhostOrLoopback(url: String): Boolean {
        val host = url.toHttpUrlOrNull()?.host ?: return false
        return host == "127.0.0.1" || host == "localhost" || host == "10.0.2.2"
    }

    fun normalizeApiBaseUrl(raw: String): String {
        var trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed = "http://$trimmed"
        }
        trimmed = trimmed
            .replace("/api/v1/", "/api/")
            .replace("/api/v1", "/api")
            .replace("/api/api/", "/api/")
            .replace("/api/api", "/api")

        val parsed = trimmed.toHttpUrlOrNull()
        if (parsed != null) {
            val nonEmptySegments = parsed.encodedPathSegments.filter { it.isNotEmpty() }
            if (nonEmptySegments.isEmpty()) {
                val cleanOrigin = "${parsed.scheme}://${parsed.host}" +
                    if ((parsed.scheme == "http" && parsed.port != 80) ||
                        (parsed.scheme == "https" && parsed.port != 443)
                    ) ":${parsed.port}" else ""
                return "$cleanOrigin/api/"
            }
        }

        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    fun resolveDefaultBaseUrl(
        isEmulator: Boolean,
        emulatorUrl: String,
        usbUrl: String,
        lanUrl: String,
        onlineUrl: String
    ): String {
        if (isEmulator) {
            return normalizeApiBaseUrl(emulatorUrl)
        }
        val cleanOnline = normalizeApiBaseUrl(onlineUrl)
        val cleanLan = normalizeApiBaseUrl(lanUrl)
        val cleanUsb = normalizeApiBaseUrl(usbUrl)
        return when {
            cleanUsb.isNotBlank() -> cleanUsb
            cleanLan.isNotBlank() -> cleanLan
            cleanOnline.isNotBlank() -> cleanOnline
            else -> "http://127.0.0.1:8000/api/"
        }
    }

    fun resolveCandidateBaseUrls(
        isEmulator: Boolean,
        explicitSavedUrl: String?,
        lastWorkingUrl: String?,
        emulatorUrl: String,
        usbUrl: String,
        lanUrl: String,
        onlineUrl: String
    ): List<String> {
        val cleanExplicit = explicitSavedUrl
            ?.takeIf { it.isNotBlank() && !isLegacyNodeUrl(it) }
            ?.let(::normalizeApiBaseUrl)
            ?.takeIf { isEmulator || !isEmulatorOnlyHost(it) }

        if (!cleanExplicit.isNullOrBlank()) {
            return listOf(cleanExplicit)
        }

        val candidates = linkedSetOf<String>()
        val cleanWorking = lastWorkingUrl
            ?.takeIf { it.isNotBlank() && !isLegacyNodeUrl(it) }
            ?.let(::normalizeApiBaseUrl)
            ?.takeIf { isEmulator || !isEmulatorOnlyHost(it) }

        if (!cleanWorking.isNullOrBlank()) {
            candidates.add(cleanWorking)
        }

        if (isEmulator) {
            normalizeApiBaseUrl(emulatorUrl).takeIf { it.isNotBlank() }?.let(candidates::add)
            normalizeApiBaseUrl(usbUrl).takeIf { it.isNotBlank() }?.let(candidates::add)
        } else {
            // Physical devices must NEVER fall back to emulator-only 10.0.2.2 (which causes 8s timeouts).
            normalizeApiBaseUrl(usbUrl).takeIf { it.isNotBlank() }?.let(candidates::add)
            normalizeApiBaseUrl(lanUrl).takeIf { it.isNotBlank() }?.let(candidates::add)
            normalizeApiBaseUrl(onlineUrl).takeIf { it.isNotBlank() }?.let(candidates::add)
        }

        return candidates.toList()
    }

    /**
     * Mempertahankan path prefix milik targetBaseUrl (mis. /fishyid/public/api/ atau /api/)
     * saat menulis ulang request Retrofit yang dibuat dari template base URL.
     */
    fun rewriteRequestUrl(
        originalUrl: HttpUrl,
        templateBaseUrl: HttpUrl,
        targetBaseUrl: HttpUrl
    ): HttpUrl {
        val templateSegments = templateBaseUrl.encodedPathSegments.filter { it.isNotEmpty() }
        val originalSegments = originalUrl.encodedPathSegments.filter { it.isNotEmpty() }

        val relativeSegments = if (
            originalSegments.size >= templateSegments.size &&
            originalSegments.subList(0, templateSegments.size) == templateSegments
        ) {
            originalSegments.drop(templateSegments.size)
        } else {
            originalSegments
        }

        val targetSegments = targetBaseUrl.encodedPathSegments.filter { it.isNotEmpty() }
        val builder = targetBaseUrl.newBuilder()
            .encodedPath("/")

        (targetSegments + relativeSegments).forEach { segment ->
            builder.addEncodedPathSegment(segment)
        }

        builder.encodedQuery(originalUrl.encodedQuery)
        builder.encodedFragment(originalUrl.encodedFragment)
        return builder.build()
    }

    fun redactSensitiveLogText(line: String): String {
        val maskedJson = SENSITIVE_JSON_FIELD_REGEX.replace(line) { match ->
            "${match.groupValues[1]}\"***\""
        }
        val maskedBearer = BEARER_TOKEN_REGEX.replace(maskedJson, "Bearer ***")
        return if (maskedBearer.startsWith("Authorization:", ignoreCase = true)) {
            "Authorization: Bearer ***"
        } else {
            maskedBearer
        }
    }
}
