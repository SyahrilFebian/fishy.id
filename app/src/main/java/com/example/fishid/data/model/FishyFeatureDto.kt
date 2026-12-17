package com.example.fishid.data.model

import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName

data class EntitlementsDto(
    @SerializedName("boleh_tambah_kolam") val canCreatePond: Boolean = true,
    @SerializedName("boleh_gunakan_chatbot") val canUseChatbot: Boolean = true,
    @SerializedName("boleh_laporan_lengkap") val canUseFullReports: Boolean = true,
    @SerializedName("boleh_ekspor_laporan") val canExportReports: Boolean = true,
    @SerializedName("boleh_bandingkan_siklus") val canCompareCycles: Boolean = true
)

data class SubscriptionSummaryDto(
    @SerializedName("paket") val plan: String = "gratis",
    @SerializedName("tingkat_efektif") val effectiveTier: String = "uji_coba",
    @SerializedName("status") val status: String = "aktif",
    @SerializedName("dalam_uji_coba") val inTrial: Boolean = true,
    @SerializedName("uji_coba_dimulai_pada") val trialStartedAt: String? = null,
    @SerializedName("uji_coba_berakhir_pada") val trialEndsAt: String? = null,
    @SerializedName("sisa_hari_uji_coba") val trialDaysRemaining: Int = 60,
    @SerializedName("premium_dimulai_pada") val premiumStartedAt: String? = null,
    @SerializedName("premium_berakhir_pada") val premiumExpiresAt: String? = null,
    @SerializedName("jumlah_kolam_terpakai") val pondsUsed: Int = 0,
    @SerializedName("batas_maksimal_kolam") val maxPonds: Int? = 2,
    @SerializedName("hak_akses") val entitlements: EntitlementsDto = EntitlementsDto()
)

data class SubscriptionPackageDto(
    @SerializedName("kode_paket") val code: String,
    @SerializedName("nama_paket") val name: String,
    @SerializedName("harga") val price: Double,
    @SerializedName("durasi_hari") val durationDays: Int? = null,
    @SerializedName("deskripsi") val description: String,
    @SerializedName("fitur") val features: List<String> = emptyList(),
    @SerializedName("catatan_simulasi") val simulationNote: String? = null
)

data class SubscriptionTransactionDto(
    @SerializedName("id_transaksi_langganan") val id: Long,
    @SerializedName("kode_paket") val planCode: String,
    @SerializedName("jumlah_pembayaran") val amount: Double,
    @SerializedName("status") val status: String,
    @SerializedName("keterangan") val notes: String? = null,
    @SerializedName("dibuat_pada") val createdAt: String
)

data class SubscriptionOverviewDto(
    @SerializedName("langganan") val subscription: SubscriptionSummaryDto,
    @SerializedName("daftar_paket") val packages: List<SubscriptionPackageDto> = emptyList(),
    @SerializedName("riwayat_transaksi") val transactions: List<SubscriptionTransactionDto> = emptyList(),
    @SerializedName("catatan") val note: String? = null
)

data class UpgradeSubscriptionRequest(
    @SerializedName("kode_paket") val planCode: String
)

data class ChatbotMessageDto(
    @SerializedName("id_pesan") val id: Long,
    @SerializedName("id_draf") val draftId: Long? = null,
    @SerializedName("pengirim") val sender: String,
    @SerializedName("isi_pesan") val messageText: String,
    @SerializedName("dibuat_pada") val createdAt: String = ""
)

data class ChatbotDraftDto(
    @SerializedName("id_draf") val id: Long,
    @SerializedName("pesan_asli") val rawMessage: String = "",
    @SerializedName("jenis_data") val recordType: String? = null,
    @SerializedName("status") val status: String,
    @SerializedName("muatan") val payload: JsonObject? = null,
    @SerializedName("kolom_kurang") val missingFields: List<String> = emptyList(),
    @SerializedName("ringkasan") val summaryText: String = "",
    @SerializedName("id_data_tersimpan") val createdRecordId: Long? = null
)

data class ChatbotMessagesResponseDto(
    @SerializedName("daftar_pesan") val messages: List<ChatbotMessageDto> = emptyList(),
    @SerializedName("draf_aktif") val activeDraft: ChatbotDraftDto? = null
)

data class ChatbotSendRequest(
    @SerializedName("pesan") val message: String,
    @SerializedName("id_draf") val draftId: Long? = null
)

data class ChatbotSendResponseDto(
    @SerializedName("pesan_bot") val botMessage: String = "",
    @SerializedName("draf") val draft: ChatbotDraftDto? = null,
    @SerializedName("daftar_pesan") val messages: List<ChatbotMessageDto> = emptyList()
)

data class SyncPullResponseDto(
    @SerializedName("waktu_server") val serverTime: String = "",
    @SerializedName("lokasi_budidaya") val locations: List<LocationDto> = emptyList(),
    @SerializedName("kolam") val ponds: List<PondDto> = emptyList(),
    @SerializedName("siklus_budidaya") val cycles: List<CycleDto> = emptyList(),
    @SerializedName("biaya_produksi") val costs: List<ProductionCostDto> = emptyList(),
    @SerializedName("pemberian_pakan") val feedings: List<FeedingDto> = emptyList(),
    @SerializedName("panen") val harvests: List<HarvestDto> = emptyList(),
    @SerializedName("catatan") val notes: List<UserNoteDto> = emptyList()
)

data class SyncOperationDto(
    @SerializedName("uuid_perangkat") val clientUuid: String,
    @SerializedName("jenis_entitas") val entityType: String,
    @SerializedName("aksi") val action: String,
    @SerializedName("id_server") val serverId: Long? = null,
    @SerializedName("versi_dasar") val baseVersion: Int? = null,
    @SerializedName("resolusi") val resolution: String? = null,
    @SerializedName("muatan") val payload: JsonObject
)

data class SyncPushRequestDto(
    @SerializedName("operasi") val operations: List<SyncOperationDto>
)

data class SyncOperationResultDto(
    @SerializedName("uuid_perangkat") val clientUuid: String,
    @SerializedName("jenis_entitas") val entityType: String,
    @SerializedName("status") val status: String,
    @SerializedName("id_server") val serverId: Long? = null,
    @SerializedName("versi") val version: Int? = null,
    @SerializedName("versi_server") val serverVersion: Int? = null,
    @SerializedName("data_server") val serverRecord: JsonObject? = null,
    @SerializedName("pesan") val message: String? = null
)

data class SyncPushResponseDto(
    @SerializedName("hasil") val results: List<SyncOperationResultDto> = emptyList()
)
