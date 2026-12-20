package com.example.fishid.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.fishid.BuildConfig
import com.example.fishid.data.local.OfflineQueueEntry
import com.example.fishid.data.remote.RetrofitClient
import com.example.fishid.data.remote.ServerUrlResolver
import com.example.fishid.data.sync.SyncIndicatorState
import com.example.fishid.data.sync.SyncStatusUi
import com.example.fishid.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun NilaGradientHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp))
            .background(
                Brush.linearGradient(
                    colors = NilaBrandGradientColors
                )
            )
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.9f)
                )
            }
            if (trailing != null) {
                Spacer(modifier = Modifier.width(12.dp))
                trailing()
            }
        }
    }
}

/**
 * Clean white top app header matching the modern light reference layout.
 */
@Composable
fun NilaCleanHeader(
    title: String,
    subtitle: String,
    icon: ImageVector = Icons.Rounded.WaterDrop,
    accentColor: Color = NilaBluePrimary,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accentColor.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (trailing != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    trailing()
                }
            }
            HorizontalDivider(thickness = 1.dp, color = NilaOutline)
        }
    }
}

@Composable
fun NilaCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    cornerRadius: Int = 16,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        content = content
    )
}

@Composable
fun StatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(50)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun MetricTile(
    label: String,
    value: String,
    icon: ImageVector,
    accentColor: Color,
    subtitle: String? = null,
    subtitleColor: Color = accentColor,
    modifier: Modifier = Modifier
) {
    NilaCard(modifier = modifier) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accentColor.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = subtitleColor,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun LoadingCenter(message: String = "Memuat data Fishy.id...") {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = NilaBluePrimary)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ErrorStateCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    currentServerUrl: String? = null,
    onOpenServerSettings: (() -> Unit)? = null
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.3f)),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                textAlign = TextAlign.Center
            )
            if (!currentServerUrl.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Server aktif: ${currentServerUrl.removePrefix("http://").removeSuffix("/api/")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = NilaBluePrimary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Coba Lagi")
                }
                if (onOpenServerSettings != null) {
                    OutlinedButton(
                        onClick = onOpenServerSettings,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NilaBluePrimary),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NilaBluePrimary)
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Atur Server")
                    }
                }
            }
        }
    }
}

