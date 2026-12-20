package com.example.fishid.data.local

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.example.fishid.BuildConfig
import com.example.fishid.data.model.SubscriptionSummaryDto
import com.example.fishid.data.model.UserDto
import com.example.fishid.data.remote.ServerUrlResolver
import com.google.gson.Gson
import java.io.File

interface SyncSessionProvider {
    fun getUserId(): Long
    fun isLoggedIn(): Boolean
}

/**
 * Menyimpan token JWT, metadata sesi pengguna, cache langganan, cache foto profil, dan URL server Laravel.
 */
class TokenManager(context: Context) : SyncSessionProvider {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("nilaku_session", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun saveSession(
        token: String,
        userId: Long,
        name: String,
        email: String,
        phone: String? = null,
        role: String = "pembudidaya",
        subscription: SubscriptionSummaryDto? = null,
        address: String? = null,
        photoUrl: String? = null,
        primaryLocation: String? = null,
        createdAt: String? = null
    ) {
        val editor = prefs.edit()
            .putString(KEY_TOKEN, token)
            .putLong(KEY_USER_ID, userId)
            .putString(KEY_USER_NAME, name)
            .putString(KEY_USER_EMAIL, email)
            .putString(KEY_USER_PHONE, phone ?: "")
            .putString(KEY_USER_ROLE, role)
            .putString(KEY_USER_ADDRESS, address ?: "")
            .putString(KEY_USER_PHOTO_URL, photoUrl ?: "")
            .putString(KEY_USER_PRIMARY_LOCATION, primaryLocation ?: "")
            .putString(KEY_USER_CREATED_AT, createdAt ?: "")
        if (subscription != null) {
            editor.putString(KEY_SUBSCRIPTION_JSON, gson.toJson(subscription))
        }
        editor.apply()
    }

    fun saveUserProfile(user: UserDto) {
        val token = getToken().orEmpty()
        saveSession(
            token = token,
            userId = user.id,
            name = user.name,
            email = user.email,
            phone = user.phone,
            role = user.role,
            subscription = user.subscription,
            address = user.address,
            photoUrl = user.photoUrl,
            primaryLocation = user.primaryLocation,
            createdAt = user.createdAt
        )
    }

    fun getCachedUser(): UserDto = UserDto(
        id = getUserId(),
        name = getUserName(),
        email = getUserEmail(),
        phone = getUserPhone().ifBlank { null },
        address = getUserAddress().ifBlank { null },
        photoUrl = getUserPhotoUrl().ifBlank { null },
        primaryLocation = getPrimaryLocation().ifBlank { null },
        role = getUserRole(),
        createdAt = getUserCreatedAt().ifBlank { null },
        subscription = getCachedSubscription()
    )

    fun getToken(): String? = prefs.getString(KEY_TOKEN, null)

    override fun getUserId(): Long = prefs.getLong(KEY_USER_ID, 0L)

    fun getUserName(): String = prefs.getString(KEY_USER_NAME, "Pembudidaya") ?: "Pembudidaya"

    fun getUserEmail(): String = prefs.getString(KEY_USER_EMAIL, "") ?: ""

    fun getUserPhone(): String = prefs.getString(KEY_USER_PHONE, "") ?: ""

    fun getUserAddress(): String = prefs.getString(KEY_USER_ADDRESS, "") ?: ""

    fun getUserPhotoUrl(): String = prefs.getString(KEY_USER_PHOTO_URL, "") ?: ""

    fun getPrimaryLocation(): String = prefs.getString(KEY_USER_PRIMARY_LOCATION, "") ?: ""

    fun getUserCreatedAt(): String = prefs.getString(KEY_USER_CREATED_AT, "") ?: ""

    fun getUserRole(): String = prefs.getString(KEY_USER_ROLE, "pembudidaya") ?: "pembudidaya"

    fun saveCachedAvatar(bytes: ByteArray, photoUrl: String?) {
        val userId = getUserId()
        if (userId <= 0L) return
        runCatching {
            val file = avatarFile(userId)
            file.writeBytes(bytes)
            prefs.edit().putString(KEY_CACHED_AVATAR_URL, photoUrl ?: "").apply()
        }
    }

    fun loadCachedAvatar(expectedPhotoUrl: String?): ByteArray? {
        val userId = getUserId()
        if (userId <= 0L) return null
        val cachedUrl = prefs.getString(KEY_CACHED_AVATAR_URL, null)
        if (!expectedPhotoUrl.isNullOrBlank() && cachedUrl != expectedPhotoUrl) {
            return null
        }
        val file = avatarFile(userId)
        return if (file.exists() && file.length() > 0L) {
            runCatching { file.readBytes() }.getOrNull()
        } else {
            null
        }
    }

    fun clearCachedAvatar() {
        val userId = getUserId()
        if (userId > 0L) {
            runCatching { avatarFile(userId).delete() }
        }
        prefs.edit().remove(KEY_CACHED_AVATAR_URL).apply()
    }

    private fun avatarFile(userId: Long): File = File(appContext.filesDir, "avatar_user_$userId.jpg")

    fun saveSubscription(summary: SubscriptionSummaryDto) {
        prefs.edit().putString(KEY_SUBSCRIPTION_JSON, gson.toJson(summary)).apply()
    }

    fun getCachedSubscription(): SubscriptionSummaryDto {
        val raw = prefs.getString(KEY_SUBSCRIPTION_JSON, null)
        return runCatching {
            if (!raw.isNullOrBlank()) gson.fromJson(raw, SubscriptionSummaryDto::class.java)
            else SubscriptionSummaryDto()
        }.getOrDefault(SubscriptionSummaryDto())
    }

    override fun isLoggedIn(): Boolean = !getToken().isNullOrBlank()

    fun isEmulatorDevice(): Boolean = isEmulator()

    fun hasCustomBaseUrl(): Boolean {
        val saved = prefs.getString(KEY_BASE_URL, null)
        return !saved.isNullOrBlank() &&
            !ServerUrlResolver.isLegacyNodeUrl(saved) &&
            (isEmulator() || !ServerUrlResolver.isEmulatorOnlyHost(saved))
    }

    private fun cleanLastWorkingUrl(): String? {
        val lastWorking = prefs.getString(KEY_LAST_WORKING_BASE_URL, null)
            ?.takeIf { it.isNotBlank() && !ServerUrlResolver.isLegacyNodeUrl(it) }
            ?.let(ServerUrlResolver::normalizeApiBaseUrl)
            ?.takeIf { isEmulator() || !ServerUrlResolver.isEmulatorOnlyHost(it) }
            ?: return null

        val legacyOldDefaultLan = "http://192.168.1.9:8000/api/"
        if (!hasCustomBaseUrl() && lastWorking == legacyOldDefaultLan &&
            ServerUrlResolver.normalizeApiBaseUrl(BuildConfig.API_LAN_URL) != legacyOldDefaultLan
        ) {
            return null
        }
        return lastWorking
    }

    fun getBaseUrl(): String {
        val saved = prefs.getString(KEY_BASE_URL, null)
        if (!saved.isNullOrBlank() && !ServerUrlResolver.isLegacyNodeUrl(saved)) {
            val normalized = ServerUrlResolver.normalizeApiBaseUrl(saved)
            if (isEmulator() || !ServerUrlResolver.isEmulatorOnlyHost(normalized)) {
                return normalized
            }
            prefs.edit().remove(KEY_BASE_URL).apply()
        }

        cleanLastWorkingUrl()?.let { return it }

        return ServerUrlResolver.resolveDefaultBaseUrl(
            isEmulator = isEmulator(),
            emulatorUrl = BuildConfig.API_EMULATOR_URL,
            usbUrl = BuildConfig.API_USB_URL,
            lanUrl = BuildConfig.API_LAN_URL,
            onlineUrl = BuildConfig.API_ONLINE_URL
        )
    }

    fun getCandidateBaseUrls(): List<String> = ServerUrlResolver.resolveCandidateBaseUrls(
        isEmulator = isEmulator(),
        explicitSavedUrl = prefs.getString(KEY_BASE_URL, null),
        lastWorkingUrl = cleanLastWorkingUrl(),
        emulatorUrl = BuildConfig.API_EMULATOR_URL,
        usbUrl = BuildConfig.API_USB_URL,
        lanUrl = BuildConfig.API_LAN_URL,
        onlineUrl = BuildConfig.API_ONLINE_URL
    )

    fun saveBaseUrl(url: String) {
        val normalized = ServerUrlResolver.normalizeApiBaseUrl(url)
        if (normalized.isNotBlank()) {
            prefs.edit()
                .putString(KEY_BASE_URL, normalized)
                .putString(KEY_LAST_WORKING_BASE_URL, normalized)
                .apply()
        }
    }

    fun rememberWorkingBaseUrl(url: String) {
        val normalized = ServerUrlResolver.normalizeApiBaseUrl(url)
        if (normalized.isNotBlank()) {
            prefs.edit().putString(KEY_LAST_WORKING_BASE_URL, normalized).apply()
        }
    }

    fun resetBaseUrlToAuto() {
        prefs.edit()
            .remove(KEY_BASE_URL)
            .remove(KEY_LAST_WORKING_BASE_URL)
            .apply()
    }

    fun clearSession() {
        clearCachedAvatar()
        val preservedUrl = prefs.getString(KEY_BASE_URL, null)
        val preservedWorkingUrl = prefs.getString(KEY_LAST_WORKING_BASE_URL, null)
        prefs.edit().clear().apply()
        val editor = prefs.edit()
        if (!preservedUrl.isNullOrBlank() && !ServerUrlResolver.isLegacyNodeUrl(preservedUrl)) {
            editor.putString(KEY_BASE_URL, preservedUrl)
        }
        if (!preservedWorkingUrl.isNullOrBlank() && !ServerUrlResolver.isLegacyNodeUrl(preservedWorkingUrl)) {
            editor.putString(KEY_LAST_WORKING_BASE_URL, preservedWorkingUrl)
        }
        editor.apply()
    }

    private fun isEmulator(): Boolean {
        return Build.FINGERPRINT.startsWith("generic") ||
            Build.FINGERPRINT.startsWith("unknown") ||
            Build.FINGERPRINT.contains("emulator", ignoreCase = true) ||
            Build.MODEL.contains("google_sdk", ignoreCase = true) ||
            Build.MODEL.contains("Emulator", ignoreCase = true) ||
            Build.MODEL.contains("Android SDK built for x86", ignoreCase = true) ||
            Build.MODEL.contains("sdk_gphone", ignoreCase = true) ||
            Build.MANUFACTURER.contains("Genymotion", ignoreCase = true) ||
            Build.HARDWARE.contains("goldfish", ignoreCase = true) ||
            Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
            Build.PRODUCT.contains("sdk_gphone", ignoreCase = true) ||
            Build.PRODUCT.contains("emulator", ignoreCase = true) ||
            (Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic")) ||
            "google_sdk" == Build.PRODUCT
    }

    private companion object {
        const val KEY_TOKEN = "auth_token"
        const val KEY_USER_ID = "user_id"
        const val KEY_USER_NAME = "user_name"
        const val KEY_USER_EMAIL = "user_email"
        const val KEY_USER_PHONE = "user_phone"
        const val KEY_USER_ADDRESS = "user_address"
        const val KEY_USER_PHOTO_URL = "user_photo_url"
        const val KEY_USER_PRIMARY_LOCATION = "user_primary_location"
        const val KEY_USER_CREATED_AT = "user_created_at"
        const val KEY_CACHED_AVATAR_URL = "cached_avatar_url"
        const val KEY_USER_ROLE = "user_role"
        const val KEY_SUBSCRIPTION_JSON = "subscription_json"
        const val KEY_BASE_URL = "api_base_url"
        const val KEY_LAST_WORKING_BASE_URL = "last_working_api_base_url"
    }
}
