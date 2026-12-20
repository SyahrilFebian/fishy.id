package com.example.fishid

import com.example.fishid.data.local.OfflineStore
import com.example.fishid.data.model.*
import com.example.fishid.data.remote.ApiNetworkException
import com.example.fishid.data.remote.ApiService
import com.example.fishid.data.repository.*
import com.example.fishid.data.sync.ConnectivityChecker
import com.example.fishid.data.sync.SyncQueueNotifier
import com.example.fishid.ui.screens.chatbot.ChatbotViewModel
import com.example.fishid.ui.screens.cost.CostViewModel
import com.example.fishid.ui.screens.dashboard.DashboardViewModel
import com.example.fishid.ui.screens.farm.FarmMutationKind
import com.example.fishid.ui.screens.farm.FarmSubTab
import com.example.fishid.ui.screens.farm.FarmViewModel
import com.example.fishid.ui.screens.operations.HarvestMutationEffect
import com.example.fishid.ui.screens.operations.OperationsViewModel
import com.example.fishid.ui.screens.report.ReportKind
import com.example.fishid.ui.screens.report.ReportViewModel
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.lang.reflect.Proxy
import java.lang.reflect.Type
import java.util.concurrent.atomic.AtomicInteger

class SavePerformanceOptimizationTest {

    // --- CostViewModel Tests ---

    private class FakeCostDataSource : CostDataSource {
        val getLocationsCalls = AtomicInteger(0)
        val getPondsCalls = AtomicInteger(0)
        val getCyclesCalls = AtomicInteger(0)
        val getCostsCalls = AtomicInteger(0)
        val createCostCalls = AtomicInteger(0)
        val deleteCostCalls = AtomicInteger(0)
        var lastDeletedUuid: String? = null
        var onCreateCost: suspend (ProductionCostRequest) -> Result<ProductionCostDto> = { req ->
            Result.success(
                ProductionCostDto(
                    id = 99L,
                    cycleId = req.cycleId,
                    cycleCode = "SIK-01",
                    pondId = 1L,
                    pondName = "Kolam A",
                    locationId = 1L,
                    locationName = "Lokasi 1",
                    costDate = req.costDate,
                    category = req.category,
                    itemName = req.itemName,
                    quantity = req.quantity,
                    unit = req.unit,
                    unitPrice = req.unitPrice,
                    totalAmount = req.quantity * req.unitPrice,
                    notes = req.notes,
                    isPendingSync = false
                )
            )
        }

        override suspend fun getLocations(search: String?): Result<List<LocationDto>> {
            getLocationsCalls.incrementAndGet()
            return Result.success(listOf(LocationDto(id = 1L, name = "Lokasi 1")))
        }

        override suspend fun getPonds(locationId: Long?, search: String?): Result<List<PondDto>> {
            getPondsCalls.incrementAndGet()
            return Result.success(emptyList())
        }

        override suspend fun getCycles(filter: QueryFilter, status: String?): Result<List<CycleDto>> {
            getCyclesCalls.incrementAndGet()
            return Result.success(emptyList())
        }

        override suspend fun getCosts(filter: QueryFilter): Result<List<ProductionCostDto>> {
            getCostsCalls.incrementAndGet()
            return Result.success(
                listOf(
                    ProductionCostDto(
                        id = 10L,
                        cycleId = 1L,
                        costDate = "2026-12-10",
                        category = "benih",
                        itemName = "Benih Awal",
                        quantity = 100.0,
                        unit = "ekor",
                        unitPrice = 500.0,
                        totalAmount = 50_000.0
                    )
                )
            )
        }

        override suspend fun createCost(request: ProductionCostRequest): Result<ProductionCostDto> {
            createCostCalls.incrementAndGet()
            return onCreateCost(request)
        }

        override suspend fun updateCost(id: Long, request: ProductionCostRequest, baseVersion: Int): Result<ProductionCostDto> =
            Result.success(
                ProductionCostDto(
                    id = id,
                    cycleId = request.cycleId,
                    costDate = request.costDate,
                    category = request.category,
                    itemName = request.itemName,
                    quantity = request.quantity,
                    unit = request.unit,
                    unitPrice = request.unitPrice,
                    totalAmount = request.quantity * request.unitPrice,
                    notes = request.notes,
                    clientUuid = request.clientUuid,
                    isPendingSync = id < 0
                )
            )

        override suspend fun deleteCost(id: Long, clientUuid: String?): Result<Unit> {
            deleteCostCalls.incrementAndGet()
            lastDeletedUuid = clientUuid
            return Result.success(Unit)
        }
    }

