package com.example.fishid.ui.screens.subscription

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.fishid.data.model.SubscriptionOverviewDto
import com.example.fishid.data.model.SubscriptionPackageDto
import com.example.fishid.data.model.SubscriptionSummaryDto
import com.example.fishid.ui.components.*
import com.example.fishid.ui.state.UiState
import com.example.fishid.ui.theme.*

@Composable
fun SubscriptionScreen(
    viewModel: SubscriptionViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val state = viewModel.overviewState
    val actionState = viewModel.actionState
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showDowngradeConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(actionState) {
        when (actionState) {
            is UiState.Success -> {
                Toast.makeText(context, actionState.data, Toast.LENGTH_SHORT).show()
                showEditProfileDialog = false
                viewModel.clearActionState()
            }
            is UiState.Error -> {
                Toast.makeText(context, actionState.message, Toast.LENGTH_LONG).show()
                viewModel.clearActionState()
            }
            else -> Unit
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Kembali")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Akun & Paket Fishy.id",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Role: ${viewModel.userRole.replaceFirstChar { it.uppercase() }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { viewModel.loadOverview() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Muat ulang", tint = NilaBluePrimary)
                    }
                }
                HorizontalDivider(color = NilaOutline)
            }
        }

        when (state) {
            is UiState.Loading -> LoadingCenter("Memuat status paket & profil...")
            is UiState.Error -> ErrorStateCard(state.message, onRetry = { viewModel.loadOverview() })
            is UiState.Success -> SubscriptionContent(
                overview = state.data,
                userName = viewModel.userName,
                userEmail = viewModel.userEmail,
                userPhone = viewModel.userPhone,
                isSubmitting = actionState is UiState.Loading,
                onEditProfile = { showEditProfileDialog = true },
                onUpgrade = { viewModel.upgrade(it) },
                onDowngrade = { showDowngradeConfirm = true }
            )
            UiState.Idle -> Unit
        }
    }

    if (showDowngradeConfirm) {
        AlertDialog(
            onDismissRequest = { if (actionState !is UiState.Loading) showDowngradeConfirm = false },
            title = { Text("Kembali ke Paket Free?", fontWeight = FontWeight.Bold) },
            text = { Text("Akses Premium akan berakhir dan batas maksimal kolam kembali menjadi 2 kolam.") },
            confirmButton = {
                Button(
                    enabled = actionState !is UiState.Loading,
                    onClick = {
                        showDowngradeConfirm = false
                        viewModel.downgrade()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Ya, Ubah ke Free") }
            },
            dismissButton = {
                TextButton(enabled = actionState !is UiState.Loading, onClick = { showDowngradeConfirm = false }) {
                    Text("Batal")
                }
            }
        )
    }

    if (showEditProfileDialog) {
        EditProfileDialog(
            initialName = viewModel.userName,
            initialPhone = viewModel.userPhone,
            isSubmitting = actionState is UiState.Loading,
            onDismiss = { showEditProfileDialog = false },
            onSave = { n, p -> viewModel.updateProfile(n, p) }
        )
    }
}

@Composable
private fun SubscriptionContent(
    overview: SubscriptionOverviewDto,
    userName: String,
    userEmail: String,
    userPhone: String,
    isSubmitting: Boolean,
    onEditProfile: () -> Unit,
    onUpgrade: (String) -> Unit,
    onDowngrade: () -> Unit
) {
    val sub = overview.subscription

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Pembudidaya Profile Card
        item {
            NilaCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(NilaBlueContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Person, contentDescription = null, tint = NilaBluePrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(userName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(userEmail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "No. HP: ${userPhone.ifBlank { "Belum diatur" }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = NilaBluePrimary
                        )
                    }
                    TextButton(onClick = onEditProfile) { Text("Ubah") }
                }
            }
        }

        // Active Plan Banner
        item {
            ActivePlanBanner(sub = sub, onDowngrade = onDowngrade, isSubmitting = isSubmitting)
        }

        item {
            Text(
                text = "Pilihan Paket Fishy.id",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        items(overview.packages, key = { it.code }) { pkg ->
            PackageCard(
                pkg = pkg,
                isCurrent = (pkg.code == "gratis" && sub.plan == "gratis") ||
                    (pkg.code.startsWith("premium") && sub.plan == "premium"),
                isSubmitting = isSubmitting,
                onUpgrade = { onUpgrade(pkg.code) }
            )
        }

        if (overview.transactions.isNotEmpty()) {
            item {
                Text(
                    text = "Riwayat Langganan",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(overview.transactions, key = { it.id }) { tx ->
                NilaCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tx.notes ?: tx.planCode, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text(tx.createdAt.take(10), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(formatRupiah(tx.amount), fontWeight = FontWeight.Bold, color = NilaGreenSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivePlanBanner(
    sub: SubscriptionSummaryDto,
    onDowngrade: () -> Unit,
    isSubmitting: Boolean
) {
    val isPremium = sub.plan == "premium"
    val gradient = if (isPremium) {
        listOf(NilaGreenDarkVariant, NilaGreenSecondary)
    } else {
        listOf(NilaBlueDarkVariant, NilaBluePrimary)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(gradient))
            .padding(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        isPremium -> "PAKET PREMIUM AKTIF"
                        sub.inTrial -> "FREE (UJI COBA 2 BULAN)"
                        else -> "PAKET FREE"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
                StatusBadge(
                    text = if (sub.maxPonds == null) "Kolam: Tanpa Batas" else "Kolam: ${sub.pondsUsed}/${sub.maxPonds}",
                    containerColor = Color.White.copy(alpha = 0.22f),
                    contentColor = Color.White
                )
            }

            Text(
                text = when {
                    isPremium -> "Semua fitur Chatbot otomatis, Laporan Lengkap, Ekspor & Perbandingan Siklus terbuka penuh."
                    sub.inTrial -> "Sisa masa uji coba 2 bulan: ${sub.trialDaysRemaining} hari lagi. Setelah masa uji coba berakhir, fitur Chatbot & Laporan Lengkap memerlukan Paket Premium."
                    else -> "Masa uji coba 2 bulan telah berakhir. Anda tetap dapat mengelola maksimal 2 kolam, biaya, pakan & sinkronisasi offline secara gratis."
                },
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.92f)
            )

            if (sub.maxPonds != null && sub.pondsUsed >= sub.maxPonds) {
                Text(
                    text = "Kuota kolam Paket Free (${sub.pondsUsed}/${sub.maxPonds}) sudah penuh. Upgrade ke Premium untuk menambah kolam.",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFEF08A)
                )
            }

            if (isPremium) {
                OutlinedButton(
                    onClick = onDowngrade,
                    enabled = !isSubmitting,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) {
                    Text("Kembali ke Paket Free")
                }
            }
        }
    }
}

@Composable
private fun PackageCard(
    pkg: SubscriptionPackageDto,
    isCurrent: Boolean,
    isSubmitting: Boolean,
    onUpgrade: () -> Unit
) {
    NilaCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(pkg.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = if (pkg.price <= 0) "Gratis" else formatRupiah(pkg.price),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (pkg.price <= 0) NilaBluePrimary else NilaGreenSecondary
                )
            }
            Text(
                text = pkg.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            pkg.features.forEach { feat ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = NilaGreenSecondary, modifier = Modifier.size(16.dp))
                    Text(feat, style = MaterialTheme.typography.bodySmall)
                }
            }

            if (pkg.code != "gratis") {
                Button(
                    onClick = onUpgrade,
                    enabled = !isSubmitting && !isCurrent,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isCurrent) NilaOutline else NilaGreenSecondary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isCurrent) "Paket Sedang Aktif" else "Upgrade ke ${pkg.name}",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun EditProfileDialog(
    initialName: String,
    initialPhone: String,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var phone by remember { mutableStateOf(initialPhone) }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text("Ubah Profil Pembudidaya", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Lengkap") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("No. HP (contoh: 081234567890)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting && name.trim().length >= 2,
                onClick = { onSave(name.trim(), phone.trim()) }
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(if (isSubmitting) "Menyimpan..." else "Simpan")
            }
        },
        dismissButton = {
            TextButton(enabled = !isSubmitting, onClick = onDismiss) { Text("Batal") }
        }
    )
}
