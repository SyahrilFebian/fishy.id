package com.example.fishid.ui.screens.farm

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.fishid.data.model.*
import com.example.fishid.data.sync.SyncStatusUi
import com.example.fishid.ui.components.*
import com.example.fishid.ui.state.UiState
import com.example.fishid.ui.theme.NilaBlueContainer
import com.example.fishid.ui.theme.NilaBluePrimary
import com.example.fishid.ui.theme.NilaGreenDarkVariant
import com.example.fishid.ui.theme.NilaGreenSecondary
import com.example.fishid.ui.theme.NilaOutline
import com.example.fishid.ui.theme.NilaTealTertiary

enum class FarmSubTab(val label: String) {
    LOCATIONS("Lokasi"),
    PONDS("Kolam"),
    CYCLES("Siklus"),
    COMPARE("Bandingkan")
}

@Composable
fun FarmManagementScreen(
    viewModel: FarmViewModel,
    subTab: FarmSubTab = FarmSubTab.PONDS,
    onSelectSubTab: (FarmSubTab) -> Unit = {},
    subscription: SubscriptionSummaryDto? = null,
    syncStatus: SyncStatusUi? = null,
    onSyncNow: () -> Unit = {},
    onResolveConflicts: () -> Unit = {},
    onOpenSubscription: () -> Unit = {}
) {
    val context = LocalContext.current

    var showLocDialog by remember { mutableStateOf(false) }
    var editingLoc by remember { mutableStateOf<LocationDto?>(null) }
    var deletingLoc by remember { mutableStateOf<LocationDto?>(null) }
    var detailLocId by remember { mutableStateOf<Long?>(null) }
    val activeDetailLoc = detailLocId?.let { id ->
        val list = (viewModel.locationsState as? UiState.Success)?.data
        list?.find { it.id == id } ?: viewModel.locations.find { it.id == id }
    }

    var showPondDialog by remember { mutableStateOf(false) }
    var editingPond by remember { mutableStateOf<PondDto?>(null) }
    var deletingPond by remember { mutableStateOf<PondDto?>(null) }
    var detailPondId by remember { mutableStateOf<Long?>(null) }
    val activeDetailPond = detailPondId?.let { id ->
        val list = (viewModel.pondsState as? UiState.Success)?.data
        list?.find { it.id == id } ?: viewModel.ponds.find { it.id == id }
    }

    var showCycleDialog by remember { mutableStateOf(false) }
    var editingCycle by remember { mutableStateOf<CycleDto?>(null) }
    var deletingCycle by remember { mutableStateOf<CycleDto?>(null) }
    var detailCycleId by remember { mutableStateOf<Long?>(null) }
    val activeDetailCycle = detailCycleId?.let { id ->
        val list = (viewModel.cyclesState as? UiState.Success)?.data
        list?.find { it.id == id } ?: viewModel.cycles.find { it.id == id }
    }

    val actionState = viewModel.actionState
    LaunchedEffect(viewModel, subTab) {
        viewModel.refreshIfNeeded(subTab)
    }

    LaunchedEffect(actionState) {
        when (actionState) {
            is UiState.Success -> {
                Toast.makeText(context, actionState.data, Toast.LENGTH_SHORT).show()
                showLocDialog = false
                showPondDialog = false
                showCycleDialog = false
                editingLoc = null
                editingPond = null
                editingCycle = null
                deletingLoc = null
                deletingPond = null
                deletingCycle = null
                viewModel.clearActionState()
            }
            is UiState.Error -> {
                Toast.makeText(context, actionState.message, Toast.LENGTH_LONG).show()
                viewModel.clearActionState()
            }
            else -> Unit
        }
    }

    BackHandler(enabled = activeDetailLoc != null || activeDetailPond != null || activeDetailCycle != null) {
        detailLocId = null
        detailPondId = null
        detailCycleId = null
    }

    if (activeDetailLoc != null) {
        val locationPonds = viewModel.ponds.filter { it.locationId == activeDetailLoc.id }
        LocationDetailScreen(
            location = activeDetailLoc,
            locationPonds = locationPonds,
            onBack = { detailLocId = null },
            onEdit = {
                editingLoc = activeDetailLoc
                showLocDialog = true
            },
            onViewPonds = {
                viewModel.onLocationFilter(activeDetailLoc.id)
                detailLocId = null
                onSelectSubTab(FarmSubTab.PONDS)
            }
        )
    } else if (activeDetailPond != null) {
        val pondCycle = viewModel.cycles.firstOrNull { it.pondId == activeDetailPond.id && it.status == "aktif" }
            ?: viewModel.cycles.firstOrNull { it.pondId == activeDetailPond.id }
        PondDetailScreen(
            pond = activeDetailPond,
            latestCycle = pondCycle,
            onBack = { detailPondId = null },
            onEdit = {
                editingPond = activeDetailPond
                showPondDialog = true
            },
            onViewCycles = {
                detailPondId = null
                onSelectSubTab(FarmSubTab.CYCLES)
            }
        )
    } else if (activeDetailCycle != null) {
        val cyclePond = viewModel.ponds.find { it.id == activeDetailCycle.pondId }
        CycleDetailScreen(
            cycle = activeDetailCycle,
            pond = cyclePond,
            onBack = { detailCycleId = null },
            onEdit = {
                editingCycle = activeDetailCycle
                showCycleDialog = true
            }
        )
    } else {
        Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (subTab != FarmSubTab.COMPARE) {
                FloatingActionButton(
                    onClick = {
                        when (subTab) {
                            FarmSubTab.LOCATIONS -> {
                                editingLoc = null
                                showLocDialog = true
                            }
                            FarmSubTab.PONDS -> {
                                editingPond = null
                                showPondDialog = true
                            }
                            FarmSubTab.CYCLES -> {
                                editingCycle = null
                                viewModel.clearFormError()
                                showCycleDialog = true
                            }
                            FarmSubTab.COMPARE -> Unit
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = Color.White
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Tambah Data")
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            NilaCleanHeader(
                title = "Lokasi, Kolam & Siklus",
                subtitle = "Kelola unit budidaya & bandingkan performa antarsiklus",
                icon = Icons.Rounded.Water,
                accentColor = NilaBluePrimary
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

            if (syncStatus != null) {
                SyncStatusBanner(
                    syncStatus = syncStatus,
                    onSyncNow = onSyncNow,
                    onResolveConflicts = onResolveConflicts
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FarmSubTab.entries.forEach { tab ->
                    FilterChip(
                        selected = subTab == tab,
                        onClick = { onSelectSubTab(tab) },
                        label = { Text(tab.label) }
                    )
                }
            }

            if (subTab != FarmSubTab.COMPARE) {
                OutlinedTextField(
                    value = viewModel.searchQuery,
                    onValueChange = viewModel::onSearchChange,
                    placeholder = { Text("Cari nama atau kode...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            when (subTab) {
                FarmSubTab.LOCATIONS -> LocationsTab(
                    state = viewModel.locationsState,
                    onRetry = { viewModel.loadLocations() },
                    onDetail = { detailLocId = it.id },
                    onEdit = {
                        editingLoc = it
                        showLocDialog = true
                    },
                    onDelete = { deletingLoc = it }
                )

                FarmSubTab.PONDS -> PondsTab(
                    state = viewModel.pondsState,
                    locations = viewModel.locations,
                    selectedLocationId = viewModel.filterLocationId,
                    subscription = subscription,
                    onOpenSubscription = onOpenSubscription,
                    onSelectLocation = viewModel::onLocationFilter,
                    onRetry = { viewModel.loadPonds() },
                    onDetail = { detailPondId = it.id },
                    onEdit = {
                        editingPond = it
                        showPondDialog = true
                    },
                    onDelete = { deletingPond = it }
                )

                FarmSubTab.CYCLES -> CyclesTab(
                    state = viewModel.cyclesState,
                    selectedStatus = viewModel.filterCycleStatus,
                    isBusy = actionState is UiState.Loading,
                    onSelectStatus = viewModel::onCycleStatusFilter,
                    onRetry = { viewModel.loadCycles() },
                    onDetail = { detailCycleId = it.id },
                    onToggleStatus = { viewModel.toggleCycleStatus(it) },
                    onEdit = {
                        editingCycle = it
                        viewModel.clearFormError()
                        showCycleDialog = true
                    },
                    onDelete = { deletingCycle = it }
                )

                FarmSubTab.COMPARE -> CompareCyclesTab(
                    cycles = viewModel.cycles,
                    selectedIds = viewModel.selectedCompareIds,
                    state = viewModel.comparisonState,
                    isUpdating = viewModel.isComparisonRefreshing,
                    onToggleCycle = viewModel::toggleCompareCycle,
                    onRetry = { viewModel.loadComparisons() }
                )
            }
        }
        }
    }

    if (showLocDialog) {
        LocationFormDialog(
            initial = editingLoc,
            isSubmitting = actionState is UiState.Loading,
            onDismiss = { showLocDialog = false },
            onSubmit = { viewModel.saveLocation(editingLoc?.id, it) }
        )
    }

    if (showPondDialog) {
        PondFormDialog(
            initial = editingPond,
            locations = viewModel.locations,
            isSubmitting = actionState is UiState.Loading,
            onDismiss = { showPondDialog = false },
            onSubmit = { viewModel.savePond(editingPond?.id, it) }
        )
    }

    if (showCycleDialog) {
        CycleFormDialog(
            initial = editingCycle,
            ponds = viewModel.ponds,
            isSubmitting = actionState is UiState.Loading,
            formError = viewModel.formErrorMessage,
            onClearFormError = { viewModel.clearFormError() },
            onDismiss = {
                viewModel.clearFormError()
                showCycleDialog = false
            },
            onSubmit = { viewModel.saveCycle(editingCycle?.id, it) }
        )
    }

    if (deletingLoc != null) {
        val target = deletingLoc!!
        AlertDialog(
            onDismissRequest = { if (actionState !is UiState.Loading) deletingLoc = null },
            title = { Text("Hapus Lokasi?", fontWeight = FontWeight.Bold) },
            text = { Text("Yakin ingin menghapus lokasi \"${target.name}\"?") },
            confirmButton = {
                Button(
                    enabled = actionState !is UiState.Loading,
                    onClick = { viewModel.deleteLocation(target) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(enabled = actionState !is UiState.Loading, onClick = { deletingLoc = null }) { Text("Batal") }
            }
        )
    }

    if (deletingPond != null) {
        val target = deletingPond!!
        AlertDialog(
            onDismissRequest = { if (actionState !is UiState.Loading) deletingPond = null },
            title = { Text("Hapus Kolam?", fontWeight = FontWeight.Bold) },
            text = { Text("Yakin ingin menghapus kolam \"${target.name}\"?") },
            confirmButton = {
                Button(
                    enabled = actionState !is UiState.Loading,
                    onClick = { viewModel.deletePond(target) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(enabled = actionState !is UiState.Loading, onClick = { deletingPond = null }) { Text("Batal") }
            }
        )
    }

    if (deletingCycle != null) {
        val target = deletingCycle!!
        AlertDialog(
            onDismissRequest = { if (actionState !is UiState.Loading) deletingCycle = null },
            title = { Text("Hapus Siklus?", fontWeight = FontWeight.Bold) },
            text = { Text("Yakin ingin menghapus siklus \"${target.cycleCode}\"?") },
            confirmButton = {
                Button(
                    enabled = actionState !is UiState.Loading,
                    onClick = { viewModel.deleteCycle(target) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(enabled = actionState !is UiState.Loading, onClick = { deletingCycle = null }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun LocationsTab(
    state: UiState<List<LocationDto>>,
    onRetry: () -> Unit,
    onDetail: (LocationDto) -> Unit,
    onEdit: (LocationDto) -> Unit,
    onDelete: (LocationDto) -> Unit
) {
    when (state) {
        is UiState.Loading -> LoadingCenter("Memuat lokasi budidaya...")
        is UiState.Error -> ErrorStateCard(state.message, onRetry)
        is UiState.Success -> {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.data, key = { it.id }) { loc ->
                    Card(
                        onClick = { onDetail(loc) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(loc.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                StatusBadge(
                                    text = "${loc.pondCount} Kolam",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            if (!loc.address.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(loc.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (!loc.description.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(loc.description, style = MaterialTheme.typography.bodySmall)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { onDetail(loc) }) { Text("Detail") }
                                TextButton(onClick = { onEdit(loc) }) { Text("Edit") }
                                TextButton(
                                    onClick = { onDelete(loc) },
                                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                ) { Text("Hapus") }
                            }
                        }
                    }
                }
            }
        }
        UiState.Idle -> Unit
    }
}

@Composable
private fun PondsTab(
    state: UiState<List<PondDto>>,
    locations: List<LocationDto>,
    selectedLocationId: Long?,
    subscription: SubscriptionSummaryDto?,
    onOpenSubscription: () -> Unit,
    onSelectLocation: (Long?) -> Unit,
    onRetry: () -> Unit,
    onDetail: (PondDto) -> Unit,
    onEdit: (PondDto) -> Unit,
    onDelete: (PondDto) -> Unit
) {
    Column {
        if (subscription != null && subscription.maxPonds != null) {
            val reachedLimit = subscription.pondsUsed >= subscription.maxPonds
            NilaCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                containerColor = if (reachedLimit) Color(0xFFFEF3C7) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (reachedLimit) {
                            "Batas Kolam Paket Free (${subscription.pondsUsed}/${subscription.maxPonds}) tercapai"
                        } else {
                            "Kuota Kolam Paket Free: ${subscription.pondsUsed}/${subscription.maxPonds}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onOpenSubscription, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Upgrade", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (locations.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedLocationId == null,
                    onClick = { onSelectLocation(null) },
                    label = { Text("Semua Lokasi") }
                )
                locations.forEach { loc ->
                    FilterChip(
                        selected = selectedLocationId == loc.id,
                        onClick = { onSelectLocation(loc.id) },
                        label = { Text(loc.name) }
                    )
                }
            }
        }

        when (state) {
            is UiState.Loading -> LoadingCenter("Memuat data kolam...")
            is UiState.Error -> ErrorStateCard(state.message, onRetry)
            is UiState.Success -> {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.data, key = { it.id }) { pond ->
                        Card(
                            onClick = { onDetail(pond) },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${pond.code} • ${pond.name}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = pond.locationName ?: "-",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    StatusBadge(
                                        text = pondStatusLabel(pond.status),
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "${pondTypeLabel(pond.pondType)} • ${formatNumber(pond.areaM2)} m² • Kapasitas ${pond.capacityFish} ekor",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = { onDetail(pond) }) { Text("Detail") }
                                    TextButton(onClick = { onEdit(pond) }) { Text("Edit") }
                                    TextButton(
                                        onClick = { onDelete(pond) },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                    ) { Text("Hapus") }
                                }
                            }
                        }
                    }
                }
            }
            UiState.Idle -> Unit
        }
    }
}

@Composable
private fun CyclesTab(
    state: UiState<List<CycleDto>>,
    selectedStatus: String?,
    isBusy: Boolean,
    onSelectStatus: (String?) -> Unit,
    onRetry: () -> Unit,
    onDetail: (CycleDto) -> Unit,
    onToggleStatus: (CycleDto) -> Unit,
    onEdit: (CycleDto) -> Unit,
    onDelete: (CycleDto) -> Unit
) {
    Column {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = selectedStatus == null, onClick = { onSelectStatus(null) }, label = { Text("Semua") })
            FilterChip(selected = selectedStatus == "persiapan", onClick = { onSelectStatus("persiapan") }, label = { Text("Persiapan") })
            FilterChip(selected = selectedStatus == "aktif", onClick = { onSelectStatus("aktif") }, label = { Text("Aktif") })
            FilterChip(selected = selectedStatus == "dipanen", onClick = { onSelectStatus("dipanen") }, label = { Text("Dipanen") })
            FilterChip(selected = selectedStatus == "ditutup", onClick = { onSelectStatus("ditutup") }, label = { Text("Ditutup") })
        }

        when (state) {
            is UiState.Loading -> LoadingCenter("Memuat siklus budidaya...")
            is UiState.Error -> ErrorStateCard(state.message, onRetry)
            is UiState.Success -> {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.data, key = { it.id }) { cycle ->
                        Card(
                            onClick = { onDetail(cycle) },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${cycle.cycleCode} • ${cycle.name.ifBlank { cycle.cycleCode }}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${cycle.pondName ?: "-"} (${cycle.locationName ?: "-"})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    StatusBadge(
                                        text = cycleStatusLabel(cycle.status),
                                        containerColor = if (cycle.status == "aktif") {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer
                                        },
                                        contentColor = if (cycle.status == "aktif") {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        }
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Mulai: ${cycle.startDate} • Benih: ${cycle.initialStockCount} ekor • Kondisi: ${cycle.pondCondition.orEmpty().ifBlank { "Baik" }}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Estimasi Panen: ${formatIndonesianDate(cycle.estimatedHarvestDate)} (Target ${cycle.targetHarvestAgeMonths} bln)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NilaGreenSecondary,
                                    fontWeight = FontWeight.Medium
                                )
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    if (cycle.status == "aktif" || cycle.status == "persiapan") {
                                        TextButton(enabled = !isBusy, onClick = { onToggleStatus(cycle) }) {
                                            Text("Tandai Ditutup")
                                        }
                                    }
                                    if (cycle.status != "dipanen" && cycle.status != "ditutup") {
                                        TextButton(enabled = !isBusy, onClick = { onEdit(cycle) }) { Text("Edit") }
                                    }
                                    TextButton(
                                        enabled = !isBusy,
                                        onClick = { onDelete(cycle) },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                    ) { Text("Hapus") }
                                }
                            }
                        }
                    }
                }
            }
            UiState.Idle -> Unit
        }
    }
}

@Composable
private fun CompareCyclesTab(
    cycles: List<CycleDto>,
    selectedIds: Set<Long>,
    state: UiState<List<CycleComparisonDto>>,
    isUpdating: Boolean,
    onToggleCycle: (Long) -> Unit,
    onRetry: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "compare_chip_header") {
            Text("Pilih Siklus untuk Dibandingkan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                cycles.forEach { cycle ->
                    key(cycle.id) {
                        FilterChip(
                            selected = selectedIds.contains(cycle.id),
                            onClick = { onToggleCycle(cycle.id) },
                            label = { Text("${cycle.cycleCode} (${cycle.pondName ?: ""})") }
                        )
                    }
                }
            }
            if (isUpdating && state is UiState.Success) {
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            }
        }

        when (state) {
            is UiState.Loading -> item(key = "compare_loading") { LoadingCenter("Membandingkan antarsiklus...") }
            is UiState.Error -> item(key = "compare_error") { ErrorStateCard(state.message, onRetry) }
            is UiState.Success -> {
                val list = state.data
                if (list.isEmpty()) {
                    item(key = "compare_empty") {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Text(
                                text = "Belum ada data siklus untuk dibandingkan.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    item(key = "compare_cost_revenue_chart") {
                        val costRevenueItems = remember(list) {
                            list.flatMap {
                                listOf(
                                    BarDatum("${it.cycleCode} (Biaya)", it.totalCost, formatRupiah(it.totalCost), NilaBluePrimary),
                                    BarDatum("${it.cycleCode} (Omzet)", it.totalRevenue, formatRupiah(it.totalRevenue), NilaGreenSecondary)
                                )
                            }
                        }
                        NilaBarChartCard(
                            title = "Perbandingan Biaya vs Pendapatan",
                            subtitle = "Nominal biaya produksi dan pendapatan per siklus",
                            items = costRevenueItems
                        )
                    }
                    item(key = "compare_harvest_feed_chart") {
                        val harvestFeedItems = remember(list) {
                            list.map {
                                BarDatum(
                                    label = "${it.cycleCode} • Pakan ${formatNumber(it.totalFeedKg)} kg",
                                    value = it.totalHarvestKg,
                                    formattedValue = "${formatNumber(it.totalHarvestKg)} kg",
                                    color = NilaTealTertiary
                                )
                            }
                        }
                        NilaBarChartCard(
                            title = "Perbandingan Panen & Pakan",
                            subtitle = "Total panen (kg) per siklus",
                            items = harvestFeedItems
                        )
                    }
                    item(key = "compare_side_by_side_cards") {
                        when {
                            list.size == 1 -> {
                                CycleCompareCard(
                                    c = list.first(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            list.size == 2 -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    list.forEach { c ->
                                        key(c.cycleId) {
                                            CycleCompareCard(
                                                c = c,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                            )
                                        }
                                    }
                                }
                            }
                            else -> {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Geser ke samping untuk membandingkan semua siklus",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .height(IntrinsicSize.Max),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        list.forEach { c ->
                                            key(c.cycleId) {
                                                CycleCompareCard(
                                                    c = c,
                                                    modifier = Modifier
                                                        .width(176.dp)
                                                        .fillMaxHeight()
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            UiState.Idle -> Unit
        }
    }
}

@Composable
private fun CycleCompareCard(
    c: CycleComparisonDto,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = c.cycleCode,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = c.pondName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
            CompareMetricRow(label = "Biaya", value = formatRupiah(c.totalCost))
            CompareMetricRow(label = "Pakan", value = "${formatNumber(c.totalFeedKg)} kg")
            CompareMetricRow(label = "Panen", value = "${formatNumber(c.totalHarvestKg)} kg")
            CompareMetricRow(label = "HPP/kg", value = c.hppPerKg?.let { formatRupiah(it) } ?: "-")
            CompareMetricRow(label = "Omzet", value = formatRupiah(c.totalRevenue))
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
            CompareMetricRow(
                label = "Laba",
                value = formatRupiah(c.estimatedProfit),
                valueColor = if (c.estimatedProfit >= 0) NilaGreenSecondary else MaterialTheme.colorScheme.error,
                boldValue = true
            )
        }
    }
}

@Composable
private fun CompareMetricRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    boldValue: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (boldValue) FontWeight.Bold else FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LocationFormDialog(
    initial: LocationDto?,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (LocationRequest) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var address by remember { mutableStateOf(initial?.address ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(if (initial == null) "Tambah Lokasi" else "Edit Lokasi", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Lokasi") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Alamat") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Deskripsi") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                onClick = {
                    if (name.trim().length < 2) {
                        Toast.makeText(context, "Nama lokasi wajib diisi", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    onSubmit(LocationRequest(name.trim(), address.trim().ifBlank { null }, description.trim().ifBlank { null }))
                }
            ) {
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
private fun PondFormDialog(
    initial: PondDto?,
    locations: List<LocationDto>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (PondRequest) -> Unit
) {
    val context = LocalContext.current
    var selectedLocationId by remember { mutableStateOf(initial?.locationId ?: locations.firstOrNull()?.id ?: 1L) }
    var code by remember { mutableStateOf(initial?.code ?: "") }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var pondType by remember { mutableStateOf(initial?.pondType ?: "terpal") }
    var areaText by remember { mutableStateOf(initial?.areaM2?.toString() ?: "") }
    var capacityText by remember { mutableStateOf(initial?.capacityFish?.toString() ?: "") }
    var status by remember { mutableStateOf(initial?.status ?: "kosong") }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(if (initial == null) "Tambah Kolam" else "Edit Kolam", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (locations.isNotEmpty()) {
                    SimpleDropdownSelector(
                        label = "Lokasi Budidaya",
                        selectedText = locations.find { it.id == selectedLocationId }?.name ?: "Pilih Lokasi",
                        options = locations.map { it.id to it.name },
                        onSelect = { selectedLocationId = it }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Kode") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Kolam") }, singleLine = true, modifier = Modifier.weight(2f))
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("terpal", "bioflok", "beton", "tanah").forEach { t ->
                        FilterChip(selected = pondType == t, onClick = { pondType = t }, label = { Text(pondTypeLabel(t)) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = areaText,
                        onValueChange = { areaText = it },
                        label = { Text("Ukuran (m²)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = capacityText,
                        onValueChange = { capacityText = it },
                        label = { Text("Kapasitas") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("kosong", "aktif", "perawatan").forEach { st ->
                        FilterChip(selected = status == st, onClick = { status = st }, label = { Text(pondStatusLabel(st)) })
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                onClick = {
                    val locValid = locations.any { it.id == selectedLocationId }
                    if (!locValid) {
                        Toast.makeText(context, "Buat lokasi budidaya terlebih dahulu", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val area = areaText.toDoubleOrNull()
                    val cap = capacityText.toIntOrNull()
                    if (code.trim().length < 2 || name.trim().length < 2 || area == null || area <= 0 || cap == null || cap < 0) {
                        Toast.makeText(context, "Lengkapi kode (>=2 karakter), nama kolam, ukuran (>0), dan kapasitas valid", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    onSubmit(PondRequest(selectedLocationId, code.trim(), name.trim(), pondType, area, cap, status))
                }
            ) {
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
private fun CycleFormDialog(
    initial: CycleDto?,
    ponds: List<PondDto>,
    isSubmitting: Boolean,
    formError: String? = null,
    onClearFormError: () -> Unit = {},
    onDismiss: () -> Unit,
    onSubmit: (CycleRequest) -> Unit
) {
    val context = LocalContext.current
    var selectedPondId by remember { mutableStateOf(initial?.pondId ?: ponds.firstOrNull()?.id ?: 0L) }
    var cycleCode by remember { mutableStateOf(initial?.cycleCode ?: "") }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var fishType by remember { mutableStateOf(initial?.fishType ?: "Ikan Nila") }
    var startDate by remember { mutableStateOf(initial?.startDate ?: todayDateString()) }
    var stockText by remember { mutableStateOf(initial?.initialStockCount?.toString() ?: "") }
    var weightText by remember { mutableStateOf(initial?.initialSeedWeightKg?.toString() ?: "0") }
    var pondCondition by remember { mutableStateOf(initial?.pondCondition.orEmpty().ifBlank { "Baik, Air Siap Tebar" }) }
    var targetAgeMonthsText by remember { mutableStateOf((initial?.targetHarvestAgeMonths ?: 4).toString()) }
    var status by remember { mutableStateOf(initial?.status ?: "aktif") }

    LaunchedEffect(ponds) {
        if (selectedPondId <= 0L && ponds.isNotEmpty()) {
            selectedPondId = ponds.first().id
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(if (initial == null) "Buat Siklus Baru" else "Edit Siklus", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!formError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = formError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                if (ponds.isNotEmpty()) {
                    SimpleDropdownSelector(
                        label = "Kolam",
                        selectedText = ponds.find { it.id == selectedPondId }?.let { "${it.code} - ${it.name}" } ?: "Pilih Kolam",
                        options = ponds.map { it.id to "${it.code} - ${it.name}" },
                        onSelect = {
                            selectedPondId = it
                            onClearFormError()
                        }
                    )
                }
                OutlinedTextField(value = cycleCode, onValueChange = { cycleCode = it; onClearFormError() }, label = { Text("Kode Siklus") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = name, onValueChange = { name = it; onClearFormError() }, label = { Text("Nama Siklus") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = fishType, onValueChange = { fishType = it; onClearFormError() }, label = { Text("Jenis Ikan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startDate,
                        onValueChange = { startDate = it; onClearFormError() },
                        label = { Text("Tgl Mulai") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                    OutlinedTextField(
                        value = targetAgeMonthsText,
                        onValueChange = { targetAgeMonthsText = it; onClearFormError() },
                        label = { Text("Target Panen (bln)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = stockText,
                        onValueChange = { stockText = it; onClearFormError() },
                        label = { Text("Benih Awal (ekor)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = weightText,
                        onValueChange = { weightText = it; onClearFormError() },
                        label = { Text("Berat Awal (kg)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = pondCondition,
                    onValueChange = { pondCondition = it; onClearFormError() },
                    label = { Text("Kondisi Kolam") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (initial?.status != "dipanen") {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("persiapan", "aktif", "ditutup").forEach { st ->
                            FilterChip(selected = status == st, onClick = { status = st; onClearFormError() }, label = { Text(cycleStatusLabel(st)) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                onClick = {
                    val pondValid = ponds.any { it.id == selectedPondId }
                    if (!pondValid) {
                        Toast.makeText(context, "Tambahkan kolam terlebih dahulu sebelum membuat siklus", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val trimmedCode = cycleCode.trim()
                    val trimmedName = name.trim()
                    val trimmedFish = fishType.trim()
                    val stock = stockText.toIntOrNull()
                    val weight = weightText.toDoubleOrNull() ?: 0.0
                    val targetAgeMonths = targetAgeMonthsText.toIntOrNull()
                    val validDate = Regex("""^\d{4}-\d{2}-\d{2}$""").matches(startDate.trim())
                    if (trimmedCode.length !in 2..50 ||
                        trimmedName.length !in 2..120 ||
                        trimmedFish.length > 80 ||
                        !validDate ||
                        stock == null ||
                        stock <= 0 ||
                        weight < 0 ||
                        targetAgeMonths == null ||
                        targetAgeMonths !in 1..36
                    ) {
                        Toast.makeText(context, "Lengkapi kode (2-50), nama (2-120), tanggal YYYY-MM-DD, benih (>0), dan target (1-36 bln)", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    onSubmit(
                        CycleRequest(
                            pondId = selectedPondId,
                            cycleCode = trimmedCode,
                            name = trimmedName,
                            fishType = trimmedFish.ifBlank { null },
                            startDate = startDate.trim(),
                            initialStockCount = stock,
                            initialSeedWeightKg = weight,
                            targetHarvestAgeMonths = targetAgeMonths,
                            pondCondition = pondCondition.trim().ifBlank { "Baik" },
                            status = status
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
        dismissButton = { TextButton(enabled = !isSubmitting, onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun LocationDetailScreen(
    location: LocationDto,
    locationPonds: List<PondDto>,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onViewPonds: () -> Unit
) {
    val totalAreaM2 = locationPonds.sumOf { it.areaM2 }
    val totalCapacity = locationPonds.sumOf { it.capacityFish }
    val pondTypesSummary = locationPonds
        .map { pondTypeLabel(it.pondType) }
        .distinct()
        .joinToString(", ")
        .ifBlank { "-" }

    FarmDetailScreenShell(
        screenTitle = "Detail Lokasi",
        cardTitle = location.name,
        leftMetricLabel = "Jumlah Kolam",
        leftMetricValue = "${location.pondCount} Kolam",
        rightMetricLabel = "Luas Total Kolam",
        rightMetricValue = "${formatNumber(totalAreaM2)} m²",
        rows = listOf(
            "Siklus Aktif" to "${location.activeCycleCount} Siklus",
            "Total Kapasitas" to "${formatInt(totalCapacity)} Ekor",
            "Jenis Kolam" to pondTypesSummary,
            "Alamat" to (location.address?.ifBlank { "-" } ?: "-"),
            "Deskripsi" to (location.description?.ifBlank { "-" } ?: "-")
        ),
        actionLabel = "Lihat Daftar Kolam",
        onBack = onBack,
        onEdit = onEdit,
        onAction = onViewPonds
    )
}

@Composable
private fun PondDetailScreen(
    pond: PondDto,
    latestCycle: CycleDto?,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onViewCycles: () -> Unit
) {
    val ageDays = latestCycle?.let { daysSinceDate(it.startDate) }
    FarmDetailScreenShell(
        screenTitle = "Detail Kolam",
        cardTitle = pond.name,
        leftMetricLabel = "Umur Budidaya",
        leftMetricValue = ageDays?.let { "$it Hari" } ?: "Belum Tebar",
        rightMetricLabel = "Luas Kolam",
        rightMetricValue = "${formatNumber(pond.areaM2)} m²",
        rows = listOf(
            "Tanggal Tebar" to formatIndonesianDate(latestCycle?.startDate),
            "Jenis Kolam" to pondTypeLabel(pond.pondType),
            "Jumlah Benih" to (latestCycle?.let { "${formatInt(it.initialStockCount)} Ekor" }
                ?: "${formatInt(pond.capacityFish)} Ekor (Kapasitas)"),
            "Lokasi" to (pond.locationName ?: "-"),
            "Status Kolam" to pondStatusLabel(pond.status)
        ),
        actionLabel = "Lihat Siklus Kolam",
        onBack = onBack,
        onEdit = onEdit,
        onAction = onViewCycles
    )
}

@Composable
private fun CycleDetailScreen(
    cycle: CycleDto,
    pond: PondDto?,
    onBack: () -> Unit,
    onEdit: () -> Unit
) {
    val ageDays = daysSinceDate(cycle.startDate)
    FarmDetailScreenShell(
        screenTitle = "Detail Siklus",
        cardTitle = cycle.name.ifBlank { cycle.cycleCode },
        leftMetricLabel = "Umur Budidaya",
        leftMetricValue = ageDays?.let { "$it Hari" } ?: "-",
        rightMetricLabel = "Luas Kolam",
        rightMetricValue = pond?.let { "${formatNumber(it.areaM2)} m²" } ?: "-",
        rows = listOf(
            "Jenis Ikan" to (cycle.fishType?.ifBlank { "-" } ?: "-"),
            "Tanggal Tebar" to formatIndonesianDate(cycle.startDate),
            "Target Umur Panen" to "${cycle.targetHarvestAgeMonths} Bulan",
            "Estimasi Panen" to formatIndonesianDate(cycle.estimatedHarvestDate),
            "Jenis Kolam" to (pond?.let { pondTypeLabel(it.pondType) } ?: "-"),
            "Jumlah Benih" to "${formatInt(cycle.initialStockCount)} Ekor",
            "Kolam & Lokasi" to "${cycle.pondName ?: "-"} • ${cycle.locationName ?: "-"}",
            "Kondisi & Status" to "${cycle.pondCondition.orEmpty().ifBlank { "Baik" }} • ${cycleStatusLabel(cycle.status)}"
        ),
        actionLabel = "Kembali ke Daftar Siklus",
        onBack = onBack,
        onEdit = onEdit,
        onAction = onBack
    )
}

@Composable
private fun FarmDetailScreenShell(
    screenTitle: String,
    cardTitle: String,
    leftMetricLabel: String,
    leftMetricValue: String,
    rightMetricLabel: String,
    rightMetricValue: String,
    rows: List<Pair<String, String>>,
    actionLabel: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onAction: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
    ) {
        // Top Navigation Bar: Back Arrow + Title + Edit Icon
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Kembali",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = screenTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
            )
            IconButton(onClick = onEdit) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Edit",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Brand Card with "fishid" wordmark
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp),
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFFF3F5F8)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    FishidWordmarkBanner()
                }
            }

            // Main Detail Card matching clean card layout
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                shadowElevation = 2.dp
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp)) {
                    Text(
                        text = cardTitle,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = leftMetricLabel,
                                fontSize = 12.sp,
                                color = Color(0xFF64748B)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = leftMetricValue,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = rightMetricLabel,
                                fontSize = 12.sp,
                                color = Color(0xFF64748B)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = rightMetricValue,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                    HorizontalDivider(thickness = 1.dp, color = Color(0xFFE2E8F0))
                    Spacer(modifier = Modifier.height(18.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        rows.forEach { (label, value) ->
                            LocationDetailInfoRow(label = label, value = value)
                        }
                    }
                }
            }

            // Primary Action Button
            Button(
                onClick = onAction,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NilaBluePrimary,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun LocationDetailInfoRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = Color(0xFF64748B),
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.58f)
        )
    }
}

@Composable
private fun FishidWordmarkBanner() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = "fish",
            fontSize = 46.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-1.5).sp,
            color = NilaBluePrimary
        )
        // Stylized upright tilapia fish silhouette replacing "i" in "fishid"
        Canvas(
            modifier = Modifier
                .padding(horizontal = 1.dp)
                .size(width = 32.dp, height = 56.dp)
        ) {
            val w = size.width
            val h = size.height

            // Water bubble dot above fish (acts as the dot of "i")
            drawCircle(
                color = NilaBluePrimary,
                radius = w * 0.12f,
                center = Offset(w * 0.56f, h * 0.14f)
            )

            // Dorsal fin accent on the left side
            val dorsalFin = Path().apply {
                moveTo(w * 0.36f, h * 0.42f)
                quadraticTo(w * 0.08f, h * 0.48f, w * 0.34f, h * 0.62f)
                close()
            }
            drawPath(path = dorsalFin, color = NilaGreenSecondary)

            // Upright curved fish body + forked tail fin at bottom
            val fishBody = Path().apply {
                moveTo(w * 0.55f, h * 0.25f) // Nose
                cubicTo(
                    w * 0.86f, h * 0.38f,
                    w * 0.80f, h * 0.66f,
                    w * 0.48f, h * 0.77f // Tail waist right
                )
                lineTo(w * 0.64f, h * 0.92f) // Tail fin right tip
                lineTo(w * 0.42f, h * 0.84f) // Tail fork center
                lineTo(w * 0.16f, h * 0.90f) // Tail fin left tip
                lineTo(w * 0.36f, h * 0.75f) // Tail waist left
                cubicTo(
                    w * 0.26f, h * 0.60f,
                    w * 0.28f, h * 0.36f,
                    w * 0.55f, h * 0.25f
                )
                close()
            }
            drawPath(path = fishBody, color = NilaGreenDarkVariant)

            // Cute eye highlight
            drawCircle(
                color = Color.White,
                radius = w * 0.065f,
                center = Offset(w * 0.56f, h * 0.36f)
            )
        }
        Text(
            text = "d",
            fontSize = 46.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-1.5).sp,
            color = NilaBluePrimary
        )
    }
}