    @Test
    fun costSaveUpdatesInPlaceWithoutReloadingAndGuardsDoubleClicks() = runBlocking {
        val gate = CompletableDeferred<Result<ProductionCostDto>>()
        val source = FakeCostDataSource()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = CostViewModel(source, autoLoad = true, externalScope = scope)

        assertEquals(1, source.getCostsCalls.get())
        assertEquals(1, source.getLocationsCalls.get())

        source.onCreateCost = { gate.await() }
        val req = ProductionCostRequest(
            cycleId = 1L,
            costDate = "2026-12-17",
            category = "pakan",
            itemName = "Pelet 781",
            quantity = 2.0,
            unit = "sak",
            unitPrice = 300_000.0
        )

        vm.saveCost(null, req)
        assertTrue(vm.actionState is UiState.Loading)
        // Klik kedua saat sedang menyimpan harus diabaikan
        vm.saveCost(null, req)
        assertEquals(1, source.createCostCalls.get())

        gate.complete(
            Result.success(
                ProductionCostDto(
                    id = 99L,
                    cycleId = 1L,
                    costDate = "2026-12-17",
                    category = "pakan",
                    itemName = "Pelet 781",
                    quantity = 2.0,
                    unit = "sak",
                    unitPrice = 300_000.0,
                    totalAmount = 600_000.0,
                    clientUuid = "uuid-99",
                    isPendingSync = true
                )
            )
        )

        assertTrue(vm.actionState is UiState.Success)
        val list = (vm.costsState as UiState.Success).data
        assertEquals(2, list.size)
        assertEquals(99L, list.first().id)
        // Tidak memicu getCosts() / getLocations() ulang saat simpan berhasil
        assertEquals(1, source.getCostsCalls.get())
        assertEquals(1, source.getLocationsCalls.get())

        vm.clearActionState()
        vm.deleteCost(list.first())
        assertEquals("uuid-99", source.lastDeletedUuid)
        assertEquals(1, (vm.costsState as UiState.Success).data.size)
        assertEquals(1, source.getCostsCalls.get())

        // Tandai dirty -> refreshIfDirty hanya memuat ulang biaya tanpa memuat ulang lokasi/kolam/siklus
        vm.markDirty(includeSupporting = false)
        vm.refreshIfDirty()
        assertEquals(2, source.getCostsCalls.get())
        assertEquals(1, source.getLocationsCalls.get())
        scope.cancel()
    }

    // --- OperationsViewModel Tests ---

    private class FakeOperationsDataSource : OperationsDataSource {
        val getLocationsCalls = AtomicInteger(0)
        val getFeedingsCalls = AtomicInteger(0)
        val getHarvestsCalls = AtomicInteger(0)
        val createFeedingCalls = AtomicInteger(0)
        val createHarvestCalls = AtomicInteger(0)
        var onCreateFeeding: suspend (FeedingRequest) -> Result<FeedingDto> = { req ->
            Result.success(
                FeedingDto(
                    id = 55L,
                    cycleId = req.cycleId,
                    feedDate = req.feedDate,
                    feedTime = req.feedTime,
                    feedType = req.feedType,
                    feedKg = req.feedKg,
                    feedCost = req.feedCost
                )
            )
        }

        override suspend fun getLocations(search: String?): Result<List<LocationDto>> {
            getLocationsCalls.incrementAndGet()
            return Result.success(listOf(LocationDto(id = 1L, name = "Lokasi A")))
        }

        override suspend fun getPonds(locationId: Long?, search: String?): Result<List<PondDto>> =
            Result.success(
                listOf(
                    PondDto(
                        id = 2L,
                        locationId = 1L,
                        code = "KLM-1",
                        name = "Kolam 1",
                        pondType = "terpal",
                        areaM2 = 25.0,
                        capacityFish = 1000,
                        status = "aktif",
                        activeCycleCode = "SIK-1"
                    )
                )
            )

        override suspend fun getCycles(filter: QueryFilter, status: String?): Result<List<CycleDto>> =
            Result.success(
                listOf(
                    CycleDto(
                        id = 3L,
                        pondId = 2L,
                        cycleCode = "SIK-1",
                        name = "Batch 1",
                        startDate = "2026-10-01",
                        initialStockCount = 1000,
                        initialSeedWeightKg = 10.0,
                        status = "aktif"
                    )
                )
            )

        override suspend fun getFeedings(filter: QueryFilter): Result<List<FeedingDto>> {
            getFeedingsCalls.incrementAndGet()
            return Result.success(emptyList())
        }

        override suspend fun createFeeding(request: FeedingRequest): Result<FeedingDto> {
            createFeedingCalls.incrementAndGet()
            return onCreateFeeding(request)
        }

        override suspend fun updateFeeding(id: Long, request: FeedingRequest, baseVersion: Int): Result<FeedingDto> =
            Result.failure(UnsupportedOperationException())

        override suspend fun deleteFeeding(id: Long, clientUuid: String?): Result<Unit> = Result.success(Unit)

        override suspend fun getHarvests(filter: QueryFilter): Result<List<HarvestDto>> {
            getHarvestsCalls.incrementAndGet()
            return Result.success(emptyList())
        }

