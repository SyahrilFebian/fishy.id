package com.example.fishid.ui.screens.profile

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.fishid.ui.components.NilaCard
import com.example.fishid.ui.components.ProfileAvatar
import com.example.fishid.ui.components.compressImageUriToJpeg
import com.example.fishid.ui.components.formatUserRoleLabel
import com.example.fishid.ui.state.UiState
import com.example.fishid.ui.theme.NilaBluePrimary
import com.example.fishid.ui.theme.NilaGreenSecondary
import com.example.fishid.ui.theme.NilaOutline
import kotlinx.coroutines.launch

@Composable
fun EditProfileScreen(
    viewModel: ProfileViewModel,
    onBack: () -> Unit,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val user = viewModel.user
    val avatarBytes = viewModel.avatarBytes
    val saveState = viewModel.saveState
    val photoState = viewModel.photoState

    var name by remember(user.id, user.name) { mutableStateOf(user.name) }
    var phone by remember(user.id, user.phone) { mutableStateOf(user.phone.orEmpty()) }
    var address by remember(user.id, user.address) { mutableStateOf(user.address.orEmpty()) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val jpegBytes = compressImageUriToJpeg(context, uri)
                if (jpegBytes == null || jpegBytes.isEmpty()) {
                    Toast.makeText(context, "Gagal membaca gambar dari galeri", Toast.LENGTH_LONG).show()
                } else {
                    viewModel.uploadPhoto(jpegBytes)
                }
            }
        }
    }

    LaunchedEffect(saveState) {
        when (saveState) {
            is UiState.Success -> {
                Toast.makeText(context, saveState.data, Toast.LENGTH_SHORT).show()
                viewModel.clearSaveState()
                onSaved()
            }
            is UiState.Error -> {
                Toast.makeText(context, saveState.message, Toast.LENGTH_LONG).show()
            }
            else -> Unit
        }
    }

    LaunchedEffect(photoState) {
        when (photoState) {
            is UiState.Success -> {
                Toast.makeText(context, photoState.data, Toast.LENGTH_SHORT).show()
                viewModel.clearPhotoState()
            }
            is UiState.Error -> {
                Toast.makeText(context, photoState.message, Toast.LENGTH_LONG).show()
                viewModel.clearPhotoState()
            }
            else -> Unit
        }
    }

    val isSaving = saveState is UiState.Loading
    val isUploadingPhoto = photoState is UiState.Loading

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
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(enabled = !isSaving, onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Kembali")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Edit Profil",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Perbarui foto profil, nama, telepon & lokasi",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                HorizontalDivider(color = NilaOutline)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Card Foto Profil
            NilaCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        ProfileAvatar(
                            photoBytes = avatarBytes,
                            name = name.ifBlank { user.name },
                            size = 96.dp,
                            borderWidth = 2.dp,
                            initialTextStyle = MaterialTheme.typography.headlineMedium,
                            onClick = {
                                if (!isUploadingPhoto) {
                                    galleryLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            }
                        )
                        if (isUploadingPhoto) {
                            CircularProgressIndicator(modifier = Modifier.size(32.dp), color = NilaBluePrimary)
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            enabled = !isUploadingPhoto && !isSaving,
                            onClick = {
                                galleryLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Ganti Foto dari Galeri")
                        }

                        if (avatarBytes != null || !user.photoUrl.isNullOrBlank()) {
                            TextButton(
                                enabled = !isUploadingPhoto && !isSaving,
                                onClick = { viewModel.deletePhoto() },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) {
                                Text("Hapus")
                            }
                        }
                    }
                }
            }

            // Form Identitas
            NilaCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            if (saveState is UiState.Error) viewModel.clearSaveState()
                        },
                        label = { Text("Nama Lengkap") },
                        leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = phone,
                        onValueChange = {
                            phone = it
                            if (saveState is UiState.Error) viewModel.clearSaveState()
                        },
                        label = { Text("Nomor Telepon / WhatsApp") },
                        placeholder = { Text("Contoh: 081234567890") },
                        leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = address,
                        onValueChange = {
                            address = it
                            if (saveState is UiState.Error) viewModel.clearSaveState()
                        },
                        label = { Text("Alamat / Lokasi") },
                        placeholder = { Text("Contoh: Sleman, Yogyakarta") },
                        leadingIcon = { Icon(Icons.Rounded.LocationOn, contentDescription = null) },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, NilaOutline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Email: ${user.email}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Role: ${formatUserRoleLabel(user.role)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (saveState is UiState.Error) {
                        Text(
                            text = saveState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Button(
                enabled = !isSaving && !isUploadingPhoto,
                onClick = { viewModel.saveProfile(name, phone, address) },
                colors = ButtonDefaults.buttonColors(containerColor = NilaGreenSecondary),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                } else {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = if (isSaving) "Menyimpan..." else "Simpan Perubahan",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
