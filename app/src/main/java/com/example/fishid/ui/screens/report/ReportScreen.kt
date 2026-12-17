package com.example.fishid.ui.screens.report

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.fishid.data.model.ReportDataDto
import com.example.fishid.ui.components.*
import com.example.fishid.ui.state.UiState
import com.example.fishid.ui.theme.NilaBluePrimary
import com.example.fishid.ui.theme.NilaGreenSecondary
import com.example.fishid.ui.theme.NilaTealTertiary

@Composable
fun ReportScreen(
    viewModel: ReportViewModel,
    onOpenSubscription: () -> Unit = {}
) {
    val context = LocalContext.current
    val state = viewModel.reportState
    val kind = viewModel.selectedKind

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        NilaCleanHeader(
            title = "Laporan & Evaluasi",
            subtitle = "Tabel kinerja, grafik, ekspor PDF & Excel (.xlsx)",
            icon = Icons.Rounded.Assessment,
            accentColor = NilaBluePrimary,
            trailing = {
                IconButton(onClick = { viewModel.refreshAll() }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Muat ulang", tint = NilaBluePrimary)
                }
            }
        )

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
                ErrorStateCard(state.message, onRetry = { viewModel.loadReport() })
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
                val (headers, rows) = rememberTableData(kind, state.data)
                val subtitle = buildPeriodSubtitle(viewModel)

                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    runCatching {
                                        ReportExporter.exportPdfAndShare(context, kind.title, subtitle, headers, rows)
                                    }.onFailure {
                                        Toast.makeText(context, "Gagal ekspor PDF: ${it.message}", Toast.LENGTH_LONG).show()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = NilaBluePrimary)
                            ) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Ekspor PDF")
                            }

                            Button(
                                onClick = {
                                    runCatching {
                                        ReportExporter.exportExcelAndShare(context, kind.title, headers, rows)
                                    }.onFailure {
                                        Toast.makeText(context, "Gagal ekspor Excel: ${it.message}", Toast.LENGTH_LONG).show()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = NilaGreenSecondary)
                            ) {
                                Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Ekspor Excel")
                            }
                        }
                    }

                    item {
                        ReportChartSection(kind = kind, data = state.data)
                    }

                    item {
                        ReportTableCard(title = "Tabel ${kind.title}", headers = headers, rows = rows)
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
            NilaBarChartCard(
                title = "Grafik Pendapatan vs Keuntungan Antarsiklus",
                subtitle = "Perbandingan performa keuangan antarkolam & antarsiklus",
                items = data.comparisons.map {
                    BarDatum(
                        label = "${it.pondName} (${it.cycleCode})",
                        value = it.estimatedProfit.coerceAtLeast(0.0),
                        formattedValue = "Laba ${formatRupiah(it.estimatedProfit)}",
                        color = NilaGreenSecondary
                    )
                }
            )
        }
        ReportKind.COST -> {
            val grouped = data.costs.groupBy { it.category }.map { (cat, list) ->
                val sum = list.sumOf { it.totalAmount }
                BarDatum(costCategoryLabel(cat), sum, formatRupiah(sum), NilaBluePrimary)
            }
            NilaBarChartCard(
                title = "Grafik Biaya Produksi",
                subtitle = "Total biaya per kategori",
                items = grouped
            )
        }
        ReportKind.FEEDING -> {
            val grouped = data.feedings.groupBy { it.pondName ?: "-" }.map { (pond, list) ->
                val sum = list.sumOf { it.feedKg }
                BarDatum(pond, sum, "${formatNumber(sum)} kg", NilaTealTertiary)
            }
            NilaBarChartCard(
                title = "Grafik Penggunaan Pakan",
                subtitle = "Total pakan (kg) per kolam",
                items = grouped
            )
        }
        ReportKind.HARVEST -> {
            NilaBarChartCard(
                title = "Grafik Hasil Panen",
                subtitle = "Total berat panen (kg) per siklus",
                items = data.comparisons.map {
                    BarDatum(
                        label = "${it.pondName} (${it.cycleCode})",
                        value = it.totalHarvestKg,
                        formattedValue = "${formatNumber(it.totalHarvestKg)} kg",
                        color = NilaTealTertiary
                    )
                }
            )
        }
        ReportKind.COMPARE -> {
            NilaBarChartCard(
                title = "Perbandingan Biaya vs Pendapatan Antarsiklus",
                subtitle = "Evaluasi kinerja keuangan setiap siklus",
                items = data.comparisons.flatMap {
                    listOf(
                        BarDatum("${it.cycleCode} (Biaya)", it.totalCost, formatRupiah(it.totalCost), NilaBluePrimary),
                        BarDatum("${it.cycleCode} (Omzet)", it.totalRevenue, formatRupiah(it.totalRevenue), NilaGreenSecondary)
                    )
                }
            )
        }
    }
}

@Composable
private fun ReportTableCard(
    title: String,
    headers: List<String>,
    rows: List<List<String>>
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))

            if (rows.isEmpty()) {
                Text(
                    text = "Belum ada baris data untuk laporan ini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val colWidth: Dp = 118.dp
                Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    Row(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(8.dp))
                            .padding(vertical = 8.dp, horizontal = 6.dp)
                    ) {
                        headers.forEach { h ->
                            Text(
                                text = h,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.width(colWidth).padding(horizontal = 4.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    rows.forEachIndexed { idx, row ->
                        Row(
                            modifier = Modifier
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
                                    modifier = Modifier.width(colWidth).padding(horizontal = 4.dp),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    }
                }
            }
        }
    }
}

private fun rememberTableData(kind: ReportKind, data: ReportDataDto): Pair<List<String>, List<List<String>>> {
    return when (kind) {
        ReportKind.PROFIT -> listOf(
            "Kolam", "Siklus", "Biaya", "Pakan (kg)", "Panen (kg)", "HPP/kg", "FCR", "Omzet", "Laba"
        ) to data.comparisons.map {
            listOf(
                it.pondName,
                it.cycleCode,
                formatRupiah(it.totalCost),
                formatNumber(it.totalFeedKg),
                formatNumber(it.totalHarvestKg),
                it.hppPerKg?.let { h -> formatRupiah(h) } ?: "-",
                it.fcr?.let { f -> formatNumber(f, 2) } ?: "-",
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
            "Kolam", "Siklus", "Est. Panen", "Biaya", "Pakan (kg)", "Panen (kg)", "HPP/kg", "FCR", "Omzet", "Laba"
        ) to data.comparisons.map {
            listOf(
                it.pondName,
                it.cycleCode,
                formatIndonesianDate(it.estimatedHarvestDate),
                formatRupiah(it.totalCost),
                formatNumber(it.totalFeedKg),
                formatNumber(it.totalHarvestKg),
                it.hppPerKg?.let { h -> formatRupiah(h) } ?: "-",
                it.fcr?.let { f -> formatNumber(f, 2) } ?: "-",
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
