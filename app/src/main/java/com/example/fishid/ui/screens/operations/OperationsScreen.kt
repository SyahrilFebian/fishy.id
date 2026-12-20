package com.example.fishid.ui.screens.operations

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.SetMeal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.fishid.data.model.*
import com.example.fishid.ui.components.*
import com.example.fishid.ui.state.UiState
import com.example.fishid.ui.theme.NilaBlueContainer
import com.example.fishid.ui.theme.NilaBluePrimary
import com.example.fishid.ui.theme.NilaGreenSecondary

enum class OpsSubTab(val label: String) {
    FEEDING("Pakan Harian"),
    HARVEST("Panen")
}

@Composable
fun OperationsScreen(
    viewModel: OperationsViewModel,
    initialSubTab: OpsSubTab = OpsSubTab.FEEDING,
    showHeader: Boolean = true,
    showSubTabBar: Boolean = true,
    openAddTrigger: Int = 0,
    onHarvestChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    var subTab by remember(initialSubTab) { mutableStateOf(initialSubTab) }

    var showDialog by remember { mutableStateOf(false) }
    var editFeeding by remember { mutableStateOf<FeedingDto?>(null) }
    var editHarvest by remember { mutableStateOf<HarvestDto?>(null) }
    var deletingFeeding by remember { mutableStateOf<FeedingDto?>(null) }
    var deletingHarvest by remember { mutableStateOf<HarvestDto?>(null) }

    LaunchedEffect(openAddTrigger) {
        if (openAddTrigger > 0) {
            editFeeding = null
            editHarvest = null
            showDialog = true
        }
    }

    val actionState = viewModel.actionState
    LaunchedEffect(actionState) {
        when (actionState) {
            is UiState.Success -> {
                Toast.makeText(context, actionState.data, Toast.LENGTH_SHORT).show()
                showDialog = false
                editFeeding = null
                editHarvest = null
                deletingFeeding = null
                deletingHarvest = null
                viewModel.clearActionState()
            }
            is UiState.Error -> {
                Toast.makeText(context, actionState.message, Toast.LENGTH_LONG).show()
                viewModel.clearActionState()
            }
            else -> Unit
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editFeeding = null
                    editHarvest = null
                    showDialog = true
                },
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = Color.White
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Tambah Catatan")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (showHeader) {
                NilaCleanHeader(
                    title = "Aktivitas Pakan & Panen",
                    subtitle = "Pencatatan pemberian pakan harian dan hasil panen total",
                    icon = Icons.Rounded.SetMeal,
                    accentColor = NilaGreenSecondary
                )
            }

            if (showSubTabBar) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OpsSubTab.entries.forEach { tab ->
                        FilterChip(
                            selected = subTab == tab,
                            onClick = { subTab = tab },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }

            ScopeFilterBar(
                filter = viewModel.filter,
                locations = viewModel.locations,
                ponds = viewModel.ponds,
                cycles = viewModel.cycles,
                onFilterChange = viewModel::updateFilter,
                showSearch = subTab == OpsSubTab.FEEDING,
                searchPlaceholder = "Cari catatan pakan...",
                showDateRange = true
            )

            if (viewModel.isRefreshing) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = NilaGreenSecondary,
                    trackColor = NilaBlueContainer.copy(alpha = 0.45f)
                )
            }

            when (subTab) {
                OpsSubTab.FEEDING -> FeedingsList(
                    state = viewModel.feedingsState,
                    onRetry = viewModel::loadFeedings,
                    onEdit = { editFeeding = it; showDialog = true },
                    onDelete = { deletingFeeding = it }
                )

                OpsSubTab.HARVEST -> HarvestsList(
                    state = viewModel.harvestsState,
                    onRetry = viewModel::loadHarvests,
                    onEdit = { editHarvest = it; showDialog = true },
                    onDelete = { deletingHarvest = it }
                )
            }
        }
    }

    if (deletingFeeding != null) {
        val target = deletingFeeding!!
        AlertDialog(
            onDismissRequest = { if (actionState !is UiState.Loading) deletingFeeding = null },
            title = { Text("Hapus Catatan Pakan?", fontWeight = FontWeight.Bold) },
            text = { Text("Pakan \"${target.feedType}\" (${formatNumber(target.feedKg)} kg) akan dihapus.") },
            confirmButton = {
                Button(
                    enabled = actionState !is UiState.Loading,
                    onClick = { viewModel.deleteFeeding(target.id, target.clientUuid) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(enabled = actionState !is UiState.Loading, onClick = { deletingFeeding = null }) { Text("Batal") }
            }
        )
    }

    if (deletingHarvest != null) {
        val target = deletingHarvest!!
        AlertDialog(
            onDismissRequest = { if (actionState !is UiState.Loading) deletingHarvest = null },
            title = { Text("Hapus Data Panen?", fontWeight = FontWeight.Bold) },
            text = { Text("Catatan panen ${formatNumber(target.totalWeightKg)} kg akan dihapus dan status siklus/kolam disesuaikan.") },
            confirmButton = {
                Button(
                    enabled = actionState !is UiState.Loading,
                    onClick = { viewModel.deleteHarvest(target.id, onHarvestChanged) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(enabled = actionState !is UiState.Loading, onClick = { deletingHarvest = null }) { Text("Batal") }
            }
        )
    }

    if (showDialog) {
        val isBusy = actionState is UiState.Loading
        when (subTab) {
            OpsSubTab.FEEDING -> FeedingFormDialog(
                initial = editFeeding,
                cycles = viewModel.cycles,
                isSubmitting = isBusy,
                onDismiss = { showDialog = false },
                onSubmit = { viewModel.saveFeeding(editFeeding?.id, it, editFeeding?.version ?: 1) }
            )
            OpsSubTab.HARVEST -> HarvestFormDialog(
                initial = editHarvest,
                cycles = if (editHarvest == null) {
                    viewModel.cycles.filter { it.status == "aktif" }.ifEmpty { viewModel.cycles }
                } else {
                    viewModel.cycles
                },
                isSubmitting = isBusy,
                onDismiss = { showDialog = false },
                onSubmit = { viewModel.saveHarvest(editHarvest?.id, it, onHarvestChanged) }
            )
        }
    }
}

@Composable
private fun FeedingsList(
    state: UiState<List<FeedingDto>>,
    onRetry: () -> Unit,
    onEdit: (FeedingDto) -> Unit,
    onDelete: (FeedingDto) -> Unit
) {
    when (state) {
        is UiState.Loading -> LoadingCenter("Memuat riwayat pakan...")
        is UiState.Error -> ErrorStateCard(state.message, onRetry)
        is UiState.Success -> {
            val totalKg = state.data.sumOf { it.feedKg }
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    SummaryBanner("Total Pakan Tercatat", "${formatNumber(totalKg)} kg")
                }
                items(state.data, key = { it.id }) { item ->
                    OpsItemCard(
                        title = "${item.feedType} • ${formatNumber(item.feedKg)} kg",
                        subtitle = "${item.feedDate} ${item.feedTime} • ${item.pondName ?: "-"} (${item.cycleCode ?: "-"})" +
                            if (item.feedCost > 0) " • ${formatRupiah(item.feedCost)}" else "",
                        detail = item.notes,
                        isPendingSync = item.isPendingSync,
                        onEdit = { onEdit(item) },
                        onDelete = { onDelete(item) }
                    )
                }
            }
        }
        UiState.Idle -> Unit
    }
}

@Composable
private fun HarvestsList(
    state: UiState<List<HarvestDto>>,
    onRetry: () -> Unit,
    onEdit: (HarvestDto) -> Unit,
    onDelete: (HarvestDto) -> Unit
) {
    when (state) {
        is UiState.Loading -> LoadingCenter("Memuat riwayat panen...")
        is UiState.Error -> ErrorStateCard(state.message, onRetry)
        is UiState.Success -> {
            val totalKg = state.data.sumOf { it.totalWeightKg }
            val totalVal = state.data.sumOf { it.totalRevenue }
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    SummaryBanner("Total Panen ${formatNumber(totalKg)} kg", formatRupiah(totalVal))
                }
                items(state.data, key = { it.id }) { item ->
                    OpsItemCard(
                        title = "${formatNumber(item.totalWeightKg)} kg (${item.fishCount} ekor) • ${formatRupiah(item.totalRevenue)}",
                        subtitle = "${item.harvestDate} • ${item.locationName ?: "-"} / ${item.pondName ?: "-"} • ${formatRupiah(item.pricePerKg)}/kg",
                        detail = listOfNotNull(
                            item.buyerName?.takeIf { it.isNotBlank() }?.let { "Pembeli: $it" },
                            item.notes?.takeIf { it.isNotBlank() }
                        ).joinToString(" • ").ifBlank { null },
                        onEdit = { onEdit(item) },
                        onDelete = { onDelete(item) }
                    )
                }
            }
        }
        UiState.Idle -> Unit
    }
}

