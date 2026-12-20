package com.example.fishid.ui.screens.chatbot

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fishid.data.model.ChatbotDraftDto
import com.example.fishid.data.model.ChatbotMessageDto
import com.example.fishid.data.remote.PremiumRequiredException
import com.example.fishid.data.repository.ChatbotDataSource
import com.example.fishid.data.repository.NilaRepository
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class ChatbotViewModel internal constructor(
    private val dataSource: ChatbotDataSource,
    autoLoad: Boolean = true,
    private val externalScope: CoroutineScope? = null
) : ViewModel() {

    constructor(repository: NilaRepository, autoLoad: Boolean = true) : this(
        dataSource = repository,
        autoLoad = autoLoad,
        externalScope = null
    )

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

    private val workScope: CoroutineScope
        get() = externalScope ?: viewModelScope

    init {
        if (autoLoad) {
            loadMessages()
        }
    }

    fun loadMessages() {
        workScope.launch {
            messagesState = UiState.Loading
            dataSource.getChatbotMessages()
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
        isSending = true
        isPremiumLocked = false
        workScope.launch {
            try {
                val currentDraftId = if (activeDraft?.status == "perlu_klarifikasi") activeDraft?.id else null
                dataSource.sendChatbotMessage(trimmed, currentDraftId)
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
            } finally {
                isSending = false
            }
        }
    }

    fun confirmActiveDraft(onRecordSaved: () -> Unit = {}) {
        val draftId = activeDraft?.id ?: return
        if (isSending) return
        isSending = true
        workScope.launch {
            try {
                dataSource.confirmChatbotDraft(draftId)
                    .onSuccess { resp ->
                        activeDraft = resp.draft
                        messagesState = UiState.Success(resp.messages)
                        actionFeedback = resp.botMessage.ifBlank { "Pencatatan berhasil disimpan!" }
                        onRecordSaved()
                    }
                    .onFailure { err ->
                        actionFeedback = err.message ?: "Gagal menyimpan pencatatan"
                    }
            } finally {
                isSending = false
            }
        }
    }

    fun cancelActiveDraft() {
        val draftId = activeDraft?.id ?: return
        if (isSending) return
        isSending = true
        workScope.launch {
            try {
                dataSource.cancelChatbotDraft(draftId)
                    .onSuccess { resp ->
                        activeDraft = resp.draft
                        messagesState = UiState.Success(resp.messages)
                        actionFeedback = "Draft pencatatan dibatalkan"
                    }
                    .onFailure { err ->
                        actionFeedback = err.message ?: "Gagal membatalkan draft"
                    }
            } finally {
                isSending = false
            }
        }
    }

    fun clearFeedback() {
        actionFeedback = null
    }
}
