package com.example.fishid.data.repository

import com.example.fishid.data.local.TokenManager
import com.example.fishid.data.model.AuthData
import com.example.fishid.data.model.ChangePasswordRequest
import com.example.fishid.data.model.LoginRequest
import com.example.fishid.data.model.RegisterRequest
import com.example.fishid.data.model.UpdateProfileRequest
import com.example.fishid.data.model.UserDto
import com.example.fishid.data.remote.ApiNetworkException
import com.example.fishid.data.remote.ApiService
import com.example.fishid.data.remote.safeApiCall
import com.example.fishid.data.sync.ConnectivityChecker
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.internal.platform.Platform

internal interface AuthSessionStore {
    fun getCachedUser(): UserDto
    fun saveSession(auth: AuthData)
    fun saveUserProfile(user: UserDto)
    fun loadCachedAvatar(photoUrl: String?): ByteArray?
    fun saveCachedAvatar(bytes: ByteArray, photoUrl: String?)
    fun clearCachedAvatar()
    fun clearSession()
}

internal fun TokenManager.toSessionStore(): AuthSessionStore = object : AuthSessionStore {
    override fun getCachedUser(): UserDto = this@toSessionStore.getCachedUser()

    override fun saveSession(auth: AuthData) {
        this@toSessionStore.saveSession(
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

    override fun saveUserProfile(user: UserDto) = this@toSessionStore.saveUserProfile(user)

    override fun loadCachedAvatar(photoUrl: String?): ByteArray? = this@toSessionStore.loadCachedAvatar(photoUrl)

    override fun saveCachedAvatar(bytes: ByteArray, photoUrl: String?) =
        this@toSessionStore.saveCachedAvatar(bytes, photoUrl)

    override fun clearCachedAvatar() = this@toSessionStore.clearCachedAvatar()

    override fun clearSession() = this@toSessionStore.clearSession()
}

class AuthRepository internal constructor(
    private val api: ApiService,
    internal val sessionStore: AuthSessionStore,
    private val imageFetcher: (suspend (String) -> Result<ByteArray>)? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val connectivityChecker: ConnectivityChecker? = null
) {
    constructor(
        api: ApiService,
        tokenManager: TokenManager,
        imageFetcher: (suspend (String) -> Result<ByteArray>)? = null,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        connectivityChecker: ConnectivityChecker? = null
    ) : this(
        api = api,
        sessionStore = tokenManager.toSessionStore(),
        imageFetcher = imageFetcher,
        ioDispatcher = ioDispatcher,
        connectivityChecker = connectivityChecker
    )

    suspend fun login(email: String, password: String): Result<AuthData> = withContext(ioDispatcher) {
        if (connectivityChecker != null && !connectivityChecker.checkCurrentConnectivity()) {
            return@withContext Result.failure(
                ApiNetworkException("Mode offline aktif. Hubungkan jaringan untuk masuk ke akun.")
            )
        }
        val result = safeApiCall(allowOfflineMessage = false) {
            api.login(LoginRequest(email.trim().lowercase(), password))
        }
        result.onSuccess { auth ->
            sessionStore.saveSession(auth)
        }
        result
    }

    suspend fun register(name: String, email: String, password: String, phone: String?): Result<AuthData> =
        withContext(ioDispatcher) {
            if (connectivityChecker != null && !connectivityChecker.checkCurrentConnectivity()) {
                return@withContext Result.failure(
                    ApiNetworkException("Mode offline aktif. Hubungkan jaringan untuk mendaftar.")
                )
            }
            val cleanPhone = phone?.trim()?.takeIf { it.isNotEmpty() }
            val result = safeApiCall(allowOfflineMessage = false) {
                api.register(RegisterRequest(name.trim(), email.trim().lowercase(), password, cleanPhone))
            }
            result.onSuccess { auth ->
                sessionStore.saveSession(auth)
            }
            result
        }

    suspend fun fetchProfile(): Result<UserDto> = withContext(ioDispatcher) {
        if (connectivityChecker != null && !connectivityChecker.checkCurrentConnectivity()) {
            return@withContext Result.failure(
                ApiNetworkException("Mode offline aktif. Periksa koneksi internet Anda.")
            )
        }
        val result = safeApiCall(allowOfflineMessage = false) { api.me() }
        result.onSuccess { user ->
            sessionStore.saveUserProfile(user)
            if (user.photoUrl.isNullOrBlank()) {
                sessionStore.clearCachedAvatar()
            }
        }
        result
    }

    suspend fun updateProfile(name: String, phone: String?, address: String? = null): Result<UserDto> =
        withContext(ioDispatcher) {
            if (connectivityChecker != null && !connectivityChecker.checkCurrentConnectivity()) {
                return@withContext Result.failure(
                    ApiNetworkException("Mode offline aktif. Hubungkan jaringan untuk menyimpan perubahan profil.")
                )
            }
            val cleanPhone = phone?.trim()?.takeIf { it.isNotEmpty() }
            val cleanAddress = address?.trim()?.takeIf { it.isNotEmpty() }
            val result = safeApiCall(allowOfflineMessage = false) {
                api.updateProfile(UpdateProfileRequest(name.trim(), cleanPhone, cleanAddress))
            }
            result.onSuccess { user ->
                sessionStore.saveUserProfile(user)
            }
            result
        }

    suspend fun uploadProfilePhoto(jpegBytes: ByteArray, fileName: String = "profil.jpg"): Result<UserDto> =
        withContext(ioDispatcher) {
            if (connectivityChecker != null && !connectivityChecker.checkCurrentConnectivity()) {
                return@withContext Result.failure(
                    ApiNetworkException("Mode offline aktif. Hubungkan jaringan untuk mengunggah foto profil.")
                )
            }
            val body = jpegBytes.toRequestBody("image/jpeg".toMediaType())
            val part = MultipartBody.Part.createFormData("foto", fileName, body)
            val result = safeApiCall(allowOfflineMessage = false) { api.uploadProfilePhoto(part) }
            result.onSuccess { user ->
                sessionStore.saveUserProfile(user)
                sessionStore.saveCachedAvatar(jpegBytes, user.photoUrl)
            }
            result
        }

    suspend fun deleteProfilePhoto(): Result<UserDto> = withContext(ioDispatcher) {
        if (connectivityChecker != null && !connectivityChecker.checkCurrentConnectivity()) {
            return@withContext Result.failure(
                ApiNetworkException("Mode offline aktif. Hubungkan jaringan untuk menghapus foto profil.")
            )
        }
        val result = safeApiCall(allowOfflineMessage = false) { api.deleteProfilePhoto() }
        result.onSuccess { user ->
            sessionStore.saveUserProfile(user)
            sessionStore.clearCachedAvatar()
        }
        result
    }

    suspend fun loadProfilePhotoBytes(photoUrl: String?): ByteArray? = withContext(ioDispatcher) {
        if (photoUrl.isNullOrBlank()) {
            sessionStore.clearCachedAvatar()
            return@withContext null
        }
        sessionStore.loadCachedAvatar(photoUrl)?.let { return@withContext it }
        val fetcher = imageFetcher ?: return@withContext null
        val fetched = fetcher(photoUrl).getOrNull() ?: return@withContext null
        sessionStore.saveCachedAvatar(fetched, photoUrl)
        fetched
    }

    suspend fun changePassword(
        oldPassword: String,
        newPassword: String,
        confirmPassword: String
    ): Result<Unit> = withContext(ioDispatcher) {
        if (connectivityChecker != null && !connectivityChecker.checkCurrentConnectivity()) {
            return@withContext Result.failure(
                ApiNetworkException("Mode offline aktif. Hubungkan jaringan Wi-Fi atau USB untuk mengubah password.")
            )
        }
        val startNs = System.nanoTime()
        runCatching { Platform.get().log("AuthRepository: PUT autentikasi/kata-sandi dimulai") }
        val result = safeApiCall(allowOfflineMessage = false) {
            api.changePassword(ChangePasswordRequest(oldPassword, newPassword, confirmPassword))
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        result.onSuccess {
            runCatching { Platform.get().log("AuthRepository: PUT autentikasi/kata-sandi berhasil (${elapsedMs}ms)") }
        }.onFailure { err ->
            runCatching {
                Platform.get().log("AuthRepository: PUT autentikasi/kata-sandi gagal (${elapsedMs}ms, ${err::class.java.simpleName})")
            }
        }
        result
    }

    suspend fun logout() {
        runCatching { api.logout() }
        withContext(ioDispatcher) {
            sessionStore.clearSession()
        }
    }
}