        override suspend fun createHarvest(request: HarvestRequest): Result<HarvestDto> {
            createHarvestCalls.incrementAndGet()
            return Result.success(
                HarvestDto(
                    id = 77L,
                    cycleId = request.cycleId,
                    cycleCode = "SIK-1",
                    cycleStatus = "dipanen",
                    pondId = 2L,
                    pondName = "Kolam 1",
                    pondStatus = "kosong",
                    harvestDate = request.harvestDate,
                    fishCount = request.fishCount,
                    totalWeightKg = request.totalWeightKg,
                    pricePerKg = request.pricePerKg,
                    totalRevenue = request.totalWeightKg * request.pricePerKg
                )
            )
        }

        override suspend fun updateHarvest(id: Long, request: HarvestRequest): Result<HarvestDto> =
            Result.failure(UnsupportedOperationException())

        override suspend fun deleteHarvest(id: Long): Result<Unit> = Result.success(Unit)
    }

    @Test
    fun operationsSaveFeedingAndHarvestUpdateInPlaceWithoutFullRefresh() = runBlocking {
        val gate = CompletableDeferred<Result<FeedingDto>>()
        val source = FakeOperationsDataSource()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = OperationsViewModel(source, autoLoad = true, externalScope = scope)

        val effects = mutableListOf<HarvestMutationEffect>()
        vm.onHarvestMutation = { effects.add(it) }

        source.onCreateFeeding = { gate.await() }
        val feedReq = FeedingRequest(3L, "2026-12-17", "08:00:00", "Pelet 781", 5.0, 60_000.0)
        vm.saveFeeding(null, feedReq)
        vm.saveFeeding(null, feedReq) // double-click guard
        assertEquals(1, source.createFeedingCalls.get())

        gate.complete(
            Result.success(
                FeedingDto(55L, 3L, "SIK-1", 2L, "Kolam 1", 1L, "Lokasi A", "2026-12-17", "08:00:00", "Pelet 781", 5.0, 60_000.0)
            )
        )
        assertTrue(vm.actionState is UiState.Success)
        assertEquals(1, (vm.feedingsState as UiState.Success).data.size)
        // Tidak memicu GET ulang saat simpan
        assertEquals(1, source.getFeedingsCalls.get())
        assertEquals(1, source.getLocationsCalls.get())

        vm.clearActionState()
        vm.saveHarvest(null, HarvestRequest(3L, "2026-12-17", 950, 120.0, 25_000.0))
        assertTrue(vm.actionState is UiState.Success)
        assertEquals(1, (vm.harvestsState as UiState.Success).data.size)
        assertEquals("dipanen", vm.cycles.first().status)
        assertEquals("kosong", vm.ponds.first().status)
        assertEquals(1, effects.size)
        assertTrue(effects.first() is HarvestMutationEffect.Saved)
        // Tidak memicu refreshAll() setelah simpan panen
        assertEquals(1, source.getHarvestsCalls.get())
        assertEquals(1, source.getLocationsCalls.get())

        vm.clearActionState()
        vm.deleteHarvest(77L)
        assertEquals(0, (vm.harvestsState as UiState.Success).data.size)
        assertEquals("aktif", vm.cycles.first().status)
        assertEquals("aktif", vm.ponds.first().status)
        assertTrue(effects.last() is HarvestMutationEffect.Deleted)
        scope.cancel()
    }

    // --- FarmViewModel Tests ---

    private class FakeFarmDataSource : FarmDataSource {
        val getLocationsCalls = AtomicInteger(0)
        val getPondsCalls = AtomicInteger(0)
        val getCyclesCalls = AtomicInteger(0)
        val compareCalls = AtomicInteger(0)
        val createLocCalls = AtomicInteger(0)

        override suspend fun getLocations(search: String?): Result<List<LocationDto>> {
            getLocationsCalls.incrementAndGet()
            return Result.success(listOf(LocationDto(1L, "Lokasi 1", pondCount = 0, activeCycleCount = 0)))
        }

        override suspend fun createLocation(request: LocationRequest): Result<LocationDto> {
            createLocCalls.incrementAndGet()
            return Result.success(LocationDto(2L, request.name, request.address, request.description, 0, 0))
        }

        override suspend fun updateLocation(id: Long, request: LocationRequest): Result<LocationDto> =
            Result.success(LocationDto(id, request.name, request.address, request.description))

        override suspend fun deleteLocation(id: Long): Result<Unit> = Result.success(Unit)

        override suspend fun getPonds(locationId: Long?, search: String?): Result<List<PondDto>> {
            getPondsCalls.incrementAndGet()
            return Result.success(emptyList())
        }

        override suspend fun createPond(request: PondRequest): Result<PondDto> =
            Result.success(
                PondDto(
                    id = 10L,
                    locationId = request.locationId,
                    locationName = "Lokasi 1",
                    code = request.code,
                    name = request.name,
                    pondType = request.pondType,
                    areaM2 = request.areaM2,
                    capacityFish = request.capacityFish,
                    status = request.status
                )
            )