@Composable
private fun SummaryBanner(label: String, value: String) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontWeight = FontWeight.Medium)
            Text(value, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun OpsItemCard(
    title: String,
    subtitle: String,
    detail: String?,
    isPendingSync: Boolean = false,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (isPendingSync) {
                    StatusBadge(
                        text = "Belum Sinkron",
                        containerColor = Color(0xFFFEF3C7),
                        contentColor = Color(0xFF92400E),
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!detail.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(detail, style = MaterialTheme.typography.bodySmall)
                }
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = NilaBluePrimary)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun CyclePicker(cycles: List<CycleDto>, selectedId: Long, onSelect: (Long) -> Unit) {
    if (cycles.isNotEmpty()) {
        SimpleDropdownSelector(
            label = "Lokasi / Kolam / Siklus",
            selectedText = cycles.find { it.id == selectedId }?.let { "${it.cycleCode} (${it.pondName ?: ""})" } ?: "Pilih Siklus",
            options = cycles.map { it.id to "${it.cycleCode} - ${it.pondName ?: ""}" },
            onSelect = onSelect
        )
    }
}

@Composable
private fun FeedingFormDialog(
    initial: FeedingDto?,
    cycles: List<CycleDto>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (FeedingRequest) -> Unit
) {
    val context = LocalContext.current
    var cycleId by remember { mutableStateOf(initial?.cycleId ?: cycles.firstOrNull()?.id ?: 1L) }
    var date by remember { mutableStateOf(initial?.feedDate ?: todayDateString()) }
    var time by remember { mutableStateOf(initial?.feedTime ?: currentTimeString()) }
    var feedType by remember { mutableStateOf(initial?.feedType ?: "Pelet 781-2") }
    var kgText by remember { mutableStateOf(initial?.feedKg?.toString() ?: "") }
    var costText by remember { mutableStateOf(if ((initial?.feedCost ?: 0.0) > 0) initial?.feedCost?.toLong()?.toString().orEmpty() else "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(if (initial == null) "Catat Pemberian Pakan" else "Edit Catatan Pakan", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CyclePicker(cycles, cycleId) { cycleId = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Tanggal") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = time, onValueChange = { time = it }, label = { Text("Waktu") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = feedType, onValueChange = { feedType = it }, label = { Text("Jenis Pakan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = kgText,
                        onValueChange = { kgText = it },
                        label = { Text("Jumlah (kg)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = costText,
                        onValueChange = { costText = it },
                        label = { Text("Biaya (Rp, opsional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Keterangan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(enabled = !isSubmitting, onClick = {
                val cycleValid = cycles.any { it.id == cycleId }
                if (!cycleValid) {
                    Toast.makeText(context, "Buat siklus budidaya terlebih dahulu", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                val kg = kgText.toDoubleOrNull()
                val validDate = Regex("""^\d{4}-\d{2}-\d{2}$""").matches(date.trim())
                if (feedType.trim().length < 2 || !validDate || kg == null || kg <= 0) {
                    Toast.makeText(context, "Isi jenis pakan (>=2 karakter), tanggal YYYY-MM-DD, dan berat (>0 kg)", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                val feedCost = costText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                onSubmit(
                    FeedingRequest(
                        cycleId = cycleId,
                        feedDate = date.trim(),
                        feedTime = time.trim(),
                        feedType = feedType.trim(),
                        feedKg = kg,
                        feedCost = feedCost,
                        notes = notes.trim().ifBlank { null },
                        clientUuid = if (initial != null && initial.id < 0) initial.clientUuid else null
                    )
                )
            }) {
                if (isSubmitting) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(if (isSubmitting) "Menyimpan..." else "Simpan")
            }
        },
        dismissButton = { TextButton(enabled = !isSubmitting, onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun HarvestFormDialog(
    initial: HarvestDto?,
    cycles: List<CycleDto>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (HarvestRequest) -> Unit
) {
    val context = LocalContext.current
    var cycleId by remember { mutableStateOf(initial?.cycleId ?: cycles.firstOrNull()?.id ?: 1L) }
    var date by remember { mutableStateOf(initial?.harvestDate ?: todayDateString()) }
    var fishText by remember { mutableStateOf(initial?.fishCount?.toString() ?: "") }
    var weightText by remember { mutableStateOf(initial?.totalWeightKg?.toString() ?: "") }
    var priceText by remember { mutableStateOf(initial?.pricePerKg?.toString() ?: "") }
    var buyerName by remember { mutableStateOf(initial?.buyerName ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    val autoValue = (weightText.toDoubleOrNull() ?: 0.0) * (priceText.toDoubleOrNull() ?: 0.0)

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(if (initial == null) "Catat Hasil Panen" else "Edit Hasil Panen", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CyclePicker(cycles, cycleId) { cycleId = it }
                OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Tanggal Panen") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fishText,
                        onValueChange = { fishText = it },
                        label = { Text("Jumlah Ikan") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = weightText,
                        onValueChange = { weightText = it },
                        label = { Text("Total Berat (kg)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it },
                    label = { Text("Harga per kg (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Total Nilai Panen Otomatis: ${formatRupiah(autoValue)}", fontWeight = FontWeight.Bold, color = NilaGreenSecondary)
                OutlinedTextField(value = buyerName, onValueChange = { buyerName = it }, label = { Text("Pembeli / Pengepul (Opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Keterangan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(enabled = !isSubmitting, onClick = {
                val cycleValid = cycles.any { it.id == cycleId }
                if (!cycleValid) {
                    Toast.makeText(context, "Belum ada siklus aktif yang siap dipanen", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                val fish = fishText.toIntOrNull()
                val w = weightText.toDoubleOrNull()
                val p = priceText.toDoubleOrNull()
                val validDate = Regex("""^\d{4}-\d{2}-\d{2}$""").matches(date.trim())
                if (!validDate || fish == null || fish <= 0 || w == null || w <= 0 || p == null || p <= 0) {
                    Toast.makeText(context, "Isi tanggal YYYY-MM-DD, jumlah ikan (>0), berat (>0 kg), dan harga/kg (>0)", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                onSubmit(HarvestRequest(cycleId, date.trim(), fish, w, p, buyerName.trim().ifBlank { null }, notes.trim().ifBlank { null }))
            }) {
                if (isSubmitting) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(if (isSubmitting) "Menyimpan..." else "Simpan")
            }
        },
        dismissButton = { TextButton(enabled = !isSubmitting, onClick = onDismiss) { Text("Batal") } }
    )
}
