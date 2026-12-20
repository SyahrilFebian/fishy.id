package com.example.fishid.ui.screens.profile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fishid.data.local.TokenManager
import com.example.fishid.data.model.UserDto
import com.example.fishid.data.repository.AuthRepository
import com.example.fishid.data.repository.AuthSessionStore
import com.example.fishid.data.repository.toSessionStore
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.internal.platform.Platform

object ProfileValidator {
    private val PHONE_REGEX = Regex("^[0-9+\\-\\s()]{6,20}$")

    fun validateProfileUpdate(name: String, phone: String, address: String): String? {
        val cleanName = name.trim()
        val cleanPhone = phone.trim()
        val cleanAddress = address.trim()
        return when {
            cleanName.length < 2 -> "Nama lengkap minimal 2 karakter"
            cleanName.length > 100 -> "Nama lengkap maksimal 100 karakter"
            cleanPhone.isNotEmpty() && !PHONE_REGEX.matches(cleanPhone) ->
                "Format nomor telepon tidak valid (6-20 digit/karakter telepon)"
            cleanAddress.length > 255 -> "Alamat atau lokasi maksimal 255 karakter"
            else -> null
        }
    }

    fun validatePasswordChange(oldPassword: String, newPassword: String, confirmPassword: String): String? {
        return when {
            oldPassword.isEmpty() -> "Password lama wajib diisi"
            newPassword.length < 6 -> "Password baru minimal 6 karakter"
            newPassword.length > 100 -> "Password baru maksimal 100 karakter"
            newPassword != confirmPassword -> "Konfirmasi password baru tidak cocok"
            newPassword == oldPassword -> "Password baru harus berbeda dari password lama"
            else -> null
        }
    }
}

