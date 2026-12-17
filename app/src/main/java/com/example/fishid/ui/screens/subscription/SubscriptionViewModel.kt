package com.example.fishid.ui.screens.subscription

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fishid.data.local.TokenManager
import com.example.fishid.data.model.SubscriptionOverviewDto
import com.example.fishid.data.repository.AuthRepository
import com.example.fishid.data.repository.NilaRepository
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.launch

class SubscriptionViewModel(
    private val repository: NilaRepository,
    private val authRepository: AuthRepository,
    private val tokenManager: TokenManager
) : ViewModel() {

    var overviewState by mutableStateOf<UiState<SubscriptionOverviewDto>>(UiState.Loading)
        private set

    var actionState by mutableStateOf<UiState<String>>(UiState.Idle)
        private set

    var userName by mutableStateOf(tokenManager.getUserName())
        private set
    var userEmail by mutableStateOf(tokenManager.getUserEmail())
        private set
    var userPhone by mutableStateOf(tokenManager.getUserPhone())
        private set
    val userRole: String get() = tokenManager.getUserRole()

    init {
        loadOverview()
    }

    fun loadOverview() {
        viewModelScope.launch {
            overviewState = UiState.Loading
            repository.getSubscriptionOverview()
                .onSuccess { overviewState = UiState.Success(it) }
                .onFailure { err ->
                    overviewState = UiState.Error(err.message ?: "Gagal memuat informasi langganan")
                }
        }
    }

    fun upgrade(planCode: String) {
        if (actionState is UiState.Loading) return
        viewModelScope.launch {
            actionState = UiState.Loading
            repository.upgradeSubscription(planCode)
                .onSuccess {
                    actionState = UiState.Success("Selamat! Paket Fishy.id Premium Anda sudah aktif.")
                    loadOverview()
                }
                .onFailure {
                    actionState = UiState.Error(it.message ?: "Gagal memproses upgrade")
                }
        }
    }

    fun downgrade() {
        if (actionState is UiState.Loading) return
        viewModelScope.launch {
            actionState = UiState.Loading
            repository.downgradeSubscription()
                .onSuccess {
                    actionState = UiState.Success("Paket diubah ke Free")
                    loadOverview()
                }
                .onFailure {
                    actionState = UiState.Error(it.message ?: "Gagal mengubah paket")
                }
        }
    }

    fun updateProfile(name: String, phone: String) {
        if (actionState is UiState.Loading) return
        viewModelScope.launch {
            actionState = UiState.Loading
            val existingAddress = tokenManager.getUserAddress().ifBlank { null }
            authRepository.updateProfile(name, phone.ifBlank { null }, existingAddress)
                .onSuccess { user ->
                    userName = user.name
                    userPhone = user.phone.orEmpty()
                    actionState = UiState.Success("Profil pembudidaya berhasil diperbarui")
                    loadOverview()
                }
                .onFailure {
                    actionState = UiState.Error(it.message ?: "Gagal memperbarui profil")
                }
        }
    }

    fun clearActionState() {
        actionState = UiState.Idle
    }
}
