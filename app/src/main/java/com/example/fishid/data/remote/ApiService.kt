package com.example.fishid.data.remote

import com.example.fishid.data.model.*
import okhttp3.MultipartBody
import retrofit2.Response
import retrofit2.http.*

interface ApiService {

    // Cek kesehatan server & database Laravel
    @GET("kesehatan")
    suspend fun checkHealth(): Response<ApiResponse<HealthStatusDto>>

    // Autentikasi JWT
    @POST("autentikasi/daftar")
    suspend fun register(@Body request: RegisterRequest): Response<ApiResponse<AuthData>>

    @POST("autentikasi/masuk")
    suspend fun login(@Body request: LoginRequest): Response<ApiResponse<AuthData>>

    @GET("autentikasi/profil")
    suspend fun me(): Response<ApiResponse<UserDto>>

    @PUT("autentikasi/profil")
    suspend fun updateProfile(@Body request: UpdateProfileRequest): Response<ApiResponse<UserDto>>

    @Multipart
    @POST("autentikasi/profil/foto")
    suspend fun uploadProfilePhoto(@Part photo: MultipartBody.Part): Response<ApiResponse<UserDto>>

    @DELETE("autentikasi/profil/foto")
    suspend fun deleteProfilePhoto(): Response<ApiResponse<UserDto>>

    @PUT("autentikasi/kata-sandi")
    suspend fun changePassword(@Body request: ChangePasswordRequest): Response<ApiResponse<Unit>>

    @POST("autentikasi/keluar")
    suspend fun logout(): Response<ApiResponse<Unit>>

    // 1. Lokasi Budidaya
    @GET("lokasi-budidaya")
    suspend fun getLocations(@Query("cari") search: String? = null): Response<ApiResponse<List<LocationDto>>>

    @POST("lokasi-budidaya")
    suspend fun createLocation(@Body request: LocationRequest): Response<ApiResponse<LocationDto>>

    @PUT("lokasi-budidaya/{id_lokasi}")
    suspend fun updateLocation(@Path("id_lokasi") id: Long, @Body request: LocationRequest): Response<ApiResponse<LocationDto>>

    @DELETE("lokasi-budidaya/{id_lokasi}")
    suspend fun deleteLocation(@Path("id_lokasi") id: Long): Response<ApiResponse<Unit>>

    // 2. Kolam
    @GET("kolam")
    suspend fun getPonds(
        @Query("id_lokasi") locationId: Long? = null,
        @Query("cari") search: String? = null
    ): Response<ApiResponse<List<PondDto>>>

    @POST("kolam")
    suspend fun createPond(@Body request: PondRequest): Response<ApiResponse<PondDto>>

    @PUT("kolam/{id_kolam}")
    suspend fun updatePond(@Path("id_kolam") id: Long, @Body request: PondRequest): Response<ApiResponse<PondDto>>

    @DELETE("kolam/{id_kolam}")
    suspend fun deletePond(@Path("id_kolam") id: Long): Response<ApiResponse<Unit>>

    // 3. Siklus Budidaya & Perbandingan
    @GET("siklus-budidaya")
    suspend fun getCycles(
        @Query("id_lokasi") locationId: Long? = null,
        @Query("id_kolam") pondId: Long? = null,
        @Query("status") status: String? = null,
        @Query("cari") search: String? = null
    ): Response<ApiResponse<List<CycleDto>>>

    @GET("siklus-budidaya/perbandingan")
    suspend fun compareCycles(
        @Query("daftar_id_siklus") cycleIds: String? = null,
        @Query("id_lokasi") locationId: Long? = null,
        @Query("id_kolam") pondId: Long? = null
    ): Response<ApiResponse<List<CycleComparisonDto>>>

    @POST("siklus-budidaya")
    suspend fun createCycle(@Body request: CycleRequest): Response<ApiResponse<CycleDto>>

    @PUT("siklus-budidaya/{id_siklus}")
    suspend fun updateCycle(@Path("id_siklus") id: Long, @Body request: CycleRequest): Response<ApiResponse<CycleDto>>

    @PATCH("siklus-budidaya/{id_siklus}/status")
    suspend fun updateCycleStatus(
        @Path("id_siklus") id: Long,
        @Body request: CycleStatusRequest
    ): Response<ApiResponse<CycleDto>>

    @DELETE("siklus-budidaya/{id_siklus}")
    suspend fun deleteCycle(@Path("id_siklus") id: Long): Response<ApiResponse<Unit>>

    // 4. Biaya Produksi
    @GET("biaya-produksi")
    suspend fun getCosts(
        @Query("id_lokasi") locationId: Long? = null,
        @Query("id_kolam") pondId: Long? = null,
        @Query("id_siklus") cycleId: Long? = null,
        @Query("kategori_biaya") category: String? = null,
        @Query("tanggal_mulai") startDate: String? = null,
        @Query("tanggal_selesai") endDate: String? = null,
        @Query("cari") search: String? = null
    ): Response<ApiResponse<List<ProductionCostDto>>>

    @POST("biaya-produksi")
    suspend fun createCost(@Body request: ProductionCostRequest): Response<ApiResponse<ProductionCostDto>>

    @PUT("biaya-produksi/{id_biaya}")
    suspend fun updateCost(
        @Path("id_biaya") id: Long,
        @Body request: ProductionCostRequest
    ): Response<ApiResponse<ProductionCostDto>>

    @DELETE("biaya-produksi/{id_biaya}")
    suspend fun deleteCost(@Path("id_biaya") id: Long): Response<ApiResponse<Unit>>

