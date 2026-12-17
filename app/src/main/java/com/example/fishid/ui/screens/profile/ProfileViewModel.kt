package com.example.fishid.ui.screens.profile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fishid.data.local.TokenManager
import com.example.fishid.data.model.UserDto
import com.example.fishid.data.repository.AuthRepository
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.launch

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

class ProfileViewModel(
    private val authRepository: AuthRepository,
    private val tokenManager: TokenManager
) : ViewModel() {

    var user by mutableStateOf(tokenManager.getCachedUser())
        private set

    var avatarBytes by mutableStateOf<ByteArray?>(
        tokenManager.loadCachedAvatar(tokenManager.getUserPhotoUrl().ifBlank { null })
    )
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

    init {
        loadProfile()
    }

    fun refreshFromCache() {
        val cached = tokenManager.getCachedUser()
        user = cached
        avatarBytes = tokenManager.loadCachedAvatar(cached.photoUrl)
    }

    fun loadProfile() {
        if (isLoadingProfile) return
        viewModelScope.launch {
            isLoadingProfile = true
            profileError = null
            authRepository.fetchProfile()
                .onSuccess { freshUser ->
                    user = freshUser
                    avatarBytes = authRepository.loadProfilePhotoBytes(freshUser.photoUrl)
                }
                .onFailure { err ->
                    profileError = err.message ?: "Gagal memuat profil terbaru"
                }
            isLoadingProfile = false
        }
    }

    fun saveProfile(name: String, phone: String, address: String) {
        if (saveState is UiState.Loading) return
        val validationError = ProfileValidator.validateProfileUpdate(name, phone, address)
        if (validationError != null) {
            saveState = UiState.Error(validationError)
            return
        }
        viewModelScope.launch {
            saveState = UiState.Loading
            authRepository.updateProfile(
                name = name,
                phone = phone.ifBlank { null },
                address = address.ifBlank { null }
            )
                .onSuccess { updated ->
                    user = updated
                    saveState = UiState.Success("Profil berhasil diperbarui")
                }
                .onFailure { err ->
                    saveState = UiState.Error(err.message ?: "Gagal memperbarui profil")
                }
        }
    }

    fun uploadPhoto(jpegBytes: ByteArray) {
        if (photoState is UiState.Loading) return
        viewModelScope.launch {
            photoState = UiState.Loading
            authRepository.uploadProfilePhoto(jpegBytes)
                .onSuccess { updated ->
                    user = updated
                    avatarBytes = jpegBytes
                    photoState = UiState.Success("Foto profil berhasil diperbarui")
                }
                .onFailure { err ->
                    photoState = UiState.Error(err.message ?: "Gagal mengunggah foto profil")
                }
        }
    }

    fun deletePhoto() {
        if (photoState is UiState.Loading) return
        viewModelScope.launch {
            photoState = UiState.Loading
            authRepository.deleteProfilePhoto()
                .onSuccess { updated ->
                    user = updated
                    avatarBytes = null
                    photoState = UiState.Success("Foto profil dikembalikan ke default")
                }
                .onFailure { err ->
                    photoState = UiState.Error(err.message ?: "Gagal menghapus foto profil")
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
        viewModelScope.launch {
            passwordState = UiState.Loading
            authRepository.changePassword(oldPassword, newPassword, confirmPassword)
                .onSuccess {
                    passwordState = UiState.Success("Password berhasil diperbarui")
                }
                .onFailure { err ->
                    passwordState = UiState.Error(err.message ?: "Gagal mengubah password")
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
