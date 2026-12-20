package com.example.fishid.ui.screens.profile

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.fishid.data.model.SubscriptionSummaryDto
import com.example.fishid.data.sync.SyncStatusUi
import com.example.fishid.ui.components.NilaCard
import com.example.fishid.ui.components.ProfileAvatar
import com.example.fishid.ui.components.StatusBadge
import com.example.fishid.ui.components.SyncStatusBanner
import com.example.fishid.ui.components.formatIsoDateToIndonesian
import com.example.fishid.ui.components.formatUserRoleLabel
import com.example.fishid.ui.state.UiState
import com.example.fishid.ui.theme.*

@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    subscription: SubscriptionSummaryDto?,
    syncStatus: SyncStatusUi? = null,
    onSyncNow: () -> Unit = {},
    onResolveConflicts: () -> Unit = {},
    onBack: () -> Unit,
    onEditProfile: () -> Unit,
    onOpenSubscription: () -> Unit,
    onOpenDeveloper: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val user = viewModel.user
    val avatarBytes = viewModel.avatarBytes
    val passwordState = viewModel.passwordState

    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var showLogoutConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.refreshIfStale()
    }

    LaunchedEffect(passwordState) {
        when (passwordState) {
            is UiState.Success -> {
                Toast.makeText(context, passwordState.data, Toast.LENGTH_SHORT).show()
                showChangePasswordDialog = false
                viewModel.clearPasswordState()
            }
            is UiState.Error -> {
                Toast.makeText(context, passwordState.message, Toast.LENGTH_LONG).show()
            }
            else -> Unit
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top App Bar konsisten dengan halaman lain
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Kembali")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Profil Pengguna",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Informasi akun pembudidaya Fishy.id",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (viewModel.isLoadingProfile) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = NilaGreenSecondary,
                        trackColor = NilaBlueContainer.copy(alpha = 0.45f)
                    )
                }
                HorizontalDivider(color = NilaOutline)
            }
        }

        if (syncStatus != null) {
            SyncStatusBanner(
                syncStatus = syncStatus,
                onSyncNow = onSyncNow,
                onResolveConflicts = onResolveConflicts
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!viewModel.profileError.isNullOrBlank() && syncStatus?.isOnline != false) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFFEF3C7),
                    border = BorderStroke(1.dp, NilaWarning.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = Color(0xFF92400E), modifier = Modifier.size(18.dp))
                        Text(
                            text = "Menampilkan data profil tersimpan (${viewModel.profileError})",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF92400E),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Hero Card Profil (Deep Cyan -> Navy Blue -> Emerald Green)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Brush.linearGradient(colors = NilaBrandGradientColors))
                    .padding(20.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProfileAvatar(
                        photoBytes = avatarBytes,
                        name = user.name,
                        size = 86.dp,
                        containerColor = Color.White,
                        contentColor = NilaBluePrimary,
                        borderColor = Color.White.copy(alpha = 0.7f),
                        borderWidth = 2.dp,
                        initialTextStyle = MaterialTheme.typography.headlineMedium,
                        onClick = onEditProfile
                    )

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = user.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = user.email,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusBadge(
                            text = formatUserRoleLabel(user.role),
                            containerColor = Color.White.copy(alpha = 0.22f),
                            contentColor = Color.White
                        )
                        val activeSub = user.subscription ?: subscription
                        val planText = when {
                            activeSub?.plan == "premium" -> "Paket Premium"
                            activeSub?.inTrial == true -> "Free • Uji Coba ${activeSub.trialDaysRemaining} hr"
                            else -> "Paket Free"
                        }
                        StatusBadge(
                            text = planText,
                            containerColor = Color.White.copy(alpha = 0.22f),
                            contentColor = Color.White
                        )
                    }

                    Button(
                        onClick = onEditProfile,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = NilaBlueDarkVariant
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Edit Profil", fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Card Informasi Detail Akun
            NilaCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Informasi Akun",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    ProfileInfoRow(
                        icon = Icons.Rounded.Person,
                        label = "Nama Lengkap",
                        value = user.name
                    )
                    HorizontalDivider(color = NilaOutline)
                    ProfileInfoRow(
                        icon = Icons.Rounded.Email,
                        label = "Alamat Email",
                        value = user.email.ifBlank { "-" }
                    )
                    HorizontalDivider(color = NilaOutline)
                    ProfileInfoRow(
                        icon = Icons.Rounded.Phone,
                        label = "Nomor Telepon",
                        value = user.phone?.takeIf { it.isNotBlank() } ?: "Belum diatur"
                    )
                    HorizontalDivider(color = NilaOutline)
                    ProfileInfoRow(
                        icon = Icons.Rounded.LocationOn,
                        label = "Lokasi / Alamat",
                        value = user.address?.takeIf { it.isNotBlank() }
                            ?: user.primaryLocation?.takeIf { it.isNotBlank() }
                            ?: "Belum diatur"
                    )
                    HorizontalDivider(color = NilaOutline)
                    ProfileInfoRow(
                        icon = Icons.Rounded.CalendarMonth,
                        label = "Tanggal Akun Dibuat",
                        value = formatIsoDateToIndonesian(user.createdAt)
                    )
                    HorizontalDivider(color = NilaOutline)
                    ProfileInfoRow(
                        icon = Icons.Rounded.Badge,
                        label = "Jenis Akun / Role",
                        value = formatUserRoleLabel(user.role)
                    )
                }
            }

            // Card Pengaturan Akun & Informasi Lainnya
            NilaCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    ProfileActionRow(
                        icon = Icons.Rounded.LockReset,
                        iconTint = NilaBluePrimary,
                        iconContainer = NilaBlueContainer,
                        title = "Ubah Password",
                        subtitle = "Perbarui kata sandi keamanan akun Anda",
                        onClick = {
                            viewModel.clearPasswordState()
                            showChangePasswordDialog = true
                        }
                    )
                    HorizontalDivider(color = NilaOutline, modifier = Modifier.padding(horizontal = 16.dp))
                    ProfileActionRow(
                        icon = Icons.Rounded.WorkspacePremium,
                        iconTint = NilaGreenDarkVariant,
                        iconContainer = NilaGreenContainer,
                        title = "Paket & Langganan",
                        subtitle = "Kelola kuota kolam dan fitur Premium Fishy.id",
                        onClick = onOpenSubscription
                    )
                    HorizontalDivider(color = NilaOutline, modifier = Modifier.padding(horizontal = 16.dp))
                    ProfileActionRow(
                        icon = Icons.Rounded.Info,
                        iconTint = NilaBlueDarkVariant,
                        iconContainer = NilaBlueContainer,
                        title = "About / Tim Developer",
                        subtitle = "Tim pengembang, deskripsi & versi Fishy.id",
                        onClick = onOpenDeveloper
                    )
                }
            }

            // Tombol Keluar (Logout)
            OutlinedButton(
                onClick = { showLogoutConfirmDialog = true },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Keluar", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showChangePasswordDialog) {
        ChangePasswordDialog(
            state = passwordState,
            onClearError = { if (passwordState is UiState.Error) viewModel.clearPasswordState() },
            onDismiss = {
                if (passwordState !is UiState.Loading) {
                    showChangePasswordDialog = false
                    viewModel.clearPasswordState()
                }
            },
            onSubmit = { oldPass, newPass, confirmPass ->
                viewModel.changePassword(oldPass, newPass, confirmPass)
            }
        )
    }

    if (showLogoutConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirmDialog = false },
            title = { Text("Keluar dari Fishy.id?", fontWeight = FontWeight.Bold) },
            text = { Text("Sesi akun Anda akan ditutup pada perangkat ini. Data offline yang belum tersinkron tetap tersimpan.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showLogoutConfirmDialog = false
                        onLogout()
                    }
                ) {
                    Text("Ya, Keluar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirmDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun ProfileInfoRow(
    icon: ImageVector,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(NilaBlueContainer.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = NilaBluePrimary, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ProfileActionRow(
    icon: ImageVector,
    iconTint: Color,
    iconContainer: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChangePasswordDialog(
    state: UiState<String>,
    onClearError: () -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (String, String, String) -> Unit
) {
    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var oldVisible by remember { mutableStateOf(false) }
    var newVisible by remember { mutableStateOf(false) }
    var confirmVisible by remember { mutableStateOf(false) }
    val isSubmitting = state is UiState.Loading

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.LockReset, contentDescription = null, tint = NilaBluePrimary)
                Text("Ubah Password", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = oldPassword,
                    onValueChange = {
                        oldPassword = it
                        onClearError()
                    },
                    enabled = !isSubmitting,
                    label = { Text("Password Lama") },
                    singleLine = true,
                    visualTransformation = if (oldVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { oldVisible = !oldVisible }) {
                            Icon(
                                imageVector = if (oldVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle password lama"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = {
                        newPassword = it
                        onClearError()
                    },
                    enabled = !isSubmitting,
                    label = { Text("Password Baru (min. 6 karakter)") },
                    singleLine = true,
                    visualTransformation = if (newVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { newVisible = !newVisible }) {
                            Icon(
                                imageVector = if (newVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle password baru"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        onClearError()
                    },
                    enabled = !isSubmitting,
                    label = { Text("Konfirmasi Password Baru") },
                    singleLine = true,
                    visualTransformation = if (confirmVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { confirmVisible = !confirmVisible }) {
                            Icon(
                                imageVector = if (confirmVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle konfirmasi password"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (state is UiState.Error) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                onClick = { onSubmit(oldPassword, newPassword, confirmPassword) }
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text("Simpan Password")
            }
        },
        dismissButton = {
            TextButton(enabled = !isSubmitting, onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