        override suspend fun updatePond(id: Long, request: PondRequest): Result<PondDto> =
            Result.failure(UnsupportedOperationException())

        override suspend fun deletePond(id: Long): Result<Unit> = Result.success(Unit)

        override suspend fun getCycles(filter: QueryFilter, status: String?): Result<List<CycleDto>> {
            getCyclesCalls.incrementAndGet()
            return Result.success(emptyList())
        }

        override suspend fun compareCycles(cycleIds: List<Long>, locationId: Long?, pondId: Long?): Result<List<CycleComparisonDto>> {
            compareCalls.incrementAndGet()
            return Result.success(emptyList())
        }

        override suspend fun createCycle(request: CycleRequest): Result<CycleDto> =
            Result.success(
                CycleDto(
                    id = 20L,
                    pondId = request.pondId,
                    pondCode = "K-1",
                    pondName = "Kolam 1",
                    locationId = 1L,
                    locationName = "Lokasi 1",
                    cycleCode = request.cycleCode,
                    name = request.name,
                    startDate = request.startDate,
                    initialStockCount = request.initialStockCount,
                    initialSeedWeightKg = request.initialSeedWeightKg,
                    status = request.status
                )
            )

        override suspend fun updateCycle(id: Long, request: CycleRequest): Result<CycleDto> =
            Result.failure(UnsupportedOperationException())

        override suspend fun updateCycleStatus(id: Long, status: String, endDate: String?): Result<CycleDto> =
            Result.success(
                CycleDto(
                    id = id,
                    pondId = 10L,
                    cycleCode = "SIK-20",
                    name = "Batch 20",
                    startDate = "2026-12-01",
                    initialStockCount = 1000,
                    initialSeedWeightKg = 10.0,
                    status = status
                )
            )

        override suspend fun deleteCycle(id: Long): Result<Unit> = Result.success(Unit)
    }

    @Test
    fun farmMutationsUpdateInPlaceAndDeferComparisons() = runBlocking {
        val source = FakeFarmDataSource()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = FarmViewModel(source, autoLoad = true, externalScope = scope)
        val mutations = mutableListOf<FarmMutationKind>()
        vm.onFarmMutation = { mutations.add(it) }

        assertEquals(1, source.getLocationsCalls.get())
        assertEquals(1, source.getPondsCalls.get())
        assertEquals(1, source.getCyclesCalls.get())

        // Create pond -> adds pond in-place and increments location pondCount
        vm.savePond(null, PondRequest(1L, "K-1", "Kolam 1", "terpal", 20.0, 1000, "kosong"))
        assertTrue(vm.actionState is UiState.Success)
        assertEquals(1, vm.ponds.size)
        assertEquals(1, vm.locations.first().pondCount)
        assertEquals(FarmMutationKind.POND, mutations.last())
        // Zero extra GET calls
        assertEquals(1, source.getLocationsCalls.get())
        assertEquals(1, source.getPondsCalls.get())

        vm.clearActionState()
        // Create active cycle -> updates pond status to aktif & skips immediate compareCycles()
        vm.saveCycle(null, CycleRequest(10L, "SIK-20", "Batch 20", "Nila", "2026-12-01", null, 1000, 10.0, 4, "Baik", "aktif"))
        assertEquals("aktif", vm.ponds.first().status)
        assertEquals("SIK-20", vm.ponds.first().activeCycleCode)
        assertEquals(0, source.compareCalls.get())

        vm.clearActionState()
        // Close cycle -> updates pond back to kosong
        vm.toggleCycleStatus(vm.cycles.first())
        assertEquals("ditutup", vm.cycles.first().status)
        assertEquals("kosong", vm.ponds.first().status)
        assertEquals(0, source.compareCalls.get())

        // Visiting COMPARE tab triggers deferred compareCycles()
        vm.refreshIfNeeded(FarmSubTab.COMPARE)
        assertEquals(1, source.compareCalls.get())
        scope.cancel()
    }

    // --- Dashboard & Report Dirty Tests ---

