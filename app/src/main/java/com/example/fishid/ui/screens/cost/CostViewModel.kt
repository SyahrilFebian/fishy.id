package com.example.fishid.ui.screens.cost

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fishid.data.model.*
import com.example.fishid.data.repository.CostDataSource
import com.example.fishid.data.repository.LocalQueryMatcher
import com.example.fishid.data.repository.NilaRepository
import com.example.fishid.data.repository.QueryFilter
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

class CostViewModel internal constructor(
    private val dataSource: CostDataSource,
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
        internal const val FRESH_TTL_MS = 20_000L
    }

    var costsState by mutableStateOf<UiState<List<ProductionCostDto>>>(UiState.Loading)
        private set

    var filter by mutableStateOf(QueryFilter())
        private set

    var locations by mutableStateOf<List<LocationDto>>(emptyList())
        private set
    var ponds by mutableStateOf<List<PondDto>>(emptyList())
        private set
    var cycles by mutableStateOf<List<CycleDto>>(emptyList())
        private set

    var actionState by mutableStateOf<UiState<String>>(UiState.Idle)
        private set

    var isRefreshing by mutableStateOf(false)
        private set

    var onDataChanged: (() -> Unit)? = null

    private val workScope: CoroutineScope
        get() = externalScope ?: viewModelScope

    private var hasLoadedOnce = false
    private var hasLoadedSupportingOnce = false
    private var isDirty = false
    private var supportingDirty = false
    private var lastSyncedMs: Long = -FRESH_TTL_MS
    private var inFlightFilter: QueryFilter? = null
    private var loadCostsJob: Job? = null
    private var refreshJob: Job? = null

    init {
        if (autoLoad) {
            refresh()
        }
    }

    fun markDirty(includeSupporting: Boolean = false) {
        isDirty = true
        lastSyncedMs = -FRESH_TTL_MS
        if (includeSupporting) {
            supportingDirty = true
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
    }

    fun refreshIfNeeded(silent: Boolean = false) {
        refreshIfDirty(silent = silent)
    }

    fun refreshIfDirty(silent: Boolean = false) {
        val now = clockMs()
        val stale = lastSyncedMs < 0L || (now - lastSyncedMs) >= FRESH_TTL_MS
        if (!hasLoadedOnce) {
            refresh(force = false, silent = silent)
            return
        }
        val needSupporting = supportingDirty || !hasLoadedSupportingOnce
        if (isDirty || stale) {
            isDirty = false
            supportingDirty = false
            if (needSupporting) refresh(force = false, silent = silent) else loadCosts(force = false, silent = silent)
        } else if (supportingDirty) {
            supportingDirty = false
            refreshSupportingOnly()
        }
    }

    private fun refreshSupportingOnly() {
        workScope.launch {
            coroutineScope {
                val locDef = async { dataSource.getLocations() }
                val pondDef = async { dataSource.getPonds() }
                val cycleDef = async { dataSource.getCycles() }
                val locRes = locDef.await().onSuccess { locations = it }
                val pondRes = pondDef.await().onSuccess { ponds = it }
                val cycleRes = cycleDef.await().onSuccess { cycles = it }
                if (locRes.isSuccess && pondRes.isSuccess && cycleRes.isSuccess) {
                    hasLoadedSupportingOnce = true
                }
            }
        }
    }

    fun refresh(force: Boolean = true, silent: Boolean = false) {
        val targetFilter = filter
        if (refreshJob?.isActive == true && (!force || inFlightFilter == targetFilter)) {
            return
        }
        hasLoadedOnce = true
        isDirty = false
        supportingDirty = false
        refreshJob?.cancel()
        loadCostsJob?.cancel()
        inFlightFilter = targetFilter
        val preserveVisible = costsState is UiState.Success
        if (!preserveVisible) {
            costsState = UiState.Loading
        }
        if (!silent || !preserveVisible) {
            isRefreshing = true
        }
        refreshJob = workScope.launch {
            try {
                if (!preserveVisible || !hasLoadedSupportingOnce) {
                    preloadCachedCosts(targetFilter)
                }
                coroutineScope {
                    val locDef = async { dataSource.getLocations() }
                    val pondDef = async { dataSource.getPonds() }
                    val cycleDef = async { dataSource.getCycles() }
                    val costDef = async { dataSource.getCosts(targetFilter) }

                    val locRes = locDef.await().onSuccess { locations = it }
                    val pondRes = pondDef.await().onSuccess { ponds = it }
                    val cycleRes = cycleDef.await().onSuccess { cycles = it }
                    if (locRes.isSuccess && pondRes.isSuccess && cycleRes.isSuccess) {
                        hasLoadedSupportingOnce = true
                    }
                    costDef.await()
                        .onSuccess {
                            if (targetFilter == filter) {
                                costsState = UiState.Success(it)
                                lastSyncedMs = clockMs()
                            }
                        }
                        .onFailure {
                            if (costsState !is UiState.Success && targetFilter == filter) {
                                costsState = UiState.Error(it.message ?: "Gagal memuat biaya produksi")
                            }
                        }
                }
            } finally {
                if (inFlightFilter == targetFilter) {
                    inFlightFilter = null
                }
                isRefreshing = false
            }
        }
    }

    private suspend fun preloadCachedCosts(targetFilter: QueryFilter) {
        val cached = runCatching { dataSource.loadCachedCosts(targetFilter) }.getOrNull() ?: return
        if (cached.locations.isNotEmpty() && locations.isEmpty()) locations = cached.locations
        if (cached.ponds.isNotEmpty() && ponds.isEmpty()) ponds = cached.ponds
        if (cached.cycles.isNotEmpty() && cycles.isEmpty()) cycles = cached.cycles
        if (costsState !is UiState.Success && (cached.costs.isNotEmpty() || cached.updatedAtMs > 0L)) {
            costsState = UiState.Success(cached.costs)
        }
    }

    fun updateFilter(newFilter: QueryFilter) {
        filter = newFilter
        loadCosts(force = true)
    }

    fun loadCosts(force: Boolean = true, silent: Boolean = false) {
        val targetFilter = filter
        if (!force && (refreshJob?.isActive == true || (loadCostsJob?.isActive == true && inFlightFilter == targetFilter))) {
            return
        }
        hasLoadedOnce = true
        isDirty = false
        loadCostsJob?.cancel()
        inFlightFilter = targetFilter
        val preserveVisible = costsState is UiState.Success
        if (!preserveVisible) {
            costsState = UiState.Loading
        }
        if (!silent || !preserveVisible) {
            isRefreshing = true
        }
        loadCostsJob = workScope.launch {
            try {
                if (!preserveVisible) {
                    preloadCachedCosts(targetFilter)
                }
                dataSource.getCosts(targetFilter)
                    .onSuccess {
                        if (targetFilter == filter) {
                            costsState = UiState.Success(it)
                            lastSyncedMs = clockMs()
                        }
                    }
                    .onFailure {
                        if (costsState !is UiState.Success && targetFilter == filter) {
                            costsState = UiState.Error(it.message ?: "Gagal memuat biaya produksi")
                        }
                    }
            } finally {
                if (inFlightFilter == targetFilter) {
                    inFlightFilter = null
                }
                isRefreshing = false
            }
        }
    }

    fun saveCost(editingId: Long?, request: ProductionCostRequest, baseVersion: Int = 1) {
        if (actionState is UiState.Loading) return
        workScope.launch {
            actionState = UiState.Loading
            val res = if (editingId == null) {
                dataSource.createCost(request)
            } else {
                dataSource.updateCost(editingId, request, baseVersion)
            }
            res.onSuccess { saved ->
                applyCostSavedInPlace(saved, isEdit = editingId != null)
                lastSyncedMs = clockMs()
                actionState = UiState.Success(
                    if (saved.isPendingSync) {
                        "Mode offline: biaya \"${saved.itemName}\" disimpan di antrean lokal & akan disinkronkan saat online"
                    } else {
                        "Biaya \"${saved.itemName}\" berhasil disimpan ke server"
                    }
                )
                onDataChanged?.invoke()
            }.onFailure {
                actionState = UiState.Error(it.message ?: "Gagal menyimpan biaya")
            }
        }
    }

    fun deleteCost(cost: ProductionCostDto) {
        if (actionState is UiState.Loading) return
        workScope.launch {
            actionState = UiState.Loading
            dataSource.deleteCost(cost.id, cost.clientUuid)
                .onSuccess {
                    applyCostDeletedInPlace(cost.id)
                    lastSyncedMs = clockMs()
                    actionState = UiState.Success("Biaya berhasil dihapus")
                    onDataChanged?.invoke()
                }
                .onFailure {
                    actionState = UiState.Error(it.message ?: "Gagal menghapus biaya")
                }
        }
    }

    fun clearActionState() {
        actionState = UiState.Idle
    }

    private fun applyCostSavedInPlace(saved: ProductionCostDto, isEdit: Boolean) {
        val currentState = costsState
        if (currentState !is UiState.Success) {
            loadCosts()
            return
        }
        val matches = LocalQueryMatcher.matchesCost(saved, filter)
        val current = currentState.data
        val updated = when {
            !matches -> current.filterNot { it.id == saved.id }
            isEdit -> {
                var replaced = false
                val mapped = current.map { item ->
                    if (item.id == saved.id) {
                        replaced = true
                        saved
                    } else item
                }
                if (replaced) mapped else listOf(saved) + mapped
            }
            else -> listOf(saved) + current.filterNot { it.id == saved.id }
        }
        costsState = UiState.Success(updated)
    }

    private fun applyCostDeletedInPlace(costId: Long) {
        val currentState = costsState
        if (currentState is UiState.Success) {
            costsState = UiState.Success(currentState.data.filterNot { it.id == costId })
        }
    }
}