class ProfileViewModel internal constructor(
    private val authRepository: AuthRepository,
    private val sessionStore: AuthSessionStore,
    autoLoad: Boolean = true,
    private val externalScope: CoroutineScope? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) : ViewModel() {

    constructor(
        authRepository: AuthRepository,
        tokenManager: TokenManager
    ) : this(
        authRepository = authRepository,
        sessionStore = tokenManager.toSessionStore(),
        autoLoad = true,
        externalScope = null
    )

    var user by mutableStateOf(sessionStore.getCachedUser())
        private set

    var avatarBytes by mutableStateOf<ByteArray?>(null)
        private set

    var isLoadingProfile by mutableStateOf(false)
        private set

    var profileError by mutableStateOf<String?>(null)
        private set

    var saveState by mutableStateOf<UiState<String>>(UiState.Idle)
        private set

    var photoState by mutableStateOf<UiState<String>>(UiState.Idle)
        private set

    var passwordState by mutableStateOf<UiState<String>>(UiState.Idle)
        private set

    var onProfileUpdated: ((UserDto) -> Unit)? = null

    private val workScope: CoroutineScope
        get() = externalScope ?: viewModelScope

    private var lastProfileSyncMs: Long = 0L
    private var isDirty: Boolean = false
    private var inFlightProfileLoad: Boolean = false
    private var activeLoadJob: Job? = null
    private var loadGeneration: Long = 0L

    private fun nowMs(): Long = clockMs()

    init {
        if (autoLoad) {
            workScope.launch {
                val cached = withContext(ioDispatcher) {
                    sessionStore.loadCachedAvatar(user.photoUrl)
                }
                if (avatarBytes == null && cached != null) {
                    avatarBytes = cached
                }
                loadProfile()
            }
        }
    }

    fun markDirty() {
        isDirty = true
        lastProfileSyncMs = 0L
    }

    fun refreshFromCache() {
        val cached = sessionStore.getCachedUser()
        user = cached
        workScope.launch {
            avatarBytes = withContext(ioDispatcher) {
                sessionStore.loadCachedAvatar(cached.photoUrl)
            }
        }
    }

    fun refreshIfStale(maxAgeMs: Long = 30_000L, silent: Boolean = false) {
        if (inFlightProfileLoad || isLoadingProfile) return
        if (isDirty || lastProfileSyncMs == 0L || !profileError.isNullOrBlank() || (nowMs() - lastProfileSyncMs) >= maxAgeMs) {
            loadProfile(silent = silent)
        }
    }

    fun onServerConfigChanged() {
        isDirty = true
        lastProfileSyncMs = 0L
        profileError = null
        loadProfile(force = true)
    }

    fun loadProfile(force: Boolean = false, silent: Boolean = false) {
        if (!force && (inFlightProfileLoad || isLoadingProfile)) return
        if (force && (inFlightProfileLoad || isLoadingProfile) && activeLoadJob?.isActive == true) {
            activeLoadJob?.cancel()
        }
        loadGeneration += 1L
        val currentGeneration = loadGeneration
        activeLoadJob = workScope.launch {
            inFlightProfileLoad = true
            if (!silent) {
                isLoadingProfile = true
            }
            profileError = null
            try {
                val previousPhotoUrl = user.photoUrl
                authRepository.fetchProfile()
                    .onSuccess { freshUser ->
                        if (currentGeneration != loadGeneration) return@onSuccess
                        user = freshUser
                        isDirty = false
                        profileError = null
                        lastProfileSyncMs = nowMs()
                        if (freshUser.photoUrl.isNullOrBlank()) {
                            avatarBytes = null
                        } else if (freshUser.photoUrl != previousPhotoUrl || avatarBytes == null) {
                            avatarBytes = authRepository.loadProfilePhotoBytes(freshUser.photoUrl)
                        }
                        onProfileUpdated?.invoke(freshUser)
                    }
                    .onFailure { err ->
                        if (currentGeneration != loadGeneration) return@onFailure
                        profileError = err.message ?: "Gagal memuat profil terbaru"
                    }
            } finally {
                if (currentGeneration == loadGeneration) {
                    inFlightProfileLoad = false
                    isLoadingProfile = false
                }
            }
        }
    }

    fun saveProfile(name: String, phone: String, address: String) {
        if (saveState is UiState.Loading) return
        val validationError = ProfileValidator.validateProfileUpdate(name, phone, address)
        if (validationError != null) {
            saveState = UiState.Error(validationError)
            return
        }
        workScope.launch {
            saveState = UiState.Loading
            try {
                authRepository.updateProfile(
                    name = name,
                    phone = phone.ifBlank { null },
                    address = address.ifBlank { null }
                )
                    .onSuccess { updated ->
                        user = updated
                        isDirty = false
                        profileError = null
                        lastProfileSyncMs = nowMs()
                        saveState = UiState.Success("Profil berhasil diperbarui")
                        onProfileUpdated?.invoke(updated)
                    }
                    .onFailure { err ->
                        saveState = UiState.Error(err.message ?: "Gagal memperbarui profil")
                    }
            } finally {
                if (saveState is UiState.Loading) {
                    saveState = UiState.Idle
                }
            }
        }
    }

    fun uploadPhoto(jpegBytes: ByteArray) {
        if (photoState is UiState.Loading) return
        workScope.launch {
            photoState = UiState.Loading
            try {
                authRepository.uploadProfilePhoto(jpegBytes)
                    .onSuccess { updated ->
                        user = updated
                        avatarBytes = jpegBytes
                        isDirty = false
                        profileError = null
                        lastProfileSyncMs = nowMs()
                        photoState = UiState.Success("Foto profil berhasil diperbarui")
                        onProfileUpdated?.invoke(updated)
                    }
                    .onFailure { err ->
                        photoState = UiState.Error(err.message ?: "Gagal mengunggah foto profil")
                    }
            } finally {
                if (photoState is UiState.Loading) {
                    photoState = UiState.Idle
                }
            }
        }
    }

    fun deletePhoto() {
        if (photoState is UiState.Loading) return
        workScope.launch {
            photoState = UiState.Loading
            try {
                authRepository.deleteProfilePhoto()
                    .onSuccess { updated ->
                        user = updated
                        avatarBytes = null
                        isDirty = false
                        profileError = null
                        lastProfileSyncMs = nowMs()
                        photoState = UiState.Success("Foto profil dikembalikan ke default")
                        onProfileUpdated?.invoke(updated)
                    }
                    .onFailure { err ->
                        photoState = UiState.Error(err.message ?: "Gagal menghapus foto profil")
                    }
            } finally {
                if (photoState is UiState.Loading) {
                    photoState = UiState.Idle
                }
            }
        }
    }

    fun changePassword(oldPassword: String, newPassword: String, confirmPassword: String) {
        if (passwordState is UiState.Loading) return
        val validationError = ProfileValidator.validatePasswordChange(oldPassword, newPassword, confirmPassword)
        if (validationError != null) {
            passwordState = UiState.Error(validationError)
            return
        }
        // Prioritaskan request ganti kata sandi bila pemuatan profil latar belakang masih berjalan.
        if ((inFlightProfileLoad || isLoadingProfile) && activeLoadJob?.isActive == true) {
            activeLoadJob?.cancel()
            inFlightProfileLoad = false
            isLoadingProfile = false
        }
        val startNs = System.nanoTime()
        runCatching { Platform.get().log("ProfileViewModel: changePassword dimulai") }
        workScope.launch {
            passwordState = UiState.Loading
            try {
                authRepository.changePassword(oldPassword, newPassword, confirmPassword)
                    .onSuccess {
                        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                        runCatching { Platform.get().log("ProfileViewModel: changePassword berhasil (${elapsedMs}ms)") }
                        passwordState = UiState.Success("Password berhasil diperbarui")
                    }
                    .onFailure { err ->
                        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                        runCatching {
                            Platform.get().log("ProfileViewModel: changePassword gagal (${elapsedMs}ms, ${err::class.java.simpleName})")
                        }
                        passwordState = UiState.Error(err.message ?: "Gagal mengubah password")
                    }
            } finally {
                if (passwordState is UiState.Loading) {
                    passwordState = UiState.Idle
                }
            }
        }
    }

    fun clearSaveState() {
        saveState = UiState.Idle
    }

    fun clearPhotoState() {
        photoState = UiState.Idle
    }

    fun clearPasswordState() {
        passwordState = UiState.Idle
    }
}
