package com.example.fishid.ui.screens.dashboard

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fishid.data.model.CycleDto
import com.example.fishid.data.model.DashboardSummaryDto
import com.example.fishid.data.model.FeedingDto
import com.example.fishid.data.model.LocationDto
import com.example.fishid.data.model.PondDto
import com.example.fishid.data.repository.DashboardDataSource
import com.example.fishid.data.repository.DashboardFetchOutcome
import com.example.fishid.data.repository.NilaRepository
import com.example.fishid.data.repository.QueryFilter
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * ViewModel Dasbor dengan:
 * - Strategi cache-first dari SQLite (tampil instan tanpa tunggu jaringan).
 * - Single-flight deduplication untuk mencegah pemanggilan ganda refreshAll().
 * - Pemisahan pemuatan data utama (`getDashboardSummary`) dan data pendukung (`locations`, `ponds`, `cycles`) secara paralel (`async`).
 * - Pembatalan/pengabaian request filter lama saat `updateFilter()` dipanggil cepat.
 * - Tidak menghapus data yang sudah tampil ketika refresh berlangsung.
 */
class DashboardViewModel internal constructor(
    private val dataSource: DashboardDataSource,
    autoLoad: Boolean = true,
    private val externalScope: CoroutineScope? = null,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) : ViewModel() {

    constructor(repository: NilaRepository) : this(
        dataSource = repository,
        autoLoad = true,
        externalScope = null
    )

    companion object {
        internal const val AUTO_REFRESH_COOLDOWN_MS = 15_000L
        internal const val SUPPORTING_TTL_MS = 60_000L
    }

    var summaryState by mutableStateOf<UiState<DashboardSummaryDto>>(UiState.Loading)
        private set

    var filter by mutableStateOf(QueryFilter())
        private set

    var locations by mutableStateOf<List<LocationDto>>(emptyList())
        private set

    var ponds by mutableStateOf<List<PondDto>>(emptyList())
        private set

    var cycles by mutableStateOf<List<CycleDto>>(emptyList())
        private set

    var recentFeedings by mutableStateOf<List<FeedingDto>>(emptyList())
        private set

    var isRefreshing by mutableStateOf(false)
        private set

    var isShowingCachedData by mutableStateOf(false)
        private set

    var backgroundErrorMessage by mutableStateOf<String?>(null)
        private set

    private val workScope: CoroutineScope
        get() = externalScope ?: viewModelScope

    private var activeSummaryJob: Job? = null
    private var activeSupportingJob: Job? = null
    private var inFlightSummaryFilter: QueryFilter? = null
    private var summaryGeneration: Long = 0L
    private var pendingForceRefreshAfterInFlight: Boolean = false

    private var lastAutoRefreshAttemptMs: Long = -AUTO_REFRESH_COOLDOWN_MS
    private var lastSupportingLoadedMs: Long = -SUPPORTING_TTL_MS
    private var isDirty: Boolean = false
    private var supportingDirty: Boolean = false

    init {
        if (autoLoad) {
            refreshAll(force = true)
        }
    }

    private fun hasVisibleSummary(): Boolean = summaryState is UiState.Success

    fun markDirty(includeSupporting: Boolean = false) {
        isDirty = true
        if (includeSupporting) {
            supportingDirty = true
        }
    }

    /**
     * Memuat ulang dasbor:
     * - Single-flight: permintaan identik yang sedang aktif tidak akan diluncurkan ulang.
     * - Data utama dan data pendukung berjalan paralel via `async`.
     * - Data yang sudah ada di UI dipertahankan selama refresh berjalan (`isRefreshing = true`).
     */
    fun refreshAll(force: Boolean = true, silent: Boolean = false) {
        refreshInternal(force = force, forceSupporting = force, silent = silent)
    }

    private fun refreshInternal(force: Boolean, forceSupporting: Boolean, silent: Boolean = false) {
        val targetFilter = filter
        val now = clockMs()

        if (!force && hasVisibleSummary() && (now - lastAutoRefreshAttemptMs) < AUTO_REFRESH_COOLDOWN_MS) {
            return
        }

        if (activeSummaryJob?.isActive == true && inFlightSummaryFilter == targetFilter) {
            if (force) {
                pendingForceRefreshAfterInFlight = true
                if (forceSupporting) {
                    supportingDirty = true
                }
            }
            return
        }

        if (force) {
            isDirty = false
            if (forceSupporting) {
                supportingDirty = false
            }
        }
        lastAutoRefreshAttemptMs = now
        val shouldRefreshSupporting = forceSupporting ||
            locations.isEmpty() ||
            ponds.isEmpty() ||
            cycles.isEmpty() ||
            (now - lastSupportingLoadedMs) >= SUPPORTING_TTL_MS

        launchSummaryFetch(
            targetFilter = targetFilter,
            preserveExistingData = hasVisibleSummary(),
            alsoLoadSupporting = shouldRefreshSupporting,
            silent = silent
        )
    }

    /**
     * Dipanggil saat Dashboard kembali terlihat (`ON_RESUME` setelah berpindah layar/app).
     * Tidak memicu pemanggilan ganda pada pembukaan pertama atau jeda singkat (< 3 detik),
     * namun langsung menyegarkan apabila ada mutasi yang menandai dasbor stale/dirty.
     */
    fun refreshIfStale(silent: Boolean = false) {
        val now = clockMs()
        if (isDirty) {
            val includeSupporting = supportingDirty
            isDirty = false
            supportingDirty = false
            if (includeSupporting) {
                lastSupportingLoadedMs = -SUPPORTING_TTL_MS
            }
            refreshInternal(force = true, forceSupporting = includeSupporting, silent = silent)
            return
        }
        if (!hasVisibleSummary() || (now - lastAutoRefreshAttemptMs) >= AUTO_REFRESH_COOLDOWN_MS) {
            refreshInternal(force = false, forceSupporting = false, silent = silent)
        }
    }

    fun updateFilter(newFilter: QueryFilter) {
        if (newFilter == filter && hasVisibleSummary()) {
            return
        }
        filter = newFilter
        pendingForceRefreshAfterInFlight = false
        lastAutoRefreshAttemptMs = clockMs()

        val needSupporting = locations.isEmpty() || ponds.isEmpty() || cycles.isEmpty()
        launchSummaryFetch(
            targetFilter = newFilter,
            preserveExistingData = hasVisibleSummary(),
            alsoLoadSupporting = needSupporting
        )
    }

    fun loadSummary() {
        refreshAll(force = true)
    }

    private fun launchSummaryFetch(
        targetFilter: QueryFilter,
        preserveExistingData: Boolean,
        alsoLoadSupporting: Boolean,
        silent: Boolean = false
    ) {
        activeSummaryJob?.cancel()
        summaryGeneration += 1L
        val requestGeneration = summaryGeneration
        inFlightSummaryFilter = targetFilter

        if (!preserveExistingData) {
            summaryState = UiState.Loading
        }
        if (!silent || !preserveExistingData) {
            isRefreshing = true
        }
        backgroundErrorMessage = null

        activeSummaryJob = workScope.launch {
            var freshNetworkApplied = false
            try {
                // 1 & 2. Jalankan pembacaan cache SQLite lokal dan pemuatan data utama paralel via async
                // sehingga tampilan cache muncul instan & request API utama tidak menunggu query pendukung.
                coroutineScope {
                    val cacheJob = launch {
                        val cached = runCatching { dataSource.loadCachedDashboardSnapshot(targetFilter) }.getOrNull()
                        if (requestGeneration != summaryGeneration || targetFilter != filter) {
                            return@launch
                        }
                        if (cached != null) {
                            if (cached.locations.isNotEmpty() && locations.isEmpty()) {
                                locations = cached.locations
                            }
                            if (cached.ponds.isNotEmpty() && ponds.isEmpty()) {
                                ponds = cached.ponds
                            }
                            if (cached.cycles.isNotEmpty() && cycles.isEmpty()) {
                                cycles = cached.cycles
                            }
                            recentFeedings = cached.recentFeedings
                            if (cached.summary != null && !freshNetworkApplied) {
                                summaryState = UiState.Success(cached.summary)
                                isShowingCachedData = true
                            }
                        }
                    }

                    val summaryDeferred = async { dataSource.fetchDashboardSummaryWithSource(targetFilter) }
                    val outcome = summaryDeferred.await()
                    cacheJob.join()

                    if (requestGeneration != summaryGeneration || targetFilter != filter) {
                        return@coroutineScope
                    }

                    when (outcome) {
                        is DashboardFetchOutcome.Fresh -> {
                            freshNetworkApplied = true
                            summaryState = UiState.Success(outcome.summary)
                            isShowingCachedData = false
                            backgroundErrorMessage = null
                        }
                        is DashboardFetchOutcome.CachedFallback -> {
                            summaryState = UiState.Success(outcome.summary)
                            isShowingCachedData = true
                            backgroundErrorMessage = outcome.reason
                        }
                        is DashboardFetchOutcome.Error -> {
                            if (hasVisibleSummary()) {
                                backgroundErrorMessage = outcome.message
                            } else {
                                summaryState = UiState.Error(outcome.message)
                            }
                        }
                    }
                }

                // 3. Muat data pendukung secara paralel setelah data utama selesai agar tidak memblokir tampilan utama.
                if (alsoLoadSupporting && requestGeneration == summaryGeneration && targetFilter == filter) {
                    refreshSupportingDataParallel()
                }
            } finally {
                if (requestGeneration == summaryGeneration) {
                    inFlightSummaryFilter = null
                    isRefreshing = false
                    if (pendingForceRefreshAfterInFlight) {
                        pendingForceRefreshAfterInFlight = false
                        refreshAll(force = true)
                    }
                }
            }
        }
    }

    private suspend fun refreshSupportingDataParallel() {
        if (activeSupportingJob?.isActive == true) {
            activeSupportingJob?.join()
            return
        }
        val job = workScope.launch {
            coroutineScope {
                val locDeferred = async { dataSource.getLocations() }
                val pondDeferred = async { dataSource.getPonds() }
                val cycleDeferred = async { dataSource.getCycles() }

                val locRes = locDeferred.await()
                val pondRes = pondDeferred.await()
                val cycleRes = cycleDeferred.await()

                locRes.onSuccess { locations = it }
                pondRes.onSuccess { ponds = it }
                cycleRes.onSuccess { cycles = it }

                if (locRes.isSuccess && pondRes.isSuccess && cycleRes.isSuccess) {
                    lastSupportingLoadedMs = clockMs()
                }
            }
        }
        activeSupportingJob = job
        job.join()
    }
}
