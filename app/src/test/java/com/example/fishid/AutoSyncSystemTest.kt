package com.example.fishid

import com.example.fishid.data.local.OfflineQueueEntry
import com.example.fishid.data.local.OfflineStore
import com.example.fishid.data.local.SyncSessionProvider
import com.example.fishid.data.model.*
import com.example.fishid.data.remote.ApiService
import com.example.fishid.data.repository.*
import com.example.fishid.data.sync.ConnectivityChecker
import com.example.fishid.data.sync.ConnectivityObserver
import com.example.fishid.data.sync.SyncIndicatorState
import com.example.fishid.data.sync.SyncManager
import com.example.fishid.data.sync.SyncStatusUi
import com.example.fishid.data.sync.SyncTrigger
import com.example.fishid.ui.screens.cost.CostViewModel
import com.example.fishid.ui.screens.farm.FarmSubTab
import com.example.fishid.ui.screens.farm.FarmViewModel
import com.example.fishid.ui.screens.operations.OperationsViewModel
import com.example.fishid.ui.screens.operations.OpsSubTab
import com.example.fishid.ui.screens.profile.ProfileViewModel
import com.example.fishid.ui.screens.report.ReportKind
import com.example.fishid.ui.screens.report.ReportViewModel
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.lang.reflect.Proxy
import java.lang.reflect.Type
import java.util.concurrent.atomic.AtomicInteger

class AutoSyncSystemTest {

    @Test
    fun syncStatusUiMapsAllFiveSectionFStates() {
        assertEquals(
            SyncIndicatorState.SYNCING,
            SyncStatusUi(isOnline = true, isSyncing = true).indicatorState()
        )
        assertEquals(
            SyncIndicatorState.SYNCED,
            SyncStatusUi(isOnline = true, isSyncing = false, pendingCount = 0).indicatorState()
        )
        assertEquals(
            SyncIndicatorState.WAITING_ONLINE,
            SyncStatusUi(isOnline = false, pendingCount = 2).indicatorState()
        )
        assertEquals(
            SyncIndicatorState.PENDING_LOCAL,
            SyncStatusUi(isOnline = true, pendingCount = 3).indicatorState()
        )
        assertEquals(
            SyncIndicatorState.FAILED,
            SyncStatusUi(isOnline = true, lastSyncError = "Timeout").indicatorState()
        )
        assertEquals(
            SyncIndicatorState.FAILED,
            SyncStatusUi(isOnline = true, isSyncing = true, conflictCount = 1).indicatorState()
        )
    }

    @Test
    fun farmViewModelPreloadsCacheFirstDeduplicatesWithinTtlAndRefreshesOnExpiry() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val getLocationsCalls = AtomicInteger(0)
        val getPondsCalls = AtomicInteger(0)
        val getCyclesCalls = AtomicInteger(0)
        val compareCalls = AtomicInteger(0)

        val cachedPond = PondDto(
            id = 11L,
            locationId = 1L,
            code = "KLM-CACHE",
            name = "Kolam Cache",
            pondType = "terpal",
            areaM2 = 16.0,
            capacityFish = 800,
            status = "aktif"
        )
        val freshPond = cachedPond.copy(name = "Kolam Live Server")

        val source = object : FarmDataSource {
            override suspend fun loadCachedFarmSnapshot(
                search: String?,
                locationId: Long?,
                pondId: Long?,
                cycleStatus: String?
            ) = FarmCachedSnapshot(
                locations = listOf(LocationDto(1L, "Lokasi Cache")),
                ponds = listOf(cachedPond),
                cycles = emptyList(),
                updatedAtMs = 1_000L
            )

            override suspend fun getLocations(search: String?): Result<List<LocationDto>> {
                gate.await()
                getLocationsCalls.incrementAndGet()
                return Result.success(listOf(LocationDto(1L, "Lokasi Server")))
            }

            override suspend fun getPonds(locationId: Long?, search: String?): Result<List<PondDto>> {
                gate.await()
                getPondsCalls.incrementAndGet()
                return Result.success(listOf(freshPond))
            }

            override suspend fun getCycles(filter: QueryFilter, status: String?): Result<List<CycleDto>> {
                gate.await()
                getCyclesCalls.incrementAndGet()
                return Result.success(
                    listOf(
                        CycleDto(
                            id = 21L,
                            pondId = 11L,
                            cycleCode = "SIK-1",
                            name = "Siklus 1",
                            startDate = "2026-12-01",
                            initialStockCount = 500,
                            initialSeedWeightKg = 5.0,
                            status = "aktif"
                        )
                    )
                )
            }

            override suspend fun compareCycles(
                cycleIds: List<Long>,
                locationId: Long?,
                pondId: Long?
            ): Result<List<CycleComparisonDto>> {
                compareCalls.incrementAndGet()
                return Result.success(emptyList())
            }

            override suspend fun createLocation(request: LocationRequest) = Result.failure<LocationDto>(UnsupportedOperationException())
            override suspend fun updateLocation(id: Long, request: LocationRequest) = Result.failure<LocationDto>(UnsupportedOperationException())
            override suspend fun deleteLocation(id: Long) = Result.success(Unit)
            override suspend fun createPond(request: PondRequest) = Result.failure<PondDto>(UnsupportedOperationException())
            override suspend fun updatePond(id: Long, request: PondRequest) = Result.failure<PondDto>(UnsupportedOperationException())
            override suspend fun deletePond(id: Long) = Result.success(Unit)
            override suspend fun createCycle(request: CycleRequest) = Result.failure<CycleDto>(UnsupportedOperationException())
            override suspend fun updateCycle(id: Long, request: CycleRequest) = Result.failure<CycleDto>(UnsupportedOperationException())
            override suspend fun updateCycleStatus(id: Long, status: String, endDate: String?) = Result.failure<CycleDto>(UnsupportedOperationException())
            override suspend fun deleteCycle(id: Long) = Result.success(Unit)
        }

        var nowMs = 1_000L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = FarmViewModel(source, autoLoad = false, externalScope = scope, clockMs = { nowMs })

        // Lazy startup: 0 calls before visiting Kolam tab
        assertEquals(0, getPondsCalls.get())

        // Opening Kolam shows cached data immediately while remote call is suspended
        vm.refreshIfNeeded(FarmSubTab.PONDS)
        assertTrue(vm.pondsState is UiState.Success)
        assertEquals("Kolam Cache", (vm.pondsState as UiState.Success).data.first().name)
        assertTrue(vm.isRefreshing)