    @Test
    fun dashboardMarkDirtyRespectsSupportingFlag() = runBlocking {
        val summaryCalls = AtomicInteger(0)
        val locCalls = AtomicInteger(0)
        val source = object : DashboardDataSource {
            override suspend fun loadCachedDashboardSnapshot(filter: QueryFilter) = DashboardCachedSnapshot(
                summary = null,
                locations = emptyList(),
                ponds = emptyList(),
                cycles = emptyList(),
                recentFeedings = emptyList()
            )
            override suspend fun getCachedRecentFeedings(filter: QueryFilter, limit: Int): List<FeedingDto> = emptyList()
            override suspend fun getLocations(search: String?): Result<List<LocationDto>> {
                locCalls.incrementAndGet()
                return Result.success(listOf(LocationDto(1L, "Lokasi 1")))
            }
            override suspend fun getPonds(locationId: Long?, search: String?): Result<List<PondDto>> =
                Result.success(listOf(PondDto(1L, 1L, code = "K1", name = "Kolam 1", pondType = "terpal", areaM2 = 10.0, capacityFish = 100, status = "aktif")))
            override suspend fun getCycles(filter: QueryFilter, status: String?): Result<List<CycleDto>> =
                Result.success(listOf(CycleDto(1L, 1L, cycleCode = "S1", name = "S1", startDate = "2026-12-01", initialStockCount = 100, initialSeedWeightKg = 1.0, status = "aktif")))
            override suspend fun getDashboardSummary(filter: QueryFilter): Result<DashboardSummaryDto> =
                Result.success(DashboardSummaryDto())
            override suspend fun fetchDashboardSummaryWithSource(filter: QueryFilter): DashboardFetchOutcome {
                summaryCalls.incrementAndGet()
                return DashboardFetchOutcome.Fresh(DashboardSummaryDto(totalPonds = 1))
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var nowMs = 1_000L
        val vm = DashboardViewModel(source, autoLoad = true, externalScope = scope, clockMs = { nowMs })
        assertEquals(1, summaryCalls.get())
        assertEquals(1, locCalls.get())

        // Mutasi biaya/pakan (2 detik kemudian, di bawah cooldown 15s) -> markDirty(includeSupporting = false)
        nowMs = 3_000L
        vm.markDirty(includeSupporting = false)
        vm.refreshIfStale()
        assertEquals(2, summaryCalls.get())
        assertEquals(1, locCalls.get()) // tidak memuat ulang lokasi/kolam/siklus

        // Mutasi kolam/siklus/panen -> markDirty(includeSupporting = true)
        nowMs = 4_000L
        vm.markDirty(includeSupporting = true)
        vm.refreshIfStale()
        assertEquals(3, summaryCalls.get())
        assertEquals(2, locCalls.get())
        scope.cancel()
    }

    @Test
    fun reportViewModelLazyLoadsAndOnlyRefreshesDirtyParts() = runBlocking {
        val locCalls = AtomicInteger(0)
        val reportCalls = AtomicInteger(0)
        val source = object : ReportDataSource {
            override suspend fun loadCachedReportSnapshot(type: String, filter: QueryFilter) =
                ReportCachedSnapshot(null, emptyList(), emptyList(), emptyList())
            override suspend fun getLocations(search: String?): Result<List<LocationDto>> {
                locCalls.incrementAndGet()
                return Result.success(emptyList())
            }
            override suspend fun getPonds(locationId: Long?, search: String?): Result<List<PondDto>> = Result.success(emptyList())
            override suspend fun getCycles(filter: QueryFilter, status: String?): Result<List<CycleDto>> = Result.success(emptyList())
            override suspend fun getReports(type: String, filter: QueryFilter): Result<ReportDataDto> {
                reportCalls.incrementAndGet()
                return Result.success(ReportDataDto(type, "2026-12-17"))
            }
            override suspend fun fetchReportWithSource(type: String, filter: QueryFilter): ReportFetchOutcome {
                reportCalls.incrementAndGet()
                return ReportFetchOutcome.Fresh(ReportDataDto(type, "2026-12-17"))
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var nowMs = 1_000L
        val vm = ReportViewModel(source, autoLoad = false, externalScope = scope, clockMs = { nowMs })

        // Belum mengunjungi tab Laporan -> 0 network calls
        assertEquals(0, locCalls.get())
        assertEquals(0, reportCalls.get())

        // Masuk tab Laporan -> muat awal paralel
        vm.refreshIfNeeded()
        assertEquals(1, locCalls.get())
        assertEquals(1, reportCalls.get())

        // Biaya baru disimpan -> markDirty(includeSupporting = false) -> hanya muat ulang report saat tab dibuka
        vm.markDirty(includeSupporting = false)
        vm.refreshIfNeeded()
        assertEquals(1, locCalls.get())
        assertEquals(2, reportCalls.get())

        // Ketik tanggal belum lengkap -> tidak memicu request API sia-sia
        vm.updateFilter(QueryFilter(startDate = "2026-12-"))
        assertEquals(2, reportCalls.get())

        // Pindah ke tab Biaya lalu kembali ke Keuangan dalam TTL (<15s) -> pakai memory cache (0 call tambahan saat balik)
        nowMs = 3_000L
        vm.selectKind(ReportKind.COST)
        assertEquals(3, reportCalls.get())
        vm.selectKind(ReportKind.PROFIT)
        assertEquals(3, reportCalls.get())
        scope.cancel()
    }

    @Test
    fun reportViewModelShowsCacheFirstAndDoesNotBlockOnSlowSupportingData() = runBlocking {
        val reportGate = CompletableDeferred<ReportFetchOutcome>()
        val locGate = CompletableDeferred<Result<List<LocationDto>>>()
        val cachedReport = ReportDataDto("keuangan", "2026-12-18")
        val source = object : ReportDataSource {
            override suspend fun loadCachedReportSnapshot(type: String, filter: QueryFilter) =
                ReportCachedSnapshot(
                    report = cachedReport,
                    locations = listOf(LocationDto(1L, "Lokasi Cache")),
                    ponds = emptyList(),
                    cycles = emptyList()
                )
            override suspend fun getLocations(search: String?): Result<List<LocationDto>> = locGate.await()
            override suspend fun getPonds(locationId: Long?, search: String?): Result<List<PondDto>> = Result.success(emptyList())
            override suspend fun getCycles(filter: QueryFilter, status: String?): Result<List<CycleDto>> = Result.success(emptyList())
            override suspend fun getReports(type: String, filter: QueryFilter): Result<ReportDataDto> =
                Result.success(cachedReport)
            override suspend fun fetchReportWithSource(type: String, filter: QueryFilter): ReportFetchOutcome =
                reportGate.await()
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = ReportViewModel(source, autoLoad = false, externalScope = scope)

        vm.refreshIfNeeded()
        // Cache langsung tampil tanpa menunggu jaringan laporan maupun locations
        assertTrue(vm.reportState is UiState.Success)
        assertTrue(vm.isShowingCachedData)
        assertTrue(vm.isRefreshing)
        assertEquals("Lokasi Cache", vm.locations.first().name)

        // Selesaikan laporan dulu sementara locations masih pending
        reportGate.complete(ReportFetchOutcome.Fresh(ReportDataDto("keuangan", "2026-12-19")))
        assertFalse(vm.isShowingCachedData)
        assertEquals("2026-12-19", (vm.reportState as UiState.Success).data.generatedAt)

        locGate.complete(Result.success(listOf(LocationDto(1L, "Lokasi Fresh"))))
        assertEquals("Lokasi Fresh", vm.locations.first().name)
        assertFalse(vm.isRefreshing)
        scope.cancel()
    }

    // --- ChatbotViewModel Guard Tests ---

    @Test
    fun chatbotConfirmDraftGuardsDoubleClicksAndNotifiesOnce() = runBlocking {
        val gate = CompletableDeferred<Result<ChatbotSendResponseDto>>()
        val confirmCalls = AtomicInteger(0)
        val source = object : ChatbotDataSource {
            override suspend fun getChatbotMessages(): Result<ChatbotMessagesResponseDto> =
                Result.success(
                    ChatbotMessagesResponseDto(
                        messages = emptyList(),
                        activeDraft = ChatbotDraftDto(
                            id = 5L,
                            recordType = "biaya",
                            summaryText = "Pakan 5kg",
                            status = "menunggu_konfirmasi"
                        )
                    )
                )

            override suspend fun sendChatbotMessage(message: String, draftId: Long?): Result<ChatbotSendResponseDto> =
                Result.failure(UnsupportedOperationException())

            override suspend fun confirmChatbotDraft(draftId: Long): Result<ChatbotSendResponseDto> {
                confirmCalls.incrementAndGet()
                return gate.await()
            }

            override suspend fun cancelChatbotDraft(draftId: Long): Result<ChatbotSendResponseDto> =
                Result.failure(UnsupportedOperationException())
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = ChatbotViewModel(source, autoLoad = true, externalScope = scope)
        val savedCallbacks = AtomicInteger(0)

        vm.confirmActiveDraft { savedCallbacks.incrementAndGet() }
        assertTrue(vm.isSending)
        vm.confirmActiveDraft { savedCallbacks.incrementAndGet() } // double-click ignored
        assertEquals(1, confirmCalls.get())

        gate.complete(
            Result.success(
                ChatbotSendResponseDto(
                    botMessage = "Berhasil disimpan",
                    draft = ChatbotDraftDto(
                        id = 5L,
                        recordType = "biaya",
                        status = "dikonfirmasi",
                        summaryText = "Pakan 5kg"
                    ),
                    messages = emptyList()
                )
            )
        )
        assertFalse(vm.isSending)
        assertEquals(1, savedCallbacks.get())
        scope.cancel()
    }

    // --- NilaRepository Offline Queue & Snapshot Optimization Tests ---

    private class FakeOfflineStore : OfflineStore {
        val enqueueCalls = AtomicInteger(0)
        val updatePendingCalls = AtomicInteger(0)
        val deletePendingCalls = AtomicInteger(0)
        val findUuidCalls = AtomicInteger(0)
        val asyncSnapshotUpdateCalls = AtomicInteger(0)
        val loadSnapshotCalls = mutableListOf<String>()
        var lastEnqueuedClientUuid: String? = null

        override fun saveSnapshot(userId: Long, key: String, data: Any) {}
        override fun saveSnapshotAsync(userId: Long, key: String, data: Any, elementClass: Class<*>?) {}
        override fun <T> loadSnapshot(userId: Long, key: String, type: Type): T? {
            loadSnapshotCalls.add(key)
            return null
        }
        override fun <T> loadListSnapshot(userId: Long, key: String, clazz: Class<T>): List<T> {
            loadSnapshotCalls.add(key)
            return emptyList()
        }
        override fun <T> updateListSnapshotAsync(
            userId: Long,
            key: String,
            clazz: Class<T>,
            onlyIfPresent: Boolean,
            transform: (List<T>) -> List<T>
        ) {
            asyncSnapshotUpdateCalls.incrementAndGet()
        }
        override fun enqueueOperation(
            userId: Long,
            clientUuid: String,
            entityType: String,
            action: String,
            serverId: Long?,
            baseVersion: Int?,
            payloadObj: Any,
            displayDtoObj: Any?
        ) {
            enqueueCalls.incrementAndGet()
            lastEnqueuedClientUuid = clientUuid
        }
        override fun updatePendingCreateOperation(
            userId: Long,
            clientUuid: String,
            entityType: String,
            payloadObj: Any,
            displayDtoObj: Any
        ) {
            updatePendingCalls.incrementAndGet()
        }
        override fun deletePendingOperation(userId: Long, clientUuid: String) {
            deletePendingCalls.incrementAndGet()
        }
        override fun <T> getPendingDisplayItems(userId: Long, entityType: String, clazz: Class<T>): List<T> = emptyList()
        override fun getPendingDeletedServerIds(userId: Long, entityType: String): Set<Long> = emptySet()
        override fun findPendingClientUuidByLocalId(userId: Long, entityType: String, localId: Long): String? {
            findUuidCalls.incrementAndGet()
            return null
        }
    }

    @Test
    fun repositoryOfflineFastPathAndOnlineLazySnapshotSkipWastedWork() = runBlocking {
        var online = false
        val apiCalls = AtomicInteger(0)
        val queueRefreshCalls = AtomicInteger(0)
        val store = FakeOfflineStore()

        val proxyApi = Proxy.newProxyInstance(
            ApiService::class.java.classLoader,
            arrayOf(ApiService::class.java)
        ) { _, method, _ ->
            apiCalls.incrementAndGet()
            when (method.name) {
                "createCost" -> Response.success(
                    ApiResponse(
                        status = true,
                        message = "OK",
                        data = ProductionCostDto(
                            id = 500L,
                            cycleId = 1L,
                            costDate = "2026-12-17",
                            category = "pakan",
                            itemName = "Pelet",
                            quantity = 2.0,
                            unit = "kg",
                            unitPrice = 15_000.0,
                            totalAmount = 30_000.0
                        )
                    )
                )
                else -> error("Unexpected API call: ${method.name}")
            }
        } as ApiService

        val repo = NilaRepository(
            api = proxyApi,
            offlineStore = store,
            userIdProvider = { 7L },
            connectivityChecker = object : ConnectivityChecker {
                override fun checkCurrentConnectivity(): Boolean = online
            },
            syncNotifier = object : SyncQueueNotifier {
                override fun refreshQueueCounts() {
                    queueRefreshCalls.incrementAndGet()
                }
            },
            ioDispatcher = Dispatchers.Unconfined
        )

        // 1. Offline read & write -> nol panggilan API, langsung antre lokal
        val offlineList = repo.getCosts()
        assertTrue(offlineList.isSuccess)
        assertEquals(0, apiCalls.get())

        val offlineCreated = repo.createCost(
            ProductionCostRequest(1L, "2026-12-17", "pakan", "Pelet", 2.0, "kg", 15_000.0)
        ).getOrThrow()
        assertTrue(offlineCreated.isPendingSync)
        assertTrue(offlineCreated.id < 0)
        assertEquals(0, apiCalls.get())
        assertEquals(1, store.enqueueCalls.get())
        assertEquals(1, queueRefreshCalls.get())

        // 2. Offline update & delete dengan clientUuid -> tidak memindai JSON local_pending_items
        val uuid = store.lastEnqueuedClientUuid!!
        repo.updateCost(
            offlineCreated.id,
            ProductionCostRequest(1L, "2026-12-17", "pakan", "Pelet Baru", 3.0, "kg", 15_000.0, clientUuid = uuid)
        ).getOrThrow()
        repo.deleteCost(offlineCreated.id, clientUuid = uuid).getOrThrow()
        assertEquals(1, store.updatePendingCalls.get())
        assertEquals(1, store.deletePendingCalls.get())
        assertEquals(0, store.findUuidCalls.get())

        // 3. Online save -> tidak membaca snapshot "cycles" secara sia-sia dan memakai updateListSnapshotAsync
        online = true
        store.loadSnapshotCalls.clear()
        val onlineCreated = repo.createCost(
            ProductionCostRequest(1L, "2026-12-17", "pakan", "Pelet Online", 2.0, "kg", 15_000.0)
        ).getOrThrow()
        assertFalse(onlineCreated.isPendingSync)
        assertEquals(1, apiCalls.get())
        assertFalse(store.loadSnapshotCalls.contains("cycles"))
        assertEquals(1, store.asyncSnapshotUpdateCalls.get())
    }

    @Test
    fun saveCyclePreventsDoubleSubmitStopsLoadingOnTimeoutAndReconcilesOnConflict() = runBlocking {
        val gate = CompletableDeferred<Result<CycleDto>>()
        val createCalls = AtomicInteger(0)
        val pondFetchCalls = AtomicInteger(0)
        val cycleFetchCalls = AtomicInteger(0)
        var nextResult: Result<CycleDto>? = null

        val source = object : FarmDataSource {
            override suspend fun loadCachedFarmSnapshot(
                search: String?, locationId: Long?, pondId: Long?, cycleStatus: String?
            ) = FarmCachedSnapshot(emptyList(), emptyList(), emptyList())
            override suspend fun getLocations(search: String?) = Result.success(listOf(LocationDto(1L, "Lokasi 1")))
            override suspend fun createLocation(request: LocationRequest) = Result.failure<LocationDto>(UnsupportedOperationException())
            override suspend fun updateLocation(id: Long, request: LocationRequest) = Result.failure<LocationDto>(UnsupportedOperationException())
            override suspend fun deleteLocation(id: Long) = Result.success(Unit)
            override suspend fun getPonds(locationId: Long?, search: String?): Result<List<PondDto>> {
                pondFetchCalls.incrementAndGet()
                return Result.success(listOf(PondDto(10L, 1L, code = "K-1", name = "Kolam 1", pondType = "terpal", areaM2 = 10.0, capacityFish = 500, status = "kosong")))
            }
            override suspend fun createPond(request: PondRequest) = Result.failure<PondDto>(UnsupportedOperationException())
            override suspend fun updatePond(id: Long, request: PondRequest) = Result.failure<PondDto>(UnsupportedOperationException())
            override suspend fun deletePond(id: Long) = Result.success(Unit)
            override suspend fun getCycles(filter: QueryFilter, status: String?): Result<List<CycleDto>> {
                cycleFetchCalls.incrementAndGet()
                return Result.success(emptyList())
            }
            override suspend fun compareCycles(cycleIds: List<Long>, locationId: Long?, pondId: Long?) =
                Result.success(emptyList<CycleComparisonDto>())
            override suspend fun createCycle(request: CycleRequest): Result<CycleDto> {
                createCalls.incrementAndGet()
                return nextResult ?: gate.await()
            }
            override suspend fun updateCycle(id: Long, request: CycleRequest) = Result.failure<CycleDto>(UnsupportedOperationException())
            override suspend fun updateCycleStatus(id: Long, status: String, endDate: String?) = Result.failure<CycleDto>(UnsupportedOperationException())
            override suspend fun deleteCycle(id: Long) = Result.success(Unit)
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = FarmViewModel(source, autoLoad = true, externalScope = scope)
        val req = CycleRequest(10L, "SIK-TIMEOUT", "Siklus Uji", "Ikan Nila", "2026-12-20", null, 500, 5.0, 4, "Baik", "aktif")

        // 1. Klik ganda saat sedang loading tidak boleh mengirim request kedua
        vm.saveCycle(null, req)
        assertTrue(vm.actionState is UiState.Loading)
        vm.saveCycle(null, req)
        assertEquals(1, createCalls.get())

        // 2. Timeout -> loading berhenti dengan pesan informatif & tanpa 409 reconcile sia-sia
        gate.complete(Result.failure(ApiNetworkException("Koneksi ke server timeout. Periksa jaringan dan pastikan server Laravel dapat dijangkau.")))
        assertTrue(vm.actionState is UiState.Error)
        assertTrue(vm.formErrorMessage!!.contains("timeout", ignoreCase = true))
        assertEquals(1, pondFetchCalls.get())
        assertEquals(1, cycleFetchCalls.get())
        vm.clearActionState()

        // 3. Conflict 409 (mis. request pertama ternyata sempat masuk server) -> rekonsiliasi daftar kolam & siklus
        nextResult = Result.failure(Exception("Kolam ini sudah memiliki siklus berstatus persiapan atau aktif"))
        vm.saveCycle(null, req)
        assertTrue(vm.actionState is UiState.Error)
        assertTrue(vm.formErrorMessage!!.contains("sudah memiliki siklus", ignoreCase = true))
        assertEquals(2, pondFetchCalls.get())
        assertEquals(2, cycleFetchCalls.get())

        scope.cancel()
    }
}
