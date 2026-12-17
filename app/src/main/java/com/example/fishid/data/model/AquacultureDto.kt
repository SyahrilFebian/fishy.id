package com.example.fishid.data.model

import com.google.gson.annotations.SerializedName

data class CycleDto(
    @SerializedName("id_siklus") val id: Long,
    @SerializedName("id_kolam") val pondId: Long,
    @SerializedName("kode_kolam") val pondCode: String? = null,
    @SerializedName("nama_kolam") val pondName: String? = null,
    @SerializedName("id_lokasi") val locationId: Long? = null,
    @SerializedName("nama_lokasi") val locationName: String? = null,
    @SerializedName("kode_siklus") val cycleCode: String,
    @SerializedName("nama_siklus") val name: String = "",
    @SerializedName("jenis_ikan") val fishType: String? = null,
    @SerializedName("tanggal_mulai") val startDate: String,
    @SerializedName("tanggal_selesai") val endDate: String? = null,
    @SerializedName("jumlah_tebar_awal") val initialStockCount: Int,
    @SerializedName("berat_benih_awal_kg") val initialSeedWeightKg: Double,
    @SerializedName("target_umur_panen_bulan") val targetHarvestAgeMonths: Int = 4,
    @SerializedName("tanggal_estimasi_panen") val estimatedHarvestDate: String? = null,
    @SerializedName("umur_budidaya_hari") val cultivationAgeDays: Int = 0,
    @SerializedName("kondisi_kolam") val pondCondition: String = "Baik",
    @SerializedName("status") val status: String
)

data class CycleRequest(
    @SerializedName("id_kolam") val pondId: Long,
    @SerializedName("kode_siklus") val cycleCode: String,
    @SerializedName("nama_siklus") val name: String,
    @SerializedName("jenis_ikan") val fishType: String? = null,
    @SerializedName("tanggal_mulai") val startDate: String,
    @SerializedName("tanggal_selesai") val endDate: String? = null,
    @SerializedName("jumlah_tebar_awal") val initialStockCount: Int,
    @SerializedName("berat_benih_awal_kg") val initialSeedWeightKg: Double,
    @SerializedName("target_umur_panen_bulan") val targetHarvestAgeMonths: Int = 4,
    @SerializedName("kondisi_kolam") val pondCondition: String = "Baik",
    @SerializedName("status") val status: String = "aktif"
)

data class CycleStatusRequest(
    @SerializedName("status") val status: String,
    @SerializedName("tanggal_selesai") val endDate: String? = null
)

data class ProductionCostDto(
    @SerializedName("id_biaya") val id: Long,
    @SerializedName("id_siklus") val cycleId: Long,
    @SerializedName("kode_siklus") val cycleCode: String? = null,
    @SerializedName("nama_siklus") val cycleName: String? = null,
    @SerializedName("id_kolam") val pondId: Long? = null,
    @SerializedName("nama_kolam") val pondName: String? = null,
    @SerializedName("id_lokasi") val locationId: Long? = null,
    @SerializedName("nama_lokasi") val locationName: String? = null,
    @SerializedName("tanggal_biaya") val costDate: String,
    @SerializedName("kategori_biaya") val category: String,
    @SerializedName("nama_item") val itemName: String,
    @SerializedName("jumlah") val quantity: Double,
    @SerializedName("satuan") val unit: String,
    @SerializedName("harga_satuan") val unitPrice: Double,
    @SerializedName("total_biaya") val totalAmount: Double,
    @SerializedName("keterangan") val notes: String? = null,
    @SerializedName("uuid_perangkat") val clientUuid: String? = null,
    @SerializedName("versi") val version: Int = 1,
    val isPendingSync: Boolean = false
)

data class ProductionCostRequest(
    @SerializedName("id_siklus") val cycleId: Long,
    @SerializedName("tanggal_biaya") val costDate: String,
    @SerializedName("kategori_biaya") val category: String,
    @SerializedName("nama_item") val itemName: String,
    @SerializedName("jumlah") val quantity: Double,
    @SerializedName("satuan") val unit: String,
    @SerializedName("harga_satuan") val unitPrice: Double,
    @SerializedName("keterangan") val notes: String? = null,
    @SerializedName("uuid_perangkat") val clientUuid: String? = null
)