        // Repeated recomposition / non-forced refresh while in-flight does not duplicate calls
        vm.refreshIfNeeded(FarmSubTab.PONDS)
        gate.complete(Unit)
        assertFalse(vm.isRefreshing)
        assertEquals(1, getPondsCalls.get())
        assertEquals("Kolam Live Server", (vm.pondsState as UiState.Success).data.first().name)

        // Repeated open within 20s TTL -> 0 network calls
        nowMs = 2_000L
        vm.refreshIfNeeded(FarmSubTab.PONDS)
        assertEquals(1, getPondsCalls.get())

        // TTL expired (>= 20s) -> automatically revalidates
        nowMs = 22_000L
        vm.refreshIfNeeded(FarmSubTab.PONDS)
        assertEquals(2, getPondsCalls.get())

        // External mutation marks dirty -> immediate refresh even within TTL
        nowMs = 22_500L
        vm.markDirty(fullRefresh = true)
        vm.refreshIfNeeded(FarmSubTab.PONDS)
        assertEquals(3, getPondsCalls.get())

        // Cross-tab cost/ops mutation marks comparisons dirty -> Bandingkan updates even inside 20s TTL!
        vm.refreshIfNeeded(FarmSubTab.COMPARE)
        assertEquals(1, compareCalls.get())
        nowMs = 23_000L
        vm.refreshIfNeeded(FarmSubTab.COMPARE)
        assertEquals(1, compareCalls.get())
        vm.markComparisonsDirty()
        vm.refreshIfNeeded(FarmSubTab.COMPARE)
        assertEquals(2, compareCalls.get())

