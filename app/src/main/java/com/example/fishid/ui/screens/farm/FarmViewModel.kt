package com.example.fishid.ui.screens.farm

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fishid.data.model.*
import com.example.fishid.data.repository.FarmDataSource
import com.example.fishid.data.repository.NilaRepository
import com.example.fishid.data.repository.QueryFilter
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class FarmMutationKind {
    LOCATION,
    POND,
    CYCLE
}

class FarmViewModel internal constructor(
    private val dataSource: FarmDataSource,
    autoLoad: Boolean = true,
    private val externalScope: CoroutineScope? = null,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val compareDebounceMs: Long = DEFAULT_COMPARE_DEBOUNCE_MS
) : ViewModel() {

    constructor(repository: NilaRepository, autoLoad: Boolean = true) : this(
        dataSource = repository,
        autoLoad = autoLoad,
        externalScope = null
    )

    companion object {
        internal const val FRESH_TTL_MS = 20_000L
        internal const val DEFAULT_COMPARE_DEBOUNCE_MS = 120L
    }

    var locationsState by mutableStateOf<UiState<List<LocationDto>>>(UiState.Loading)
        private set
    var pondsState by mutableStateOf<UiState<List<PondDto>>>(UiState.Loading)
        private set
    var cyclesState by mutableStateOf<UiState<List<CycleDto>>>(UiState.Loading)
        private set
    var comparisonState by mutableStateOf<UiState<List<CycleComparisonDto>>>(UiState.Loading)
        private set

    var locations by mutableStateOf<List<LocationDto>>(emptyList())
        private set
    var ponds by mutableStateOf<List<PondDto>>(emptyList())
        private set
    var cycles by mutableStateOf<List<CycleDto>>(emptyList())
        private set

    var searchQuery by mutableStateOf("")
        private set
    var filterLocationId by mutableStateOf<Long?>(null)
        private set
    var filterPondId by mutableStateOf<Long?>(null)
        private set
    var filterCycleStatus by mutableStateOf<String?>(null)
        private set
    var selectedCompareIds by mutableStateOf<Set<Long>>(emptySet())
        private set

    var actionState by mutableStateOf<UiState<String>>(UiState.Idle)
        private set

    var formErrorMessage by mutableStateOf<String?>(null)
        private set

    var isRefreshing by mutableStateOf(false)
        private set

    var isComparisonRefreshing by mutableStateOf(false)
        private set

    var onDataChanged: (() -> Unit)? = null
    var onFarmMutation: ((FarmMutationKind) -> Unit)? = null

    private val workScope: CoroutineScope
        get() = externalScope ?: viewModelScope

    private var hasLoadedOnce = false
    private var hasPreloadedCache = false
    private var isDirty = false
    private var comparisonsDirty = false
    private var lastSyncedMs: Long = -FRESH_TTL_MS
    private var comparisonGeneration: Long = 0L
    private var refreshJob: Job? = null
    private var compareJob: Job? = null

    init {
        if (autoLoad) {
            refreshAll()
        }
    }

    fun markComparisonsDirty() {
        comparisonsDirty = true
    }

    fun markDirty(fullRefresh: Boolean = true) {
        if (fullRefresh) {
            isDirty = true
            lastSyncedMs = -FRESH_TTL_MS
        }
        comparisonsDirty = true
    }

    fun refreshIfNeeded(activeSubTab: FarmSubTab, silent: Boolean = false) {
        val now = clockMs()
        val stale = lastSyncedMs < 0L || (now - lastSyncedMs) >= FRESH_TTL_MS
        if (!hasLoadedOnce || isDirty || stale) {
            if (refreshJob?.isActive == true) return
            refreshAll(includeComparisons = activeSubTab == FarmSubTab.COMPARE, force = false, silent = silent)
        } else if (activeSubTab == FarmSubTab.COMPARE && comparisonsDirty) {
            if (compareJob?.isActive == true) return
            comparisonsDirty = false
            loadComparisons(silent = silent, debounce = false)
        }
    }

    fun refreshAll(includeComparisons: Boolean = true, force: Boolean = true, silent: Boolean = false) {
        if (!force && refreshJob?.isActive == true) return
        if (force && isRefreshing && refreshJob?.isActive == true) return
        hasLoadedOnce = true
        isDirty = false
        if (includeComparisons) {
            comparisonsDirty = false
            compareJob?.cancel()
        }
        refreshJob?.cancel()
        val showProgress = !silent || (locationsState !is UiState.Success && pondsState !is UiState.Success && cyclesState !is UiState.Success)
        refreshJob = workScope.launch {
            if (showProgress) {
                isRefreshing = true
            }
            if (includeComparisons) {
                isComparisonRefreshing = true
            }
            try {
                if (!hasPreloadedCache) {
                    hasPreloadedCache = true
                    preloadCacheIfNeeded()
                }
                coroutineScope {
                    val initialIds = selectedCompareIds.toList()
                    val compGen = if (includeComparisons && initialIds.isNotEmpty()) ++comparisonGeneration else null
                    val locDef = async { loadLocationsInternal() }
                    val pondDef = async { loadPondsInternal() }
                    val cycleDef = async { loadCyclesInternal(loadCompareIfReady = false) }
                    val compDef = if (compGen != null) {
                        async {
                            loadComparisonsInternal(
                                cycleIds = initialIds,
                                expectedGen = compGen,
                                allowBlockingLoading = comparisonState !is UiState.Success
                            )
                        }
                    } else null
                    val locOk = locDef.await()
                    val pondOk = pondDef.await()
                    val cycleOk = cycleDef.await()
                    compDef?.await()
                    if (locOk && pondOk && cycleOk) {
                        lastSyncedMs = clockMs()
                    }
                    if (includeComparisons && initialIds.isEmpty() && selectedCompareIds.isNotEmpty()) {
                        val gen = ++comparisonGeneration
                        loadComparisonsInternal(
                            cycleIds = selectedCompareIds.toList(),
                            expectedGen = gen,
                            allowBlockingLoading = comparisonState !is UiState.Success
                        )
                    } else if (!includeComparisons && selectedCompareIds.isNotEmpty()) {
                        comparisonsDirty = true
                    }
                }
            } finally {
                isRefreshing = false
                if (includeComparisons) {
                    isComparisonRefreshing = false
                }
            }
        }
    }

    private suspend fun preloadCacheIfNeeded() {
        val snap = runCatching {
            dataSource.loadCachedFarmSnapshot(
                search = searchQuery,
                locationId = filterLocationId,
                pondId = filterPondId,
                cycleStatus = filterCycleStatus
            )
        }.getOrNull()
        if (snap != null) {
            if (snap.locations.isNotEmpty() && locationsState !is UiState.Success) {
                locations = snap.locations
                locationsState = UiState.Success(snap.locations)
            }
            if (snap.ponds.isNotEmpty() && pondsState !is UiState.Success) {
                ponds = snap.ponds
                pondsState = UiState.Success(snap.ponds)
            }
            if (snap.cycles.isNotEmpty() && cyclesState !is UiState.Success) {
                cycles = snap.cycles
                cyclesState = UiState.Success(snap.cycles)
            }
            if (selectedCompareIds.isEmpty() && snap.cycles.isNotEmpty()) {
                selectedCompareIds = snap.cycles.take(2).map { it.id }.toSet()
            }
        }
        if (comparisonState !is UiState.Success) {
            val cachedComp = runCatching {
                dataSource.loadCachedCycleComparisons(cycleIds = selectedCompareIds.toList())
            }.getOrNull()
            if (cachedComp != null && (cachedComp.isNotEmpty() || (cyclesState is UiState.Success && cycles.isEmpty()))) {
                comparisonState = UiState.Success(cachedComp)
            }
        }
    }

    fun onSearchChange(q: String) {
        searchQuery = q
        loadLocations()
        loadPonds()
        loadCycles()
    }

    fun onLocationFilter(locId: Long?) {
        filterLocationId = locId
        filterPondId = null
        loadPonds()
        loadCycles()
    }

    fun onPondFilter(pondId: Long?) {
        filterPondId = pondId
        loadCycles()
    }

    fun onCycleStatusFilter(status: String?) {
        filterCycleStatus = status
        loadCycles()
    }

    fun toggleCompareCycle(cycleId: Long) {
        selectedCompareIds = if (selectedCompareIds.contains(cycleId)) {
            selectedCompareIds - cycleId
        } else {
            selectedCompareIds + cycleId
        }
        comparisonsDirty = false
        loadComparisons(silent = true, debounce = true)
    }

    fun loadLocations() {
        workScope.launch { loadLocationsInternal() }
    }

    private suspend fun loadLocationsInternal(): Boolean {
        if (locationsState !is UiState.Success) {
            locationsState = UiState.Loading
        }
        val res = dataSource.getLocations(searchQuery)
        res.onSuccess {
            locations = it
            locationsState = UiState.Success(it)
        }.onFailure {
            if (locationsState !is UiState.Success) {
                locationsState = UiState.Error(it.message ?: "Gagal memuat lokasi")
            }
        }
        return res.isSuccess
    }

    fun loadPonds() {
        workScope.launch { loadPondsInternal() }
    }

    private suspend fun loadPondsInternal(): Boolean {
        if (pondsState !is UiState.Success) {
            pondsState = UiState.Loading
        }
        val res = dataSource.getPonds(filterLocationId, searchQuery)
        res.onSuccess {
            ponds = it
            pondsState = UiState.Success(it)
        }.onFailure {
            if (pondsState !is UiState.Success) {
                pondsState = UiState.Error(it.message ?: "Gagal memuat kolam")
            }
        }
        return res.isSuccess
    }

    fun loadCycles() {
        workScope.launch { loadCyclesInternal(loadCompareIfReady = true) }
    }

    private suspend fun loadCyclesInternal(loadCompareIfReady: Boolean): Boolean {
        if (cyclesState !is UiState.Success) {
            cyclesState = UiState.Loading
        }
        val res = dataSource.getCycles(
            QueryFilter(
                locationId = filterLocationId,
                pondId = filterPondId,
                search = searchQuery
            ),
            status = filterCycleStatus
        )
        res.onSuccess {
            cycles = it
            cyclesState = UiState.Success(it)
            if (selectedCompareIds.isEmpty() && it.isNotEmpty()) {
                selectedCompareIds = it.take(2).map { c -> c.id }.toSet()
                if (loadCompareIfReady) {
                    val gen = ++comparisonGeneration
                    loadComparisonsInternal(
                        cycleIds = selectedCompareIds.toList(),
                        expectedGen = gen,
                        allowBlockingLoading = comparisonState !is UiState.Success
                    )
                } else {
                    comparisonsDirty = true
                }
            }
        }.onFailure {
            if (cyclesState !is UiState.Success) {
                cyclesState = UiState.Error(it.message ?: "Gagal memuat siklus")
            }
        }
        return res.isSuccess
    }

    fun loadComparisons(silent: Boolean = false, debounce: Boolean = false) {
        compareJob?.cancel()
        val gen = ++comparisonGeneration
        val targetIds = selectedCompareIds.toList()
        val showGlobalProgress = !silent && comparisonState !is UiState.Success
        compareJob = workScope.launch {
            isComparisonRefreshing = true
            if (showGlobalProgress) isRefreshing = true
            try {
                val cached = runCatching {
                    dataSource.loadCachedCycleComparisons(cycleIds = targetIds)
                }.getOrNull()
                if (gen != comparisonGeneration) return@launch
                if (cached != null) {
                    comparisonState = UiState.Success(cached)
                }
                if (debounce && compareDebounceMs > 0L) {
                    delay(compareDebounceMs)
                }
                if (gen != comparisonGeneration) return@launch
                loadComparisonsInternal(
                    cycleIds = targetIds,
                    expectedGen = gen,
                    allowBlockingLoading = comparisonState !is UiState.Success
                )
            } finally {
                if (gen == comparisonGeneration) {
                    isComparisonRefreshing = false
                }
                if (showGlobalProgress) {
                    isRefreshing = false
                }
            }
        }
    }

    private suspend fun loadComparisonsInternal(
        cycleIds: List<Long> = selectedCompareIds.toList(),
        expectedGen: Long = ++comparisonGeneration,
        allowBlockingLoading: Boolean = comparisonState !is UiState.Success
    ) {
        if (comparisonState !is UiState.Success) {
            val cached = runCatching {
                dataSource.loadCachedCycleComparisons(cycleIds = cycleIds)
            }.getOrNull()
            if (expectedGen != comparisonGeneration) return
            if (cached != null) {
                comparisonState = UiState.Success(cached)
            } else if (allowBlockingLoading) {
                comparisonState = UiState.Loading
            }
        }
        val res = dataSource.compareCycles(cycleIds = cycleIds)
        if (expectedGen != comparisonGeneration) return
        res.onSuccess { comparisonState = UiState.Success(it) }
            .onFailure {
                if (comparisonState !is UiState.Success) {
                    comparisonState = UiState.Error(it.message ?: "Gagal memuat perbandingan")
                }
            }
    }

    // Location CRUD
    fun saveLocation(editingId: Long?, request: LocationRequest) {
        if (actionState is UiState.Loading) return
        workScope.launch {
            actionState = UiState.Loading
            val res = if (editingId == null) {
                dataSource.createLocation(request)
            } else {
                dataSource.updateLocation(editingId, request)
            }
            res.onSuccess { saved ->
                applyLocationSavedInPlace(saved, isEdit = editingId != null)
                lastSyncedMs = clockMs()
                actionState = UiState.Success("Lokasi \"${saved.name}\" tersimpan")
                notifyChanged(FarmMutationKind.LOCATION)
            }.onFailure {
                actionState = UiState.Error(it.message ?: "Gagal menyimpan lokasi")
            }
        }
    }

    fun deleteLocation(loc: LocationDto) {
        if (actionState is UiState.Loading) return
        workScope.launch {
            actionState = UiState.Loading
            dataSource.deleteLocation(loc.id)
                .onSuccess {
                    applyLocationDeletedInPlace(loc.id)
                    lastSyncedMs = clockMs()
                    actionState = UiState.Success("Lokasi \"${loc.name}\" dihapus")
                    notifyChanged(FarmMutationKind.LOCATION)
                }
                .onFailure { actionState = UiState.Error(it.message ?: "Gagal menghapus lokasi") }
        }
    }

    // Pond CRUD
    fun savePond(editingId: Long?, request: PondRequest) {
        if (actionState is UiState.Loading) return
        workScope.launch {
            actionState = UiState.Loading
            val res = if (editingId == null) {
                dataSource.createPond(request)
            } else {
                dataSource.updatePond(editingId, request)
            }
            res.onSuccess { saved ->
                applyPondSavedInPlace(saved, isEdit = editingId != null)
                lastSyncedMs = clockMs()
                actionState = UiState.Success("Kolam \"${saved.name}\" tersimpan")
                notifyChanged(FarmMutationKind.POND)
            }.onFailure {
                actionState = UiState.Error(it.message ?: "Gagal menyimpan kolam")
            }
        }
    }

    fun deletePond(pond: PondDto) {
        if (actionState is UiState.Loading) return
        workScope.launch {
            actionState = UiState.Loading
            dataSource.deletePond(pond.id)
                .onSuccess {
                    applyPondDeletedInPlace(pond)
                    lastSyncedMs = clockMs()
                    actionState = UiState.Success("Kolam \"${pond.name}\" dihapus")
                    notifyChanged(FarmMutationKind.POND)
                }
                .onFailure { actionState = UiState.Error(it.message ?: "Gagal menghapus kolam") }
        }
    }

    // Cycle CRUD
    fun saveCycle(editingId: Long?, request: CycleRequest) {
        if (actionState is UiState.Loading) return
        formErrorMessage = null
        // Batalkan pemuatan perbandingan yang tidak aktif agar request simpan tidak mengantre di server lokal.
        compareJob?.cancel()
        workScope.launch {
            actionState = UiState.Loading
            try {
                val res = if (editingId == null) {
                    dataSource.createCycle(request)
                } else {
                    dataSource.updateCycle(editingId, request)
                }
                res.onSuccess { saved ->
                    formErrorMessage = null
                    applyCycleSavedInPlace(saved, isEdit = editingId != null)
                    comparisonsDirty = true
                    lastSyncedMs = clockMs()
                    actionState = UiState.Success("Siklus \"${saved.cycleCode}\" tersimpan")
                    notifyChanged(FarmMutationKind.CYCLE)
                }.onFailure { err ->
                    val msg = err.message ?: "Gagal menyimpan siklus"
                    formErrorMessage = msg
                    actionState = UiState.Error(msg)
                    if (msg.contains("sudah memiliki siklus", ignoreCase = true)) {
                        // Jika request sebelumnya sempat tersimpan sebelum timeout, sinkronkan state kolam & siklus.
                        loadPondsInternal()
                        loadCyclesInternal(loadCompareIfReady = false)
                    }
                }
            } finally {
                if (actionState is UiState.Loading) {
                    actionState = UiState.Idle
                }
            }
        }
    }

    fun toggleCycleStatus(cycle: CycleDto) {
        if (actionState is UiState.Loading) return
        if (cycle.status == "dipanen" || cycle.status == "ditutup") {
            actionState = UiState.Error(
                if (cycle.status == "dipanen") {
                    "Status dipanen hanya diubah melalui proses pencatatan atau penghapusan panen"
                } else {
                    "Siklus yang sudah ditutup tidak dapat dibuka kembali"
                }
            )
            return
        }
        val nextStatus = "ditutup"
        workScope.launch {
            actionState = UiState.Loading
            dataSource.updateCycleStatus(cycle.id, nextStatus)
                .onSuccess { updated ->
                    applyCycleSavedInPlace(updated, isEdit = true)
                    comparisonsDirty = true
                    lastSyncedMs = clockMs()
                    actionState = UiState.Success("Status siklus diperbarui")
                    notifyChanged(FarmMutationKind.CYCLE)
                }
                .onFailure { actionState = UiState.Error(it.message ?: "Gagal mengubah status siklus") }
        }
    }

    fun deleteCycle(cycle: CycleDto) {
        if (actionState is UiState.Loading) return
        workScope.launch {
            actionState = UiState.Loading
            dataSource.deleteCycle(cycle.id)
                .onSuccess {
                    applyCycleDeletedInPlace(cycle)
                    comparisonsDirty = true
                    lastSyncedMs = clockMs()
                    actionState = UiState.Success("Siklus \"${cycle.cycleCode}\" dihapus")
                    notifyChanged(FarmMutationKind.CYCLE)
                }
                .onFailure { actionState = UiState.Error(it.message ?: "Gagal menghapus siklus") }
        }
    }

    fun applyExternalHarvestChange(
        cycleId: Long,
        pondId: Long?,
        cycleStatus: String,
        pondStatus: String,
        endDate: String?,
        activeCycleCode: String?
    ) {
        val prevCycle = cycles.find { it.id == cycleId }
        val updatedCycles = cycles.map { c ->
            if (c.id == cycleId) c.copy(status = cycleStatus, endDate = endDate) else c
        }
        val filteredCycles = updatedCycles.filter { matchesCycleFilter(it) }
        cycles = filteredCycles
        if (cyclesState is UiState.Success) {
            cyclesState = UiState.Success(filteredCycles)
        }

        val targetPondId = pondId ?: prevCycle?.pondId
        if (targetPondId != null) {
            val updatedPonds = ponds.map { p ->
                if (p.id == targetPondId && p.status != "perawatan") {
                    p.copy(status = pondStatus, activeCycleCode = activeCycleCode)
                } else p
            }
            ponds = updatedPonds
            if (pondsState is UiState.Success) {
                pondsState = UiState.Success(updatedPonds)
            }
        }

        if (prevCycle != null && prevCycle.status != cycleStatus) {
            val delta = when {
                prevCycle.status != "aktif" && cycleStatus == "aktif" -> 1
                prevCycle.status == "aktif" && cycleStatus != "aktif" -> -1
                else -> 0
            }
            if (delta != 0) {
                val targetLocId = prevCycle.locationId ?: targetPondId?.let { id -> ponds.find { it.id == id }?.locationId }
                if (targetLocId != null) {
                    adjustLocationCounts(targetLocId, activeCycleDelta = delta)
                }
            }
        }
        comparisonsDirty = true
    }

    fun clearFormError() {
        formErrorMessage = null
    }

    fun clearActionState() {
        actionState = UiState.Idle
    }

    private fun notifyChanged(kind: FarmMutationKind) {
        onFarmMutation?.invoke(kind)
        onDataChanged?.invoke()
    }

    private fun matchesLocationFilter(loc: LocationDto): Boolean {
        val q = searchQuery.trim().lowercase()
        return q.isEmpty() || loc.name.lowercase().contains(q)
    }

    private fun matchesPondFilter(pond: PondDto): Boolean {
        val q = searchQuery.trim().lowercase()
        return (filterLocationId == null || pond.locationId == filterLocationId) &&
            (q.isEmpty() || pond.name.lowercase().contains(q) || pond.code.lowercase().contains(q))
    }

    private fun matchesCycleFilter(cycle: CycleDto): Boolean {
        val q = searchQuery.trim().lowercase()
        return (filterLocationId == null || cycle.locationId == filterLocationId) &&
            (filterPondId == null || cycle.pondId == filterPondId) &&
            (filterCycleStatus == null || cycle.status == filterCycleStatus) &&
            (q.isEmpty() || cycle.cycleCode.lowercase().contains(q) || cycle.name.lowercase().contains(q))
    }

    private fun applyLocationSavedInPlace(saved: LocationDto, isEdit: Boolean) {
        val current = (locationsState as? UiState.Success)?.data ?: locations
        val next = upsertFilteredList(current, saved, isEdit, idOf = { it.id }, matches = ::matchesLocationFilter)
        locations = next
        locationsState = UiState.Success(next)

        if (isEdit) {
            val updatedPonds = ponds.map { p ->
                if (p.locationId == saved.id) p.copy(locationName = saved.name) else p
            }
            ponds = updatedPonds
            if (pondsState is UiState.Success) pondsState = UiState.Success(updatedPonds)

            val updatedCycles = cycles.map { c ->
                if (c.locationId == saved.id) c.copy(locationName = saved.name) else c
            }
            cycles = updatedCycles
            if (cyclesState is UiState.Success) cyclesState = UiState.Success(updatedCycles)
        }
    }

    private fun applyLocationDeletedInPlace(locationId: Long) {
        val nextLocs = ((locationsState as? UiState.Success)?.data ?: locations).filterNot { it.id == locationId }
        locations = nextLocs
        locationsState = UiState.Success(nextLocs)

        val nextPonds = ((pondsState as? UiState.Success)?.data ?: ponds).filterNot { it.locationId == locationId }
        ponds = nextPonds
        if (pondsState is UiState.Success) pondsState = UiState.Success(nextPonds)

        val nextCycles = ((cyclesState as? UiState.Success)?.data ?: cycles).filterNot { it.locationId == locationId }
        cycles = nextCycles
        if (cyclesState is UiState.Success) cyclesState = UiState.Success(nextCycles)
    }

    private fun applyPondSavedInPlace(saved: PondDto, isEdit: Boolean) {
        val previous = ponds.find { it.id == saved.id }
        val current = (pondsState as? UiState.Success)?.data ?: ponds
        val next = upsertFilteredList(current, saved, isEdit, idOf = { it.id }, matches = ::matchesPondFilter)
        ponds = next
        pondsState = UiState.Success(next)

        if (!isEdit) {
            adjustLocationCounts(saved.locationId, pondDelta = 1)
        } else if (previous != null && previous.locationId != saved.locationId) {
            adjustLocationCounts(previous.locationId, pondDelta = -1)
            adjustLocationCounts(saved.locationId, pondDelta = 1)
        }

        if (isEdit) {
            val updatedCycles = cycles.map { c ->
                if (c.pondId == saved.id) {
                    c.copy(
                        pondCode = saved.code,
                        pondName = saved.name,
                        locationId = saved.locationId,
                        locationName = saved.locationName ?: c.locationName
                    )
                } else c
            }
            cycles = updatedCycles
            if (cyclesState is UiState.Success) cyclesState = UiState.Success(updatedCycles)
        }
    }

    private fun applyPondDeletedInPlace(pond: PondDto) {
        val nextPonds = ((pondsState as? UiState.Success)?.data ?: ponds).filterNot { it.id == pond.id }
        ponds = nextPonds
        pondsState = UiState.Success(nextPonds)

        val nextCycles = ((cyclesState as? UiState.Success)?.data ?: cycles).filterNot { it.pondId == pond.id }
        cycles = nextCycles
        if (cyclesState is UiState.Success) cyclesState = UiState.Success(nextCycles)

        adjustLocationCounts(pond.locationId, pondDelta = -1)
    }

    private fun applyCycleSavedInPlace(saved: CycleDto, isEdit: Boolean) {
        val previous = cycles.find { it.id == saved.id }
        val current = (cyclesState as? UiState.Success)?.data ?: cycles
        val next = upsertFilteredList(current, saved, isEdit, idOf = { it.id }, matches = ::matchesCycleFilter)
        cycles = next
        cyclesState = UiState.Success(next)

        syncPondStatusFromCycles(saved.pondId)
        if (previous != null && previous.pondId != saved.pondId) {
            syncPondStatusFromCycles(previous.pondId)
        }

        val wasActive = previous?.status == "aktif"
        val isNowActive = saved.status == "aktif"
        if (!wasActive && isNowActive) {
            (saved.locationId ?: ponds.find { it.id == saved.pondId }?.locationId)?.let {
                adjustLocationCounts(it, activeCycleDelta = 1)
            }
        } else if (wasActive && !isNowActive) {
            (previous?.locationId ?: saved.locationId ?: ponds.find { it.id == saved.pondId }?.locationId)?.let {
                adjustLocationCounts(it, activeCycleDelta = -1)
            }
        }
    }

    private fun applyCycleDeletedInPlace(cycle: CycleDto) {
        val nextCycles = ((cyclesState as? UiState.Success)?.data ?: cycles).filterNot { it.id == cycle.id }
        cycles = nextCycles
        cyclesState = UiState.Success(nextCycles)

        syncPondStatusFromCycles(cycle.pondId)
        if (cycle.status == "aktif") {
            (cycle.locationId ?: ponds.find { it.id == cycle.pondId }?.locationId)?.let {
                adjustLocationCounts(it, activeCycleDelta = -1)
            }
        }
    }

    private fun syncPondStatusFromCycles(pondId: Long) {
        val activeCycle = cycles.firstOrNull { it.pondId == pondId && it.status == "aktif" }
        val nextPonds = ponds.map { p ->
            if (p.id != pondId || p.status == "perawatan") {
                p
            } else if (activeCycle != null) {
                p.copy(status = "aktif", activeCycleCode = activeCycle.cycleCode)
            } else {
                p.copy(status = "kosong", activeCycleCode = null)
            }
        }
        ponds = nextPonds
        if (pondsState is UiState.Success) {
            pondsState = UiState.Success(nextPonds)
        }
    }

    private fun adjustLocationCounts(locationId: Long, pondDelta: Int = 0, activeCycleDelta: Int = 0) {
        if (pondDelta == 0 && activeCycleDelta == 0) return
        val nextLocs = locations.map { loc ->
            if (loc.id == locationId) {
                loc.copy(
                    pondCount = (loc.pondCount + pondDelta).coerceAtLeast(0),
                    activeCycleCount = (loc.activeCycleCount + activeCycleDelta).coerceAtLeast(0)
                )
            } else loc
        }
        locations = nextLocs
        if (locationsState is UiState.Success) {
            locationsState = UiState.Success(nextLocs)
        }
    }

    private inline fun <T> upsertFilteredList(
        current: List<T>,
        item: T,
        isEdit: Boolean,
        idOf: (T) -> Long,
        matches: (T) -> Boolean
    ): List<T> {
        val itemId = idOf(item)
        if (!matches(item)) {
            return current.filterNot { idOf(it) == itemId }
        }
        if (isEdit) {
            var replaced = false
            val mapped = current.map { existing ->
                if (idOf(existing) == itemId) {
                    replaced = true
                    item
                } else existing
            }
            return if (replaced) mapped else listOf(item) + mapped
        }
        return listOf(item) + current.filterNot { idOf(it) == itemId }
    }
}
