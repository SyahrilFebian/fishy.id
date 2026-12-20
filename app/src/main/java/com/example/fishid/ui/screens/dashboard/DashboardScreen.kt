package com.example.fishid.ui.screens.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.fishid.R
import com.example.fishid.data.local.OfflineQueueEntry
import com.example.fishid.data.model.CycleComparisonDto
import com.example.fishid.data.model.CycleDto
import com.example.fishid.data.model.DashboardSummaryDto
import com.example.fishid.data.model.FeedingDto
import com.example.fishid.data.model.LocationDto
import com.example.fishid.data.model.PondDto
import com.example.fishid.data.model.RecentActivityDto
import com.example.fishid.data.model.SubscriptionSummaryDto
import com.example.fishid.data.repository.QueryFilter
import com.example.fishid.data.sync.SyncStatusUi
import com.example.fishid.ui.components.*
import com.example.fishid.ui.state.UiState
import com.example.fishid.ui.theme.NilaBlueContainer
import com.example.fishid.ui.theme.NilaBlueDarkVariant
import com.example.fishid.ui.theme.NilaBluePrimary
import com.example.fishid.ui.theme.NilaGreenContainer
import com.example.fishid.ui.theme.NilaGreenDarkVariant
import com.example.fishid.ui.theme.NilaGreenSecondary
import com.example.fishid.ui.theme.NilaOnGreenContainer
import com.example.fishid.ui.theme.NilaOutline
import com.example.fishid.ui.theme.NilaWarning

enum class DashboardQuickAction {
    FEEDING,
    HARVEST_OR_SALE
}

@Composable
fun DashboardScreen(
    userName: String,
    userAvatarBytes: ByteArray? = null,
    currentBaseUrl: String,
    onSaveBaseUrl: (String) -> Unit,
    isEmulator: Boolean = false,
    onResetBaseUrl: (() -> String)? = null,
    viewModel: DashboardViewModel,
    syncStatus: SyncStatusUi,
    subscription: SubscriptionSummaryDto?,
    onSyncNow: () -> Unit,
    onResolveConflict: (OfflineQueueEntry, Boolean) -> Unit,
    onQuickAction: (DashboardQuickAction) -> Unit,
    onOpenNotes: () -> Unit,
    onOpenChatbot: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSubscription: () -> Unit,
    onLogout: () -> Unit
) {
    val state = viewModel.summaryState
    val isRefreshing = viewModel.isRefreshing
    val isShowingCachedData = viewModel.isShowingCachedData
    val backgroundError = viewModel.backgroundErrorMessage
    var showScopeSheet by remember { mutableStateOf(false) }
    var showServerDialog by remember { mutableStateOf(false) }
    var showConflictDialog by remember { mutableStateOf(false) }
    var activeServerUrl by remember(currentBaseUrl) { mutableStateOf(currentBaseUrl) }

    LaunchedEffect(viewModel) {
        viewModel.refreshIfStale()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        DashboardTopAppBar(
            userName = userName,
            userAvatarBytes = userAvatarBytes,
            filter = viewModel.filter,
            locations = viewModel.locations,
            ponds = viewModel.ponds,
            subscription = subscription,
            onOpenScopeSelector = { showScopeSheet = true },
            onOpenChatbot = onOpenChatbot,
            onOpenProfile = onOpenProfile,
            onOpenSubscription = onOpenSubscription,
            onOpenServerSettings = { showServerDialog = true },
            onLogout = onLogout
        )

        if (isRefreshing && state is UiState.Success) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = NilaGreenSecondary,
                trackColor = NilaBlueContainer.copy(alpha = 0.45f)
            )
        }

        SyncStatusBanner(
            syncStatus = syncStatus,
            onSyncNow = onSyncNow,
            onResolveConflicts = { showConflictDialog = true }
        )

        if (state is UiState.Success && isShowingCachedData && syncStatus.isOnline && !isRefreshing && !backgroundError.isNullOrBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color(0xFFFEF3C7)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Menampilkan data cache • $backgroundError",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF92400E),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { viewModel.loadSummary() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("Muat Ulang", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        when (state) {
            is UiState.Loading -> LoadingCenter("Menghitung indikator produksi & grafik...")
            is UiState.Error -> ErrorStateCard(
                message = state.message,
                currentServerUrl = activeServerUrl,
                onOpenServerSettings = { showServerDialog = true },
                onRetry = { viewModel.loadSummary() }
            )
            is UiState.Success -> DashboardContent(
                summary = state.data,
                filter = viewModel.filter,
                ponds = viewModel.ponds,
                cycles = viewModel.cycles,
                recentFeedings = viewModel.recentFeedings,
                subscription = subscription,
                onOpenScopeSelector = { showScopeSheet = true },
                onQuickAction = onQuickAction,
                onOpenNotes = onOpenNotes,
                onOpenChatbot = onOpenChatbot,
                onOpenSubscription = onOpenSubscription
            )
            UiState.Idle -> Unit
        }
    }

    if (showConflictDialog && syncStatus.conflicts.isNotEmpty()) {
        ConflictResolutionDialog(
            conflicts = syncStatus.conflicts,
            onResolve = { entry, useLocal ->
                onResolveConflict(entry, useLocal)
                showConflictDialog = false
            },
            onDismiss = { showConflictDialog = false }
        )
    }

    if (showServerDialog) {
        ServerConfigDialog(
            initialUrl = activeServerUrl,
            isEmulator = isEmulator,
            onResetAuto = onResetBaseUrl?.let { reset ->
                {
                    activeServerUrl = reset()
                    viewModel.refreshAll()
                    onSyncNow()
                }
            },
            onDismiss = { showServerDialog = false },
            onSave = { newUrl ->
                onSaveBaseUrl(newUrl)
                activeServerUrl = newUrl
                showServerDialog = false
                viewModel.refreshAll()
                onSyncNow()
            }
        )
    }

    if (showScopeSheet) {
        DashboardFilterDialog(
            filter = viewModel.filter,
            locations = viewModel.locations,
            ponds = viewModel.ponds,
            cycles = viewModel.cycles,
            onDismiss = { showScopeSheet = false },
            onApply = { newFilter ->
                viewModel.updateFilter(newFilter)
                showScopeSheet = false
            }
        )
    }
}