data class FeedingDto(
    @SerializedName("id_pemberian_pakan") val id: Long,
    @SerializedName("id_siklus") val cycleId: Long,
    @SerializedName("kode_siklus") val cycleCode: String? = null,
    @SerializedName("id_kolam") val pondId: Long? = null,
    @SerializedName("nama_kolam") val pondName: String? = null,
    @SerializedName("id_lokasi") val locationId: Long? = null,
    @SerializedName("nama_lokasi") val locationName: String? = null,
    @SerializedName("tanggal_pemberian") val feedDate: String,
    @SerializedName("waktu_pemberian") val feedTime: String,
    @SerializedName("jenis_pakan") val feedType: String,
    @SerializedName("jumlah_pakan_kg") val feedKg: Double,
    @SerializedName("biaya_pakan") val feedCost: Double = 0.0,
    @SerializedName("keterangan") val notes: String? = null,
    @SerializedName("uuid_perangkat") val clientUuid: String? = null,
    @SerializedName("versi") val version: Int = 1,
    val isPendingSync: Boolean = false
)

data class FeedingRequest(
    @SerializedName("id_siklus") val cycleId: Long,
    @SerializedName("tanggal_pemberian") val feedDate: String,
    @SerializedName("waktu_pemberian") val feedTime: String,
    @SerializedName("jenis_pakan") val feedType: String,
    @SerializedName("jumlah_pakan_kg") val feedKg: Double,
    @SerializedName("biaya_pakan") val feedCost: Double = 0.0,
    @SerializedName("keterangan") val notes: String? = null,
    @SerializedName("uuid_perangkat") val clientUuid: String? = null
)

data class HarvestDto(
    @SerializedName("id_panen") val id: Long,
    @SerializedName("id_siklus") val cycleId: Long,
    @SerializedName("kode_siklus") val cycleCode: String? = null,
    @SerializedName("nama_siklus") val cycleName: String? = null,
    @SerializedName("status_siklus") val cycleStatus: String? = null,
    @SerializedName("id_kolam") val pondId: Long? = null,
    @SerializedName("nama_kolam") val pondName: String? = null,
    @SerializedName("status_kolam") val pondStatus: String? = null,
    @SerializedName("id_lokasi") val locationId: Long? = null,
    @SerializedName("nama_lokasi") val locationName: String? = null,
    @SerializedName("tanggal_panen") val harvestDate: String,
    @SerializedName("jumlah_ikan") val fishCount: Int = 0,
    @SerializedName("total_berat_kg") val totalWeightKg: Double,
    @SerializedName("harga_per_kg") val pricePerKg: Double,
    @SerializedName("total_pendapatan") val totalRevenue: Double,
    @SerializedName("nama_pembeli") val buyerName: String? = null,
    @SerializedName("keterangan") val notes: String? = null
)

data class HarvestRequest(
    @SerializedName("id_siklus") val cycleId: Long,
    @SerializedName("tanggal_panen") val harvestDate: String,
    @SerializedName("jumlah_ikan") val fishCount: Int,
    @SerializedName("total_berat_kg") val totalWeightKg: Double,
    @SerializedName("harga_per_kg") val pricePerKg: Double,
    @SerializedName("nama_pembeli") val buyerName: String? = null,
    @SerializedName("keterangan") val notes: String? = null
)

data class UserNoteDto(
    @SerializedName("id_catatan") val id: Long,
    @SerializedName("id_pengguna") val userId: Long = 0,
    @SerializedName("id_kolam") val pondId: Long? = null,
    @SerializedName("nama_kolam") val pondName: String? = null,
    @SerializedName("judul") val title: String,
    @SerializedName("isi") val content: String,
    @SerializedName("kategori") val category: String = "umum",
    @SerializedName("uuid_perangkat") val clientUuid: String? = null,
    @SerializedName("versi") val version: Int = 1,
    @SerializedName("dibuat_pada") val createdAt: String? = null,
    @SerializedName("diperbarui_pada") val updatedAt: String? = null,
    val isPendingSync: Boolean = false
)

