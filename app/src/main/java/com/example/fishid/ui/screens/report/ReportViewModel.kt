package com.example.fishid.ui.screens.report

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fishid.data.model.*
import com.example.fishid.data.repository.NilaRepository
import com.example.fishid.data.repository.QueryFilter
import com.example.fishid.data.repository.ReportDataSource
import com.example.fishid.data.repository.ReportFetchOutcome
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

enum class ReportKind(val key: String, val title: String) {
    PROFIT("keuangan", "Keuangan & Evaluasi"),
    COST("biaya", "Biaya Produksi"),
    FEEDING("pakan", "Penggunaan Pakan"),
    HARVEST("panen", "Hasil Panen"),
    COMPARE("perbandingan", "Perbandingan Siklus")
}

class ReportViewModel internal constructor(
    private val dataSource: ReportDataSource,
    autoLoad: Boolean = true,
    private val externalScope: CoroutineScope? = null,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) : ViewModel() {

    constructor(repository: NilaRepository, autoLoad: Boolean = true) : this(
        dataSource = repository,
        autoLoad = autoLoad,
        externalScope = null
    )

    companion object {
        internal const val REPORT_FRESH_TTL_MS = 15_000L
        internal const val SUPPORTING_TTL_MS = 60_000L
        private val ISO_DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
    }

    private data class ReportCacheKey(val kind: ReportKind, val filter: QueryFilter)
    private data class CachedReportEntry(val data: ReportDataDto, val fetchedAtMs: Long)

    var reportState by mutableStateOf<UiState<ReportDataDto>>(UiState.Loading)
        private set

    var selectedKind by mutableStateOf(ReportKind.PROFIT)
        private set

    var filter by mutableStateOf(QueryFilter())
        private set

    var locations by mutableStateOf<List<LocationDto>>(emptyList())
        private set
    var ponds by mutableStateOf<List<PondDto>>(emptyList())
        private set
    var cycles by mutableStateOf<List<CycleDto>>(emptyList())
        private set

    var isRefreshing by mutableStateOf(false)
        private set

    var isShowingCachedData by mutableStateOf(false)
        private set

    var backgroundErrorMessage by mutableStateOf<String?>(null)
        private set

    private val workScope: CoroutineScope
        get() = externalScope ?: viewModelScope

    private val memoryCache = HashMap<ReportCacheKey, CachedReportEntry>()
    private var activeLoadJob: Job? = null
    private var activeSupportingJob: Job? = null
    private var inFlightKey: ReportCacheKey? = null
    private var requestGeneration: Long = 0L

    private var hasLoadedOnce = false
    private var hasLoadedSupportingOnce = false
    private var isDirty = false
    private var supportingDirty = false
    private var lastSupportingLoadedMs: Long = -SUPPORTING_TTL_MS

    init {
        if (autoLoad) {
            refreshAll()
        }
    }

    fun updateSupportingData(
        newLocations: List<LocationDto>,
        newPonds: List<PondDto>,
        newCycles: List<CycleDto>
    ) {
        locations = newLocations
        ponds = newPonds
        cycles = newCycles
        hasLoadedSupportingOnce = true
        supportingDirty = false
        lastSupportingLoadedMs = clockMs()
    }

    fun markDirty(includeSupporting: Boolean = false) {
        isDirty = true
        memoryCache.clear()
        if (includeSupporting) {
            supportingDirty = true
        }
    }

    fun refreshIfNeeded(silent: Boolean = false) {
        val queryFilter = effectiveQueryFilter()
        if (!hasLoadedOnce) {
            refreshAll(silent = silent)
            return
        }
        val key = ReportCacheKey(selectedKind, queryFilter)
        val memEntry = memoryCache[key]
        val now = clockMs()
        if (isDirty || memEntry == null || (now - memEntry.fetchedAtMs) >= REPORT_FRESH_TTL_MS) {
            val needSupporting = supportingDirty || !hasLoadedSupportingOnce
            isDirty = false
            if (needSupporting) {
                refreshAll(silent = silent)
            } else {
                loadReport(force = true, silent = silent)
            }
        }
    }

    fun refreshAll(silent: Boolean = false) {
        val queryFilter = effectiveQueryFilter()
        val key = ReportCacheKey(selectedKind, queryFilter)
        if (activeLoadJob?.isActive == true && inFlightKey == key) {
            return
        }
        supportingDirty = false
        lastSupportingLoadedMs = -SUPPORTING_TTL_MS
        launchReportFetch(
            targetKind = selectedKind,
            targetFilter = queryFilter,
            alsoLoadSupporting = true,
            forceNetwork = true,
            silent = silent
        )
    }

    fun selectKind(kind: ReportKind) {
        val queryFilter = effectiveQueryFilter()
        if (selectedKind == kind && reportState is UiState.Success && !isDirty) return
        selectedKind = kind
        val key = ReportCacheKey(kind, queryFilter)
        val memEntry = memoryCache[key]
        val now = clockMs()
        if (!isDirty && memEntry != null && (now - memEntry.fetchedAtMs) < REPORT_FRESH_TTL_MS) {
            activeLoadJob?.cancel()
            requestGeneration += 1L
            inFlightKey = null
            reportState = UiState.Success(memEntry.data)
            isRefreshing = false
            isShowingCachedData = false
            backgroundErrorMessage = null
            return
        }
        launchReportFetch(
            targetKind = kind,
            targetFilter = queryFilter,
            alsoLoadSupporting = !hasLoadedSupportingOnce || supportingDirty,
            forceNetwork = true
        )
    }

    fun updateFilter(newFilter: QueryFilter) {
        val prevEffective = effectiveQueryFilter(filter)
        val nextEffective = effectiveQueryFilter(newFilter)
        filter = newFilter
        if (prevEffective == nextEffective && reportState is UiState.Success) {
            return
        }
        val startValid = isBlankOrIsoDate(newFilter.startDate)
        val endValid = isBlankOrIsoDate(newFilter.endDate)
        if (!startValid || !endValid) {
            return
        }
        loadReport(force = true)
    }

    fun loadReport(force: Boolean = true, silent: Boolean = false) {
        val needSupporting = supportingDirty ||
            !hasLoadedSupportingOnce ||
            (clockMs() - lastSupportingLoadedMs) >= SUPPORTING_TTL_MS
        launchReportFetch(
            targetKind = selectedKind,
            targetFilter = effectiveQueryFilter(),
            alsoLoadSupporting = needSupporting,
            forceNetwork = force,
            silent = silent
        )
    }

    private fun effectiveQueryFilter(raw: QueryFilter = filter): QueryFilter = raw.copy(
        startDate = raw.startDate?.trim()?.takeIf { ISO_DATE_REGEX.matches(it) },
        endDate = raw.endDate?.trim()?.takeIf { ISO_DATE_REGEX.matches(it) }
    )

    private fun isBlankOrIsoDate(value: String?): Boolean {
        val trimmed = value?.trim().orEmpty()
        return trimmed.isEmpty() || ISO_DATE_REGEX.matches(trimmed)
    }

    private fun launchReportFetch(
        targetKind: ReportKind,
        targetFilter: QueryFilter,
        alsoLoadSupporting: Boolean,
        forceNetwork: Boolean,
        silent: Boolean = false
    ) {
        hasLoadedOnce = true
        isDirty = false
        val targetKey = ReportCacheKey(targetKind, targetFilter)
        val now = clockMs()
        val memCached = memoryCache[targetKey]

        if (!forceNetwork && memCached != null && (now - memCached.fetchedAtMs) < REPORT_FRESH_TTL_MS) {
            reportState = UiState.Success(memCached.data)
            isShowingCachedData = false
            backgroundErrorMessage = null
            if (alsoLoadSupporting) {
                workScope.launch { refreshSupportingDataParallel() }
            }
            return
        }

        if (activeLoadJob?.isActive == true && inFlightKey == targetKey) {
            return
        }

        activeLoadJob?.cancel()
        requestGeneration += 1L
        val generation = requestGeneration
        inFlightKey = targetKey

        val preserveVisible = memCached != null || reportState is UiState.Success
        if (memCached != null) {
            reportState = UiState.Success(memCached.data)
            isShowingCachedData = false
        } else if (reportState !is UiState.Success) {
            reportState = UiState.Loading
            isShowingCachedData = false
        }
        if (!silent || !preserveVisible) {
            isRefreshing = true
        }
        backgroundErrorMessage = null

        activeLoadJob = workScope.launch {
            var freshNetworkApplied = false
            try {
                coroutineScope {
                    val cacheJob = launch {
                        val cachedSnap = runCatching {
                            dataSource.loadCachedReportSnapshot(targetKind.key, targetFilter)
                        }.getOrNull()
                        if (generation != requestGeneration || targetKind != selectedKind || targetFilter != effectiveQueryFilter()) {
                            return@launch
                        }
                        if (cachedSnap != null) {
                            if (cachedSnap.locations.isNotEmpty() && locations.isEmpty()) {
                                locations = cachedSnap.locations
                            }
                            if (cachedSnap.ponds.isNotEmpty() && ponds.isEmpty()) {
                                ponds = cachedSnap.ponds
                            }
                            if (cachedSnap.cycles.isNotEmpty() && cycles.isEmpty()) {
                                cycles = cachedSnap.cycles
                            }
                            if (cachedSnap.report != null && !freshNetworkApplied && memCached == null) {
                                reportState = UiState.Success(cachedSnap.report)
                                isShowingCachedData = true
                            }
                        }
                    }

                    val reportDeferred = async { dataSource.fetchReportWithSource(targetKind.key, targetFilter) }
                    val outcome = reportDeferred.await()
                    cacheJob.join()

                    if (generation != requestGeneration || targetKind != selectedKind || targetFilter != effectiveQueryFilter()) {
                        return@coroutineScope
                    }

                    when (outcome) {
                        is ReportFetchOutcome.Fresh -> {
                            freshNetworkApplied = true
                            memoryCache[targetKey] = CachedReportEntry(outcome.report, clockMs())
                            reportState = UiState.Success(outcome.report)
                            isShowingCachedData = false
                            backgroundErrorMessage = null
                        }
                        is ReportFetchOutcome.CachedFallback -> {
                            memoryCache.remove(targetKey)
                            isDirty = true
                            reportState = UiState.Success(outcome.report)
                            isShowingCachedData = true
                            backgroundErrorMessage = outcome.reason
                        }
                        is ReportFetchOutcome.Error -> {
                            val current = reportState
                            if (current is UiState.Success) {
                                backgroundErrorMessage = outcome.message
                            } else {
                                reportState = UiState.Error(outcome.message)
                            }
                        }
                    }
                }

                // Segarkan data filter pendukung setelah laporan utama tampil agar tidak memblokir UI
                if (alsoLoadSupporting && generation == requestGeneration && targetKind == selectedKind && targetFilter == effectiveQueryFilter()) {
                    refreshSupportingDataParallel()
                }
            } finally {
                if (generation == requestGeneration) {
                    inFlightKey = null
                    isRefreshing = false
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
                val locDef = async { dataSource.getLocations() }
                val pondDef = async { dataSource.getPonds() }
                val cycleDef = async { dataSource.getCycles() }

                val locRes = locDef.await().onSuccess { locations = it }
                val pondRes = pondDef.await().onSuccess { ponds = it }
                val cycleRes = cycleDef.await().onSuccess { cycles = it }

                if (locRes.isSuccess && pondRes.isSuccess && cycleRes.isSuccess) {
                    hasLoadedSupportingOnce = true
                    supportingDirty = false
                    lastSupportingLoadedMs = clockMs()
                }
            }
        }
        activeSupportingJob = job
        job.join()
    }
}
