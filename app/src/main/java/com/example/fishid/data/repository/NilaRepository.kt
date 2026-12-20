package com.example.fishid.data.repository

import com.example.fishid.data.local.OfflineDatabase
import com.example.fishid.data.local.OfflineStore
import com.example.fishid.data.local.TokenManager
import com.example.fishid.data.local.loadListSnapshot
import com.example.fishid.data.model.*
import com.example.fishid.data.remote.ApiNetworkException
import com.example.fishid.data.remote.ApiService
import com.example.fishid.data.remote.safeApiCall
import com.example.fishid.data.sync.ConnectivityChecker
import com.example.fishid.data.sync.ConnectivityMonitor
import com.example.fishid.data.sync.SyncManager
import com.example.fishid.data.sync.SyncQueueNotifier
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.abs

data class QueryFilter(
    val locationId: Long? = null,
    val pondId: Long? = null,
    val cycleId: Long? = null,
    val category: String? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val search: String? = null
) {
    fun cleanSearch(): String? = search?.trim()?.takeIf { it.isNotEmpty() }
    fun cleanStart(): String? = startDate?.trim()?.takeIf { it.isNotEmpty() }
    fun cleanEnd(): String? = endDate?.trim()?.takeIf { it.isNotEmpty() }
    fun cleanCategory(): String? = category?.trim()?.takeIf { it.isNotEmpty() }
}

data class DashboardCachedSnapshot(
    val summary: DashboardSummaryDto?,
    val locations: List<LocationDto>,
    val ponds: List<PondDto>,
    val cycles: List<CycleDto>,
    val recentFeedings: List<FeedingDto>
)

sealed interface DashboardFetchOutcome {
    data class Fresh(val summary: DashboardSummaryDto) : DashboardFetchOutcome
    data class CachedFallback(val summary: DashboardSummaryDto, val reason: String?) : DashboardFetchOutcome
    data class Error(val message: String) : DashboardFetchOutcome
}

data class ReportCachedSnapshot(
    val report: ReportDataDto?,
    val locations: List<LocationDto>,
    val ponds: List<PondDto>,
    val cycles: List<CycleDto>
)

data class FarmCachedSnapshot(
    val locations: List<LocationDto>,
    val ponds: List<PondDto>,
    val cycles: List<CycleDto>,
    val updatedAtMs: Long = 0L
)

data class CostCachedSnapshot(
    val costs: List<ProductionCostDto>,
    val locations: List<LocationDto>,
    val ponds: List<PondDto>,
    val cycles: List<CycleDto>,
    val updatedAtMs: Long = 0L
)

data class OperationsCachedSnapshot(
    val feedings: List<FeedingDto>,
    val harvests: List<HarvestDto>,
    val locations: List<LocationDto>,
    val ponds: List<PondDto>,
    val cycles: List<CycleDto>,
    val feedingsUpdatedAtMs: Long = 0L,
    val harvestsUpdatedAtMs: Long = 0L
)

sealed interface ReportFetchOutcome {
    data class Fresh(val report: ReportDataDto) : ReportFetchOutcome
    data class CachedFallback(val report: ReportDataDto, val reason: String?) : ReportFetchOutcome
    data class Error(val message: String) : ReportFetchOutcome
}

interface SupportingDataSource {
    suspend fun getLocations(search: String? = null): Result<List<LocationDto>>
    suspend fun getPonds(locationId: Long? = null, search: String? = null): Result<List<PondDto>>
    suspend fun getCycles(filter: QueryFilter = QueryFilter(), status: String? = null): Result<List<CycleDto>>
}

interface DashboardDataSource : SupportingDataSource {
    suspend fun loadCachedDashboardSnapshot(filter: QueryFilter = QueryFilter()): DashboardCachedSnapshot
    suspend fun getCachedRecentFeedings(filter: QueryFilter = QueryFilter(), limit: Int = 3): List<FeedingDto>
    suspend fun getDashboardSummary(filter: QueryFilter = QueryFilter()): Result<DashboardSummaryDto>
    suspend fun fetchDashboardSummaryWithSource(filter: QueryFilter = QueryFilter()): DashboardFetchOutcome
}

interface FarmDataSource : SupportingDataSource {
    suspend fun loadCachedFarmSnapshot(
        search: String? = null,
        locationId: Long? = null,
        pondId: Long? = null,
        cycleStatus: String? = null
    ): FarmCachedSnapshot? = null
    suspend fun createLocation(request: LocationRequest): Result<LocationDto>
    suspend fun updateLocation(id: Long, request: LocationRequest): Result<LocationDto>
    suspend fun deleteLocation(id: Long): Result<Unit>
    suspend fun createPond(request: PondRequest): Result<PondDto>
    suspend fun updatePond(id: Long, request: PondRequest): Result<PondDto>
    suspend fun deletePond(id: Long): Result<Unit>
    suspend fun loadCachedCycleComparisons(
        cycleIds: List<Long> = emptyList(),
        locationId: Long? = null,
        pondId: Long? = null
    ): List<CycleComparisonDto>? = null
    suspend fun compareCycles(
        cycleIds: List<Long> = emptyList(),
        locationId: Long? = null,
        pondId: Long? = null
    ): Result<List<CycleComparisonDto>>
    suspend fun createCycle(request: CycleRequest): Result<CycleDto>
    suspend fun updateCycle(id: Long, request: CycleRequest): Result<CycleDto>
    suspend fun updateCycleStatus(id: Long, status: String, endDate: String? = null): Result<CycleDto>
    suspend fun deleteCycle(id: Long): Result<Unit>
}

interface CostDataSource : SupportingDataSource {
    suspend fun loadCachedCosts(filter: QueryFilter = QueryFilter()): CostCachedSnapshot? = null
    suspend fun getCosts(filter: QueryFilter = QueryFilter()): Result<List<ProductionCostDto>>
    suspend fun createCost(request: ProductionCostRequest): Result<ProductionCostDto>
    suspend fun updateCost(id: Long, request: ProductionCostRequest, baseVersion: Int = 1): Result<ProductionCostDto>
    suspend fun deleteCost(id: Long, clientUuid: String? = null): Result<Unit>
}

interface OperationsDataSource : SupportingDataSource {
    suspend fun loadCachedOperations(filter: QueryFilter = QueryFilter()): OperationsCachedSnapshot? = null
    suspend fun getFeedings(filter: QueryFilter = QueryFilter()): Result<List<FeedingDto>>
    suspend fun createFeeding(request: FeedingRequest): Result<FeedingDto>
    suspend fun updateFeeding(id: Long, request: FeedingRequest, baseVersion: Int = 1): Result<FeedingDto>
    suspend fun deleteFeeding(id: Long, clientUuid: String? = null): Result<Unit>
    suspend fun getHarvests(filter: QueryFilter = QueryFilter()): Result<List<HarvestDto>>
    suspend fun createHarvest(request: HarvestRequest): Result<HarvestDto>
    suspend fun updateHarvest(id: Long, request: HarvestRequest): Result<HarvestDto>
    suspend fun deleteHarvest(id: Long): Result<Unit>
}

interface ChatbotDataSource {
    suspend fun getChatbotMessages(): Result<ChatbotMessagesResponseDto>
    suspend fun sendChatbotMessage(message: String, draftId: Long? = null): Result<ChatbotSendResponseDto>
    suspend fun confirmChatbotDraft(draftId: Long): Result<ChatbotSendResponseDto>
    suspend fun cancelChatbotDraft(draftId: Long): Result<ChatbotSendResponseDto>
}

interface ReportDataSource : SupportingDataSource {
    suspend fun loadCachedReportSnapshot(type: String, filter: QueryFilter = QueryFilter()): ReportCachedSnapshot
    suspend fun getReports(type: String, filter: QueryFilter = QueryFilter()): Result<ReportDataDto>
    suspend fun fetchReportWithSource(type: String, filter: QueryFilter = QueryFilter()): ReportFetchOutcome
}

internal object LocalQueryMatcher {
    fun matchesCost(c: ProductionCostDto, f: QueryFilter): Boolean {
        val q = f.cleanSearch()?.lowercase().orEmpty()
        return (f.cycleId == null || c.cycleId == f.cycleId) &&
            (f.pondId == null || c.pondId == f.pondId) &&
            (f.locationId == null || c.locationId == f.locationId) &&
            (f.cleanCategory() == null || c.category == f.cleanCategory()) &&
            (f.cleanStart() == null || c.costDate >= f.cleanStart()!!) &&
            (f.cleanEnd() == null || c.costDate <= f.cleanEnd()!!) &&
            (q.isEmpty() || c.itemName.lowercase().contains(q) || (c.notes ?: "").lowercase().contains(q))
    }

    fun matchesFeeding(item: FeedingDto, f: QueryFilter): Boolean {
        val q = f.cleanSearch()?.lowercase().orEmpty()
        return (f.cycleId == null || item.cycleId == f.cycleId) &&
            (f.pondId == null || item.pondId == f.pondId) &&
            (f.locationId == null || item.locationId == f.locationId) &&
            (f.cleanStart() == null || item.feedDate >= f.cleanStart()!!) &&
            (f.cleanEnd() == null || item.feedDate <= f.cleanEnd()!!) &&
            (q.isEmpty() || item.feedType.lowercase().contains(q) || (item.notes ?: "").lowercase().contains(q))
    }