@Composable
private fun DashboardTopAppBar(
    userName: String,
    userAvatarBytes: ByteArray?,
    filter: QueryFilter,
    locations: List<LocationDto>,
    ponds: List<PondDto>,
    subscription: SubscriptionSummaryDto?,
    onOpenScopeSelector: () -> Unit,
    onOpenChatbot: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSubscription: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onLogout: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.fishy_logo),
                        contentDescription = "Logo Fishy.id",
                        modifier = Modifier.size(34.dp),
                        contentScale = ContentScale.Fit
                    )
                    Text(
                        text = "Fishy.id",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // Chatbot Quick Shortcut + Avatar Profil
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable { onOpenChatbot() },
                        shape = CircleShape,
                        color = NilaGreenContainer,
                        border = BorderStroke(1.dp, NilaGreenSecondary.copy(alpha = 0.35f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SmartToy,
                                contentDescription = "Chatbot Fishy.id",
                                tint = NilaGreenDarkVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    ProfileAvatar(
                        photoBytes = userAvatarBytes,
                        name = userName,
                        size = 36.dp,
                        onClick = onOpenProfile
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = NilaOutline)
        }
    }
}

@Composable
private fun DashboardContent(
    summary: DashboardSummaryDto,
    filter: QueryFilter,
    ponds: List<PondDto>,
    cycles: List<CycleDto>,
    recentFeedings: List<FeedingDto>,
    subscription: SubscriptionSummaryDto?,
    onOpenScopeSelector: () -> Unit,
    onQuickAction: (DashboardQuickAction) -> Unit,
    onOpenNotes: () -> Unit,
    onOpenChatbot: () -> Unit,
    onOpenSubscription: () -> Unit
) {
    val scopedCycles = remember(cycles, filter.locationId, filter.pondId) {
        cycles.filter {
            (filter.locationId == null || it.locationId == filter.locationId) &&
                (filter.pondId == null || it.pondId == filter.pondId)
        }
    }
    val selectedCycle = remember(cycles, scopedCycles, filter.cycleId) {
        cycles.find { it.id == filter.cycleId }
            ?: scopedCycles.firstOrNull { it.status == "aktif" }
            ?: scopedCycles.firstOrNull()
    }
    val selectedPond = remember(ponds, filter.pondId, selectedCycle) {
        ponds.find { it.id == filter.pondId }
            ?: selectedCycle?.let { cyc -> ponds.find { it.id == cyc.pondId } }
    }

    val feedSharePct = remember(summary.costByCategory, summary.totalCost) {
        val feedCost = summary.costByCategory.find { it.category == "pakan" }?.totalAmount ?: 0.0
        if (summary.totalCost > 0) ((feedCost / summary.totalCost) * 100.0) else null
    }
    val categoryCount = if (summary.costCategoryCount > 0) summary.costCategoryCount else summary.costByCategory.size
    val activeSub = summary.subscription ?: subscription

    val pondCardTitle = remember(filter.pondId, filter.cycleId, selectedPond, summary.totalPonds) {
        when {
            filter.pondId != null -> selectedPond?.name ?: "Kolam Dipilih"
            selectedPond != null && filter.cycleId != null -> selectedPond.name
            else -> "${summary.totalPonds} Kolam Budidaya"
        }
    }
    val cycleCardSubtitle = remember(selectedCycle, summary.activeCycles, summary.totalLocations) {
        when {
            selectedCycle != null -> {
                val days = daysSinceDate(selectedCycle.startDate)
                val label = selectedCycle.name.ifBlank { selectedCycle.cycleCode }
                val est = selectedCycle.estimatedHarvestDate?.let { " • Est. ${formatIndonesianDate(it)}" }.orEmpty()
                if (days != null) "$label • Hari ke-$days$est" else "$label$est"
            }
            else -> "${summary.activeCycles} Siklus aktif di ${summary.totalLocations} lokasi"
        }
    }
    val biomassTiles = remember(
        summary.totalFeedKg,
        summary.estimatedHarvestDate,
        summary.activeCycles,
        summary.harvestedCycles
    ) {
        listOf(
            BiomassTileData(
                label = "TOTAL PAKAN",
                value = "${formatNumber(summary.totalFeedKg)} kg"
            ),
            BiomassTileData(
                label = "ESTIMASI PANEN",
                value = summary.estimatedHarvestDate?.let { formatIndonesianDate(it) } ?: "Belum Ada",
                subtitle = "${summary.activeCycles} Siklus Aktif • ${summary.harvestedCycles} Dipanen"
            )
        )
    }
    val pondBars = remember(summary.pondSummaryPerformances) {
        summary.pondSummaryPerformances.map { pond ->
            GroupedBarDatum(
                label = "${pond.pondName} (${pondStatusLabel(pond.pondStatus)})",
                primaryLabel = "Pendapatan",
                primaryValue = pond.totalRevenue,
                primaryFormatted = formatRupiahCompact(pond.totalRevenue),
                primaryColor = NilaGreenSecondary,
                secondaryLabel = "Biaya",
                secondaryValue = pond.totalCost,
                secondaryFormatted = formatRupiahCompact(pond.totalCost),
                secondaryColor = NilaBluePrimary,
                summaryText = "Panen ${formatNumber(pond.totalHarvestKg)} kg • Laba ${formatRupiahCompact(pond.estimatedProfit)}" +
                    (pond.hppPerKg?.let { " • HPP ${formatRupiahCompact(it)}/kg" } ?: "")
            )
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 700.dp

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Blue Hero Card (#0284C7 -> #0369A1) + Emerald Laba Pill (#10B981)
            item(key = "hero") {
                HeroHarvestRevenueCard(summary = summary)
            }

            // 2. Active Pond & Cycle Header Card (below blue hero card)
            item(key = "active_pond_cycle") {
                ActivePondCycleCard(
                    pondName = pondCardTitle,
                    cycleSubtitle = cycleCardSubtitle,
                    onSwitchClick = onOpenScopeSelector
                )
            }

            // 3. Side-by-side Financial Cards: TOTAL BIAYA & BIAYA / KG
            item(key = "financial_cards") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NilaCard(modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "TOTAL BIAYA",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = formatRupiahCompact(summary.totalCost),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = feedSharePct?.let {
                                    "$categoryCount kategori • Pakan ${it.toInt()}%"
                                } ?: "$categoryCount kategori tercatat",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    NilaCard(modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "BIAYA / KG (HPP)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = summary.averageHppPerKg?.let { formatRupiah(it) } ?: "Belum Panen",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = NilaGreenSecondary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${summary.totalLocations} Lokasi • ${summary.totalPonds} Kolam",
                                style = MaterialTheme.typography.labelSmall,
                                color = NilaGreenSecondary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // 4. Produksi & Estimasi Panen
            item(key = "production_harvest") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Produksi & Estimasi Panen",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Lihat semua",
                        style = MaterialTheme.typography.labelMedium,
                        color = NilaBluePrimary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onQuickAction(DashboardQuickAction.FEEDING) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))

                val cols = if (isWide) 3 else 2
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    biomassTiles.chunked(cols).forEach { rowTiles ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowTiles.forEach { item ->
                                key(item.label) {
                                    BiomassMetricCard(
                                        data = item,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                }
                            }
                        }
                    }
                    if (summary.harvestEstimations.size > 1) {
                        NilaCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Jadwal Estimasi Panen Siklus Aktif",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = NilaBluePrimary
                                )
                                summary.harvestEstimations.take(3).forEach { est ->
                                    key(est.cycleId) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "${est.pondName.ifBlank { est.cycleCode }} (${est.cycleCode})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = formatIndonesianDate(est.estimatedHarvestDate),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = NilaGreenSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (activeSub != null) {
                item(key = "subscription") {
                    val expiryLabel = when {
                        activeSub.plan == "premium" && !activeSub.premiumExpiresAt.isNullOrBlank() ->
                            "Berlaku s/d ${formatIndonesianDate(activeSub.premiumExpiresAt.take(10))}"
                        activeSub.inTrial ->
                            "Uji coba (${activeSub.trialDaysRemaining} hari lagi)"
                        else -> "Paket Gratis aktif"
                    }
                    val quotaLabel = activeSub.maxPonds?.let { "${activeSub.pondsUsed}/$it kolam" }
                        ?: "${activeSub.pondsUsed} kolam (Tanpa batas)"
                    NilaCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenSubscription() },
                        containerColor = if (activeSub.plan == "premium") {
                            NilaGreenContainer.copy(alpha = 0.4f)
                        } else {
                            NilaBlueContainer.copy(alpha = 0.35f)
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (activeSub.plan == "premium") {
                                        "Paket Fishy.id Premium"
                                    } else {
                                        "Paket Free • $quotaLabel"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "$expiryLabel • Terpakai $quotaLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = if (activeSub.plan == "premium") "Kelola" else "Upgrade",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = NilaBluePrimary
                            )
                        }
                    }
                }
            }

            // 6. Aktivitas Terkini Card
            item(key = "recent_activities") {
                RecentActivitiesCard(
                    activities = summary.recentActivities,
                    fallbackFeedings = recentFeedings,
                    onViewAll = { onOpenNotes() }
                )
            }

            // 7. Ringkasan Kinerja Kolam (Grafik Perbandingan Pendapatan vs Biaya + Ringkasan)
            item(key = "pond_performance_chart") {
                NilaComparisonBarChartCard(
                    title = "Ringkasan Kinerja Kolam",
                    subtitle = "Perbandingan pendapatan & biaya produksi per kolam",
                    primaryLegend = "Pendapatan",
                    secondaryLegend = "Biaya Produksi",
                    items = pondBars
                )
            }

            item(key = "bottom_spacer") { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ActivePondCycleCard(
    pondName: String,
    cycleSubtitle: String,
    onSwitchClick: () -> Unit
) {
    NilaCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSwitchClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NilaBlueContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.WaterDrop,
                    contentDescription = null,
                    tint = NilaBluePrimary,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = pondName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(NilaGreenSecondary)
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = cycleSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, NilaOutline),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.SwapVert,
                        contentDescription = "Ganti filter kolam",
                        tint = NilaBluePrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroHarvestRevenueCard(summary: DashboardSummaryDto) {
    val revenueRatio = remember(summary.totalRevenue, summary.totalCost) {
        when {
            summary.totalRevenue <= 0.0 -> 0.12f
            summary.totalCost <= 0.0 -> 0.85f
            else -> (summary.totalRevenue / (summary.totalRevenue + summary.totalCost))
                .toFloat()
                .coerceIn(0.15f, 0.95f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(NilaBluePrimary, NilaBlueDarkVariant)
                )
            )
            .padding(18.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MonetizationOn,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = "PENDAPATAN & PANEN",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.9f),
                        fontWeight = FontWeight.SemiBold
                    )
                }

                val profitPrefix = if (summary.netProfit >= 0) "+" else ""
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (summary.netProfit >= 0) NilaGreenSecondary else NilaWarning
                ) {
                    Text(
                        text = "${profitPrefix}${formatRupiahCompact(summary.netProfit)} Laba",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = formatRupiah(summary.totalRevenue),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Total panen ${formatNumber(summary.totalHarvestKg)} kg • ${summary.harvestedCycles} siklus dipanen",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.88f)
            )

            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.22f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(revenueRatio)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(NilaGreenSecondary)
                )
            }
        }
    }
}