        scope.cancel()
    }

    @Test
    fun costAndOperationsViewModelsSwrCacheFirstAndIndependentSubtabTtl() = runBlocking {
        val costGate = CompletableDeferred<Unit>()
        val costCalls = AtomicInteger(0)
        val cachedCost = ProductionCostDto(
            id = 5L,
            cycleId = 1L,
            costDate = "2026-12-18",
            category = "pakan",
            itemName = "Pelet Cache",
            quantity = 1.0,
            unit = "kg",
            unitPrice = 12_000.0,
            totalAmount = 12_000.0
        )

        val costSource = object : CostDataSource {
            override suspend fun loadCachedCosts(filter: QueryFilter) = CostCachedSnapshot(
                costs = listOf(cachedCost),
                locations = listOf(LocationDto(1L, "Lokasi 1")),
                ponds = emptyList(),
                cycles = emptyList(),
                updatedAtMs = 1_000L
            )
            override suspend fun getLocations(search: String?) = Result.success(listOf(LocationDto(1L, "Lokasi 1")))
            override suspend fun getPonds(locationId: Long?, search: String?) = Result.success(emptyList<PondDto>())
            override suspend fun getCycles(filter: QueryFilter, status: String?) = Result.success(emptyList<CycleDto>())
            override suspend fun getCosts(filter: QueryFilter): Result<List<ProductionCostDto>> {
                costGate.await()
                costCalls.incrementAndGet()
                return Result.success(listOf(cachedCost.copy(itemName = "Pelet Live")))
            }
            override suspend fun createCost(request: ProductionCostRequest) = Result.failure<ProductionCostDto>(UnsupportedOperationException())
            override suspend fun updateCost(id: Long, request: ProductionCostRequest, baseVersion: Int) = Result.failure<ProductionCostDto>(UnsupportedOperationException())
            override suspend fun deleteCost(id: Long, clientUuid: String?) = Result.success(Unit)
        }

        var costClock = 1_000L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val costVm = CostViewModel(costSource, autoLoad = false, externalScope = scope, clockMs = { costClock })

        costVm.refreshIfNeeded()
        assertEquals("Pelet Cache", (costVm.costsState as UiState.Success).data.first().itemName)
        costGate.complete(Unit)
        assertEquals("Pelet Live", (costVm.costsState as UiState.Success).data.first().itemName)
        assertEquals(1, costCalls.get())

        costClock = 2_000L
        costVm.refreshIfNeeded()
        assertEquals(1, costCalls.get())

        costClock = 23_000L
        costVm.refreshIfNeeded()
        assertEquals(2, costCalls.get())

        // OperationsViewModel independent subtab TTL + cache-first
        val feedingCalls = AtomicInteger(0)
        val harvestCalls = AtomicInteger(0)
        val opsGate = CompletableDeferred<Unit>()
        val opsSource = object : OperationsDataSource {
            override suspend fun loadCachedOperations(filter: QueryFilter) = OperationsCachedSnapshot(
                feedings = listOf(FeedingDto(1L, 1L, feedDate = "2026-12-18", feedTime = "08:00:00", feedType = "Cache Feed", feedKg = 2.0, feedCost = 20_000.0)),
                harvests = listOf(HarvestDto(2L, 1L, harvestDate = "2026-12-18", fishCount = 100, totalWeightKg = 25.0, pricePerKg = 30_000.0, totalRevenue = 750_000.0)),
                locations = listOf(LocationDto(1L, "Lokasi 1")),
                ponds = emptyList(),
                cycles = emptyList(),
                feedingsUpdatedAtMs = 1_000L,
                harvestsUpdatedAtMs = 1_000L
            )
            override suspend fun getLocations(search: String?) = Result.success(listOf(LocationDto(1L, "Lokasi 1")))
            override suspend fun getPonds(locationId: Long?, search: String?) = Result.success(emptyList<PondDto>())
            override suspend fun getCycles(filter: QueryFilter, status: String?) = Result.success(emptyList<CycleDto>())
            override suspend fun getFeedings(filter: QueryFilter): Result<List<FeedingDto>> {
                opsGate.await()
                feedingCalls.incrementAndGet()
                return Result.success(listOf(FeedingDto(1L, 1L, feedDate = "2026-12-18", feedTime = "08:00:00", feedType = "Live Feed", feedKg = 2.5, feedCost = 25_000.0)))
            }
            override suspend fun createFeeding(request: FeedingRequest) = Result.failure<FeedingDto>(UnsupportedOperationException())
            override suspend fun updateFeeding(id: Long, request: FeedingRequest, baseVersion: Int) = Result.failure<FeedingDto>(UnsupportedOperationException())
            override suspend fun deleteFeeding(id: Long, clientUuid: String?) = Result.success(Unit)
            override suspend fun getHarvests(filter: QueryFilter): Result<List<HarvestDto>> {
                opsGate.await()
                harvestCalls.incrementAndGet()
                return Result.success(emptyList())
            }
            override suspend fun createHarvest(request: HarvestRequest) = Result.failure<HarvestDto>(UnsupportedOperationException())
            override suspend fun updateHarvest(id: Long, request: HarvestRequest) = Result.failure<HarvestDto>(UnsupportedOperationException())
            override suspend fun deleteHarvest(id: Long) = Result.success(Unit)
        }

        var opsClock = 1_000L
        val opsVm = OperationsViewModel(opsSource, autoLoad = false, externalScope = scope, clockMs = { opsClock })
        opsVm.refreshIfNeeded(OpsSubTab.FEEDING)
        assertEquals("Cache Feed", (opsVm.feedingsState as UiState.Success).data.first().feedType)
        opsGate.complete(Unit)
        assertEquals("Live Feed", (opsVm.feedingsState as UiState.Success).data.first().feedType)
        assertEquals(1, feedingCalls.get())
        assertEquals(1, harvestCalls.get())

        // Opening HARVEST within 20s TTL -> 0 duplicate GET
        opsClock = 2_000L
        opsVm.refreshIfNeeded(OpsSubTab.HARVEST)
        assertEquals(1, harvestCalls.get())

        // After 20s -> only active subtab HARVEST revalidates
        opsClock = 23_000L
        opsVm.refreshIfNeeded(OpsSubTab.HARVEST)
        assertEquals(2, harvestCalls.get())
        assertEquals(1, feedingCalls.get())

        scope.cancel()
    }

    @Test
    fun reportViewModelCachedFallbackDoesNotPoisonFreshTtl() = runBlocking {
        var online = false
        val reportCalls = AtomicInteger(0)
        val source = object : ReportDataSource {
            override suspend fun loadCachedReportSnapshot(type: String, filter: QueryFilter) =
                ReportCachedSnapshot(null, emptyList(), emptyList(), emptyList())
            override suspend fun getLocations(search: String?) = Result.success(emptyList<LocationDto>())
            override suspend fun getPonds(locationId: Long?, search: String?) = Result.success(emptyList<PondDto>())
            override suspend fun getCycles(filter: QueryFilter, status: String?) = Result.success(emptyList<CycleDto>())
            override suspend fun getReports(type: String, filter: QueryFilter) =
                Result.success(ReportDataDto(type, "2026-12-18"))
            override suspend fun fetchReportWithSource(type: String, filter: QueryFilter): ReportFetchOutcome {
                reportCalls.incrementAndGet()
                return if (!online) {
                    ReportFetchOutcome.CachedFallback(
                        ReportDataDto(type, "cached-offline"),
                        "Perangkat sedang offline"
                    )
                } else {
                    ReportFetchOutcome.Fresh(ReportDataDto(type, "live-server"))
                }
            }
        }

        var nowMs = 1_000L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = ReportViewModel(source, autoLoad = false, externalScope = scope, clockMs = { nowMs })

        // Offline open -> shows cached fallback + background warning
        vm.refreshIfNeeded()
        assertTrue(vm.reportState is UiState.Success)
        assertEquals("cached-offline", (vm.reportState as UiState.Success).data.generatedAt)
        assertTrue(vm.isShowingCachedData)
        assertEquals(1, reportCalls.get())

        // Reconnect within TTL -> CachedFallback did NOT mark entry fresh, so refreshIfNeeded fetches live!
        online = true
        nowMs = 2_000L
        vm.refreshIfNeeded()
        assertEquals("live-server", (vm.reportState as UiState.Success).data.generatedAt)
        assertFalse(vm.isShowingCachedData)
        assertEquals(2, reportCalls.get())

        // Repeated call within 15s TTL after Fresh -> 0 extra calls
        nowMs = 3_500L
        vm.refreshIfNeeded()
        assertEquals(2, reportCalls.get())

        // Changing kind and returning within 15s uses fresh memory cache
        vm.selectKind(ReportKind.COST)
        assertEquals(3, reportCalls.get())
        vm.selectKind(ReportKind.PROFIT)
        assertEquals(3, reportCalls.get())

        scope.cancel()
    }

    @Test
    fun profileViewModelDirtyInvalidationAndSingleFlight() = runBlocking {
        val profileCalls = AtomicInteger(0)
        var currentDto = UserDto(
            id = 200L,
            name = "Live User 1",
            email = "u@fishy.id",
            subscription = SubscriptionSummaryDto(plan = "pro")
        )
        val proxyApi = Proxy.newProxyInstance(
            ApiService::class.java.classLoader,
            arrayOf(ApiService::class.java)
        ) { _, method, _ ->
            if (method.name == "me") {
                profileCalls.incrementAndGet()
                Response.success(ApiResponse(status = true, message = "OK", data = currentDto))
            } else {
                error("Unexpected call: ${method.name}")
            }
        } as ApiService

        val sessionStore = object : AuthSessionStore {
            var user = UserDto(id = 200L, name = "Cached User", email = "u@fishy.id")
            override fun getCachedUser(): UserDto = user
            override fun saveSession(auth: AuthData) { user = auth.user }
            override fun saveUserProfile(user: UserDto) { this.user = user }
            override fun loadCachedAvatar(photoUrl: String?): ByteArray? = null
            override fun saveCachedAvatar(bytes: ByteArray, photoUrl: String?) {}
            override fun clearCachedAvatar() {}
            override fun clearSession() {}
        }

        val repo = AuthRepository(
            api = proxyApi,
            sessionStore = sessionStore,
            ioDispatcher = Dispatchers.Unconfined,
            connectivityChecker = object : ConnectivityChecker {
                override fun checkCurrentConnectivity(): Boolean = true
            }
        )

        var nowMs = 1_000L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = ProfileViewModel(
            authRepository = repo,
            sessionStore = sessionStore,
            autoLoad = false,
            externalScope = scope,
            ioDispatcher = Dispatchers.Unconfined,
            clockMs = { nowMs }
        )

        var callbackUser: UserDto? = null
        vm.onProfileUpdated = { callbackUser = it }

        vm.refreshIfStale()
        assertEquals("Live User 1", vm.user.name)
        assertEquals("Live User 1", callbackUser?.name)
        assertEquals(1, profileCalls.get())

        // Within 3s TTL -> skipped
        nowMs = 2_000L
        vm.refreshIfStale(maxAgeMs = 3_000L)
        assertEquals(1, profileCalls.get())

        // Dirty invalidation overrides TTL immediately
        currentDto = currentDto.copy(name = "Live User 2")
        vm.markDirty()
        vm.refreshIfStale(maxAgeMs = 3_000L)
        assertEquals(2, profileCalls.get())
        assertEquals("Live User 2", vm.user.name)

        scope.cancel()
    }

    @Test
    fun syncManagerOfflineQueueRestorePushPullAndFailureRetention() = runBlocking {
        val queue = linkedMapOf<String, OfflineQueueEntry>()
        val savedSnapshots = linkedMapOf<String, Any>()
        val removedUuids = mutableListOf<String>()

        val store = object : OfflineStore {
            override fun saveSnapshot(userId: Long, key: String, data: Any) {
                savedSnapshots[key] = data
            }
            override fun saveSnapshotAsync(userId: Long, key: String, data: Any, elementClass: Class<*>?) {
                savedSnapshots[key] = data
            }
            override fun <T> loadSnapshot(userId: Long, key: String, type: Type): T? = null
            override fun <T> loadListSnapshot(userId: Long, key: String, clazz: Class<T>): List<T> = emptyList()
            override fun <T> updateListSnapshotAsync(userId: Long, key: String, clazz: Class<T>, onlyIfPresent: Boolean, transform: (List<T>) -> List<T>) {}
            override fun enqueueOperation(userId: Long, clientUuid: String, entityType: String, action: String, serverId: Long?, baseVersion: Int?, payloadObj: Any, displayDtoObj: Any?) {}
            override fun updatePendingCreateOperation(userId: Long, clientUuid: String, entityType: String, payloadObj: Any, displayDtoObj: Any) {}
            override fun deletePendingOperation(userId: Long, clientUuid: String) {}
            override fun <T> getPendingDisplayItems(userId: Long, entityType: String, clazz: Class<T>): List<T> = emptyList()
            override fun getPendingDeletedServerIds(userId: Long, entityType: String): Set<Long> = emptySet()
            override fun findPendingClientUuidByLocalId(userId: Long, entityType: String, localId: Long): String? = null

            override fun getQueueForSync(userId: Long): List<OfflineQueueEntry> =
                queue.values.filter { it.userId == userId && (it.status == "PENDING" || it.status == "FAILED") }

            override fun getConflicts(userId: Long): List<OfflineQueueEntry> =
                queue.values.filter { it.userId == userId && it.status == "CONFLICT" }

            override fun getPendingCount(userId: Long): Int =
                getQueueForSync(userId).size

            override fun markSyncedAndRemove(clientUuid: String) {
                removedUuids.add(clientUuid)
                queue.remove(clientUuid)
            }

            override fun markConflict(clientUuid: String, serverRecordJson: String?, message: String?) {
                queue[clientUuid]?.let {
                    queue[clientUuid] = it.copy(status = "CONFLICT", conflictServerJson = serverRecordJson, errorMessage = message)
                }
            }

            override fun markFailed(clientUuid: String, message: String?) {
                queue[clientUuid]?.let {
                    queue[clientUuid] = it.copy(status = "FAILED", errorMessage = message)
                }
            }
        }

        queue["uuid-1"] = OfflineQueueEntry(
            id = 1L,
            userId = 7L,
            clientUuid = "uuid-1",
            entityType = "biaya",
            action = "buat",
            serverId = null,
            baseVersion = null,
            payloadJson = """{"id_siklus":1,"nama_item":"Pelet"}""",
            status = "PENDING",
            conflictServerJson = null,
            errorMessage = null,
            createdAt = "2026-12-18T12:00:00Z"
        )

        val onlineFlow = MutableStateFlow(false)
        val connectivity = object : ConnectivityObserver {
            override val isOnline: StateFlow<Boolean> = onlineFlow.asStateFlow()
            override fun checkCurrentConnectivity(): Boolean = onlineFlow.value
            override fun refreshState() {}
        }
        val session = object : SyncSessionProvider {
            override fun getUserId(): Long = 7L
            override fun isLoggedIn(): Boolean = true
        }

        val pushCalls = AtomicInteger(0)
        val pullCalls = AtomicInteger(0)
        var failNextPush = false

        val api = Proxy.newProxyInstance(
            ApiService::class.java.classLoader,
            arrayOf(ApiService::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "syncPush" -> {
                    pushCalls.incrementAndGet()
                    if (failNextPush) {
                        Response.error<ApiResponse<SyncPushResponseDto>>(
                            500,
                            """{"berhasil":false,"pesan":"Server error"}""".toResponseBody()
                        )
                    } else {
                        Response.success(
                            ApiResponse(
                                status = true,
                                message = "OK",
                                data = SyncPushResponseDto(
                                    results = listOf(
                                        SyncOperationResultDto(
                                            clientUuid = "uuid-1",
                                            entityType = "biaya",
                                            status = "tersinkron",
                                            serverId = 90L
                                        )
                                    )
                                )
                            )
                        )
                    }
                }
                "syncPull" -> {
                    pullCalls.incrementAndGet()
                    Response.success(
                        ApiResponse(
                            status = true,
                            message = "OK",
                            data = SyncPullResponseDto(
                                locations = listOf(LocationDto(1L, "Lokasi Sync")),
                                ponds = listOf(
                                    PondDto(id = 0L, locationId = 1L, code = "BAD", name = "Invalid", pondType = "terpal", areaM2 = 1.0, capacityFish = 1, status = "aktif"),
                                    PondDto(id = 5L, locationId = 1L, code = "K-5", name = "Kolam Valid", pondType = "terpal", areaM2 = 20.0, capacityFish = 500, status = "aktif")
                                )
                            )
                        )
                    )
                }
                "getDashboardSummary" -> Response.success(
                    ApiResponse(status = true, message = "OK", data = DashboardSummaryDto(totalLocations = 1, totalPonds = 1))
                )
                else -> error("Unexpected call: ${method.name}")
            }
        } as ApiService

        var nowMs = 10_000L
        val syncManager = SyncManager(
            api = api,
            offlineDb = store,
            tokenManager = session,
            connectivityMonitor = connectivity,
            clockMs = { nowMs }
        )

        val pendingDetected = AtomicInteger(0)
        syncManager.onPendingQueueDetected = { pendingDetected.incrementAndGet() }

        // While offline, queue remains intact & Waiting state reported
        syncManager.refreshQueueCounts()
        withTimeout(3_000L) {
            while (pendingDetected.get() == 0) delay(10)
        }
        assertEquals(0, pushCalls.get())
        assertEquals(SyncIndicatorState.WAITING_ONLINE, syncManager.syncState.value.indicatorState())
        assertEquals(1, syncManager.syncState.value.pendingCount)

        // Restore connectivity -> automatically pushes queue, cleans confirmed item, pulls snapshot, filters invalid pond!
        onlineFlow.value = true
        withTimeout(3_000L) {
            while (syncManager.syncCompletedSeq.value == 0L) delay(10)
        }
        assertEquals(1, pushCalls.get())
        assertEquals(1, pullCalls.get())
        assertTrue(removedUuids.contains("uuid-1"))
        assertEquals(0, syncManager.syncState.value.pendingCount)
        assertEquals(SyncIndicatorState.SYNCED, syncManager.syncState.value.indicatorState())
        val savedPonds = savedSnapshots["ponds"] as List<*>
        assertEquals(1, savedPonds.size)
        assertEquals(5L, (savedPonds.first() as PondDto).id)

        // Queue failure preserves local item safely without data loss
        queue["uuid-2"] = OfflineQueueEntry(
            id = 2L,
            userId = 7L,
            clientUuid = "uuid-2",
            entityType = "biaya",
            action = "buat",
            serverId = null,
            baseVersion = null,
            payloadJson = """{"id_siklus":1,"nama_item":"Benih"}""",
            status = "PENDING",
            conflictServerJson = null,
            errorMessage = null,
            createdAt = "2026-12-18T12:05:00Z"
        )
        failNextPush = true
        val ok = syncManager.syncNow(notifyWhenEmpty = true)
        assertFalse(ok)
        assertTrue(queue.containsKey("uuid-2"))
        assertEquals(1, syncManager.syncState.value.pendingCount)
        assertEquals(SyncIndicatorState.FAILED, syncManager.syncState.value.indicatorState())

        // Recovery after failed sync (lastSyncError present): worker immediately retries & clears error,
        // then subsequent worker runs within 15 min skip pull until cooldown expires.
        queue.clear()
        val pullsBeforeRecovery = pullCalls.get()
        assertTrue(syncManager.syncFromBackgroundWorker())
        assertEquals(pullsBeforeRecovery + 1, pullCalls.get())
        assertNull(syncManager.syncState.value.lastSyncError)

        val pullsDuringCooldown = pullCalls.get()
        assertTrue(syncManager.syncFromBackgroundWorker())
        assertEquals(pullsDuringCooldown, pullCalls.get())

        nowMs += SyncManager.WORKER_MIN_PULL_INTERVAL_MS + 1_000L
        assertTrue(syncManager.syncFromBackgroundWorker())
        assertEquals(pullsDuringCooldown + 1, pullCalls.get())
    }

    private data class SyncHarness(
        val syncManager: SyncManager,
        val queue: LinkedHashMap<String, OfflineQueueEntry>,
        val removedUuids: MutableList<String>,
        val onlineFlow: MutableStateFlow<Boolean>,
        val pushCalls: AtomicInteger,
        val pullCalls: AtomicInteger,
        val setClock: (Long) -> Unit,
        val setFailNextPush: (Boolean) -> Unit,
        val setSnapshotResponse: (SyncPullResponseDto) -> Unit
    )

    private fun createSyncHarness(
        initialOnline: Boolean = true,
        initialNowMs: Long = 10_000L
    ): SyncHarness {
        val queue = linkedMapOf<String, OfflineQueueEntry>()
        val removedUuids = mutableListOf<String>()
        var clock = initialNowMs
        var failNextPush = false
        var pullDto = SyncPullResponseDto(
            serverTime = "2026-12-20T04:00:00Z",
            locations = listOf(LocationDto(1L, "Lokasi 1")),
            ponds = listOf(
                PondDto(id = 5L, locationId = 1L, code = "K-5", name = "Kolam Valid", pondType = "terpal", areaM2 = 20.0, capacityFish = 500, status = "aktif")
            )
        )

        val store = object : OfflineStore {
            override fun saveSnapshot(userId: Long, key: String, data: Any) {}
            override fun saveSnapshotAsync(userId: Long, key: String, data: Any, elementClass: Class<*>?) {}
            override fun <T> loadSnapshot(userId: Long, key: String, type: Type): T? = null
            override fun <T> loadListSnapshot(userId: Long, key: String, clazz: Class<T>): List<T> = emptyList()
            override fun <T> updateListSnapshotAsync(userId: Long, key: String, clazz: Class<T>, onlyIfPresent: Boolean, transform: (List<T>) -> List<T>) {}
            override fun enqueueOperation(userId: Long, clientUuid: String, entityType: String, action: String, serverId: Long?, baseVersion: Int?, payloadObj: Any, displayDtoObj: Any?) {}
            override fun updatePendingCreateOperation(userId: Long, clientUuid: String, entityType: String, payloadObj: Any, displayDtoObj: Any) {}
            override fun deletePendingOperation(userId: Long, clientUuid: String) {}
            override fun <T> getPendingDisplayItems(userId: Long, entityType: String, clazz: Class<T>): List<T> = emptyList()
            override fun getPendingDeletedServerIds(userId: Long, entityType: String): Set<Long> = emptySet()
            override fun findPendingClientUuidByLocalId(userId: Long, entityType: String, localId: Long): String? = null
            override fun getQueueForSync(userId: Long): List<OfflineQueueEntry> =
                queue.values.filter { it.userId == userId && (it.status == "PENDING" || it.status == "FAILED") }
            override fun getConflicts(userId: Long): List<OfflineQueueEntry> =
                queue.values.filter { it.userId == userId && it.status == "CONFLICT" }
            override fun getPendingCount(userId: Long): Int = getQueueForSync(userId).size
            override fun markSyncedAndRemove(clientUuid: String) {
                removedUuids.add(clientUuid)
                queue.remove(clientUuid)
            }
            override fun markConflict(clientUuid: String, serverRecordJson: String?, message: String?) {}
            override fun markFailed(clientUuid: String, message: String?) {
                queue[clientUuid]?.let {
                    queue[clientUuid] = it.copy(status = "FAILED", errorMessage = message)
                }
            }
        }

        val onlineFlow = MutableStateFlow(initialOnline)
        val connectivity = object : ConnectivityObserver {
            override val isOnline: StateFlow<Boolean> = onlineFlow.asStateFlow()
            override fun checkCurrentConnectivity(): Boolean = onlineFlow.value
            override fun refreshState() {}
        }
        val session = object : SyncSessionProvider {
            override fun getUserId(): Long = 7L
            override fun isLoggedIn(): Boolean = true
        }
        val pushCalls = AtomicInteger(0)
        val pullCalls = AtomicInteger(0)
        val api = Proxy.newProxyInstance(
            ApiService::class.java.classLoader,
            arrayOf(ApiService::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "syncPush" -> {
                    pushCalls.incrementAndGet()
                    if (failNextPush) {
                        Response.error<ApiResponse<SyncPushResponseDto>>(
                            500,
                            """{"berhasil":false,"pesan":"Server error"}""".toResponseBody()
                        )
                    } else {
                        Response.success(
                            ApiResponse(
                                status = true,
                                message = "OK",
                                data = SyncPushResponseDto(
                                    results = queue.keys.map { uuid ->
                                        SyncOperationResultDto(
                                            clientUuid = uuid,
                                            entityType = "biaya",
                                            status = "tersinkron",
                                            serverId = 90L
                                        )
                                    }
                                )
                            )
                        )
                    }
                }
                "syncPull" -> {
                    pullCalls.incrementAndGet()
                    Response.success(ApiResponse(status = true, message = "OK", data = pullDto))
                }
                "getDashboardSummary" -> Response.success(
                    ApiResponse(status = true, message = "OK", data = DashboardSummaryDto(totalLocations = 1, totalPonds = pullDto.ponds.size))
                )
                else -> error("Unexpected call: ${method.name}")
            }
        } as ApiService

        val syncManager = SyncManager(
            api = api,
            offlineDb = store,
            tokenManager = session,
            connectivityMonitor = connectivity,
            clockMs = { clock }
        )

        return SyncHarness(
            syncManager = syncManager,
            queue = queue,
            removedUuids = removedUuids,
            onlineFlow = onlineFlow,
            pushCalls = pushCalls,
            pullCalls = pullCalls,
            setClock = { clock = it },
            setFailNextPush = { failNextPush = it },
            setSnapshotResponse = { pullDto = it }
        )
    }

    @Test
    fun syncManagerIdleStartupAndForegroundWithEmptyQueueDoNotPollOrFlashBanner() = runBlocking {
        val harness = createSyncHarness(initialOnline = true, initialNowMs = 10_000L)

        // Startup sync with empty queue & no error skips unnecessary /sinkronisasi/tarik
        harness.syncManager.triggerStartupSyncIfNeeded()
        // Foreground resume & early background worker within 15 min also stay silent
        harness.syncManager.onAppForegrounded()
        assertTrue(harness.syncManager.syncFromBackgroundWorker())
        delay(120)

        assertEquals(0, harness.pushCalls.get())
        assertEquals(0, harness.pullCalls.get())
        assertFalse(harness.syncManager.syncState.value.isSyncing)
        assertFalse(harness.syncManager.syncState.value.showSyncedIndicator)
        assertEquals(0L, harness.syncManager.syncCompletedSeq.value)
        assertEquals(null, harness.syncManager.syncState.value.lastSyncMessage)
    }

    @Test
    fun syncManagerBackgroundWorkerSkipsTabRefreshWhenSnapshotUnchangedAndRefreshesWhenChanged() = runBlocking {
        val harness = createSyncHarness(initialOnline = true, initialNowMs = 10_000L)

        // 1) Initial silent baseline pull sets fingerprint without flashing banner
        assertTrue(
            harness.syncManager.syncNow(
                notifyWhenEmpty = false,
                trigger = SyncTrigger.NETWORK_RESTORED,
                forcePull = true,
                showProgressForEmptyQueue = false
            )
        )
        assertEquals(1, harness.pullCalls.get())
        assertEquals(1L, harness.syncManager.syncCompletedSeq.value)
        assertFalse(harness.syncManager.syncState.value.showSyncedIndicator)

        // 2) Advance past 15-min worker cooldown; server returns identical data (different serverTime)
        harness.setClock(10_000L + SyncManager.WORKER_MIN_PULL_INTERVAL_MS + 1_000L)
        harness.setSnapshotResponse(
            SyncPullResponseDto(
                serverTime = "2026-12-20T04:16:00Z",
                locations = listOf(LocationDto(1L, "Lokasi 1")),
                ponds = listOf(
                    PondDto(id = 5L, locationId = 1L, code = "K-5", name = "Kolam Valid", pondType = "terpal", areaM2 = 20.0, capacityFish = 500, status = "aktif")
                )
            )
        )
        assertTrue(harness.syncManager.syncFromBackgroundWorker())
        assertEquals(2, harness.pullCalls.get())
        assertEquals(1L, harness.syncManager.syncCompletedSeq.value)
        assertFalse(harness.syncManager.syncState.value.showSyncedIndicator)
        assertFalse(harness.syncManager.syncState.value.isSyncing)

        // 3) Another 15+ min later, server snapshot actually changes -> syncCompletedSeq increments to refresh tabs
        harness.setClock(10_000L + (SyncManager.WORKER_MIN_PULL_INTERVAL_MS * 2) + 2_000L)
        harness.setSnapshotResponse(
            SyncPullResponseDto(
                serverTime = "2026-12-20T04:32:00Z",
                locations = listOf(LocationDto(1L, "Lokasi 1")),
                ponds = listOf(
                    PondDto(id = 5L, locationId = 1L, code = "K-5", name = "Kolam Valid", pondType = "terpal", areaM2 = 20.0, capacityFish = 500, status = "aktif"),
                    PondDto(id = 6L, locationId = 1L, code = "K-6", name = "Kolam Baru", pondType = "beton", areaM2 = 30.0, capacityFish = 800, status = "aktif")
                )
            )
        )
        assertTrue(harness.syncManager.syncFromBackgroundWorker())
        assertEquals(3, harness.pullCalls.get())
        assertEquals(2L, harness.syncManager.syncCompletedSeq.value)
    }

    @Test
    fun syncManagerRecoversFailedSyncOnForegroundResumeWithoutDataLoss() = runBlocking {
        val harness = createSyncHarness(initialOnline = true, initialNowMs = 10_000L)
        harness.queue["uuid-retry"] = OfflineQueueEntry(
            id = 99L,
            userId = 7L,
            clientUuid = "uuid-retry",
            entityType = "biaya",
            action = "buat",
            serverId = null,
            baseVersion = null,
            payloadJson = """{"id_siklus":1,"nama_item":"Probiotik"}""",
            status = "PENDING",
            conflictServerJson = null,
            errorMessage = null,
            createdAt = "2026-12-20T04:00:00Z"
        )
        harness.setFailNextPush(true)
        assertFalse(harness.syncManager.syncNow(notifyWhenEmpty = true, trigger = SyncTrigger.POST_MUTATION))
        assertEquals(SyncIndicatorState.FAILED, harness.syncManager.syncState.value.indicatorState())
        assertTrue(harness.queue.containsKey("uuid-retry"))

        // Server recovers -> foreground resume completes retry & removes item cleanly
        harness.setFailNextPush(false)
        harness.syncManager.onAppForegrounded()
        withTimeout(3_000L) {
            while (harness.syncManager.syncState.value.pendingCount > 0 || harness.syncManager.syncState.value.lastSyncError != null) {
                delay(20)
            }
        }
        assertTrue(harness.removedUuids.contains("uuid-retry"))
        assertEquals(SyncIndicatorState.SYNCED, harness.syncManager.syncState.value.indicatorState())
    }

    @Test
    fun farmCompareTabSwrCacheImmediateRenderAndLatestGenerationWinsOnRapidChipToggle() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val slowFirstToggleGate = CompletableDeferred<Unit>()
        val compareCalls = AtomicInteger(0)
        val requestedIdSets = mutableListOf<List<Long>>()

        val cyc208 = CycleDto(
            id = 208L,
            pondId = 198L,
            pondName = "Kolam 01",
            locationId = 212L,
            locationName = "Lokasi Utama",
            cycleCode = "SIK 01",
            name = "Siklus Pertama",
            startDate = "2026-12-18",
            initialStockCount = 500,
            initialSeedWeightKg = 5.0,
            status = "aktif"
        )
        val cyc209 = CycleDto(
            id = 209L,
            pondId = 354L,
            pondName = "Kolam Nila Mantap",
            locationId = 212L,
            locationName = "Lokasi Utama",
            cycleCode = "SIK 02",
            name = "Siklus Kedua",
            startDate = "2026-12-19",
            initialStockCount = 600,
            initialSeedWeightKg = 6.0,
            status = "aktif"
        )

        val comp208Cached = CycleComparisonDto(
            cycleId = 208L,
            cycleCode = "SIK 01",
            cycleName = "Siklus Pertama",
            pondId = 198L,
            pondName = "Kolam 01",
            locationId = 212L,
            locationName = "Lokasi Utama",
            totalCost = 300.0,
            totalHarvestKg = 0.0,
            totalRevenue = 0.0,
            estimatedProfit = -300.0
        )
        val comp208Fresh = comp208Cached.copy(totalCost = 450.0, estimatedProfit = -450.0)
        val comp209Fresh = comp208Cached.copy(
            cycleId = 209L,
            cycleCode = "SIK 02",
            cycleName = "Siklus Kedua",
            pondId = 354L,
            pondName = "Kolam Nila Mantap",
            totalCost = 900.0,
            estimatedProfit = -900.0
        )

        val source = object : FarmDataSource {
            override suspend fun loadCachedFarmSnapshot(
                search: String?,
                locationId: Long?,
                pondId: Long?,
                cycleStatus: String?
            ) = FarmCachedSnapshot(
                locations = listOf(LocationDto(212L, "Lokasi Utama")),
                ponds = listOf(
                    PondDto(198L, 212L, code = "KLM-01", name = "Kolam 01", pondType = "terpal", areaM2 = 10.0, capacityFish = 500, status = "aktif")
                ),
                cycles = listOf(cyc208, cyc209),
                updatedAtMs = 1_000L
            )

            override suspend fun loadCachedCycleComparisons(
                cycleIds: List<Long>,
                locationId: Long?,
                pondId: Long?
            ): List<CycleComparisonDto> {
                val allCached = listOf(comp208Cached)
                return if (cycleIds.isEmpty()) allCached else allCached.filter { cycleIds.contains(it.cycleId) }
            }

            override suspend fun getLocations(search: String?): Result<List<LocationDto>> {
                gate.await()
                return Result.success(listOf(LocationDto(212L, "Lokasi Utama")))
            }

            override suspend fun getPonds(locationId: Long?, search: String?): Result<List<PondDto>> {
                gate.await()
                return Result.success(emptyList())
            }

            override suspend fun getCycles(filter: QueryFilter, status: String?): Result<List<CycleDto>> {
                gate.await()
                return Result.success(listOf(cyc208, cyc209))
            }

            override suspend fun compareCycles(
                cycleIds: List<Long>,
                locationId: Long?,
                pondId: Long?
            ): Result<List<CycleComparisonDto>> {
                val callNum = compareCalls.incrementAndGet()
                requestedIdSets.add(cycleIds.sorted())
                if (callNum == 1) {
                    gate.await()
                    return Result.success(listOf(comp209Fresh, comp208Fresh))
                }
                if (callNum == 2) {
                    slowFirstToggleGate.await()
                    return Result.success(listOf(comp208Fresh.copy(totalCost = 999_999.0)))
                }
                return Result.success(
                    listOf(comp209Fresh, comp208Fresh).filter { cycleIds.isEmpty() || cycleIds.contains(it.cycleId) }
                )
            }

            override suspend fun createLocation(request: LocationRequest) = Result.failure<LocationDto>(UnsupportedOperationException())
            override suspend fun updateLocation(id: Long, request: LocationRequest) = Result.failure<LocationDto>(UnsupportedOperationException())
            override suspend fun deleteLocation(id: Long) = Result.success(Unit)
            override suspend fun createPond(request: PondRequest) = Result.failure<PondDto>(UnsupportedOperationException())
            override suspend fun updatePond(id: Long, request: PondRequest) = Result.failure<PondDto>(UnsupportedOperationException())
            override suspend fun deletePond(id: Long) = Result.success(Unit)
            override suspend fun createCycle(request: CycleRequest) = Result.failure<CycleDto>(UnsupportedOperationException())
            override suspend fun updateCycle(id: Long, request: CycleRequest) = Result.failure<CycleDto>(UnsupportedOperationException())
            override suspend fun updateCycleStatus(id: Long, status: String, endDate: String?) = Result.failure<CycleDto>(UnsupportedOperationException())
            override suspend fun deleteCycle(id: Long) = Result.success(Unit)
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = FarmViewModel(
            dataSource = source,
            autoLoad = false,
            externalScope = scope,
            clockMs = { 5_000L },
            compareDebounceMs = 0L
        )

        // 1) Membuka tab Bandingkan saat network belum selesai: cache langsung tampil tanpa blocking LoadingCenter
        vm.refreshIfNeeded(FarmSubTab.COMPARE)
        assertTrue(vm.comparisonState is UiState.Success)
        assertEquals(300.0, (vm.comparisonState as UiState.Success).data.first().totalCost, 0.01)
        assertTrue(vm.isComparisonRefreshing)

        // 2) Server selesai -> UI diperbarui ke data fresh & indicator berhenti
        gate.complete(Unit)
        assertFalse(vm.isComparisonRefreshing)
        assertEquals(2, (vm.comparisonState as UiState.Success).data.size)
        assertEquals(450.0, (vm.comparisonState as UiState.Success).data.first { it.cycleId == 208L }.totalCost, 0.01)

        // 3) Toggle chip cepat: call ke-2 tertahan slowFirstToggleGate, toggle berikutnya menggantikan seleksi
        vm.toggleCompareCycle(209L) // call 2 (hanya 208L, tertahan di slowFirstToggleGate)
        // Selama revalidasi tetap menampilkan UiState.Success (tidak pernah berkedip ke UiState.Loading)
        assertTrue(vm.comparisonState is UiState.Success)

        vm.toggleCompareCycle(209L) // call 3 (kembali {208L, 209L}) -> menang
        assertEquals(2, (vm.comparisonState as UiState.Success).data.size)

        // Rilis call ke-2 yang terlambat: hasilnya harus diabaikan oleh guard generasi!
        slowFirstToggleGate.complete(Unit)
        val current208 = (vm.comparisonState as UiState.Success).data.first { it.cycleId == 208L }
        assertEquals(450.0, current208.totalCost, 0.01)
        scope.cancel()
    }

    @Test
    fun repositoryCompareCyclesIsolatesUserCacheSupportsSubsetSwrAndOfflineSynthesis() = runBlocking {
        var activeUserId = 200L
        var online = true
        val apiCompareCalls = AtomicInteger(0)
        val snapshots = mutableMapOf<String, Pair<Class<*>?, Any>>()
        val pendingCosts = mutableListOf<ProductionCostDto>()

        val store = object : OfflineStore {
            override fun saveSnapshot(userId: Long, key: String, data: Any) {
                snapshots["${userId}_$key"] = (data as? List<*>)?.firstOrNull()?.javaClass to data
            }

            override fun saveSnapshotAsync(userId: Long, key: String, data: Any, elementClass: Class<*>?) {
                snapshots["${userId}_$key"] = elementClass to data
            }

            @Suppress("UNCHECKED_CAST")
            override fun <T> loadSnapshot(userId: Long, key: String, type: Type): T? {
                return snapshots["${userId}_$key"]?.second as? T
            }

            @Suppress("UNCHECKED_CAST")
            override fun <T> loadListSnapshot(userId: Long, key: String, clazz: Class<T>): List<T> {
                return (snapshots["${userId}_$key"]?.second as? List<T>) ?: emptyList()
            }

            @Suppress("UNCHECKED_CAST")
            override fun <T> updateListSnapshotAsync(
                userId: Long,
                key: String,
                clazz: Class<T>,
                onlyIfPresent: Boolean,
                transform: (List<T>) -> List<T>
            ) {
                val fullKey = "${userId}_$key"
                val cur = (snapshots[fullKey]?.second as? List<T>) ?: if (onlyIfPresent) return else emptyList()
                if (onlyIfPresent && cur.isEmpty()) return
                snapshots[fullKey] = clazz to transform(cur)
            }

            override fun enqueueOperation(
                userId: Long, clientUuid: String, entityType: String, action: String,
                serverId: Long?, baseVersion: Int?, payloadObj: Any, displayDtoObj: Any?
            ) {}

            override fun updatePendingCreateOperation(
                userId: Long, clientUuid: String, entityType: String, payloadObj: Any, displayDtoObj: Any
            ) {}

            override fun deletePendingOperation(userId: Long, clientUuid: String) {}

            @Suppress("UNCHECKED_CAST")
            override fun <T> getPendingDisplayItems(userId: Long, entityType: String, clazz: Class<T>): List<T> {
                return if (userId == 200L && entityType == "biaya_produksi") pendingCosts as List<T> else emptyList()
            }

            override fun getPendingDeletedServerIds(userId: Long, entityType: String): Set<Long> = emptySet()
            override fun findPendingClientUuidByLocalId(userId: Long, entityType: String, localId: Long): String? = null
        }

        val serverList = listOf(
            CycleComparisonDto(
                cycleId = 209L, cycleCode = "SIK 02", cycleName = "Siklus 2",
                pondId = 354L, pondName = "Kolam Nila Mantap", locationId = 529L, locationName = "Lokasi 2",
                totalCost = 500.0, totalHarvestKg = 0.0, totalRevenue = 0.0, estimatedProfit = -500.0
            ),
            CycleComparisonDto(
                cycleId = 208L, cycleCode = "SIK 01", cycleName = "Siklus 1",
                pondId = 198L, pondName = "Kolam 01", locationId = 212L, locationName = "Lokasi 1",
                totalCost = 300.0, totalHarvestKg = 0.0, totalRevenue = 0.0, estimatedProfit = -300.0
            )
        )

        val proxyApi = Proxy.newProxyInstance(
            ApiService::class.java.classLoader,
            arrayOf(ApiService::class.java)
        ) { _, method, args ->
            when (method.name) {
                "compareCycles" -> {
                    apiCompareCalls.incrementAndGet()
                    val idsStr = args?.getOrNull(0) as? String
                    val requested = idsStr?.split(",")?.mapNotNull { it.toLongOrNull() }?.toSet().orEmpty()
                    val filtered = if (requested.isEmpty()) serverList else serverList.filter { requested.contains(it.cycleId) }
                    Response.success(ApiResponse(status = true, message = "OK", data = filtered))
                }
                else -> error("Unexpected API call: ${method.name}")
            }
        } as ApiService

        val repo = NilaRepository(
            api = proxyApi,
            offlineStore = store,
            userIdProvider = { activeUserId },
            connectivityChecker = object : ConnectivityChecker {
                override fun checkCurrentConnectivity(): Boolean = online
            },
            syncNotifier = object : com.example.fishid.data.sync.SyncQueueNotifier {
                override fun refreshQueueCounts() {}
            },
            ioDispatcher = Dispatchers.Unconfined
        )

        // 1) Fetch online untuk user 200 -> menyimpan cache terisolasi untuk user 200
        val fresh = repo.compareCycles().getOrThrow()
        assertEquals(2, fresh.size)
        assertEquals(1, apiCompareCalls.get())

        // 2) Isolasi akun: user 999 tidak boleh membaca cache milik user 200
        activeUserId = 999L
        assertNull(repo.loadCachedCycleComparisons())

        // 3) Kembali ke user 200 -> subset cache [208] tersedia instan dari comparisons_all tanpa memanggil API
        activeUserId = 200L
        val subsetCached = repo.loadCachedCycleComparisons(cycleIds = listOf(208L))
        assertEquals(1, subsetCached?.size)
        assertEquals(208L, subsetCached?.first()?.cycleId)
        assertEquals(300.0, subsetCached?.first()?.totalCost ?: 0.0, 0.01)
        assertEquals(1, apiCompareCalls.get())

        // 4) Saat offline + ada biaya lokal tertunda (id < 0), fallback cache ikut menghitung delta offline
        online = false
        pendingCosts.add(
            ProductionCostDto(
                id = -10L, cycleId = 208L, costDate = "2026-12-20", category = "pakan",
                itemName = "Pelet Offline", quantity = 1.0, unit = "kg", unitPrice = 200.0,
                totalAmount = 200.0, isPendingSync = true
            )
        )
        val offlineRes = repo.compareCycles(cycleIds = listOf(208L)).getOrThrow()
        assertEquals(1, apiCompareCalls.get())
        assertEquals(500.0, offlineRes.first().totalCost, 0.01)
        assertEquals(-500.0, offlineRes.first().estimatedProfit, 0.01)
    }
}
