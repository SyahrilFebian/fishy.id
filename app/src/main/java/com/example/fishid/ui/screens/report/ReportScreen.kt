package com.example.fishid.ui.screens.report

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.fishid.data.model.ReportDataDto
import com.example.fishid.data.sync.SyncStatusUi
import com.example.fishid.ui.components.*
import com.example.fishid.ui.state.UiState
import com.example.fishid.ui.theme.NilaBlueContainer
import com.example.fishid.ui.theme.NilaBluePrimary
import com.example.fishid.ui.theme.NilaGreenSecondary
import com.example.fishid.ui.theme.NilaTealTertiary
import kotlinx.coroutines.launch

@Composable
fun ReportScreen(
    viewModel: ReportViewModel,
    isOnline: Boolean = true,
    syncStatus: SyncStatusUi? = null,
    onSyncNow: () -> Unit = {},
    onResolveConflicts: () -> Unit = {},
    onOpenSubscription: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = viewModel.reportState
    val kind = viewModel.selectedKind
    var isExporting by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.refreshIfNeeded()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        NilaCleanHeader(
            title = "Laporan & Evaluasi",
            subtitle = "Tabel kinerja, grafik, ekspor PDF & Excel (.xlsx)",
            icon = Icons.Rounded.Assessment,
            accentColor = NilaBluePrimary
        )

        if (viewModel.isRefreshing && state is UiState.Success) {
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

        val bgErr = viewModel.backgroundErrorMessage
        if (isOnline && state is UiState.Success && viewModel.isShowingCachedData && !viewModel.isRefreshing && !bgErr.isNullOrBlank()) {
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
                        text = "Menampilkan laporan cache • $bgErr",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF92400E),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { viewModel.loadReport(force = true) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("Muat Ulang", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ReportKind.entries.forEach { item ->
                FilterChip(
                    selected = kind == item,
                    onClick = { viewModel.selectKind(item) },
                    label = { Text(item.title) }
                )
            }
        }

        ScopeFilterBar(
            filter = viewModel.filter,
            locations = viewModel.locations,
            ponds = viewModel.ponds,
            cycles = viewModel.cycles,
            onFilterChange = viewModel::updateFilter,
            showCategoryFilter = kind == ReportKind.COST,
            showDateRange = true
        )

        when (state) {
            is UiState.Loading -> LoadingCenter("Menyusun laporan Fishy.id...")
            is UiState.Error -> Column {
                ErrorStateCard(state.message, onRetry = { viewModel.loadReport(force = true) })
                if (state.message.contains("Premium", ignoreCase = true)) {
                    Button(
                        onClick = onOpenSubscription,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NilaGreenSecondary),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Upgrade ke Fishy.id Premium", fontWeight = FontWeight.Bold)
                    }
                }
            }
            is UiState.Success -> {
                val data = state.data
                val (headers, rows) = remember(kind, data) { buildTableData(kind, data) }
                val subtitle = remember(viewModel.filter, viewModel.locations, viewModel.ponds) {
                    buildPeriodSubtitle(viewModel)
                }
                val tableScrollState = rememberScrollState()
                val colWidth: Dp = 118.dp
                val totalTableWidth = colWidth * headers.size.coerceAtLeast(1) + 12.dp

                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "export_actions") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                enabled = !isExporting,
                                onClick = {
                                    if (isExporting) return@Button
                                    isExporting = true
                                    scope.launch {
                                        runCatching {
                                            ReportExporter.exportPdfAndShareAsync(context, kind.title, subtitle, headers, rows)
                                        }.onFailure {
                                            Toast.makeText(context, "Gagal ekspor PDF: ${it.message}", Toast.LENGTH_LONG).show()
                                        }
                                        isExporting = false
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = NilaBluePrimary)
                            ) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isExporting) "Menyiapkan..." else "Ekspor PDF")
                            }

                            Button(
                                enabled = !isExporting,
                                onClick = {
                                    if (isExporting) return@Button
                                    isExporting = true
                                    scope.launch {
                                        runCatching {
                                            ReportExporter.exportExcelAndShareAsync(context, kind.title, headers, rows)
                                        }.onFailure {
                                            Toast.makeText(context, "Gagal ekspor Excel: ${it.message}", Toast.LENGTH_LONG).show()
                                        }
                                        isExporting = false
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = NilaGreenSecondary)
                            ) {
                                Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isExporting) "Menyiapkan..." else "Ekspor Excel")
                            }
                        }
                    }

                    item(key = "chart_section") {
                        ReportChartSection(kind = kind, data = data)
                    }

                    item(key = "table_header") {
                        Surface(
                            shape = if (rows.isEmpty()) RoundedCornerShape(16.dp) else RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("Tabel ${kind.title}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(8.dp))
                                if (rows.isEmpty()) {
                                    Text(
                                        text = "Belum ada baris data untuk laporan ini.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Box(modifier = Modifier.horizontalScroll(tableScrollState)) {
                                        Row(
                                            modifier = Modifier
                                                .width(totalTableWidth)
                                                .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(8.dp))
                                                .padding(vertical = 8.dp, horizontal = 6.dp)
                                        ) {
                                            headers.forEach { h ->
                                                Text(
                                                    text = h,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier
                                                        .width(colWidth)
                                                        .padding(horizontal = 4.dp),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (rows.isNotEmpty()) {
                        itemsIndexed(rows, key = { idx, _ -> "row_${kind.key}_$idx" }) { idx, row ->
                            val isLast = idx == rows.lastIndex
                            Surface(
                                shape = if (isLast) RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp) else RectangleShape,
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Column {
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 14.dp)
                                            .horizontalScroll(tableScrollState)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .width(totalTableWidth)
                                                .background(
                                                    if (idx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                                    else Color.Transparent
                                                )
                                                .padding(vertical = 8.dp, horizontal = 6.dp)
                                        ) {
                                            headers.indices.forEach { col ->
                                                Text(
                                                    text = row.getOrNull(col).orEmpty(),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    modifier = Modifier
                                                        .width(colWidth)
                                                        .padding(horizontal = 4.dp),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    if (!isLast) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 14.dp),
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                        )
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
private fun ReportChartSection(kind: ReportKind, data: ReportDataDto) {
    when (kind) {
        ReportKind.PROFIT -> {
            val items = remember(data.comparisons) {
                data.comparisons.map {
                    BarDatum(
                        label = "${it.pondName} (${it.cycleCode})",
                        value = it.estimatedProfit.coerceAtLeast(0.0),
                        formattedValue = "Laba ${formatRupiah(it.estimatedProfit)}",
                        color = NilaGreenSecondary
                    )
                }
            }
            NilaBarChartCard(
                title = "Grafik Pendapatan vs Keuntungan Antarsiklus",
                subtitle = "Perbandingan performa keuangan antarkolam & antarsiklus",
                items = items
            )
        }
        ReportKind.COST -> {
            val grouped = remember(data.costs) {
                data.costs.groupBy { it.category }.map { (cat, list) ->
                    val sum = list.sumOf { it.totalAmount }
                    BarDatum(costCategoryLabel(cat), sum, formatRupiah(sum), NilaBluePrimary)
                }
            }
            NilaBarChartCard(
                title = "Grafik Biaya Produksi",
                subtitle = "Total biaya per kategori",
                items = grouped
            )
        }
        ReportKind.FEEDING -> {
            val grouped = remember(data.feedings) {
                data.feedings.groupBy { it.pondName ?: "-" }.map { (pond, list) ->
                    val sum = list.sumOf { it.feedKg }
                    BarDatum(pond, sum, "${formatNumber(sum)} kg", NilaTealTertiary)
                }
            }
            NilaBarChartCard(
                title = "Grafik Penggunaan Pakan",
                subtitle = "Total pakan (kg) per kolam",
                items = grouped
            )
        }
        ReportKind.HARVEST -> {
            val items = remember(data.comparisons) {
                data.comparisons.map {
                    BarDatum(
                        label = "${it.pondName} (${it.cycleCode})",
                        value = it.totalHarvestKg,
                        formattedValue = "${formatNumber(it.totalHarvestKg)} kg",
                        color = NilaTealTertiary
                    )
                }
            }
            NilaBarChartCard(
                title = "Grafik Hasil Panen",
                subtitle = "Total berat panen (kg) per siklus",
                items = items
            )
        }
        ReportKind.COMPARE -> {
            val items = remember(data.comparisons) {
                data.comparisons.flatMap {
                    listOf(
                        BarDatum("${it.cycleCode} (Biaya)", it.totalCost, formatRupiah(it.totalCost), NilaBluePrimary),
                        BarDatum("${it.cycleCode} (Omzet)", it.totalRevenue, formatRupiah(it.totalRevenue), NilaGreenSecondary)
                    )
                }
            }
            NilaBarChartCard(
                title = "Perbandingan Biaya vs Pendapatan Antarsiklus",
                subtitle = "Evaluasi kinerja keuangan setiap siklus",
                items = items
            )
        }
    }
}

private fun buildTableData(kind: ReportKind, data: ReportDataDto): Pair<List<String>, List<List<String>>> {
    return when (kind) {
        ReportKind.PROFIT -> listOf(
            "Kolam", "Siklus", "Biaya", "Pakan (kg)", "Panen (kg)", "HPP/kg", "Omzet", "Laba"
        ) to data.comparisons.map {
            listOf(
                it.pondName,
                it.cycleCode,
                formatRupiah(it.totalCost),
                formatNumber(it.totalFeedKg),
                formatNumber(it.totalHarvestKg),
                it.hppPerKg?.let { h -> formatRupiah(h) } ?: "-",
                formatRupiah(it.totalRevenue),
                formatRupiah(it.estimatedProfit)
            )
        }

        ReportKind.COST -> listOf("Tanggal", "Lokasi", "Kolam", "Kategori", "Barang", "Qty", "Total") to
            data.costs.map {
                listOf(
                    it.costDate,
                    it.locationName ?: "-",
                    it.pondName ?: "-",
                    costCategoryLabel(it.category),
                    it.itemName,
                    "${formatNumber(it.quantity)} ${it.unit}",
                    formatRupiah(it.totalAmount)
                )
            }

        ReportKind.FEEDING -> listOf("Tanggal", "Waktu", "Kolam", "Siklus", "Jenis Pakan", "Kg", "Catatan") to
            data.feedings.map {
                listOf(
                    it.feedDate,
                    it.feedTime,
                    it.pondName ?: "-",
                    it.cycleCode ?: "-",
                    it.feedType,
                    formatNumber(it.feedKg),
                    it.notes ?: "-"
                )
            }

        ReportKind.HARVEST -> listOf("Tanggal", "Lokasi", "Kolam", "Siklus", "Ikan", "Berat (kg)", "Harga/kg", "Nilai") to
            data.harvests.map {
                listOf(
                    it.harvestDate,
                    it.locationName ?: "-",
                    it.pondName ?: "-",
                    it.cycleCode ?: "-",
                    "${it.fishCount}",
                    formatNumber(it.totalWeightKg),
                    formatRupiah(it.pricePerKg),
                    formatRupiah(it.totalRevenue)
                )
            }

        ReportKind.COMPARE -> listOf(
            "Kolam", "Siklus", "Est. Panen", "Biaya", "Pakan (kg)", "Panen (kg)", "HPP/kg", "Omzet", "Laba"
        ) to data.comparisons.map {
            listOf(
                it.pondName,
                it.cycleCode,
                formatIndonesianDate(it.estimatedHarvestDate),
                formatRupiah(it.totalCost),
                formatNumber(it.totalFeedKg),
                formatNumber(it.totalHarvestKg),
                it.hppPerKg?.let { h -> formatRupiah(h) } ?: "-",
                formatRupiah(it.totalRevenue),
                formatRupiah(it.estimatedProfit)
            )
        }
    }
}

private fun buildPeriodSubtitle(viewModel: ReportViewModel): String {
    val f = viewModel.filter
    val loc = viewModel.locations.find { it.id == f.locationId }?.name ?: "Semua Lokasi"
    val pond = viewModel.ponds.find { it.id == f.pondId }?.name ?: "Semua Kolam"
    val period = if (!f.startDate.isNullOrBlank() || !f.endDate.isNullOrBlank()) {
        "${f.startDate ?: "..."} s/d ${f.endDate ?: "..."}"
    } else {
        "Semua Periode"
    }
    return "$loc • $pond • $period"
}