@Composable
fun ServerConfigDialog(
    initialUrl: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    isEmulator: Boolean = false,
    onResetAuto: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    var urlInput by remember(initialUrl) { mutableStateOf(initialUrl) }
    var isTesting by remember { mutableStateOf(false) }
    var testSuccess by remember { mutableStateOf<Boolean?>(null) }
    var testMessage by remember { mutableStateOf<String?>(null) }

    val lanPreset = BuildConfig.API_LAN_URL
        .takeIf { it.isNotBlank() }
        ?: "http://10.67.153.122:8000/api/"
    val onlinePreset = BuildConfig.API_ONLINE_URL
        .takeIf { it.isNotBlank() }
        ?: "https://api-anda.com/api/"

    val presets = buildList {
        if (isEmulator) {
            add("Emulator Android (Laravel)" to BuildConfig.API_EMULATOR_URL)
            add("Perangkat Fisik (USB / adb reverse)" to BuildConfig.API_USB_URL)
        } else {
            add("Perangkat Fisik (USB / adb reverse)" to BuildConfig.API_USB_URL)
            add("Perangkat Fisik (Wi-Fi / IP LAN Laptop)" to lanPreset)
            add("Emulator Android (Khusus AVD)" to BuildConfig.API_EMULATOR_URL)
        }
        if (BuildConfig.API_ONLINE_URL.isNotBlank()) {
            add("Server Online (HTTPS)" to onlinePreset)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Dns, contentDescription = null, tint = NilaBluePrimary)
                Text("Pengaturan Server API", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Jalankan Laravel: php artisan serve --host=0.0.0.0 --port=8000. Untuk perangkat fisik via USB jalankan: adb reverse tcp:8000 tcp:8000. Untuk Wi-Fi gunakan IP LAN laptop atau URL HTTPS server online.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                presets.forEach { (label, presetUrl) ->
                    OutlinedButton(
                        onClick = {
                            urlInput = presetUrl
                            testSuccess = null
                            testMessage = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "$label — ${presetUrl.removePrefix("http://").removePrefix("https://").removeSuffix("/api/")}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = {
                        urlInput = it
                        testSuccess = null
                        testMessage = null
                    },
                    label = { Text("URL Base API") },
                    placeholder = { Text("http://10.67.153.122:8000/api/") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        enabled = !isTesting && urlInput.isNotBlank(),
                        onClick = {
                            val normalized = ServerUrlResolver.normalizeApiBaseUrl(urlInput)
                            urlInput = normalized
                            scope.launch {
                                isTesting = true
                                testSuccess = null
                                testMessage = "Menguji koneksi ke server..."
                                RetrofitClient.probeHealth(normalized)
                                    .onSuccess { health ->
                                        testSuccess = health.databaseConnected
                                        testMessage = if (health.databaseConnected) {
                                            "Terhubung! Laravel ${health.laravelVersion} • Database ${health.database} aktif"
                                        } else {
                                            "Server Laravel aktif, tetapi database belum terhubung."
                                        }
                                    }
                                    .onFailure { err ->
                                        testSuccess = false
                                        testMessage = err.message ?: "Gagal terhubung ke server"
                                    }
                                isTesting = false
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                        } else {
                            Icon(Icons.Rounded.WifiFind, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Tes Koneksi")
                    }

                    if (onResetAuto != null) {
                        TextButton(onClick = {
                            onResetAuto()
                            onDismiss()
                        }) {
                            Text("Reset Otomatis")
                        }
                    }
                }

                if (!testMessage.isNullOrBlank()) {
                    val container = when (testSuccess) {
                        true -> NilaGreenContainer
                        false -> NilaErrorContainer
                        null -> NilaBlueContainer
                    }
                    val content = when (testSuccess) {
                        true -> NilaOnGreenContainer
                        false -> NilaError
                        null -> NilaOnBlueContainer
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = container,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = testMessage.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = content,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isTesting && urlInput.isNotBlank() && !urlInput.contains(".x:"),
                onClick = {
                    val normalized = ServerUrlResolver.normalizeApiBaseUrl(urlInput)
                    if (normalized.isNotBlank()) onSave(normalized)
                }
            ) {
                Text("Simpan & Muat Ulang")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@Composable
fun SyncStatusBanner(
    syncStatus: SyncStatusUi,
    onSyncNow: () -> Unit,
    onResolveConflicts: () -> Unit,
    modifier: Modifier = Modifier
) {
    val indicatorState = syncStatus.indicatorState()
    val showBanner = !syncStatus.isOnline ||
        syncStatus.isSyncing ||
        syncStatus.pendingCount > 0 ||
        syncStatus.conflictCount > 0 ||
        !syncStatus.lastSyncError.isNullOrBlank() ||
        syncStatus.showSyncedIndicator

    if (!showBanner) return

    val bgColor = when (indicatorState) {
        SyncIndicatorState.FAILED -> NilaErrorContainer
        SyncIndicatorState.WAITING_ONLINE,
        SyncIndicatorState.PENDING_LOCAL -> Color(0xFFFEF3C7)
        SyncIndicatorState.SYNCING -> NilaBlueContainer
        SyncIndicatorState.SYNCED -> NilaGreenContainer
    }
    val fgColor = when (indicatorState) {
        SyncIndicatorState.FAILED -> NilaError
        SyncIndicatorState.WAITING_ONLINE,
        SyncIndicatorState.PENDING_LOCAL -> Color(0xFF92400E)
        SyncIndicatorState.SYNCING -> NilaOnBlueContainer
        SyncIndicatorState.SYNCED -> NilaOnGreenContainer
    }

    val message = when (indicatorState) {
        SyncIndicatorState.FAILED -> when {
            syncStatus.conflictCount > 0 ->
                "Gagal • ${syncStatus.conflictCount} konflik sinkronisasi perlu konfirmasi"
            syncStatus.pendingCount > 0 && !syncStatus.lastSyncError.isNullOrBlank() ->
                "Gagal • ${syncStatus.pendingCount} belum tersinkronisasi (${syncStatus.lastSyncError})"
            !syncStatus.lastSyncError.isNullOrBlank() ->
                "Gagal • ${syncStatus.lastSyncError}"
            else -> "Gagal menyinkronkan data"
        }
        SyncIndicatorState.SYNCING ->
            syncStatus.lastSyncMessage ?: "Menyinkronkan data dengan server..."
        SyncIndicatorState.WAITING_ONLINE -> if (syncStatus.pendingCount > 0) {
            "Menunggu koneksi • ${syncStatus.pendingCount} data belum tersinkronisasi"
        } else {
            "Menunggu koneksi • Perubahan disimpan lokal"
        }
        SyncIndicatorState.PENDING_LOCAL ->
            "Belum tersinkronisasi • ${syncStatus.pendingCount} perubahan lokal siap dikirim"
        SyncIndicatorState.SYNCED ->
            syncStatus.lastSyncMessage ?: "Tersinkronisasi"
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = bgColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(fgColor)
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = fgColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (syncStatus.conflictCount > 0) {
                TextButton(onClick = onResolveConflicts, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                    Text("Selesaikan", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = fgColor)
                }
            } else if (syncStatus.isOnline && !syncStatus.isSyncing && (syncStatus.pendingCount > 0 || !syncStatus.lastSyncError.isNullOrBlank())) {
                TextButton(onClick = onSyncNow, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                    Text(
                        text = if (syncStatus.pendingCount > 0) "Sinkronkan" else "Coba Lagi",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = fgColor
                    )
                }
            }
        }
    }
}

@Composable
fun ConflictResolutionDialog(
    conflicts: List<OfflineQueueEntry>,
    onResolve: (OfflineQueueEntry, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val first = conflicts.firstOrNull() ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Konflik Data Offline", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Data ${first.entityType} (#${first.serverId ?: "-"}) diubah dari perangkat lain sebelum sinkronisasi selesai.",
                    style = MaterialTheme.typography.bodySmall
                )
                NilaCard(containerColor = NilaBlueContainer.copy(alpha = 0.4f)) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Versi Perangkat Ini:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        Text(first.payloadJson, style = MaterialTheme.typography.labelSmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (!first.conflictServerJson.isNullOrBlank()) {
                    NilaCard(containerColor = NilaGreenContainer.copy(alpha = 0.4f)) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Versi Server Terbaru:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Text(first.conflictServerJson, style = MaterialTheme.typography.labelSmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onResolve(first, true) }) {
                Text("Gunakan Data HP")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { onResolve(first, false) }) {
                    Text("Gunakan Server")
                }
                TextButton(onClick = onDismiss) { Text("Nanti") }
            }
        }
    )
}
