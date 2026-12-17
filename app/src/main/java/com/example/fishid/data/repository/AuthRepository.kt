package com.example.fishid.data.repository

import com.example.fishid.data.local.TokenManager
import com.example.fishid.data.model.AuthData
import com.example.fishid.data.model.ChangePasswordRequest
import com.example.fishid.data.model.LoginRequest
import com.example.fishid.data.model.RegisterRequest
import com.example.fishid.data.model.UpdateProfileRequest
import com.example.fishid.data.model.UserDto
import com.example.fishid.data.remote.ApiService
import com.example.fishid.data.remote.safeApiCall
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

class AuthRepository(
    private val api: ApiService,
    private val tokenManager: TokenManager,
    private val imageFetcher: (suspend (String) -> Result<ByteArray>)? = null
) {
    suspend fun login(email: String, password: String): Result<AuthData> {
        val result = safeApiCall(allowOfflineMessage = false) {
            api.login(LoginRequest(email.trim().lowercase(), password))
        }
        result.onSuccess { auth ->
            tokenManager.saveSession(
                token = auth.token,
                userId = auth.user.id,
                name = auth.user.name,
                email = auth.user.email,
                phone = auth.user.phone,
                role = auth.user.role,
                subscription = auth.subscription ?: auth.user.subscription,
                address = auth.user.address,
                photoUrl = auth.user.photoUrl,
                primaryLocation = auth.user.primaryLocation,
                createdAt = auth.user.createdAt
            )
        }
        return result
    }

    suspend fun register(name: String, email: String, password: String, phone: String?): Result<AuthData> {
        val cleanPhone = phone?.trim()?.takeIf { it.isNotEmpty() }
        val result = safeApiCall(allowOfflineMessage = false) {
            api.register(RegisterRequest(name.trim(), email.trim().lowercase(), password, cleanPhone))
        }
        result.onSuccess { auth ->
            tokenManager.saveSession(
                token = auth.token,
                userId = auth.user.id,
                name = auth.user.name,
                email = auth.user.email,
                phone = auth.user.phone,
                role = auth.user.role,
                subscription = auth.subscription ?: auth.user.subscription,
                address = auth.user.address,
                photoUrl = auth.user.photoUrl,
                primaryLocation = auth.user.primaryLocation,
                createdAt = auth.user.createdAt
            )
        }
        return result
    }

    suspend fun fetchProfile(): Result<UserDto> {
        val result = safeApiCall(allowOfflineMessage = false) { api.me() }
        result.onSuccess { user ->
            tokenManager.saveUserProfile(user)
            if (user.photoUrl.isNullOrBlank()) {
                tokenManager.clearCachedAvatar()
            }
        }
        return result
    }

    suspend fun updateProfile(name: String, phone: String?, address: String? = null): Result<UserDto> {
        val cleanPhone = phone?.trim()?.takeIf { it.isNotEmpty() }
        val cleanAddress = address?.trim()?.takeIf { it.isNotEmpty() }
        val result = safeApiCall(allowOfflineMessage = false) {
            api.updateProfile(UpdateProfileRequest(name.trim(), cleanPhone, cleanAddress))
        }
        result.onSuccess { user ->
            tokenManager.saveUserProfile(user)
        }
        return result
    }

    suspend fun uploadProfilePhoto(jpegBytes: ByteArray, fileName: String = "profil.jpg"): Result<UserDto> {
        val body = jpegBytes.toRequestBody("image/jpeg".toMediaType())
        val part = MultipartBody.Part.createFormData("foto", fileName, body)
        val result = safeApiCall(allowOfflineMessage = false) { api.uploadProfilePhoto(part) }
        result.onSuccess { user ->
            tokenManager.saveUserProfile(user)
            tokenManager.saveCachedAvatar(jpegBytes, user.photoUrl)
        }
        return result
    }

    suspend fun deleteProfilePhoto(): Result<UserDto> {
        val result = safeApiCall(allowOfflineMessage = false) { api.deleteProfilePhoto() }
        result.onSuccess { user ->
            tokenManager.saveUserProfile(user)
            tokenManager.clearCachedAvatar()
        }
        return result
    }

    suspend fun loadProfilePhotoBytes(photoUrl: String?): ByteArray? {
        if (photoUrl.isNullOrBlank()) {
            tokenManager.clearCachedAvatar()
            return null
        }
        tokenManager.loadCachedAvatar(photoUrl)?.let { return it }
        val fetcher = imageFetcher ?: return null
        val fetched = fetcher(photoUrl).getOrNull() ?: return null
        tokenManager.saveCachedAvatar(fetched, photoUrl)
        return fetched
    }

    suspend fun changePassword(
        oldPassword: String,
        newPassword: String,
        confirmPassword: String
    ): Result<Unit> {
        return safeApiCall(allowOfflineMessage = false) {
            api.changePassword(ChangePasswordRequest(oldPassword, newPassword, confirmPassword))
        }
    }

    suspend fun logout() {
        runCatching { api.logout() }
        tokenManager.clearSession()
    }
}
