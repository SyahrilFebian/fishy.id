package com.example.fishid

import com.example.fishid.data.model.CycleDto
import com.example.fishid.data.model.DashboardSummaryDto
import com.example.fishid.data.model.FeedingDto
import com.example.fishid.data.model.LocationDto
import com.example.fishid.data.model.PondDto
import com.example.fishid.data.repository.DashboardCachedSnapshot
import com.example.fishid.data.repository.DashboardDataSource
import com.example.fishid.data.repository.DashboardFetchOutcome
import com.example.fishid.data.repository.QueryFilter
import com.example.fishid.ui.screens.dashboard.DashboardViewModel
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
import java.util.concurrent.atomic.AtomicInteger

class DashboardViewModelOptimizationTest {

    private class FakeDashboardDataSource(
        private var cachedSnapshot: DashboardCachedSnapshot = DashboardCachedSnapshot(
            summary = null,
            locations = emptyList(),
            ponds = emptyList(),
            cycles = emptyList(),
            recentFeedings = emptyList()
        )
    ) : DashboardDataSource {

        val summaryCallCount = AtomicInteger(0)
        val locationsCallCount = AtomicInteger(0)
        val pondsCallCount = AtomicInteger(0)
        val cyclesCallCount = AtomicInteger(0)

        var onFetchSummary: suspend (QueryFilter) -> DashboardFetchOutcome = { filter ->
            val ponds = if (filter.pondId != null) 1 else 2
            DashboardFetchOutcome.Fresh(DashboardSummaryDto(totalPonds = ponds, totalRevenue = 500_000.0))
        }

        override suspend fun loadCachedDashboardSnapshot(filter: QueryFilter): DashboardCachedSnapshot =
            cachedSnapshot

        override suspend fun getCachedRecentFeedings(filter: QueryFilter, limit: Int): List<FeedingDto> =
            cachedSnapshot.recentFeedings.take(limit)

        override suspend fun getLocations(search: String?): Result<List<LocationDto>> {
            locationsCallCount.incrementAndGet()
            return Result.success(listOf(LocationDto(id = 1L, name = "Lokasi Utama")))
        }

        override suspend fun getPonds(locationId: Long?, search: String?): Result<List<PondDto>> {
            pondsCallCount.incrementAndGet()
            return Result.success(listOf(PondDto(id = 1L, locationId = 1L, code = "KLM-01", name = "Kolam A", pondType = "terpal", areaM2 = 20.0, capacityFish = 1000, status = "aktif")))
        }

        override suspend fun getCycles(filter: QueryFilter, status: String?): Result<List<CycleDto>> {
            cyclesCallCount.incrementAndGet()
            return Result.success(listOf(CycleDto(id = 1L, pondId = 1L, cycleCode = "SIK-1", name = "Batch 1", startDate = "2026-10-01", initialStockCount = 1000, initialSeedWeightKg = 10.0, status = "aktif")))
        }

        override suspend fun getDashboardSummary(filter: QueryFilter): Result<DashboardSummaryDto> =
            when (val outcome = fetchDashboardSummaryWithSource(filter)) {
                is DashboardFetchOutcome.Fresh -> Result.success(outcome.summary)
                is DashboardFetchOutcome.CachedFallback -> Result.success(outcome.summary)
                is DashboardFetchOutcome.Error -> Result.failure(IllegalStateException(outcome.message))
            }

        override suspend fun fetchDashboardSummaryWithSource(filter: QueryFilter): DashboardFetchOutcome {
            summaryCallCount.incrementAndGet()
            return onFetchSummary(filter)
        }
    }

