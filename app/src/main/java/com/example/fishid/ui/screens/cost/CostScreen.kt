package com.example.fishid.ui.screens.cost

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.fishid.data.model.CycleDto
import com.example.fishid.data.model.ProductionCostDto
import com.example.fishid.data.model.ProductionCostRequest
import com.example.fishid.ui.components.*
import com.example.fishid.ui.state.UiState
import com.example.fishid.ui.theme.NilaBlueContainer
import com.example.fishid.ui.theme.NilaGreenSecondary

@Composable
fun CostScreen(
    viewModel: CostViewModel,
    showHeader: Boolean = true,
    openAddTrigger: Int = 0
) {
    val context = LocalContext.current
    val costsState = viewModel.costsState
    val actionState = viewModel.actionState
    var showFormDialog by remember { mutableStateOf(false) }
    var editingCost by remember { mutableStateOf<ProductionCostDto?>(null) }
    var deletingCost by remember { mutableStateOf<ProductionCostDto?>(null) }

    LaunchedEffect(openAddTrigger) {
        if (openAddTrigger > 0) {
            editingCost = null
            showFormDialog = true
        }
    }

    LaunchedEffect(actionState) {
        when (actionState) {
            is UiState.Success -> {
                Toast.makeText(context, actionState.data, Toast.LENGTH_SHORT).show()
                showFormDialog = false
                editingCost = null
                deletingCost = null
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
                    editingCost = null
                    showFormDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Catat Biaya")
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
                    title = "Biaya Produksi",
                    subtitle = "Benih, pakan, obat, bahan pendukung & operasional",
                    icon = Icons.Rounded.AccountBalanceWallet
                )
            }

            if (viewModel.isRefreshing && costsState is UiState.Success) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = NilaGreenSecondary,
                    trackColor = NilaBlueContainer.copy(alpha = 0.45f)
                )
            }

            ScopeFilterBar(
                filter = viewModel.filter,
                locations = viewModel.locations,
                ponds = viewModel.ponds,
                cycles = viewModel.cycles,
                onFilterChange = viewModel::updateFilter,
                showSearch = true,
                searchPlaceholder = "Cari nama barang atau keterangan...",
                showCategoryFilter = true,
                showDateRange = true
            )

            when (costsState) {
                is UiState.Loading -> LoadingCenter("Memuat catatan biaya...")
                is UiState.Error -> ErrorStateCard(
                    message = costsState.message,
                    onRetry = { viewModel.refresh() }
                )
                is UiState.Success -> {
                    val items = costsState.data
                    val totalSum = items.sumOf { it.totalAmount }
                    if (items.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Belum ada catatan biaya sesuai filter.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item {
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Total Pengeluaran (${items.size} item)", fontWeight = FontWeight.Medium)
                                        Text(
                                            formatRupiah(totalSum),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            items(items, key = { it.id }) { cost ->
                                CostCard(
                                    cost = cost,
                                    onEdit = {
                                        editingCost = cost
                                        showFormDialog = true
                                    },
                                    onDelete = { deletingCost = cost }
                                )
                            }
                        }
                    }
                }
                UiState.Idle -> Unit
            }
        }
    }

    if (deletingCost != null) {
        val target = deletingCost!!
        AlertDialog(
            onDismissRequest = { if (actionState !is UiState.Loading) deletingCost = null },
            title = { Text("Hapus Pengeluaran?", fontWeight = FontWeight.Bold) },
            text = { Text("Biaya \"${target.itemName}\" sebesar ${formatRupiah(target.totalAmount)} akan dihapus.") },
            confirmButton = {
                Button(
                    enabled = actionState !is UiState.Loading,
                    onClick = { viewModel.deleteCost(target) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(enabled = actionState !is UiState.Loading, onClick = { deletingCost = null }) { Text("Batal") }
            }
        )
    }

    if (showFormDialog) {
        CostFormDialog(
            initial = editingCost,
            cycles = viewModel.cycles,
            isSubmitting = actionState is UiState.Loading,
            onDismiss = {
                showFormDialog = false
                editingCost = null
            },
            onSubmit = { viewModel.saveCost(editingCost?.id, it, editingCost?.version ?: 1) }
        )
    }
}

@Composable
private fun CostCard(
    cost: ProductionCostDto,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusBadge(
                        text = costCategoryLabel(cost.category),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (cost.isPendingSync) {
                        StatusBadge(
                            text = "Belum Sinkron",
                            containerColor = Color(0xFFFEF3C7),
                            contentColor = Color(0xFF92400E)
                        )
                    }
                }
                Text(
                    text = cost.costDate,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(cost.itemName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                text = "${cost.locationName ?: "-"} • ${cost.pondName ?: "-"} (${cost.cycleCode ?: "#${cost.cycleId}"})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${formatNumber(cost.quantity)} ${cost.unit} × ${formatRupiah(cost.unitPrice)}",
                style = MaterialTheme.typography.bodySmall
            )
            if (!cost.notes.isNullOrBlank()) {
                Text(
                    text = cost.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatRupiah(cost.totalAmount),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold
                )
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit biaya", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Hapus biaya", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun CostFormDialog(
    initial: ProductionCostDto?,
    cycles: List<CycleDto>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (ProductionCostRequest) -> Unit
) {
    val context = LocalContext.current
    var selectedCycleId by remember { mutableStateOf(initial?.cycleId ?: cycles.firstOrNull()?.id ?: 1L) }
    var category by remember { mutableStateOf(initial?.category ?: "pakan") }
    var itemName by remember { mutableStateOf(initial?.itemName ?: "") }
    var quantityText by remember { mutableStateOf(initial?.quantity?.toString() ?: "1") }
    var unit by remember { mutableStateOf(initial?.unit ?: "kg") }
    var unitPriceText by remember { mutableStateOf(initial?.unitPrice?.toString() ?: "") }
    var costDate by remember { mutableStateOf(initial?.costDate ?: todayDateString()) }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }

    val autoTotal = (quantityText.toDoubleOrNull() ?: 0.0) * (unitPriceText.toDoubleOrNull() ?: 0.0)

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(if (initial == null) "Catat Biaya Produksi" else "Edit Biaya Produksi", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cycles.isNotEmpty()) {
                    SimpleDropdownSelector(
                        label = "Lokasi / Kolam / Siklus",
                        selectedText = cycles.find { it.id == selectedCycleId }?.let { "${it.cycleCode} (${it.pondName ?: ""})" } ?: "Pilih Siklus",
                        options = cycles.map { it.id to "${it.cycleCode} - ${it.pondName ?: ""}" },
                        onSelect = { selectedCycleId = it }
                    )
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ALL_COST_CATEGORIES.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(costCategoryLabel(cat)) }
                        )
                    }
                }

                OutlinedTextField(
                    value = itemName,
                    onValueChange = { itemName = it },
                    label = { Text("Nama Barang / Pengeluaran") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = { Text("Jumlah") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("Satuan") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = unitPriceText,
                    onValueChange = { unitPriceText = it },
                    label = { Text("Harga Satuan (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Total Otomatis:", style = MaterialTheme.typography.bodySmall)
                        Text(formatRupiah(autoTotal), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }

                OutlinedTextField(
                    value = costDate,
                    onValueChange = { costDate = it },
                    label = { Text("Tanggal (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Keterangan (Opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                onClick = {
                    val cycleValid = cycles.any { it.id == selectedCycleId }
                    if (!cycleValid) {
                        Toast.makeText(context, "Buat siklus budidaya terlebih dahulu", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val qty = quantityText.toDoubleOrNull()
                    val price = unitPriceText.toDoubleOrNull()
                    val validDate = Regex("""^\d{4}-\d{2}-\d{2}$""").matches(costDate.trim())
                    if (itemName.trim().length < 2 || !validDate || qty == null || qty <= 0 || price == null || price <= 0) {
                        Toast.makeText(context, "Lengkapi nama (>=2 karakter), tanggal YYYY-MM-DD, jumlah (>0), dan harga (>0)", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    onSubmit(
                        ProductionCostRequest(
                            cycleId = selectedCycleId,
                            costDate = costDate.trim(),
                            category = category,
                            itemName = itemName.trim(),
                            quantity = qty,
                            unit = unit.ifBlank { "unit" },
                            unitPrice = price,
                            notes = notes.trim().ifBlank { null },
                            clientUuid = if (initial != null && initial.id < 0) initial.clientUuid else null
                        )
                    )
                }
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
