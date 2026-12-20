package com.example.fishid.ui.screens.operations

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fishid.data.model.*
import com.example.fishid.data.repository.LocalQueryMatcher
import com.example.fishid.data.repository.NilaRepository
import com.example.fishid.data.repository.OperationsDataSource
import com.example.fishid.data.repository.QueryFilter
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

sealed interface HarvestMutationEffect {
    data class Saved(val harvest: HarvestDto, val isEdit: Boolean) : HarvestMutationEffect
    data class Deleted(val harvest: HarvestDto?) : HarvestMutationEffect
}

class OperationsViewModel internal constructor(
    private val dataSource: OperationsDataSource,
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

    var feedingsState by mutableStateOf<UiState<List<FeedingDto>>>(UiState.Loading)
        private set
    var harvestsState by mutableStateOf<UiState<List<HarvestDto>>>(UiState.Loading)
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
    var onHarvestMutation: ((HarvestMutationEffect) -> Unit)? = null

    private val workScope: CoroutineScope
        get() = externalScope ?: viewModelScope

    private var hasLoadedOnce = false
    private var hasLoadedSupportingOnce = false
    private var feedingsDirty = false
    private var harvestsDirty = false
    private var supportingDirty = false
    private var lastFeedingsSyncedMs: Long = -FRESH_TTL_MS
    private var lastHarvestsSyncedMs: Long = -FRESH_TTL_MS
    private var inFlightFeedingsFilter: QueryFilter? = null
    private var inFlightHarvestsFilter: QueryFilter? = null
    private var refreshJob: Job? = null
    private var feedingsJob: Job? = null
    private var harvestsJob: Job? = null

    init {
        if (autoLoad) {
            refreshAll()
        }
    }

    fun markDirty(
        feedings: Boolean = true,
        harvests: Boolean = true,
        supporting: Boolean = false
    ) {
        if (feedings) {
            feedingsDirty = true
            lastFeedingsSyncedMs = -FRESH_TTL_MS
        }
        if (harvests) {
            harvestsDirty = true
            lastHarvestsSyncedMs = -FRESH_TTL_MS
        }
        if (supporting) supportingDirty = true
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

    fun refreshIfNeeded(subTab: OpsSubTab, silent: Boolean = false) {
        refreshIfDirty(subTab = subTab, silent = silent)
    }

    fun refreshIfDirty(subTab: OpsSubTab, silent: Boolean = false) {
        if (!hasLoadedOnce) {
            refreshAll(force = false, silent = silent)
            return
        }
        val now = clockMs()
        val feedingsStale = feedingsDirty || lastFeedingsSyncedMs < 0L || (now - lastFeedingsSyncedMs) >= FRESH_TTL_MS
        val harvestsStale = harvestsDirty || lastHarvestsSyncedMs < 0L || (now - lastHarvestsSyncedMs) >= FRESH_TTL_MS
        val needSupporting = supportingDirty || !hasLoadedSupportingOnce

        if (needSupporting && ((subTab == OpsSubTab.FEEDING && feedingsStale) || (subTab == OpsSubTab.HARVEST && harvestsStale))) {
            refreshAll(force = false, silent = silent)
            return
        }

        if (supportingDirty) {
            supportingDirty = false
            refreshSupportingOnly()
        }

        when (subTab) {
            OpsSubTab.FEEDING -> if (feedingsStale) loadFeedings(force = false, silent = silent)
            OpsSubTab.HARVEST -> if (harvestsStale) loadHarvests(force = false, silent = silent)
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

    fun refreshAll(force: Boolean = true, silent: Boolean = false) {
        val targetFilter = filter
        if (refreshJob?.isActive == true && (!force || (inFlightFeedingsFilter == targetFilter && inFlightHarvestsFilter == targetFilter))) {
            return
        }
        hasLoadedOnce = true
        feedingsDirty = false
        harvestsDirty = false
        supportingDirty = false
        refreshJob?.cancel()
        feedingsJob?.cancel()
        harvestsJob?.cancel()
        inFlightFeedingsFilter = targetFilter
        inFlightHarvestsFilter = targetFilter

        val preserveFeedings = feedingsState is UiState.Success
        val preserveHarvests = harvestsState is UiState.Success
        if (!preserveFeedings) feedingsState = UiState.Loading
        if (!preserveHarvests) harvestsState = UiState.Loading
        if (!silent || !preserveFeedings || !preserveHarvests) {
            isRefreshing = true
        }

        refreshJob = workScope.launch {
            try {
                if (!preserveFeedings || !preserveHarvests || !hasLoadedSupportingOnce) {
                    preloadCachedOperations(targetFilter)
                }
                coroutineScope {
                    val locDef = async { dataSource.getLocations() }
                    val pondDef = async { dataSource.getPonds() }
                    val cycleDef = async { dataSource.getCycles() }
                    val feedDef = async { dataSource.getFeedings(targetFilter) }
                    val harvestDef = async { dataSource.getHarvests(targetFilter) }

                    val locRes = locDef.await().onSuccess { locations = it }
                    val pondRes = pondDef.await().onSuccess { ponds = it }
                    val cycleRes = cycleDef.await().onSuccess { cycles = it }
                    if (locRes.isSuccess && pondRes.isSuccess && cycleRes.isSuccess) {
                        hasLoadedSupportingOnce = true
                    }

                    feedDef.await()
                        .onSuccess {
                            if (targetFilter == filter) {
                                feedingsState = UiState.Success(it)
                                lastFeedingsSyncedMs = clockMs()
                            }
                        }
                        .onFailure {
                            if (feedingsState !is UiState.Success && targetFilter == filter) {
                                feedingsState = UiState.Error(it.message ?: "Gagal memuat riwayat pakan")
                            }
                        }

                    harvestDef.await()
                        .onSuccess {
                            if (targetFilter == filter) {
                                harvestsState = UiState.Success(it)
                                lastHarvestsSyncedMs = clockMs()
                            }
                        }
                        .onFailure {
                            if (harvestsState !is UiState.Success && targetFilter == filter) {
                                harvestsState = UiState.Error(it.message ?: "Gagal memuat hasil panen")
                            }
                        }
                }
            } finally {
                if (inFlightFeedingsFilter == targetFilter) inFlightFeedingsFilter = null
                if (inFlightHarvestsFilter == targetFilter) inFlightHarvestsFilter = null
                isRefreshing = false
            }
        }
    }

    private suspend fun preloadCachedOperations(targetFilter: QueryFilter) {
        val cached = runCatching { dataSource.loadCachedOperations(targetFilter) }.getOrNull() ?: return
        if (cached.locations.isNotEmpty() && locations.isEmpty()) locations = cached.locations
        if (cached.ponds.isNotEmpty() && ponds.isEmpty()) ponds = cached.ponds
        if (cached.cycles.isNotEmpty() && cycles.isEmpty()) cycles = cached.cycles
        if (feedingsState !is UiState.Success && (cached.feedings.isNotEmpty() || cached.feedingsUpdatedAtMs > 0L)) {
            feedingsState = UiState.Success(cached.feedings)
        }
        if (harvestsState !is UiState.Success && (cached.harvests.isNotEmpty() || cached.harvestsUpdatedAtMs > 0L)) {
            harvestsState = UiState.Success(cached.harvests)
        }
    }

    fun updateFilter(newFilter: QueryFilter) {
        filter = newFilter
        loadAllModules()
    }

    fun loadAllModules() {
        loadFeedings(force = true)
        loadHarvests(force = true)
    }

    fun loadFeedings(force: Boolean = true, silent: Boolean = false) {
        val targetFilter = filter
        if (!force && (refreshJob?.isActive == true || (feedingsJob?.isActive == true && inFlightFeedingsFilter == targetFilter))) {
            return
        }
        hasLoadedOnce = true
        feedingsDirty = false
        feedingsJob?.cancel()
        inFlightFeedingsFilter = targetFilter
        val preserveVisible = feedingsState is UiState.Success
        if (!preserveVisible) {
            feedingsState = UiState.Loading
        }
        if (!silent || !preserveVisible) {
            isRefreshing = true
        }
        feedingsJob = workScope.launch {
            try {
                if (!preserveVisible) {
                    preloadCachedOperations(targetFilter)
                }
                dataSource.getFeedings(targetFilter)
                    .onSuccess {
                        if (targetFilter == filter) {
                            feedingsState = UiState.Success(it)
                            lastFeedingsSyncedMs = clockMs()
                        }
                    }
                    .onFailure {
                        if (feedingsState !is UiState.Success && targetFilter == filter) {
                            feedingsState = UiState.Error(it.message ?: "Gagal memuat riwayat pakan")
                        }
                    }
            } finally {
                if (inFlightFeedingsFilter == targetFilter) inFlightFeedingsFilter = null
                isRefreshing = false
            }
        }
    }

    fun loadHarvests(force: Boolean = true, silent: Boolean = false) {
        val targetFilter = filter
        if (!force && (refreshJob?.isActive == true || (harvestsJob?.isActive == true && inFlightHarvestsFilter == targetFilter))) {
            return
        }
        hasLoadedOnce = true
        harvestsDirty = false
        harvestsJob?.cancel()
        inFlightHarvestsFilter = targetFilter
        val preserveVisible = harvestsState is UiState.Success
        if (!preserveVisible) {
            harvestsState = UiState.Loading
        }
        if (!silent || !preserveVisible) {
            isRefreshing = true
        }
        harvestsJob = workScope.launch {
            try {
                if (!preserveVisible) {
                    preloadCachedOperations(targetFilter)
                }
                dataSource.getHarvests(targetFilter)
                    .onSuccess {
                        if (targetFilter == filter) {
                            harvestsState = UiState.Success(it)
                            lastHarvestsSyncedMs = clockMs()
                        }
                    }
                    .onFailure {
                        if (harvestsState !is UiState.Success && targetFilter == filter) {
                            harvestsState = UiState.Error(it.message ?: "Gagal memuat hasil panen")
                        }
                    }
            } finally {
                if (inFlightHarvestsFilter == targetFilter) inFlightHarvestsFilter = null
                isRefreshing = false
            }
        }
    }

    fun saveFeeding(editingId: Long?, req: FeedingRequest, baseVersion: Int = 1) {
        if (actionState is UiState.Loading) return
        workScope.launch {
            actionState = UiState.Loading
            val res = if (editingId == null) {
                dataSource.createFeeding(req)
            } else {
                dataSource.updateFeeding(editingId, req, baseVersion)
            }
            res.onSuccess { feed ->
                applyFeedingSavedInPlace(feed, isEdit = editingId != null)
                lastFeedingsSyncedMs = clockMs()
                actionState = UiState.Success(
                    if (feed.isPendingSync) {
                        "Mode offline: pakan disimpan di antrean lokal & akan disinkronkan saat online"
                    } else {
                        "Aktivitas pakan berhasil disimpan ke server"
                    }
                )
                onDataChanged?.invoke()
            }.onFailure {
                actionState = UiState.Error(it.message ?: "Gagal menyimpan pakan")
            }
        }
    }

    fun deleteFeeding(id: Long, clientUuid: String? = null) {
        if (actionState is UiState.Loading) return
        workScope.launch {
            actionState = UiState.Loading
            dataSource.deleteFeeding(id, clientUuid)
                .onSuccess {
                    applyFeedingDeletedInPlace(id)
                    lastFeedingsSyncedMs = clockMs()
                    actionState = UiState.Success("Catatan pakan dihapus")
                    onDataChanged?.invoke()
                }
                .onFailure {
                    actionState = UiState.Error(it.message ?: "Gagal menghapus catatan pakan")
                }
        }
    }

    fun saveHarvest(editingId: Long?, req: HarvestRequest, onHarvestChanged: () -> Unit = {}) {
        if (actionState is UiState.Loading) return
        workScope.launch {
            actionState = UiState.Loading
            val res = if (editingId == null) {
                dataSource.createHarvest(req)
            } else {
                dataSource.updateHarvest(editingId, req)
            }
            res.onSuccess { harvest ->
                val isEdit = editingId != null
                applyHarvestSavedInPlace(harvest, isEdit = isEdit)
                syncCycleAndPondAfterHarvestSaved(harvest)
                lastHarvestsSyncedMs = clockMs()
                actionState = UiState.Success("Hasil panen tersimpan ke server")
                onHarvestMutation?.invoke(HarvestMutationEffect.Saved(harvest, isEdit))
                onHarvestChanged()
                onDataChanged?.invoke()
            }.onFailure {
                actionState = UiState.Error(it.message ?: "Operasi gagal")
            }
        }
    }

    fun deleteHarvest(id: Long, onHarvestChanged: () -> Unit = {}) {
        if (actionState is UiState.Loading) return
        val existingHarvest = (harvestsState as? UiState.Success)?.data?.find { it.id == id }
        workScope.launch {
            actionState = UiState.Loading
            dataSource.deleteHarvest(id)
                .onSuccess {
                    applyHarvestDeletedInPlace(id)
                    if (existingHarvest != null) {
                        syncCycleAndPondAfterHarvestDeleted(existingHarvest)
                    }
                    lastHarvestsSyncedMs = clockMs()
                    actionState = UiState.Success("Data panen dihapus")
                    onHarvestMutation?.invoke(HarvestMutationEffect.Deleted(existingHarvest))
                    onHarvestChanged()
                    onDataChanged?.invoke()
                }
                .onFailure {
                    actionState = UiState.Error(it.message ?: "Operasi gagal")
                }
        }
    }

    fun clearActionState() {
        actionState = UiState.Idle
    }

    private fun applyFeedingSavedInPlace(saved: FeedingDto, isEdit: Boolean) {
        val currentState = feedingsState
        if (currentState !is UiState.Success) {
            loadFeedings()
            return
        }
        val matches = LocalQueryMatcher.matchesFeeding(saved, filter)
        val updated = upsertFiltered(currentState.data, saved, isEdit, matches) { it.id }
        feedingsState = UiState.Success(updated)
    }

    private fun applyFeedingDeletedInPlace(id: Long) {
        val currentState = feedingsState
        if (currentState is UiState.Success) {
            feedingsState = UiState.Success(currentState.data.filterNot { it.id == id })
        }
    }

    private fun applyHarvestSavedInPlace(saved: HarvestDto, isEdit: Boolean) {
        val currentState = harvestsState
        if (currentState !is UiState.Success) {
            loadHarvests()
            return
        }
        val matches = LocalQueryMatcher.matchesHarvest(saved, filter)
        val updated = upsertFiltered(currentState.data, saved, isEdit, matches) { it.id }
        harvestsState = UiState.Success(updated)
    }

    private fun applyHarvestDeletedInPlace(id: Long) {
        val currentState = harvestsState
        if (currentState is UiState.Success) {
            harvestsState = UiState.Success(currentState.data.filterNot { it.id == id })
        }
    }

    private fun syncCycleAndPondAfterHarvestSaved(harvest: HarvestDto) {
        val nextStatus = harvest.cycleStatus ?: "dipanen"
        cycles = cycles.map { c ->
            if (c.id == harvest.cycleId) c.copy(status = nextStatus, endDate = harvest.harvestDate) else c
        }
        val targetPondId = harvest.pondId ?: cycles.find { it.id == harvest.cycleId }?.pondId
        if (targetPondId != null) {
            val nextPondStatus = harvest.pondStatus ?: "kosong"
            ponds = ponds.map { p ->
                if (p.id == targetPondId && p.status != "perawatan") {
                    p.copy(
                        status = nextPondStatus,
                        activeCycleCode = if (nextPondStatus == "aktif") p.activeCycleCode else null
                    )
                } else p
            }
        }
    }

    private fun syncCycleAndPondAfterHarvestDeleted(harvest: HarvestDto) {
        cycles = cycles.map { c ->
            if (c.id == harvest.cycleId) c.copy(status = "aktif", endDate = null) else c
        }
        val targetPondId = harvest.pondId ?: cycles.find { it.id == harvest.cycleId }?.pondId
        if (targetPondId != null) {
            ponds = ponds.map { p ->
                if (p.id == targetPondId && p.status != "perawatan") {
                    p.copy(status = "aktif", activeCycleCode = harvest.cycleCode ?: p.activeCycleCode)
                } else p
            }
        }
    }

    private inline fun <T> upsertFiltered(
        current: List<T>,
        item: T,
        isEdit: Boolean,
        matches: Boolean,
        idOf: (T) -> Long
    ): List<T> {
        val itemId = idOf(item)
        return when {
            !matches -> current.filterNot { idOf(it) == itemId }
            isEdit -> {
                var replaced = false
                val mapped = current.map { existing ->
                    if (idOf(existing) == itemId) {
                        replaced = true
                        item
                    } else existing
                }
                if (replaced) mapped else listOf(item) + mapped
            }
            else -> listOf(item) + current.filterNot { idOf(it) == itemId }
        }
    }
}