data class UserNoteRequest(
    @SerializedName("id_kolam") val pondId: Long? = null,
    @SerializedName("judul") val title: String,
    @SerializedName("isi") val content: String,
    @SerializedName("kategori") val category: String = "umum",
    @SerializedName("uuid_perangkat") val clientUuid: String? = null
)

data class RecentActivityDto(
    @SerializedName("tipe") val type: String,
    @SerializedName("judul") val title: String,
    @SerializedName("deskripsi") val description: String,
    @SerializedName("waktu") val timestamp: String? = null,
    @SerializedName("nama_kolam") val pondName: String? = null,
    @SerializedName("referensi_id") val referenceId: Long? = null
)

data class CostCategoryStatDto(
    @SerializedName("kategori_biaya") val category: String,
    @SerializedName("total_biaya") val totalAmount: Double
)

data class HarvestEstimationDto(
    @SerializedName("id_siklus") val cycleId: Long,
    @SerializedName("kode_siklus") val cycleCode: String,
    @SerializedName("nama_siklus") val cycleName: String = "",
    @SerializedName("id_kolam") val pondId: Long,
    @SerializedName("nama_kolam") val pondName: String = "",
    @SerializedName("tanggal_mulai") val startDate: String = "",
    @SerializedName("target_umur_panen_bulan") val targetHarvestAgeMonths: Int = 4,
    @SerializedName("tanggal_estimasi_panen") val estimatedHarvestDate: String? = null,
    @SerializedName("umur_budidaya_hari") val cultivationAgeDays: Int = 0
)

data class PondPerformanceDto(
    @SerializedName("id_kolam") val pondId: Long,
    @SerializedName("kode_kolam") val pondCode: String = "",
    @SerializedName("nama_kolam") val pondName: String = "",
    @SerializedName("id_lokasi") val locationId: Long = 0,
    @SerializedName("nama_lokasi") val locationName: String = "",
    @SerializedName("status_kolam") val pondStatus: String = "kosong",
    @SerializedName("jumlah_siklus") val cycleCount: Int = 0,
    @SerializedName("kode_siklus_aktif") val activeCycleCode: String? = null,
    @SerializedName("tanggal_estimasi_panen") val estimatedHarvestDate: String? = null,
    @SerializedName("total_biaya_produksi") val totalCost: Double = 0.0,
    @SerializedName("total_penggunaan_pakan_kg") val totalFeedKg: Double = 0.0,
    @SerializedName("total_berat_panen_kg") val totalHarvestKg: Double = 0.0,
    @SerializedName("total_pendapatan") val totalRevenue: Double = 0.0,
    @SerializedName("keuntungan") val estimatedProfit: Double = 0.0,
    @SerializedName("hpp_per_kg") val hppPerKg: Double? = null,
    @SerializedName("estimasi_fcr") val fcr: Double? = null,
    @SerializedName("catatan_metrik") val metricNotes: List<String> = emptyList()
)

data class CycleComparisonDto(
    @SerializedName("id_siklus") val cycleId: Long,
    @SerializedName("kode_siklus") val cycleCode: String,
    @SerializedName("nama_siklus") val cycleName: String = "",
    @SerializedName("tanggal_mulai") val startDate: String = "",
    @SerializedName("tanggal_selesai") val endDate: String? = null,
    @SerializedName("target_umur_panen_bulan") val targetHarvestAgeMonths: Int = 4,
    @SerializedName("tanggal_estimasi_panen") val estimatedHarvestDate: String? = null,
    @SerializedName("umur_budidaya_hari") val cultivationAgeDays: Int = 0,
    @SerializedName("status") val status: String = "aktif",
    @SerializedName("jumlah_tebar_awal") val initialStockCount: Int = 0,
    @SerializedName("jumlah_ikan_panen") val totalHarvestFish: Int = 0,
    @SerializedName("id_kolam") val pondId: Long,
    @SerializedName("kode_kolam") val pondCode: String? = null,
    @SerializedName("nama_kolam") val pondName: String,
    @SerializedName("id_lokasi") val locationId: Long = 0,
    @SerializedName("nama_lokasi") val locationName: String = "",
    @SerializedName("total_biaya_produksi") val totalCost: Double,
    @SerializedName("total_penggunaan_pakan_kg") val totalFeedKg: Double = 0.0,
    @SerializedName("total_berat_panen_kg") val totalHarvestKg: Double,
    @SerializedName("total_pendapatan") val totalRevenue: Double,
    @SerializedName("keuntungan") val estimatedProfit: Double = 0.0,
    @SerializedName("hpp_per_kg") val hppPerKg: Double? = null,
    @SerializedName("estimasi_fcr") val fcr: Double? = null,
    @SerializedName("catatan_metrik") val metricNotes: List<String> = emptyList()
)

