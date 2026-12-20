package com.example.fishid.ui.screens.chatbot

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.fishid.data.model.ChatbotDraftDto
import com.example.fishid.data.model.ChatbotMessageDto
import com.example.fishid.ui.components.ErrorStateCard
import com.example.fishid.ui.components.LoadingCenter
import com.example.fishid.ui.components.NilaCard
import com.example.fishid.ui.state.UiState
import com.example.fishid.ui.theme.*

@Composable
fun ChatbotScreen(
    viewModel: ChatbotViewModel,
    onBack: () -> Unit,
    onOpenSubscription: () -> Unit,
    onRecordSaved: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var inputText by remember { mutableStateOf("") }

    val state = viewModel.messagesState
    val activeDraft = viewModel.activeDraft
    val listState = rememberLazyListState()

    fun copyChatText(text: String) {
        clipboardManager.setText(AnnotatedString(text))
        Toast.makeText(context, "Teks chat disalin", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(viewModel.actionFeedback) {
        viewModel.actionFeedback?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            viewModel.clearFeedback()
        }
    }

    LaunchedEffect(state) {
        if (state is UiState.Success && state.data.isNotEmpty()) {
            listState.animateScrollToItem(state.data.lastIndex)
        }
    }

    val quickExamples = listOf(
        "Beli pakan 10 kg seharga Rp100.000 untuk kolam A1",
        "Beri pakan 5 kg pelet 781 kolam A1 pagi",
        "Beli benih 1000 ekor Rp350.000 kolam A1",
        "Panen 200 kg harga 28000/kg 700 ekor kolam A1"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Kembali")
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(NilaGreenContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SmartToy,
                                contentDescription = null,
                                tint = NilaGreenDarkVariant
                            )
                        }
                        Column {
                            Text(
                                text = "Asisten Catat Fishy.id",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Catat otomatis pakai bahasa sehari-hari",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = { viewModel.loadMessages() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Muat ulang", tint = NilaBluePrimary)
                    }
                }
                HorizontalDivider(color = NilaOutline)
            }
        }

        if (viewModel.isPremiumLocked) {
            NilaCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                containerColor = NilaBlueContainer
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Fitur Chatbot Memerlukan Paket Premium",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = NilaOnBlueContainer
                    )
                    Text(
                        text = viewModel.premiumLockMessage
                            ?: "Masa uji coba 2 bulan telah selesai. Upgrade ke Premium untuk akses Chatbot tanpa batas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NilaOnBlueContainer
                    )
                    Button(
                        onClick = onOpenSubscription,
                        colors = ButtonDefaults.buttonColors(containerColor = NilaBluePrimary),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Lihat Paket Premium")
                    }
                }
            }
        }

        // Message List wrapped in SelectionContainer so any chat text can be selected & copied
        Box(modifier = Modifier.weight(1f)) {
            when (state) {
                is UiState.Loading -> LoadingCenter("Menyiapkan asisten Fishy.id...")
                is UiState.Error -> ErrorStateCard(state.message, onRetry = { viewModel.loadMessages() })
                is UiState.Success -> {
                    val messages = state.data
                    SelectionContainer {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item {
                                BotWelcomeCard()
                            }
                            items(messages, key = { it.id }) { msg ->
                                ChatBubble(
                                    msg = msg,
                                    onCopy = { copyChatText(msg.messageText) }
                                )
                            }
                        }
                    }
                }
                UiState.Idle -> Unit
            }
        }

        // Confirmation card when awaiting user approval
        if (activeDraft != null && activeDraft.status == "menunggu_konfirmasi") {
            ConfirmationSummaryCard(
                draft = activeDraft,
                isBusy = viewModel.isSending,
                onCopySummary = { copyChatText(activeDraft.summaryText) },
                onConfirm = { viewModel.confirmActiveDraft(onRecordSaved) },
                onCancel = { viewModel.cancelActiveDraft() }
            )
        }

        // Quick prompt examples
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickExamples.forEach { sample ->
                SuggestionChip(
                    onClick = { inputText = sample },
                    label = { Text(sample, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // Input Composer
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                HorizontalDivider(color = NilaOutline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = { Text("Contoh: Pakan 10 kg, Rp100.000, kolam B") },
                        maxLines = 3,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.weight(1f)
                    )
                    FloatingActionButton(
                        onClick = {
                            viewModel.sendMessage(
                                text = inputText,
                                onSuccessClearInput = { inputText = "" },
                                onRecordSaved = onRecordSaved
                            )
                        },
                        containerColor = if (viewModel.isSending) NilaOutline else NilaGreenSecondary,
                        contentColor = Color.White,
                        shape = CircleShape,
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (viewModel.isSending) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                        } else {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Kirim")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BotWelcomeCard() {
    NilaCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = NilaBlueContainer.copy(alpha = 0.55f)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Pencatatan Otomatis Fishy.id",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = NilaOnBlueContainer
            )
            Text(
                text = "Ketik aktivitas budidaya atau pengeluaran seperti biasa (contoh: \"Pakan 10 kg, Rp100.000, kolam B\"). Anda juga dapat menekan tombol Salin atau menahan teks pada bubble chat untuk menyalin.",
                style = MaterialTheme.typography.bodySmall,
                color = NilaOnBlueContainer
            )
        }
    }
}

@Composable
private fun ChatBubble(
    msg: ChatbotMessageDto,
    onCopy: () -> Unit
) {
    val isUser = msg.sender == "pengguna"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            color = if (isUser) NilaBluePrimary else MaterialTheme.colorScheme.surface,
            border = if (isUser) null else BorderStroke(1.dp, NilaOutline),
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)) {
                Text(
                    text = msg.messageText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isUser) Color.White else MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onCopy() }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Salin teks",
                            tint = if (isUser) Color.White.copy(alpha = 0.85f) else NilaBluePrimary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Salin",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isUser) Color.White.copy(alpha = 0.85f) else NilaBluePrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfirmationSummaryCard(
    draft: ChatbotDraftDto,
    isBusy: Boolean,
    onCopySummary: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    NilaCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        containerColor = NilaGreenContainer.copy(alpha = 0.45f)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = NilaGreenDarkVariant, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Ringkasan Siap Disimpan",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = NilaOnGreenContainer
                    )
                }
                IconButton(onClick = onCopySummary, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Salin ringkasan",
                        tint = NilaOnGreenContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            SelectionContainer {
                Text(
                    text = draft.summaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onCancel,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Batal")
                }
                Button(
                    onClick = onConfirm,
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = NilaGreenSecondary),
                    modifier = Modifier.weight(1.4f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = if (isBusy) "Menyimpan..." else "Konfirmasi & Simpan",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
