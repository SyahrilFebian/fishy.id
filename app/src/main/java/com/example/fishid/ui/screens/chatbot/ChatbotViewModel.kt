package com.example.fishid.ui.screens.chatbot

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fishid.data.model.ChatbotDraftDto
import com.example.fishid.data.model.ChatbotMessageDto
import com.example.fishid.data.remote.PremiumRequiredException
import com.example.fishid.data.repository.NilaRepository
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.launch

class ChatbotViewModel(private val repository: NilaRepository) : ViewModel() {

    var messagesState by mutableStateOf<UiState<List<ChatbotMessageDto>>>(UiState.Loading)
        private set

    var activeDraft by mutableStateOf<ChatbotDraftDto?>(null)
        private set

    var isSending by mutableStateOf(false)
        private set

    var isPremiumLocked by mutableStateOf(false)
        private set

    var premiumLockMessage by mutableStateOf<String?>(null)
        private set

    var actionFeedback by mutableStateOf<String?>(null)
        private set

    init {
        loadMessages()
    }

    fun loadMessages() {
        viewModelScope.launch {
            messagesState = UiState.Loading
            repository.getChatbotMessages()
                .onSuccess { resp ->
                    activeDraft = resp.activeDraft
                    messagesState = UiState.Success(resp.messages)
                }
                .onFailure { err ->
                    messagesState = UiState.Error(err.message ?: "Gagal memuat percakapan chatbot")
                }
        }
    }

    fun sendMessage(text: String, onSuccessClearInput: () -> Unit = {}, onRecordSaved: () -> Unit = {}) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || isSending) return
        viewModelScope.launch {
            isSending = true
            isPremiumLocked = false
            val currentDraftId = if (activeDraft?.status == "perlu_klarifikasi") activeDraft?.id else null
            repository.sendChatbotMessage(trimmed, currentDraftId)
                .onSuccess { resp ->
                    activeDraft = resp.draft
                    messagesState = UiState.Success(resp.messages)
                    onSuccessClearInput()
                    if (resp.draft?.status == "dikonfirmasi") {
                        actionFeedback = "Pencatatan berhasil disimpan ke database!"
                        onRecordSaved()
                    }
                }
                .onFailure { err ->
                    if (err is PremiumRequiredException) {
                        isPremiumLocked = true
                        premiumLockMessage = err.message
                    } else {
                        actionFeedback = err.message ?: "Gagal memproses pesan"
                    }
                }
            isSending = false
        }
    }

    fun confirmActiveDraft(onRecordSaved: () -> Unit = {}) {
        val draftId = activeDraft?.id ?: return
        if (isSending) return
        viewModelScope.launch {
            isSending = true
            repository.confirmChatbotDraft(draftId)
                .onSuccess { resp ->
                    activeDraft = resp.draft
                    messagesState = UiState.Success(resp.messages)
                    actionFeedback = resp.botMessage.ifBlank { "Pencatatan berhasil disimpan!" }
                    onRecordSaved()
                }
                .onFailure { err ->
                    actionFeedback = err.message ?: "Gagal menyimpan pencatatan"
                }
            isSending = false
        }
    }

    fun cancelActiveDraft() {
        val draftId = activeDraft?.id ?: return
        if (isSending) return
        viewModelScope.launch {
            isSending = true
            repository.cancelChatbotDraft(draftId)
                .onSuccess { resp ->
                    activeDraft = resp.draft
                    messagesState = UiState.Success(resp.messages)
                    actionFeedback = "Draft pencatatan dibatalkan"
                }
                .onFailure { err ->
                    actionFeedback = err.message ?: "Gagal membatalkan draft"
                }
            isSending = false
        }
    }

    fun clearFeedback() {
        actionFeedback = null
    }
}