data class DashboardSummaryDto(
    @SerializedName("total_lokasi") val totalLocations: Int = 0,
    @SerializedName("total_kolam") val totalPonds: Int = 0,
    @SerializedName("jumlah_siklus_aktif") val activeCycles: Int = 0,
    @SerializedName("jumlah_siklus_dipanen") val harvestedCycles: Int = 0,
    @SerializedName("total_biaya_produksi") val totalCost: Double = 0.0,
    @SerializedName("total_penggunaan_pakan_kg") val totalFeedKg: Double = 0.0,
    @SerializedName("total_berat_panen_kg") val totalHarvestKg: Double = 0.0,
    @SerializedName("total_pendapatan") val totalRevenue: Double = 0.0,
    @SerializedName("keuntungan") val netProfit: Double = 0.0,
    @SerializedName("hpp_per_kg") val averageHppPerKg: Double? = null,
    @SerializedName("estimasi_fcr") val estimatedFcr: Double? = null,
    @SerializedName("jumlah_kategori_biaya") val costCategoryCount: Int = 0,
    @SerializedName("tanggal_estimasi_panen") val estimatedHarvestDate: String? = null,
    @SerializedName("daftar_estimasi_panen") val harvestEstimations: List<HarvestEstimationDto> = emptyList(),
    @SerializedName("catatan_metrik") val metricNotes: List<String> = emptyList(),
    @SerializedName("rincian_biaya_per_kategori") val costByCategory: List<CostCategoryStatDto> = emptyList(),
    @SerializedName("langganan") val subscription: SubscriptionSummaryDto? = null,
    @SerializedName("aktivitas_terkini") val recentActivities: List<RecentActivityDto> = emptyList(),
    @SerializedName("ringkasan_kinerja_kolam") val pondSummaryPerformances: List<PondPerformanceDto> = emptyList(),
    @SerializedName("ringkasan_kinerja_siklus") val pondPerformances: List<CycleComparisonDto> = emptyList()
)

data class FinancialSummaryDto(
    @SerializedName("total_biaya_produksi") val totalCost: Double = 0.0,
    @SerializedName("total_penggunaan_pakan_kg") val totalFeedKg: Double = 0.0,
    @SerializedName("total_berat_panen_kg") val totalHarvestKg: Double = 0.0,
    @SerializedName("total_pendapatan") val totalRevenue: Double = 0.0,
    @SerializedName("keuntungan") val netProfit: Double = 0.0,
    @SerializedName("hpp_per_kg") val hppPerKg: Double? = null,
    @SerializedName("estimasi_fcr") val estimatedFcr: Double? = null,
    @SerializedName("catatan_metrik") val metricNotes: List<String> = emptyList()
)

data class ReportDataDto(
    @SerializedName("jenis_laporan") val reportType: String,
    @SerializedName("dibuat_pada") val generatedAt: String,
    @SerializedName("ringkasan_keuangan") val financialSummary: FinancialSummaryDto? = null,
    @SerializedName("rincian_biaya_per_kategori") val costByCategory: List<CostCategoryStatDto> = emptyList(),
    @SerializedName("perbandingan_siklus") val comparisons: List<CycleComparisonDto> = emptyList(),
    @SerializedName("biaya_produksi") val costs: List<ProductionCostDto> = emptyList(),
    @SerializedName("pemberian_pakan") val feedings: List<FeedingDto> = emptyList(),
    @SerializedName("panen") val harvests: List<HarvestDto> = emptyList()
)