    // 5. Pemberian Pakan
    @GET("pemberian-pakan")
    suspend fun getFeedings(
        @Query("id_lokasi") locationId: Long? = null,
        @Query("id_kolam") pondId: Long? = null,
        @Query("id_siklus") cycleId: Long? = null,
        @Query("tanggal_mulai") startDate: String? = null,
        @Query("tanggal_selesai") endDate: String? = null,
        @Query("cari") search: String? = null
    ): Response<ApiResponse<List<FeedingDto>>>

    @POST("pemberian-pakan")
    suspend fun createFeeding(@Body request: FeedingRequest): Response<ApiResponse<FeedingDto>>

    @PUT("pemberian-pakan/{id_pemberian_pakan}")
    suspend fun updateFeeding(@Path("id_pemberian_pakan") id: Long, @Body request: FeedingRequest): Response<ApiResponse<FeedingDto>>

    @DELETE("pemberian-pakan/{id_pemberian_pakan}")
    suspend fun deleteFeeding(@Path("id_pemberian_pakan") id: Long): Response<ApiResponse<Unit>>

    // 6. Panen Total
    @GET("panen")
    suspend fun getHarvests(
        @Query("id_lokasi") locationId: Long? = null,
        @Query("id_kolam") pondId: Long? = null,
        @Query("id_siklus") cycleId: Long? = null,
        @Query("tanggal_mulai") startDate: String? = null,
        @Query("tanggal_selesai") endDate: String? = null
    ): Response<ApiResponse<List<HarvestDto>>>

    @POST("panen")
    suspend fun createHarvest(@Body request: HarvestRequest): Response<ApiResponse<HarvestDto>>

    @PUT("panen/{id_panen}")
    suspend fun updateHarvest(@Path("id_panen") id: Long, @Body request: HarvestRequest): Response<ApiResponse<HarvestDto>>

    @DELETE("panen/{id_panen}")
    suspend fun deleteHarvest(@Path("id_panen") id: Long): Response<ApiResponse<Unit>>

    // 7. Dasbor Ringkasan
    @GET("dasbor/ringkasan")
    suspend fun getDashboardSummary(
        @Query("id_lokasi") locationId: Long? = null,
        @Query("id_kolam") pondId: Long? = null,
        @Query("id_siklus") cycleId: Long? = null,
        @Query("tanggal_mulai") startDate: String? = null,
        @Query("tanggal_selesai") endDate: String? = null
    ): Response<ApiResponse<DashboardSummaryDto>>

    // 8. Laporan & Evaluasi
    @GET("laporan")
    suspend fun getReports(
        @Query("jenis_laporan") type: String = "semua",
        @Query("id_lokasi") locationId: Long? = null,
        @Query("id_kolam") pondId: Long? = null,
        @Query("id_siklus") cycleId: Long? = null,
        @Query("kategori_biaya") category: String? = null,
        @Query("tanggal_mulai") startDate: String? = null,
        @Query("tanggal_selesai") endDate: String? = null
    ): Response<ApiResponse<ReportDataDto>>

    // 9. Langganan
    @GET("langganan")
    suspend fun getSubscription(): Response<ApiResponse<SubscriptionOverviewDto>>

    @POST("langganan/tingkatkan")
    suspend fun upgradeSubscription(@Body request: UpgradeSubscriptionRequest): Response<ApiResponse<SubscriptionSummaryDto>>

    @POST("langganan/turunkan")
    suspend fun downgradeSubscription(): Response<ApiResponse<SubscriptionSummaryDto>>

    // 10. Chatbot Dalam Aplikasi
    @GET("chatbot/pesan")
    suspend fun getChatbotMessages(): Response<ApiResponse<ChatbotMessagesResponseDto>>

    @POST("chatbot/pesan")
    suspend fun sendChatbotMessage(@Body request: ChatbotSendRequest): Response<ApiResponse<ChatbotSendResponseDto>>

    @POST("chatbot/konfirmasi/{id_draf}")
    suspend fun confirmChatbotDraft(@Path("id_draf") draftId: Long): Response<ApiResponse<ChatbotSendResponseDto>>

    @POST("chatbot/batal/{id_draf}")
    suspend fun cancelChatbotDraft(@Path("id_draf") draftId: Long): Response<ApiResponse<ChatbotSendResponseDto>>

    @DELETE("chatbot/pesan/{id_pesan}")
    suspend fun deleteChatbotMessage(@Path("id_pesan") messageId: Long): Response<ApiResponse<Unit>>

    // 11. Catatan Pembudidaya
    @GET("catatan")
    suspend fun getNotes(
        @Query("kategori") category: String? = null,
        @Query("id_kolam") pondId: Long? = null,
        @Query("cari") search: String? = null
    ): Response<ApiResponse<List<UserNoteDto>>>

    @POST("catatan")
    suspend fun createNote(@Body request: UserNoteRequest): Response<ApiResponse<UserNoteDto>>

    @PUT("catatan/{id_catatan}")
    suspend fun updateNote(
        @Path("id_catatan") id: Long,
        @Body request: UserNoteRequest
    ): Response<ApiResponse<UserNoteDto>>

    @DELETE("catatan/{id_catatan}")
    suspend fun deleteNote(@Path("id_catatan") id: Long): Response<ApiResponse<Unit>>

    // 12. Sinkronisasi Offline
    @GET("sinkronisasi/tarik")
    suspend fun syncPull(): Response<ApiResponse<SyncPullResponseDto>>

    @POST("sinkronisasi/kirim")
    suspend fun syncPush(@Body request: SyncPushRequestDto): Response<ApiResponse<SyncPushResponseDto>>
}