    fun matchesHarvest(h: HarvestDto, f: QueryFilter): Boolean =
        (f.cycleId == null || h.cycleId == f.cycleId) &&
            (f.pondId == null || h.pondId == f.pondId) &&
            (f.locationId == null || h.locationId == f.locationId) &&
            (f.cleanStart() == null || h.harvestDate >= f.cleanStart()!!) &&
            (f.cleanEnd() == null || h.harvestDate <= f.cleanEnd()!!)
}

class NilaRepository private constructor(
    private val api: ApiService,
    private val offlineDb: OfflineStore,
    private val userIdProvider: () -> Long,
    private val connectivityMonitor: ConnectivityChecker,
    private val syncNotifier: SyncQueueNotifier,
    private val subscriptionSaver: (SubscriptionSummaryDto) -> Unit,
    private val attachedSyncManager: SyncManager?,
    private val ioDispatcher: CoroutineDispatcher
) : DashboardDataSource, FarmDataSource, CostDataSource, OperationsDataSource, ChatbotDataSource, ReportDataSource {

    constructor(
        api: ApiService,
        offlineDb: OfflineDatabase,
        tokenManager: TokenManager,
        connectivityMonitor: ConnectivityMonitor,
        syncManager: SyncManager,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ) : this(
        api = api,
        offlineDb = offlineDb,
        userIdProvider = { tokenManager.getUserId() },
        connectivityMonitor = connectivityMonitor,
        syncNotifier = syncManager,
        subscriptionSaver = { tokenManager.saveSubscription(it) },
        attachedSyncManager = syncManager,
        ioDispatcher = ioDispatcher
    )

    internal constructor(
        api: ApiService,
        offlineStore: OfflineStore,
        userIdProvider: () -> Long,
        connectivityChecker: ConnectivityChecker,
        syncNotifier: SyncQueueNotifier,
        subscriptionSaver: (SubscriptionSummaryDto) -> Unit = {},
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ) : this(
        api = api,
        offlineDb = offlineStore,
        userIdProvider = userIdProvider,
        connectivityMonitor = connectivityChecker,
        syncNotifier = syncNotifier,
        subscriptionSaver = subscriptionSaver,
        attachedSyncManager = null,
        ioDispatcher = ioDispatcher
    )

    val syncManager: SyncManager
        get() = attachedSyncManager ?: error("SyncManager is not attached in test instance")

    private val userId: Long get() = userIdProvider()

    private fun isNetworkError(t: Throwable): Boolean = t is ApiNetworkException

    private fun nextOfflineLocalId(): Long = -abs(System.nanoTime())

    private fun lookupCycleMeta(cycleId: Long): CycleDto? =
        offlineDb.loadListSnapshot<CycleDto>(userId, "cycles").find { it.id == cycleId }

    private fun lookupPondName(pondId: Long?): String? =
        pondId?.let { id -> offlineDb.loadListSnapshot<PondDto>(userId, "ponds").find { it.id == id }?.name }

    private inline fun <reified T> updateListSnapshotAsync(
        key: String,
        onlyIfPresent: Boolean = false,
        noinline transform: (List<T>) -> List<T>
    ) {
        offlineDb.updateListSnapshotAsync(userId, key, T::class.java, onlyIfPresent, transform)
    }

    private fun <T> mergePendingAndRemote(
        pending: List<T>,
        remote: List<T>,
        deletedServerIds: Set<Long>,
        idOf: (T) -> Long
    ): List<T> {
        val visiblePending = pending.filter { idOf(it) !in deletedServerIds }
        val pendingIds = visiblePending.map(idOf).toHashSet()
        val visibleRemote = remote.filter { idOf(it) !in deletedServerIds && idOf(it) !in pendingIds }
        return visiblePending + visibleRemote
    }

    private fun buildOfflineCostDto(
        localId: Long,
        clientUuid: String,
        request: ProductionCostRequest,
        version: Int
    ): ProductionCostDto {
        val cyc = lookupCycleMeta(request.cycleId)
        return ProductionCostDto(
            id = localId,
            cycleId = request.cycleId,
            cycleCode = cyc?.cycleCode,
            cycleName = cyc?.name,
            pondId = cyc?.pondId,
            pondName = cyc?.pondName,
            locationId = cyc?.locationId,
            locationName = cyc?.locationName,
            costDate = request.costDate,
            category = request.category,
            itemName = request.itemName,
            quantity = request.quantity,
            unit = request.unit,
            unitPrice = request.unitPrice,
            totalAmount = request.quantity * request.unitPrice,
            notes = request.notes,
            clientUuid = clientUuid,
            version = version,
            isPendingSync = true
        )
    }

    private fun buildOfflineFeedingDto(
        localId: Long,
        clientUuid: String,
        request: FeedingRequest,
        version: Int
    ): FeedingDto {
        val cyc = lookupCycleMeta(request.cycleId)
        return FeedingDto(
            id = localId,
            cycleId = request.cycleId,
            cycleCode = cyc?.cycleCode,
            pondId = cyc?.pondId,
            pondName = cyc?.pondName,
            locationId = cyc?.locationId,
            locationName = cyc?.locationName,
            feedDate = request.feedDate,
            feedTime = request.feedTime,
            feedType = request.feedType,
            feedKg = request.feedKg,
            feedCost = request.feedCost,
            notes = request.notes,
            clientUuid = clientUuid,
            version = version,
            isPendingSync = true
        )
    }

    private fun buildOfflineNoteDto(
        localId: Long,
        clientUuid: String,
        request: UserNoteRequest,
        version: Int,
        createdAt: String? = null,
        updatedAt: String
    ): UserNoteDto = UserNoteDto(
        id = localId,
        userId = userId,
        pondId = request.pondId,
        pondName = lookupPondName(request.pondId),
        title = request.title,
        content = request.content,
        category = request.category,
        clientUuid = clientUuid,
        version = version,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isPendingSync = true
    )

    override suspend fun loadCachedFarmSnapshot(
        search: String?,
        locationId: Long?,
        pondId: Long?,
        cycleStatus: String?
    ): FarmCachedSnapshot = withContext(ioDispatcher) {
        val locs = loadLocationsFromCache(search)
        val ponds = loadPondsFromCache(locationId, search)
        val cycles = loadCyclesFromCache(
            QueryFilter(locationId = locationId, pondId = pondId, search = search),
            cycleStatus
        )
        val updatedAt = maxOf(
            offlineDb.getSnapshotUpdatedAtMs(userId, "locations"),
            offlineDb.getSnapshotUpdatedAtMs(userId, "ponds"),
            offlineDb.getSnapshotUpdatedAtMs(userId, "cycles")
        )
        FarmCachedSnapshot(locations = locs, ponds = ponds, cycles = cycles, updatedAtMs = updatedAt)
    }

    // --- Lokasi Budidaya ---
    override suspend fun getLocations(search: String?): Result<List<LocationDto>> = withContext(ioDispatcher) {
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            return@withContext Result.success(loadLocationsFromCache(search))
        }
        val result = safeApiCall { api.getLocations(search?.trim()?.takeIf { it.isNotEmpty() }) }
        result.onSuccess {
            if (search.isNullOrBlank()) {
                offlineDb.saveSnapshotAsync(userId, "locations", it, LocationDto::class.java)
            }
        }
        result
    }

    private fun loadLocationsFromCache(search: String?): List<LocationDto> {
        val cached = offlineDb.loadListSnapshot<LocationDto>(userId, "locations")
        val q = search?.trim()?.lowercase().orEmpty()
        return if (q.isEmpty()) cached else cached.filter { it.name.lowercase().contains(q) }
    }

    override suspend fun createLocation(request: LocationRequest): Result<LocationDto> = withContext(ioDispatcher) {
        safeApiCall { api.createLocation(request) }.onSuccess { created ->
            updateListSnapshotAsync<LocationDto>("locations") { current ->
                listOf(created) + current.filterNot { it.id == created.id }
            }
        }
    }

    override suspend fun updateLocation(id: Long, request: LocationRequest): Result<LocationDto> = withContext(ioDispatcher) {
        safeApiCall { api.updateLocation(id, request) }.onSuccess { updated ->
            updateListSnapshotAsync<LocationDto>("locations", onlyIfPresent = true) { current ->
                current.map { if (it.id == updated.id) updated else it }
            }
        }
    }

    override suspend fun deleteLocation(id: Long): Result<Unit> = withContext(ioDispatcher) {
        safeApiCall { api.deleteLocation(id) }.onSuccess {
            updateListSnapshotAsync<LocationDto>("locations", onlyIfPresent = true) { current ->
                current.filterNot { it.id == id }
            }
            updateListSnapshotAsync<PondDto>("ponds", onlyIfPresent = true) { current ->
                current.filterNot { it.locationId == id }
            }
        }
    }

    // --- Kolam ---
    override suspend fun getPonds(locationId: Long?, search: String?): Result<List<PondDto>> = withContext(ioDispatcher) {
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            return@withContext Result.success(loadPondsFromCache(locationId, search))
        }
        val result = safeApiCall { api.getPonds(locationId, search?.trim()?.takeIf { it.isNotEmpty() }) }
        result.onSuccess {
            if (locationId == null && search.isNullOrBlank()) {
                offlineDb.saveSnapshotAsync(userId, "ponds", it, PondDto::class.java)
            }
        }
        result
    }

    private fun loadPondsFromCache(locationId: Long?, search: String?): List<PondDto> {
        val cached = offlineDb.loadListSnapshot<PondDto>(userId, "ponds")
        val q = search?.trim()?.lowercase().orEmpty()
        return cached.filter { p ->
            (locationId == null || p.locationId == locationId) &&
                (q.isEmpty() || p.name.lowercase().contains(q) || p.code.lowercase().contains(q))
        }
    }

    override suspend fun createPond(request: PondRequest): Result<PondDto> = withContext(ioDispatcher) {
        safeApiCall { api.createPond(request) }.onSuccess { created ->
            updateListSnapshotAsync<PondDto>("ponds") { current ->
                listOf(created) + current.filterNot { it.id == created.id }
            }
        }
    }

    override suspend fun updatePond(id: Long, request: PondRequest): Result<PondDto> = withContext(ioDispatcher) {
        safeApiCall { api.updatePond(id, request) }.onSuccess { updated ->
            updateListSnapshotAsync<PondDto>("ponds", onlyIfPresent = true) { current ->
                current.map { if (it.id == updated.id) updated else it }
            }
        }
    }

    override suspend fun deletePond(id: Long): Result<Unit> = withContext(ioDispatcher) {
        safeApiCall { api.deletePond(id) }.onSuccess {
            updateListSnapshotAsync<PondDto>("ponds", onlyIfPresent = true) { current ->
                current.filterNot { it.id == id }
            }
            updateListSnapshotAsync<CycleDto>("cycles", onlyIfPresent = true) { current ->
                current.filterNot { it.pondId == id }
            }
        }
    }

    // --- Siklus Budidaya & Perbandingan ---
    override suspend fun getCycles(filter: QueryFilter, status: String?): Result<List<CycleDto>> = withContext(ioDispatcher) {
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            return@withContext Result.success(loadCyclesFromCache(filter, status))
        }
        val result = safeApiCall {
            api.getCycles(filter.locationId, filter.pondId, status, filter.cleanSearch())
        }
        result.onSuccess {
            if (filter == QueryFilter() && status == null) {
                offlineDb.saveSnapshotAsync(userId, "cycles", it, CycleDto::class.java)
            }
        }
        result
    }

    private fun loadCyclesFromCache(filter: QueryFilter, status: String?): List<CycleDto> {
        val cached = offlineDb.loadListSnapshot<CycleDto>(userId, "cycles")
        val q = filter.cleanSearch()?.lowercase().orEmpty()
        return cached.filter { c ->
            (filter.locationId == null || c.locationId == filter.locationId) &&
                (filter.pondId == null || c.pondId == filter.pondId) &&
                (status == null || c.status == status) &&
                (q.isEmpty() || c.cycleCode.lowercase().contains(q) || c.name.lowercase().contains(q))
        }
    }

    private fun comparisonCacheKey(
        cycleIds: List<Long>,
        locationId: Long?,
        pondId: Long?
    ): String {
        val normalizedIds = cycleIds.filter { it > 0L }.distinct().sorted()
        return if (normalizedIds.isEmpty() && locationId == null && pondId == null) {
            "comparisons_all"
        } else {
            "comparisons_${normalizedIds.joinToString("-")}_${locationId ?: 0}_${pondId ?: 0}"
        }
    }

    private fun filterComparisonsLocal(
        items: List<CycleComparisonDto>,
        cycleIds: List<Long>,
        locationId: Long?,
        pondId: Long?
    ): List<CycleComparisonDto> {
        val requestedIds = cycleIds.filter { it > 0L }.toSet()
        return items.filter { item ->
            (locationId == null || item.locationId == locationId) &&
                (pondId == null || item.pondId == pondId) &&
                if (requestedIds.isNotEmpty()) {
                    requestedIds.contains(item.cycleId)
                } else {
                    item.status != "ditutup"
                }
        }.sortedByDescending { it.cycleId }
    }

    private fun applyPendingOfflineDelta(items: List<CycleComparisonDto>): List<CycleComparisonDto> {
        val pendingCosts = offlineDb.getPendingDisplayItems(userId, "biaya_produksi", ProductionCostDto::class.java)
            .filter { it.id < 0L }
        val pendingFeedings = offlineDb.getPendingDisplayItems(userId, "pemberian_pakan", FeedingDto::class.java)
            .filter { it.id < 0L }
        if (pendingCosts.isEmpty() && pendingFeedings.isEmpty()) return items

        val extraCostByCycle = pendingCosts.groupBy { it.cycleId }
            .mapValues { (_, list) -> list.sumOf { it.totalAmount } }
        val extraFeedByCycle = pendingFeedings.groupBy { it.cycleId }
            .mapValues { (_, list) -> list.sumOf { it.feedKg } }

        return items.map { item ->
            val extraCost = extraCostByCycle[item.cycleId] ?: 0.0
            val extraFeed = extraFeedByCycle[item.cycleId] ?: 0.0
            if (extraCost == 0.0 && extraFeed == 0.0) {
                item
            } else {
                val nextCost = item.totalCost + extraCost
                val nextFeed = item.totalFeedKg + extraFeed
                val nextProfit = item.totalRevenue - nextCost
                val nextHpp = if (item.totalHarvestKg > 0.0) {
                    kotlin.math.round((nextCost / item.totalHarvestKg) * 100.0) / 100.0
                } else {
                    item.hppPerKg
                }
                item.copy(
                    totalCost = nextCost,
                    totalFeedKg = nextFeed,
                    estimatedProfit = nextProfit,
                    hppPerKg = nextHpp
                )
            }
        }
    }

    private fun synthesizeComparisonsFromLocalSnapshots(
        cycleIds: List<Long>,
        locationId: Long?,
        pondId: Long?
    ): List<CycleComparisonDto>? {
        val cycleListType = TypeToken.getParameterized(List::class.java, CycleDto::class.java).type
        val cachedCycles = offlineDb.loadSnapshot<List<CycleDto>>(userId, "cycles", cycleListType) ?: return null
        val requestedIds = cycleIds.filter { it > 0L }.toSet()
        val matchingCycles = cachedCycles.filter { c ->
            val resolvedLocId = c.locationId
            (locationId == null || resolvedLocId == locationId) &&
                (pondId == null || c.pondId == pondId) &&
                if (requestedIds.isNotEmpty()) {
                    requestedIds.contains(c.id)
                } else {
                    c.status != "ditutup"
                }
        }.sortedByDescending { it.id }

        if (matchingCycles.isEmpty()) return emptyList()

        val pondsById = offlineDb.loadListSnapshot<PondDto>(userId, "ponds").associateBy { it.id }
        val locationsById = offlineDb.loadListSnapshot<LocationDto>(userId, "locations").associateBy { it.id }

        val pendingCosts = offlineDb.getPendingDisplayItems(userId, "biaya_produksi", ProductionCostDto::class.java)
        val deletedCostIds = offlineDb.getPendingDeletedServerIds(userId, "biaya_produksi")
        val allCosts = mergePendingAndRemote(
            pendingCosts,
            offlineDb.loadListSnapshot(userId, "costs"),
            deletedCostIds
        ) { it.id }.groupBy { it.cycleId }

        val pendingFeedings = offlineDb.getPendingDisplayItems(userId, "pemberian_pakan", FeedingDto::class.java)
        val deletedFeedIds = offlineDb.getPendingDeletedServerIds(userId, "pemberian_pakan")
        val allFeedings = mergePendingAndRemote(
            pendingFeedings,
            offlineDb.loadListSnapshot(userId, "feedings"),
            deletedFeedIds
        ) { it.id }.groupBy { it.cycleId }

        val allHarvests = offlineDb.loadListSnapshot<HarvestDto>(userId, "harvests").groupBy { it.cycleId }

        return matchingCycles.map { c ->
            val pond = pondsById[c.pondId]
            val resolvedLocId = c.locationId ?: pond?.locationId ?: 0L
            val location = locationsById[resolvedLocId]
            val totalCost = (allCosts[c.id] ?: emptyList()).sumOf { it.totalAmount }
            val totalFeedKg = (allFeedings[c.id] ?: emptyList()).sumOf { it.feedKg }
            val cycleHarvests = allHarvests[c.id] ?: emptyList()
            val totalHarvestKg = cycleHarvests.sumOf { it.totalWeightKg }
            val totalHarvestFish = cycleHarvests.sumOf { it.fishCount }
            val totalRevenue = cycleHarvests.sumOf { it.totalRevenue }
            val hpp = if (totalHarvestKg > 0.0) {
                kotlin.math.round((totalCost / totalHarvestKg) * 100.0) / 100.0
            } else {
                null
            }
            CycleComparisonDto(
                cycleId = c.id,
                cycleCode = c.cycleCode,
                cycleName = c.name,
                startDate = c.startDate,
                endDate = c.endDate,
                targetHarvestAgeMonths = c.targetHarvestAgeMonths,
                estimatedHarvestDate = c.estimatedHarvestDate,
                cultivationAgeDays = c.cultivationAgeDays,
                status = c.status,
                initialStockCount = c.initialStockCount,
                totalHarvestFish = totalHarvestFish,
                pondId = c.pondId,
                pondCode = c.pondCode ?: pond?.code,
                pondName = c.pondName ?: pond?.name ?: "-",
                locationId = resolvedLocId,
                locationName = c.locationName ?: location?.name ?: "",
                totalCost = totalCost,
                totalFeedKg = totalFeedKg,
                totalHarvestKg = totalHarvestKg,
                totalRevenue = totalRevenue,
                estimatedProfit = totalRevenue - totalCost,
                hppPerKg = hpp
            )
        }
    }

    private fun loadCachedCycleComparisonsInternal(
        cycleIds: List<Long>,
        locationId: Long?,
        pondId: Long?
    ): List<CycleComparisonDto>? {
        val listType = TypeToken.getParameterized(List::class.java, CycleComparisonDto::class.java).type
        val requestedIds = cycleIds.filter { it > 0L }.distinct()
        val exactKey = comparisonCacheKey(cycleIds, locationId, pondId)

        offlineDb.loadSnapshot<List<CycleComparisonDto>>(userId, exactKey, listType)?.let { exact ->
            return applyPendingOfflineDelta(filterComparisonsLocal(exact, cycleIds, locationId, pondId))
        }

        val master = offlineDb.loadSnapshot<List<CycleComparisonDto>>(userId, "comparisons_all", listType)
        if (master != null) {
            val filtered = filterComparisonsLocal(master, cycleIds, locationId, pondId)
            val coveredIds = filtered.map { it.cycleId }.toSet()
            if (requestedIds.isEmpty() || coveredIds.containsAll(requestedIds)) {
                return applyPendingOfflineDelta(filtered)
            }
        }

        val reportType = object : TypeToken<ReportDataDto>() {}.type
        val cachedReport = offlineDb.loadSnapshot<ReportDataDto>(userId, "report_semua", reportType)
        if (cachedReport != null) {
            val filtered = filterComparisonsLocal(cachedReport.comparisons, cycleIds, locationId, pondId)
            val coveredIds = filtered.map { it.cycleId }.toSet()
            if (requestedIds.isEmpty() || coveredIds.containsAll(requestedIds)) {
                return applyPendingOfflineDelta(filtered)
            }
        }

        val dashType = object : TypeToken<DashboardSummaryDto>() {}.type
        val cachedDash = offlineDb.loadSnapshot<DashboardSummaryDto>(userId, "dashboard", dashType)
        if (cachedDash != null) {
            val filtered = filterComparisonsLocal(cachedDash.pondPerformances, cycleIds, locationId, pondId)
            val coveredIds = filtered.map { it.cycleId }.toSet()
            if (requestedIds.isEmpty() || coveredIds.containsAll(requestedIds)) {
                return applyPendingOfflineDelta(filtered)
            }
        }

        return synthesizeComparisonsFromLocalSnapshots(cycleIds, locationId, pondId)
    }

    override suspend fun loadCachedCycleComparisons(
        cycleIds: List<Long>,
        locationId: Long?,
        pondId: Long?
    ): List<CycleComparisonDto>? = withContext(ioDispatcher) {
        loadCachedCycleComparisonsInternal(cycleIds, locationId, pondId)
    }

    override suspend fun compareCycles(
        cycleIds: List<Long>,
        locationId: Long?,
        pondId: Long?
    ): Result<List<CycleComparisonDto>> = withContext(ioDispatcher) {
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            val fallback = loadCachedCycleComparisonsInternal(cycleIds, locationId, pondId)
            return@withContext if (fallback != null) {
                Result.success(fallback)
            } else {
                Result.failure(ApiNetworkException("Mode offline aktif. Hubungkan jaringan untuk membandingkan siklus."))
            }
        }

        val idsParam = cycleIds.filter { it > 0L }.distinct().takeIf { it.isNotEmpty() }?.joinToString(",")
        val result = safeApiCall {
            api.compareCycles(idsParam, locationId, pondId)
        }

        result.onSuccess { serverList ->
            val key = comparisonCacheKey(cycleIds, locationId, pondId)
            offlineDb.saveSnapshotAsync(userId, key, serverList, CycleComparisonDto::class.java)
            if (locationId == null && pondId == null && cycleIds.isNotEmpty()) {
                val cachedCycles = offlineDb.loadListSnapshot<CycleDto>(userId, "cycles")
                val activeCycleIds = cachedCycles.filter { it.status != "ditutup" }.map { it.id }.toSet()
                val fetchedIds = serverList.map { it.cycleId }.toSet()
                if (activeCycleIds.isNotEmpty() && fetchedIds.containsAll(activeCycleIds)) {
                    offlineDb.saveSnapshotAsync(
                        userId,
                        "comparisons_all",
                        serverList.filter { it.status != "ditutup" },
                        CycleComparisonDto::class.java
                    )
                } else {
                    val byId = serverList.associateBy { it.cycleId }
                    updateListSnapshotAsync<CycleComparisonDto>("comparisons_all", onlyIfPresent = true) { current ->
                        current.map { existing -> byId[existing.cycleId] ?: existing }
                    }
                }
            }
        }

        if (result.isFailure) {
            val err = result.exceptionOrNull()
            if (err != null && isNetworkError(err)) {
                loadCachedCycleComparisonsInternal(cycleIds, locationId, pondId)?.let { cached ->
                    return@withContext Result.success(cached)
                }
            }
        }

        result
    }

    override suspend fun createCycle(request: CycleRequest): Result<CycleDto> = withContext(ioDispatcher) {
        safeApiCall(allowOfflineMessage = false) { api.createCycle(request) }.onSuccess { created ->
            updateListSnapshotAsync<CycleDto>("cycles") { current ->
                listOf(created) + current.filterNot { it.id == created.id }
            }
            if (created.status == "aktif") {
                updateListSnapshotAsync<PondDto>("ponds", onlyIfPresent = true) { current ->
                    current.map { p ->
                        if (p.id == created.pondId) p.copy(status = "aktif", activeCycleCode = created.cycleCode) else p
                    }
                }
            }
        }
    }

    override suspend fun updateCycle(id: Long, request: CycleRequest): Result<CycleDto> = withContext(ioDispatcher) {
        safeApiCall(allowOfflineMessage = false) { api.updateCycle(id, request) }.onSuccess { updated ->
            updateListSnapshotAsync<CycleDto>("cycles", onlyIfPresent = true) { current ->
                current.map { if (it.id == updated.id) updated else it }
            }
            updateListSnapshotAsync<CycleComparisonDto>("comparisons_all", onlyIfPresent = true) { current ->
                if (updated.status == "ditutup") {
                    current.filterNot { it.cycleId == updated.id }
                } else {
                    current.map { c ->
                        if (c.cycleId == updated.id) {
                            c.copy(
                                cycleCode = updated.cycleCode,
                                cycleName = updated.name,
                                status = updated.status,
                                startDate = updated.startDate,
                                endDate = updated.endDate,
                                initialStockCount = updated.initialStockCount
                            )
                        } else c
                    }
                }
            }
            updateListSnapshotAsync<PondDto>("ponds", onlyIfPresent = true) { current ->
                current.map { p ->
                    when {
                        p.id != updated.pondId -> p
                        p.status == "perawatan" -> p
                        updated.status == "aktif" -> p.copy(status = "aktif", activeCycleCode = updated.cycleCode)
                        p.activeCycleCode == updated.cycleCode || updated.status == "ditutup" ->
                            p.copy(status = "kosong", activeCycleCode = null)
                        else -> p
                    }
                }
            }
        }
    }

    override suspend fun updateCycleStatus(id: Long, status: String, endDate: String?): Result<CycleDto> =
        withContext(ioDispatcher) {
            safeApiCall(allowOfflineMessage = false) {
                api.updateCycleStatus(id, CycleStatusRequest(status, endDate))
            }.onSuccess { updated ->
                updateListSnapshotAsync<CycleDto>("cycles", onlyIfPresent = true) { current ->
                    current.map { if (it.id == updated.id) updated else it }
                }
                updateListSnapshotAsync<CycleComparisonDto>("comparisons_all", onlyIfPresent = true) { current ->
                    if (updated.status == "ditutup") {
                        current.filterNot { it.cycleId == updated.id }
                    } else {
                        current.map { c ->
                            if (c.cycleId == updated.id) {
                                c.copy(status = updated.status, endDate = updated.endDate)
                            } else c
                        }
                    }
                }
                if (updated.status == "ditutup" || updated.status == "dipanen") {
                    updateListSnapshotAsync<PondDto>("ponds", onlyIfPresent = true) { current ->
                        current.map { p ->
                            if (p.id == updated.pondId && p.status != "perawatan") {
                                p.copy(status = "kosong", activeCycleCode = null)
                            } else p
                        }
                    }
                }
            }
        }

    override suspend fun deleteCycle(id: Long): Result<Unit> = withContext(ioDispatcher) {
        safeApiCall(allowOfflineMessage = false) { api.deleteCycle(id) }.onSuccess {
            updateListSnapshotAsync<CycleDto>("cycles", onlyIfPresent = true) { current ->
                current.filterNot { it.id == id }
            }
            updateListSnapshotAsync<CycleComparisonDto>("comparisons_all", onlyIfPresent = true) { current ->
                current.filterNot { it.cycleId == id }
            }
        }
    }

    // --- Biaya Produksi (Mendukung Mode Offline) ---
    override suspend fun loadCachedCosts(filter: QueryFilter): CostCachedSnapshot = withContext(ioDispatcher) {
        val pending = offlineDb.getPendingDisplayItems(userId, "biaya_produksi", ProductionCostDto::class.java)
            .map { it.copy(isPendingSync = true) }
        val deletedIds = offlineDb.getPendingDeletedServerIds(userId, "biaya_produksi")
        val cached = offlineDb.loadListSnapshot<ProductionCostDto>(userId, "costs")
        val merged = mergePendingAndRemote(pending, cached, deletedIds) { it.id }
        CostCachedSnapshot(
            costs = filterCostsLocal(merged, filter),
            locations = offlineDb.loadListSnapshot(userId, "locations"),
            ponds = offlineDb.loadListSnapshot(userId, "ponds"),
            cycles = offlineDb.loadListSnapshot(userId, "cycles"),
            updatedAtMs = offlineDb.getSnapshotUpdatedAtMs(userId, "costs")
        )
    }

    override suspend fun getCosts(filter: QueryFilter): Result<List<ProductionCostDto>> =
        withContext(ioDispatcher) {
            val pending = offlineDb.getPendingDisplayItems(userId, "biaya_produksi", ProductionCostDto::class.java)
                .map { it.copy(isPendingSync = true) }
            val deletedIds = offlineDb.getPendingDeletedServerIds(userId, "biaya_produksi")

            if (!connectivityMonitor.checkCurrentConnectivity()) {
                val cached = offlineDb.loadListSnapshot<ProductionCostDto>(userId, "costs")
                val merged = mergePendingAndRemote(pending, cached, deletedIds) { it.id }
                return@withContext Result.success(filterCostsLocal(merged, filter))
            }

            val result = safeApiCall {
                api.getCosts(
                    filter.locationId, filter.pondId, filter.cycleId,
                    filter.cleanCategory(), filter.cleanStart(), filter.cleanEnd(), filter.cleanSearch()
                )
            }
            result.onSuccess {
                if (filter == QueryFilter()) {
                    offlineDb.saveSnapshotAsync(userId, "costs", it, ProductionCostDto::class.java)
                }
            }
            result.map { serverList ->
                val filteredPending = filterCostsLocal(pending, filter)
                mergePendingAndRemote(filteredPending, serverList, deletedIds) { it.id }
            }
        }

    private fun filterCostsLocal(list: List<ProductionCostDto>, f: QueryFilter): List<ProductionCostDto> =
        list.filter { LocalQueryMatcher.matchesCost(it, f) }

    override suspend fun createCost(request: ProductionCostRequest): Result<ProductionCostDto> = withContext(ioDispatcher) {
        val clientUuid = request.clientUuid ?: UUID.randomUUID().toString()
        val reqWithUuid = request.copy(clientUuid = clientUuid)

        if (!connectivityMonitor.checkCurrentConnectivity()) {
            val offlineDto = buildOfflineCostDto(nextOfflineLocalId(), clientUuid, request, version = 1)
            offlineDb.enqueueOperation(userId, clientUuid, "biaya_produksi", "buat", null, null, reqWithUuid, offlineDto)
            syncNotifier.refreshQueueCounts()
            return@withContext Result.success(offlineDto)
        }

        val remote = safeApiCall { api.createCost(reqWithUuid) }
        remote.onSuccess { created ->
            updateListSnapshotAsync<ProductionCostDto>("costs") { current ->
                listOf(created) + current.filterNot { it.id == created.id }
            }
        }
        remote.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            val offlineDto = buildOfflineCostDto(nextOfflineLocalId(), clientUuid, request, version = 1)
            offlineDb.enqueueOperation(userId, clientUuid, "biaya_produksi", "buat", null, null, reqWithUuid, offlineDto)
            syncNotifier.refreshQueueCounts()
            offlineDto
        }
    }

    override suspend fun updateCost(id: Long, request: ProductionCostRequest, baseVersion: Int): Result<ProductionCostDto> =
        withContext(ioDispatcher) {
            if (id < 0) {
                val existingUuid = request.clientUuid?.takeIf { it.isNotBlank() }
                    ?: offlineDb.findPendingClientUuidByLocalId(userId, "biaya_produksi", id)
                    ?: UUID.randomUUID().toString()
                val reqWithUuid = request.copy(clientUuid = existingUuid)
                val dto = buildOfflineCostDto(id, existingUuid, request, version = 1)
                offlineDb.updatePendingCreateOperation(userId, existingUuid, "biaya_produksi", reqWithUuid, dto)
                syncNotifier.refreshQueueCounts()
                return@withContext Result.success(dto)
            }
            if (!connectivityMonitor.checkCurrentConnectivity()) {
                val clientUuid = UUID.randomUUID().toString()
                val dto = buildOfflineCostDto(id, clientUuid, request, version = baseVersion)
                offlineDb.enqueueOperation(userId, clientUuid, "biaya_produksi", "ubah", id, baseVersion, request, dto)
                syncNotifier.refreshQueueCounts()
                return@withContext Result.success(dto)
            }
            val remote = safeApiCall { api.updateCost(id, request) }
            remote.onSuccess { updated ->
                updateListSnapshotAsync<ProductionCostDto>("costs", onlyIfPresent = true) { current ->
                    current.map { if (it.id == updated.id) updated else it }
                }
            }
            remote.recoverCatching { err ->
                if (!isNetworkError(err)) throw err
                val clientUuid = UUID.randomUUID().toString()
                val dto = buildOfflineCostDto(id, clientUuid, request, version = baseVersion)
                offlineDb.enqueueOperation(userId, clientUuid, "biaya_produksi", "ubah", id, baseVersion, request, dto)
                syncNotifier.refreshQueueCounts()
                dto
            }
        }

    override suspend fun deleteCost(id: Long, clientUuid: String?): Result<Unit> = withContext(ioDispatcher) {
        if (id < 0) {
            val existingUuid = clientUuid?.takeIf { it.isNotBlank() }
                ?: offlineDb.findPendingClientUuidByLocalId(userId, "biaya_produksi", id)
            if (existingUuid != null) {
                offlineDb.deletePendingOperation(userId, existingUuid)
                syncNotifier.refreshQueueCounts()
            }
            return@withContext Result.success(Unit)
        }
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            offlineDb.enqueueOperation(userId, UUID.randomUUID().toString(), "biaya_produksi", "hapus", id, null, emptyMap<String, Any>())
            syncNotifier.refreshQueueCounts()
            return@withContext Result.success(Unit)
        }
        val remote = safeApiCall { api.deleteCost(id) }
        remote.onSuccess {
            updateListSnapshotAsync<ProductionCostDto>("costs", onlyIfPresent = true) { current ->
                current.filterNot { it.id == id }
            }
        }
        remote.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            offlineDb.enqueueOperation(userId, UUID.randomUUID().toString(), "biaya_produksi", "hapus", id, null, emptyMap<String, Any>())
            syncNotifier.refreshQueueCounts()
            Unit
        }
    }

    // --- Pemberian Pakan (Mendukung Mode Offline) ---
    override suspend fun getFeedings(filter: QueryFilter): Result<List<FeedingDto>> =
        withContext(ioDispatcher) {
            val pending = offlineDb.getPendingDisplayItems(userId, "pemberian_pakan", FeedingDto::class.java)
                .map { it.copy(isPendingSync = true) }
            val deletedIds = offlineDb.getPendingDeletedServerIds(userId, "pemberian_pakan")

            if (!connectivityMonitor.checkCurrentConnectivity()) {
                val cached = offlineDb.loadListSnapshot<FeedingDto>(userId, "feedings")
                val merged = mergePendingAndRemote(pending, cached, deletedIds) { it.id }
                return@withContext Result.success(filterFeedingsLocal(merged, filter))
            }

            val result = safeApiCall {
                api.getFeedings(
                    filter.locationId, filter.pondId, filter.cycleId,
                    filter.cleanStart(), filter.cleanEnd(), filter.cleanSearch()
                )
            }
            result.onSuccess {
                if (filter == QueryFilter()) {
                    offlineDb.saveSnapshotAsync(userId, "feedings", it, FeedingDto::class.java)
                }
            }
            result.map { serverList ->
                val filteredPending = filterFeedingsLocal(pending, filter)
                mergePendingAndRemote(filteredPending, serverList, deletedIds) { it.id }
            }
        }

    private fun filterFeedingsLocal(list: List<FeedingDto>, f: QueryFilter): List<FeedingDto> =
        list.filter { LocalQueryMatcher.matchesFeeding(it, f) }

    override suspend fun createFeeding(request: FeedingRequest): Result<FeedingDto> = withContext(ioDispatcher) {
        val clientUuid = request.clientUuid ?: UUID.randomUUID().toString()
        val reqWithUuid = request.copy(clientUuid = clientUuid)

        if (!connectivityMonitor.checkCurrentConnectivity()) {
            val offlineDto = buildOfflineFeedingDto(nextOfflineLocalId(), clientUuid, request, version = 1)
            offlineDb.enqueueOperation(userId, clientUuid, "pemberian_pakan", "buat", null, null, reqWithUuid, offlineDto)
            syncNotifier.refreshQueueCounts()
            return@withContext Result.success(offlineDto)
        }
        val remote = safeApiCall { api.createFeeding(reqWithUuid) }
        remote.onSuccess { created ->
            updateListSnapshotAsync<FeedingDto>("feedings") { current ->
                listOf(created) + current.filterNot { it.id == created.id }
            }
        }
        remote.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            val offlineDto = buildOfflineFeedingDto(nextOfflineLocalId(), clientUuid, request, version = 1)
            offlineDb.enqueueOperation(userId, clientUuid, "pemberian_pakan", "buat", null, null, reqWithUuid, offlineDto)
            syncNotifier.refreshQueueCounts()
            offlineDto
        }
    }

    override suspend fun updateFeeding(id: Long, request: FeedingRequest, baseVersion: Int): Result<FeedingDto> =
        withContext(ioDispatcher) {
            if (id < 0) {
                val existingUuid = request.clientUuid?.takeIf { it.isNotBlank() }
                    ?: offlineDb.findPendingClientUuidByLocalId(userId, "pemberian_pakan", id)
                    ?: UUID.randomUUID().toString()
                val reqWithUuid = request.copy(clientUuid = existingUuid)
                val dto = buildOfflineFeedingDto(id, existingUuid, request, version = 1)
                offlineDb.updatePendingCreateOperation(userId, existingUuid, "pemberian_pakan", reqWithUuid, dto)
                syncNotifier.refreshQueueCounts()
                return@withContext Result.success(dto)
            }
            if (!connectivityMonitor.checkCurrentConnectivity()) {
                val clientUuid = UUID.randomUUID().toString()
                val dto = buildOfflineFeedingDto(id, clientUuid, request, version = baseVersion)
                offlineDb.enqueueOperation(userId, clientUuid, "pemberian_pakan", "ubah", id, baseVersion, request, dto)
                syncNotifier.refreshQueueCounts()
                return@withContext Result.success(dto)
            }
            val remote = safeApiCall { api.updateFeeding(id, request) }
            remote.onSuccess { updated ->
                updateListSnapshotAsync<FeedingDto>("feedings", onlyIfPresent = true) { current ->
                    current.map { if (it.id == updated.id) updated else it }
                }
            }
            remote.recoverCatching { err ->
                if (!isNetworkError(err)) throw err
                val clientUuid = UUID.randomUUID().toString()
                val dto = buildOfflineFeedingDto(id, clientUuid, request, version = baseVersion)
                offlineDb.enqueueOperation(userId, clientUuid, "pemberian_pakan", "ubah", id, baseVersion, request, dto)
                syncNotifier.refreshQueueCounts()
                dto
            }
        }

    override suspend fun deleteFeeding(id: Long, clientUuid: String?): Result<Unit> = withContext(ioDispatcher) {
        if (id < 0) {
            val existingUuid = clientUuid?.takeIf { it.isNotBlank() }
                ?: offlineDb.findPendingClientUuidByLocalId(userId, "pemberian_pakan", id)
            if (existingUuid != null) {
                offlineDb.deletePendingOperation(userId, existingUuid)
                syncNotifier.refreshQueueCounts()
            }
            return@withContext Result.success(Unit)
        }
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            offlineDb.enqueueOperation(userId, UUID.randomUUID().toString(), "pemberian_pakan", "hapus", id, null, emptyMap<String, Any>())
            syncNotifier.refreshQueueCounts()
            return@withContext Result.success(Unit)
        }
        val remote = safeApiCall { api.deleteFeeding(id) }
        remote.onSuccess {
            updateListSnapshotAsync<FeedingDto>("feedings", onlyIfPresent = true) { current ->
                current.filterNot { it.id == id }
            }
        }
        remote.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            offlineDb.enqueueOperation(userId, UUID.randomUUID().toString(), "pemberian_pakan", "hapus", id, null, emptyMap<String, Any>())
            syncNotifier.refreshQueueCounts()
            Unit
        }
    }

    // --- Catatan Pembudidaya (Mendukung Mode Offline) ---
    suspend fun getNotes(category: String? = null, pondId: Long? = null, search: String? = null): Result<List<UserNoteDto>> =
        withContext(ioDispatcher) {
            val pending = offlineDb.getPendingDisplayItems(userId, "catatan", UserNoteDto::class.java)
                .map { it.copy(isPendingSync = true) }
            val deletedIds = offlineDb.getPendingDeletedServerIds(userId, "catatan")

            val cleanCat = category?.trim()?.takeIf { it.isNotEmpty() }
            val cleanSearch = search?.trim()?.takeIf { it.isNotEmpty() }

            if (!connectivityMonitor.checkCurrentConnectivity()) {
                val cached = offlineDb.loadListSnapshot<UserNoteDto>(userId, "notes")
                val merged = mergePendingAndRemote(pending, cached, deletedIds) { it.id }
                return@withContext Result.success(filterNotesLocal(merged, cleanCat, pondId, cleanSearch))
            }

            val result = safeApiCall { api.getNotes(cleanCat, pondId, cleanSearch) }
            result.onSuccess {
                if (cleanCat == null && pondId == null && cleanSearch == null) {
                    offlineDb.saveSnapshotAsync(userId, "notes", it, UserNoteDto::class.java)
                }
            }
            result.map { serverList ->
                val filteredPending = filterNotesLocal(pending, cleanCat, pondId, cleanSearch)
                mergePendingAndRemote(filteredPending, serverList, deletedIds) { it.id }
            }.recoverCatching { err ->
                if (!isNetworkError(err)) throw err
                val cached = offlineDb.loadListSnapshot<UserNoteDto>(userId, "notes")
                val merged = mergePendingAndRemote(pending, cached, deletedIds) { it.id }
                filterNotesLocal(merged, cleanCat, pondId, cleanSearch)
            }
        }

    private fun filterNotesLocal(
        list: List<UserNoteDto>,
        category: String?,
        pondId: Long?,
        search: String?
    ): List<UserNoteDto> {
        val q = search?.lowercase().orEmpty()
        return list.filter { n ->
            (category == null || n.category == category) &&
                (pondId == null || n.pondId == pondId) &&
                (q.isEmpty() || n.title.lowercase().contains(q) || n.content.lowercase().contains(q))
        }
    }

    suspend fun createNote(request: UserNoteRequest): Result<UserNoteDto> = withContext(ioDispatcher) {
        val clientUuid = request.clientUuid ?: UUID.randomUUID().toString()
        val reqWithUuid = request.copy(clientUuid = clientUuid)
        fun createOfflineDto(): UserNoteDto {
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                .format(java.util.Date())
            return buildOfflineNoteDto(nextOfflineLocalId(), clientUuid, request, version = 1, createdAt = nowIso, updatedAt = nowIso)
        }

        if (!connectivityMonitor.checkCurrentConnectivity()) {
            val offlineDto = createOfflineDto()
            offlineDb.enqueueOperation(userId, clientUuid, "catatan", "buat", null, null, reqWithUuid, offlineDto)
            syncNotifier.refreshQueueCounts()
            return@withContext Result.success(offlineDto)
        }
        val remote = safeApiCall { api.createNote(reqWithUuid) }
        remote.onSuccess { created ->
            updateListSnapshotAsync<UserNoteDto>("notes") { current ->
                listOf(created) + current.filterNot { it.id == created.id }
            }
        }
        remote.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            val offlineDto = createOfflineDto()
            offlineDb.enqueueOperation(userId, clientUuid, "catatan", "buat", null, null, reqWithUuid, offlineDto)
            syncNotifier.refreshQueueCounts()
            offlineDto
        }
    }

    suspend fun updateNote(id: Long, request: UserNoteRequest, baseVersion: Int = 1): Result<UserNoteDto> =
        withContext(ioDispatcher) {
            fun nowIso() = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                .format(java.util.Date())
            if (id < 0) {
                val existingUuid = request.clientUuid?.takeIf { it.isNotBlank() }
                    ?: offlineDb.findPendingClientUuidByLocalId(userId, "catatan", id)
                    ?: UUID.randomUUID().toString()
                val reqWithUuid = request.copy(clientUuid = existingUuid)
                val dto = buildOfflineNoteDto(id, existingUuid, request, version = 1, updatedAt = nowIso())
                offlineDb.updatePendingCreateOperation(userId, existingUuid, "catatan", reqWithUuid, dto)
                syncNotifier.refreshQueueCounts()
                return@withContext Result.success(dto)
            }
            if (!connectivityMonitor.checkCurrentConnectivity()) {
                val clientUuid = UUID.randomUUID().toString()
                val dto = buildOfflineNoteDto(id, clientUuid, request, version = baseVersion, updatedAt = nowIso())
                offlineDb.enqueueOperation(userId, clientUuid, "catatan", "ubah", id, baseVersion, request, dto)
                syncNotifier.refreshQueueCounts()
                return@withContext Result.success(dto)
            }
            val remote = safeApiCall { api.updateNote(id, request) }
            remote.onSuccess { updated ->
                updateListSnapshotAsync<UserNoteDto>("notes", onlyIfPresent = true) { current ->
                    current.map { if (it.id == updated.id) updated else it }
                }
            }
            remote.recoverCatching { err ->
                if (!isNetworkError(err)) throw err
                val clientUuid = UUID.randomUUID().toString()
                val dto = buildOfflineNoteDto(id, clientUuid, request, version = baseVersion, updatedAt = nowIso())
                offlineDb.enqueueOperation(userId, clientUuid, "catatan", "ubah", id, baseVersion, request, dto)
                syncNotifier.refreshQueueCounts()
                dto
            }
        }

    suspend fun deleteNote(id: Long, clientUuid: String? = null): Result<Unit> = withContext(ioDispatcher) {
        if (id < 0) {
            val existingUuid = clientUuid?.takeIf { it.isNotBlank() }
                ?: offlineDb.findPendingClientUuidByLocalId(userId, "catatan", id)
            if (existingUuid != null) {
                offlineDb.deletePendingOperation(userId, existingUuid)
                syncNotifier.refreshQueueCounts()
            }
            return@withContext Result.success(Unit)
        }
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            offlineDb.enqueueOperation(userId, UUID.randomUUID().toString(), "catatan", "hapus", id, null, emptyMap<String, Any>())
            syncNotifier.refreshQueueCounts()
            return@withContext Result.success(Unit)
        }
        val remote = safeApiCall { api.deleteNote(id) }
        remote.onSuccess {
            updateListSnapshotAsync<UserNoteDto>("notes", onlyIfPresent = true) { current ->
                current.filterNot { it.id == id }
            }
        }
        remote.recoverCatching { err ->
            if (!isNetworkError(err)) throw err
            offlineDb.enqueueOperation(userId, UUID.randomUUID().toString(), "catatan", "hapus", id, null, emptyMap<String, Any>())
            syncNotifier.refreshQueueCounts()
            Unit
        }
    }

    // --- Panen Total (Wajib Online, mendukung baca snapshot offline) ---
    override suspend fun loadCachedOperations(filter: QueryFilter): OperationsCachedSnapshot = withContext(ioDispatcher) {
        val pendingFeedings = offlineDb.getPendingDisplayItems(userId, "pemberian_pakan", FeedingDto::class.java)
            .map { it.copy(isPendingSync = true) }
        val deletedFeedIds = offlineDb.getPendingDeletedServerIds(userId, "pemberian_pakan")
        val cachedFeedings = offlineDb.loadListSnapshot<FeedingDto>(userId, "feedings")
        val mergedFeedings = mergePendingAndRemote(pendingFeedings, cachedFeedings, deletedFeedIds) { it.id }
        val cachedHarvests = offlineDb.loadListSnapshot<HarvestDto>(userId, "harvests")
        OperationsCachedSnapshot(
            feedings = filterFeedingsLocal(mergedFeedings, filter),
            harvests = cachedHarvests.filter { LocalQueryMatcher.matchesHarvest(it, filter) },
            locations = offlineDb.loadListSnapshot(userId, "locations"),
            ponds = offlineDb.loadListSnapshot(userId, "ponds"),
            cycles = offlineDb.loadListSnapshot(userId, "cycles"),
            feedingsUpdatedAtMs = offlineDb.getSnapshotUpdatedAtMs(userId, "feedings"),
            harvestsUpdatedAtMs = offlineDb.getSnapshotUpdatedAtMs(userId, "harvests")
        )
    }

    override suspend fun getHarvests(filter: QueryFilter): Result<List<HarvestDto>> = withContext(ioDispatcher) {
        if (!connectivityMonitor.checkCurrentConnectivity()) {
            val cached = offlineDb.loadListSnapshot<HarvestDto>(userId, "harvests")
            return@withContext Result.success(cached.filter { LocalQueryMatcher.matchesHarvest(it, filter) })
        }
        val result = safeApiCall {
            api.getHarvests(filter.locationId, filter.pondId, filter.cycleId, filter.cleanStart(), filter.cleanEnd())
        }
        result.onSuccess {
            if (filter == QueryFilter()) {
                offlineDb.saveSnapshotAsync(userId, "harvests", it, HarvestDto::class.java)
            }
        }
        result
    }

    override suspend fun createHarvest(request: HarvestRequest): Result<HarvestDto> = withContext(ioDispatcher) {
        safeApiCall { api.createHarvest(request) }.onSuccess { created ->
            updateListSnapshotAsync<HarvestDto>("harvests") { current ->
                listOf(created) + current.filterNot { it.id == created.id }
            }
            updateListSnapshotAsync<CycleDto>("cycles", onlyIfPresent = true) { current ->
                current.map { c ->
                    if (c.id == created.cycleId) {
                        c.copy(status = created.cycleStatus ?: "dipanen", endDate = created.harvestDate)
                    } else c
                }
            }
            created.pondId?.let { targetPondId ->
                updateListSnapshotAsync<PondDto>("ponds", onlyIfPresent = true) { current ->
                    current.map { p ->
                        if (p.id == targetPondId && p.status != "perawatan") {
                            p.copy(status = created.pondStatus ?: "kosong", activeCycleCode = null)
                        } else p
                    }
                }
            }
        }
    }

    override suspend fun updateHarvest(id: Long, request: HarvestRequest): Result<HarvestDto> = withContext(ioDispatcher) {
        safeApiCall { api.updateHarvest(id, request) }.onSuccess { updated ->
            updateListSnapshotAsync<HarvestDto>("harvests", onlyIfPresent = true) { current ->
                current.map { if (it.id == updated.id) updated else it }
            }
        }
    }

    override suspend fun deleteHarvest(id: Long): Result<Unit> = withContext(ioDispatcher) {
        safeApiCall { api.deleteHarvest(id) }.onSuccess {
            val cachedHarvest = offlineDb.loadListSnapshot<HarvestDto>(userId, "harvests").find { it.id == id }
            updateListSnapshotAsync<HarvestDto>("harvests", onlyIfPresent = true) { current ->
                current.filterNot { it.id == id }
            }
            if (cachedHarvest != null) {
                updateListSnapshotAsync<CycleDto>("cycles", onlyIfPresent = true) { current ->
                    current.map { c ->
                        if (c.id == cachedHarvest.cycleId) c.copy(status = "aktif", endDate = null) else c
                    }
                }
                cachedHarvest.pondId?.let { targetPondId ->
                    updateListSnapshotAsync<PondDto>("ponds", onlyIfPresent = true) { current ->
                        current.map { p ->
                            if (p.id == targetPondId && p.status != "perawatan") {
                                p.copy(status = "aktif", activeCycleCode = cachedHarvest.cycleCode)
                            } else p
                        }
                    }
                }
            }
        }
    }

    // --- Dasbor & Laporan ---
    private fun dashboardCacheKey(filter: QueryFilter): String =
        if (filter == QueryFilter()) {
            "dashboard"
        } else {
            "dashboard_${filter.locationId ?: 0}_${filter.pondId ?: 0}_${filter.cycleId ?: 0}_${filter.cleanStart().orEmpty()}_${filter.cleanEnd().orEmpty()}"
        }

    override suspend fun getCachedRecentFeedings(filter: QueryFilter, limit: Int): List<FeedingDto> =
        withContext(ioDispatcher) {
            val pending = offlineDb.getPendingDisplayItems(userId, "pemberian_pakan", FeedingDto::class.java)
                .map { it.copy(isPendingSync = true) }
            val deletedIds = offlineDb.getPendingDeletedServerIds(userId, "pemberian_pakan")
            val cached = offlineDb.loadListSnapshot<FeedingDto>(userId, "feedings")
            val merged = mergePendingAndRemote(pending, cached, deletedIds) { it.id }
            filterFeedingsLocal(merged, filter).take(limit)
        }

    override suspend fun loadCachedDashboardSnapshot(filter: QueryFilter): DashboardCachedSnapshot =
        withContext(ioDispatcher) {
            val type = object : TypeToken<DashboardSummaryDto>() {}.type
            val summary = offlineDb.loadSnapshot<DashboardSummaryDto>(userId, dashboardCacheKey(filter), type)
            val locations = offlineDb.loadListSnapshot<LocationDto>(userId, "locations")
            val ponds = offlineDb.loadListSnapshot<PondDto>(userId, "ponds")
            val cycles = offlineDb.loadListSnapshot<CycleDto>(userId, "cycles")
            val pending = offlineDb.getPendingDisplayItems(userId, "pemberian_pakan", FeedingDto::class.java)
                .map { it.copy(isPendingSync = true) }
            val deletedIds = offlineDb.getPendingDeletedServerIds(userId, "pemberian_pakan")
            val cachedFeedings = offlineDb.loadListSnapshot<FeedingDto>(userId, "feedings")
            val feedings = filterFeedingsLocal(
                mergePendingAndRemote(pending, cachedFeedings, deletedIds) { it.id },
                filter
            ).take(3)
            DashboardCachedSnapshot(
                summary = summary,
                locations = locations,
                ponds = ponds,
                cycles = cycles,
                recentFeedings = feedings
            )
        }

    override suspend fun getDashboardSummary(filter: QueryFilter): Result<DashboardSummaryDto> =
        withContext(ioDispatcher) {
            if (!connectivityMonitor.checkCurrentConnectivity()) {
                val type = object : TypeToken<DashboardSummaryDto>() {}.type
                val cached = offlineDb.loadSnapshot<DashboardSummaryDto>(userId, dashboardCacheKey(filter), type)
                return@withContext if (cached != null) {
                    Result.success(cached)
                } else {
                    Result.failure(ApiNetworkException("Mode offline aktif. Tidak dapat terhubung ke server Laravel."))
                }
            }
            val result = safeApiCall {
                api.getDashboardSummary(
                    filter.locationId, filter.pondId, filter.cycleId,
                    filter.cleanStart(), filter.cleanEnd()
                )
            }
            result.onSuccess { dto ->
                offlineDb.saveSnapshotAsync(userId, dashboardCacheKey(filter), dto, DashboardSummaryDto::class.java)
            }
            result.recoverCatching { err ->
                if (!isNetworkError(err)) throw err
                val type = object : TypeToken<DashboardSummaryDto>() {}.type
                offlineDb.loadSnapshot<DashboardSummaryDto>(userId, dashboardCacheKey(filter), type) ?: throw err
            }
        }

    override suspend fun fetchDashboardSummaryWithSource(filter: QueryFilter): DashboardFetchOutcome =
        withContext(ioDispatcher) {
            if (!connectivityMonitor.checkCurrentConnectivity()) {
                val type = object : TypeToken<DashboardSummaryDto>() {}.type
                val cached = offlineDb.loadSnapshot<DashboardSummaryDto>(userId, dashboardCacheKey(filter), type)
                return@withContext if (cached != null) {
                    DashboardFetchOutcome.CachedFallback(cached, "Mode offline aktif")
                } else {
                    DashboardFetchOutcome.Error("Mode offline aktif. Hubungkan jaringan untuk memuat ringkasan pertama kali.")
                }
            }
            val result = safeApiCall {
                api.getDashboardSummary(
                    filter.locationId, filter.pondId, filter.cycleId,
                    filter.cleanStart(), filter.cleanEnd()
                )
            }
            result.onSuccess { dto ->
                offlineDb.saveSnapshotAsync(userId, dashboardCacheKey(filter), dto, DashboardSummaryDto::class.java)
                return@withContext DashboardFetchOutcome.Fresh(dto)
            }
            val err = result.exceptionOrNull()
            val msg = err?.message ?: "Gagal memuat ringkasan"
            if (err != null && isNetworkError(err)) {
                val type = object : TypeToken<DashboardSummaryDto>() {}.type
                val cached = offlineDb.loadSnapshot<DashboardSummaryDto>(userId, dashboardCacheKey(filter), type)
                if (cached != null) {
                    return@withContext DashboardFetchOutcome.CachedFallback(cached, msg)
                }
            }
            DashboardFetchOutcome.Error(msg)
        }

    private fun reportCacheKey(type: String, filter: QueryFilter): String =
        if (filter == QueryFilter()) {
            "report_$type"
        } else {
            "report_${type}_${filter.locationId ?: 0}_${filter.pondId ?: 0}_${filter.cycleId ?: 0}_${filter.cleanCategory().orEmpty()}_${filter.cleanStart().orEmpty()}_${filter.cleanEnd().orEmpty()}"
        }

    override suspend fun loadCachedReportSnapshot(type: String, filter: QueryFilter): ReportCachedSnapshot =
        withContext(ioDispatcher) {
            val reportType = object : TypeToken<ReportDataDto>() {}.type
            val report = offlineDb.loadSnapshot<ReportDataDto>(userId, reportCacheKey(type, filter), reportType)
            val locations = offlineDb.loadListSnapshot<LocationDto>(userId, "locations")
            val ponds = offlineDb.loadListSnapshot<PondDto>(userId, "ponds")
            val cycles = offlineDb.loadListSnapshot<CycleDto>(userId, "cycles")
            ReportCachedSnapshot(
                report = report,
                locations = locations,
                ponds = ponds,
                cycles = cycles
            )
        }

    override suspend fun getReports(type: String, filter: QueryFilter): Result<ReportDataDto> =
        when (val outcome = fetchReportWithSource(type, filter)) {
            is ReportFetchOutcome.Fresh -> Result.success(outcome.report)
            is ReportFetchOutcome.CachedFallback -> Result.success(outcome.report)
            is ReportFetchOutcome.Error -> Result.failure(Exception(outcome.message))
        }

    override suspend fun fetchReportWithSource(type: String, filter: QueryFilter): ReportFetchOutcome =
        withContext(ioDispatcher) {
            val reportType = object : TypeToken<ReportDataDto>() {}.type
            if (!connectivityMonitor.checkCurrentConnectivity()) {
                val cached = offlineDb.loadSnapshot<ReportDataDto>(userId, reportCacheKey(type, filter), reportType)
                return@withContext if (cached != null) {
                    ReportFetchOutcome.CachedFallback(cached, "Mode offline aktif")
                } else {
                    ReportFetchOutcome.Error("Mode offline aktif. Hubungkan jaringan untuk memuat laporan pertama kali.")
                }
            }
            val result = safeApiCall {
                api.getReports(
                    type, filter.locationId, filter.pondId, filter.cycleId,
                    filter.cleanCategory(), filter.cleanStart(), filter.cleanEnd()
                )
            }
            result.onSuccess { dto ->
                offlineDb.saveSnapshotAsync(userId, reportCacheKey(type, filter), dto, ReportDataDto::class.java)
                return@withContext ReportFetchOutcome.Fresh(dto)
            }
            val err = result.exceptionOrNull()
            val msg = err?.message ?: "Gagal memuat laporan"
            if (err != null && isNetworkError(err)) {
                val cached = offlineDb.loadSnapshot<ReportDataDto>(userId, reportCacheKey(type, filter), reportType)
                if (cached != null) {
                    return@withContext ReportFetchOutcome.CachedFallback(cached, msg)
                }
            }
            ReportFetchOutcome.Error(msg)
        }

    // --- Langganan ---
    suspend fun getSubscriptionOverview(): Result<SubscriptionOverviewDto> = withContext(ioDispatcher) {
        val result = safeApiCall { api.getSubscription() }
        result.onSuccess { subscriptionSaver(it.subscription) }
        result
    }

    suspend fun upgradeSubscription(planCode: String): Result<SubscriptionSummaryDto> = withContext(ioDispatcher) {
        val result = safeApiCall { api.upgradeSubscription(UpgradeSubscriptionRequest(planCode)) }
        result.onSuccess { subscriptionSaver(it) }
        result
    }

    suspend fun downgradeSubscription(): Result<SubscriptionSummaryDto> = withContext(ioDispatcher) {
        val result = safeApiCall { api.downgradeSubscription() }
        result.onSuccess { subscriptionSaver(it) }
        result
    }

    // --- Chatbot ---
    override suspend fun getChatbotMessages(): Result<ChatbotMessagesResponseDto> = withContext(ioDispatcher) {
        safeApiCall { api.getChatbotMessages() }
    }

    override suspend fun sendChatbotMessage(message: String, draftId: Long?): Result<ChatbotSendResponseDto> =
        withContext(ioDispatcher) {
            safeApiCall { api.sendChatbotMessage(ChatbotSendRequest(message, draftId)) }
        }

    override suspend fun confirmChatbotDraft(draftId: Long): Result<ChatbotSendResponseDto> =
        withContext(ioDispatcher) {
            safeApiCall { api.confirmChatbotDraft(draftId) }
        }

    override suspend fun cancelChatbotDraft(draftId: Long): Result<ChatbotSendResponseDto> =
        withContext(ioDispatcher) {
            safeApiCall { api.cancelChatbotDraft(draftId) }
        }
}