    @Test
    fun cacheFirstLoadsImmediatelyAndDoesNotWipeUiOnRefresh() = runBlocking {
        val gate = CompletableDeferred<DashboardFetchOutcome>()
        val cachedSummary = DashboardSummaryDto(totalPonds = 1, totalRevenue = 100_000.0)
        val fakeSource = FakeDashboardDataSource(
            cachedSnapshot = DashboardCachedSnapshot(
                summary = cachedSummary,
                locations = listOf(LocationDto(id = 1L, name = "Cache Lokasi")),
                ponds = emptyList(),
                cycles = emptyList(),
                recentFeedings = emptyList()
            )
        )
        fakeSource.onFetchSummary = { gate.await() }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var nowMs = 1_000L
        val vm = DashboardViewModel(
            dataSource = fakeSource,
            autoLoad = true,
            externalScope = scope,
            clockMs = { nowMs }
        )

        // Cache harus langsung tampil walaupun response jaringan belum selesai
        val initialState = vm.summaryState as UiState.Success
        assertEquals(100_000.0, initialState.data.totalRevenue, 0.01)
        assertTrue(vm.isShowingCachedData)
        assertTrue(vm.isRefreshing)

        // Panggilan refreshIfStale segera setelah init tidak boleh menduplikasi request
        nowMs = 2_000L
        vm.refreshIfStale()
        assertEquals(1, fakeSource.summaryCallCount.get())

        // Selesaikan request jaringan dengan data terbaru
        gate.complete(DashboardFetchOutcome.Fresh(DashboardSummaryDto(totalPonds = 2, totalRevenue = 250_000.0)))
        val updatedState = vm.summaryState as UiState.Success
        assertEquals(250_000.0, updatedState.data.totalRevenue, 0.01)
        assertFalse(vm.isShowingCachedData)
        assertFalse(vm.isRefreshing)
        scope.cancel()
    }

    @Test
    fun updateFilterCancelsStaleResponseAndKeepsLatestFilterData() = runBlocking {
        val slowFirstGate = CompletableDeferred<DashboardFetchOutcome>()
        val secondGate = CompletableDeferred<DashboardFetchOutcome>()
        val fakeSource = FakeDashboardDataSource()
        fakeSource.onFetchSummary = { filter ->
            if (filter.pondId == 10L) slowFirstGate.await() else secondGate.await()
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = DashboardViewModel(
            dataSource = fakeSource,
            autoLoad = false,
            externalScope = scope,
            clockMs = { 10_000L }
        )

        val filterA = QueryFilter(pondId = 10L)
        val filterB = QueryFilter(pondId = 20L)

        vm.updateFilter(filterA)
        vm.updateFilter(filterB)

        // Selesaikan filterB dulu, lalu filterA yang terlambat
        secondGate.complete(DashboardFetchOutcome.Fresh(DashboardSummaryDto(totalPonds = 1, totalRevenue = 900_000.0)))
        slowFirstGate.complete(DashboardFetchOutcome.Fresh(DashboardSummaryDto(totalPonds = 99, totalRevenue = 111_000.0)))

        val state = vm.summaryState as UiState.Success
        assertEquals(filterB, vm.filter)
        assertEquals(900_000.0, state.data.totalRevenue, 0.01)
        assertFalse(vm.isRefreshing)
        scope.cancel()
    }

    @Test
    fun offlineCachedFallbackPreservesSummaryAndMarksCachedFlag() = runBlocking {
        val fakeSource = FakeDashboardDataSource()
        val offlineSummary = DashboardSummaryDto(totalPonds = 3, totalRevenue = 450_000.0)
        fakeSource.onFetchSummary = {
            DashboardFetchOutcome.CachedFallback(offlineSummary, "Mode offline aktif")
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var nowMs = 1_000L
        val vm = DashboardViewModel(
            dataSource = fakeSource,
            autoLoad = true,
            externalScope = scope,
            clockMs = { nowMs }
        )

        val state = vm.summaryState as UiState.Success
        assertEquals(3, state.data.totalPonds)
        assertTrue(vm.isShowingCachedData)
        assertEquals("Mode offline aktif", vm.backgroundErrorMessage)

        // Setelah cooldown lewat (>15 detik), refreshIfStale diizinkan memanggil ulang
        nowMs = 20_000L
        vm.refreshIfStale()
        assertEquals(2, fakeSource.summaryCallCount.get())
        // Data pendukung punya TTL 60 detik sehingga tidak dipanggil ulang sebelum 60 detik
        assertEquals(1, fakeSource.locationsCallCount.get())
        assertEquals(1, fakeSource.pondsCallCount.get())
        assertEquals(1, fakeSource.cyclesCallCount.get())
        scope.cancel()
    }
}
