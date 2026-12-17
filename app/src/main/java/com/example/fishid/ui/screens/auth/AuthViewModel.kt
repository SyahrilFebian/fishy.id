package com.example.fishid.ui.screens.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fishid.data.remote.ApiNetworkException
import com.example.fishid.data.repository.AuthRepository
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.launch

object AuthValidator {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun validateLogin(email: String, password: String): String? {
        val cleanEmail = email.trim()
        return when {
            cleanEmail.isEmpty() || password.isEmpty() -> "Email dan password wajib diisi"
            !EMAIL_REGEX.matches(cleanEmail) -> "Format email tidak valid"
            else -> null
        }
    }

    fun validateRegister(name: String, email: String, password: String, phone: String): String? {
        val cleanName = name.trim()
        val cleanEmail = email.trim()
        val cleanPhone = phone.trim()
        return when {
            cleanName.length < 2 -> "Nama lengkap minimal 2 karakter"
            cleanName.length > 100 -> "Nama lengkap maksimal 100 karakter"
            cleanEmail.isEmpty() || !EMAIL_REGEX.matches(cleanEmail) -> "Format email tidak valid"
            cleanEmail.length > 120 -> "Email maksimal 120 karakter"
            password.length < 6 -> "Password minimal 6 karakter"
            password.length > 100 -> "Password maksimal 100 karakter"
            cleanPhone.length > 20 -> "No. HP / WhatsApp maksimal 20 karakter"
            else -> null
        }
    }
}

class AuthViewModel(private val authRepository: AuthRepository) : ViewModel() {

    var authState by mutableStateOf<UiState<String>>(UiState.Idle)
        private set

    var isNetworkFailure by mutableStateOf(false)
        private set

    private var pendingRetryAction: (() -> Unit)? = null

    fun login(email: String, password: String) {
        if (authState is UiState.Loading) return
        val validationError = AuthValidator.validateLogin(email, password)
        if (validationError != null) {
            isNetworkFailure = false
            pendingRetryAction = null
            authState = UiState.Error(validationError)
            return
        }
        pendingRetryAction = { login(email, password) }
        viewModelScope.launch {
            isNetworkFailure = false
            authState = UiState.Loading
            authRepository.login(email, password)
                .onSuccess {
                    pendingRetryAction = null
                    authState = UiState.Success("Selamat datang, ${it.user.name}!")
                }
                .onFailure { err ->
                    isNetworkFailure = err is ApiNetworkException
                    authState = UiState.Error(err.message ?: "Login gagal")
                }
        }
    }

    fun register(name: String, email: String, password: String, phone: String) {
        if (authState is UiState.Loading) return
        val validationError = AuthValidator.validateRegister(name, email, password, phone)
        if (validationError != null) {
            isNetworkFailure = false
            pendingRetryAction = null
            authState = UiState.Error(validationError)
            return
        }
        pendingRetryAction = { register(name, email, password, phone) }
        viewModelScope.launch {
            isNetworkFailure = false
            authState = UiState.Loading
            authRepository.register(name, email, password, phone.ifBlank { null })
                .onSuccess {
                    pendingRetryAction = null
                    authState = UiState.Success("Akun ${it.user.name} berhasil dibuat!")
                }
                .onFailure { err ->
                    isNetworkFailure = err is ApiNetworkException
                    authState = UiState.Error(err.message ?: "Registrasi gagal")
                }
        }
    }

    fun retryLastAction() {
        if (authState is UiState.Loading) return
        pendingRetryAction?.invoke()
    }

    fun resetState() {
        isNetworkFailure = false
        pendingRetryAction = null
        authState = UiState.Idle
    }
}