@Immutable
private data class BiomassTileData(
    val label: String,
    val value: String,
    val subtitle: String? = null,
    val subtitleColor: Color? = null
)

@Composable
private fun BiomassMetricCard(
    data: BiomassTileData,
    modifier: Modifier = Modifier
) {
    NilaCard(modifier = modifier) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = data.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = data.value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!data.subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = data.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = data.subtitleColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickActionBannerButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    gradient: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(colors = gradient))
            .clickable { onClick() }
            .padding(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun RecentActivitiesCard(
    activities: List<RecentActivityDto>,
    fallbackFeedings: List<FeedingDto>,
    onViewAll: () -> Unit
) {
    val displayItems = remember(activities, fallbackFeedings) {
        if (activities.isNotEmpty()) {
            activities.take(6)
        } else {
            fallbackFeedings.map { feed ->
                RecentActivityDto(
                    type = "pakan",
                    title = "${feed.feedType} (${feed.pondName ?: feed.cycleCode.orEmpty()})",
                    description = "${formatNumber(feed.feedKg)} kg • ${feed.notes?.ifBlank { feed.feedDate } ?: feed.feedDate}",
                    timestamp = "${feed.feedDate} ${feed.feedTime}"
                )
            }
        }
    }
    NilaCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Aktivitas Terkini",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Semua",
                    style = MaterialTheme.typography.labelMedium,
                    color = NilaBluePrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onViewAll() }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))

            if (displayItems.isEmpty()) {
                Text(
                    text = "Belum ada aktivitas tercatat. Tambah kolam, siklus, pakan, biaya, atau panen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    displayItems.forEach { act ->
                        key(act.type, act.referenceId ?: act.title, act.timestamp) {
                            val (icon, bg, tint) = when (act.type) {
                                "kolam" -> Triple(Icons.Rounded.WaterDrop, NilaBlueContainer, NilaBluePrimary)
                                "siklus" -> Triple(Icons.Rounded.Autorenew, NilaGreenContainer, NilaGreenDarkVariant)
                                "pakan" -> Triple(Icons.Rounded.Restaurant, NilaGreenContainer, NilaGreenSecondary)
                                "biaya" -> Triple(Icons.AutoMirrored.Rounded.ReceiptLong, Color(0xFFFEF3C7), NilaWarning)
                                "panen" -> Triple(Icons.Rounded.SetMeal, NilaGreenContainer, NilaGreenSecondary)
                                "catatan" -> Triple(Icons.Rounded.EditNote, NilaBlueContainer, NilaBluePrimary)
                                else -> Triple(Icons.Rounded.Check, NilaBlueContainer, NilaBluePrimary)
                            }
                            val timeText = act.timestamp
                                ?.take(16)
                                ?.replace("T", " ")
                                ?: "-"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(bg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = tint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = act.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = act.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = timeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = NilaOutline)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lightbulb,
                    contentDescription = null,
                    tint = NilaBluePrimary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Nafsu makan nila optimal pada suhu air 28–30°C.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PondPerformanceCard(item: CycleComparisonDto) {
    NilaCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${item.pondName} • ${item.cycleCode}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${item.locationName} • ${cycleStatusLabel(item.status)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusBadge(
                    text = item.hppPerKg?.let { "HPP ${formatRupiah(it)}/kg" } ?: "Berjalan",
                    containerColor = NilaGreenContainer,
                    contentColor = NilaOnGreenContainer
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = NilaOutline)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Biaya: ${formatRupiahCompact(item.totalCost)}", style = MaterialTheme.typography.bodySmall)
                Text("Panen: ${formatNumber(item.totalHarvestKg)} kg", style = MaterialTheme.typography.bodySmall)
                Text(
                    "Laba: ${formatRupiahCompact(item.estimatedProfit)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.estimatedProfit >= 0) NilaGreenSecondary else MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun DashboardFilterDialog(
    filter: QueryFilter,
    locations: List<LocationDto>,
    ponds: List<PondDto>,
    cycles: List<CycleDto>,
    onDismiss: () -> Unit,
    onApply: (QueryFilter) -> Unit
) {
    var draft by remember(filter) { mutableStateOf(filter) }

    val filteredPonds = remember(ponds, draft.locationId) {
        if (draft.locationId == null) ponds else ponds.filter { it.locationId == draft.locationId }
    }
    val filteredCycles = remember(cycles, draft.locationId, draft.pondId) {
        cycles.filter { c ->
            (draft.locationId == null || c.locationId == draft.locationId) &&
                (draft.pondId == null || c.pondId == draft.pondId)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pilih Lokasi, Kolam & Siklus", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SimpleDropdownSelector(
                    label = "Lokasi Budidaya",
                    selectedText = locations.find { it.id == draft.locationId }?.name ?: "Semua Lokasi",
                    options = listOf(null to "Semua Lokasi") + locations.map { it.id to it.name },
                    onSelect = { locId ->
                        draft = draft.copy(locationId = locId, pondId = null, cycleId = null)
                    }
                )
                SimpleDropdownSelector(
                    label = "Kolam",
                    selectedText = filteredPonds.find { it.id == draft.pondId }?.let { "${it.code} - ${it.name}" }
                        ?: "Semua Kolam",
                    options = listOf(null to "Semua Kolam") + filteredPonds.map { it.id to "${it.code} - ${it.name}" },
                    onSelect = { pId ->
                        draft = draft.copy(pondId = pId, cycleId = null)
                    }
                )
                SimpleDropdownSelector(
                    label = "Siklus Budidaya",
                    selectedText = filteredCycles.find { it.id == draft.cycleId }?.let { "${it.cycleCode} (${it.name})" }
                        ?: "Semua Siklus",
                    options = listOf(null to "Semua Siklus") + filteredCycles.map { it.id to "${it.cycleCode} (${it.name})" },
                    onSelect = { cId ->
                        draft = draft.copy(cycleId = cId)
                    }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft.startDate.orEmpty(),
                        onValueChange = { draft = draft.copy(startDate = it) },
                        label = { Text("Dari") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = draft.endDate.orEmpty(),
                        onValueChange = { draft = draft.copy(endDate = it) },
                        label = { Text("Sampai") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onApply(draft) }) {
                Text("Terapkan")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { onApply(QueryFilter()) }) {
                    Text("Reset")
                }
                TextButton(onClick = onDismiss) {
                    Text("Batal")
                }
            }
        }
    )
}
