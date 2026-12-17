package com.example.fishid.ui.screens.operations

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fishid.data.model.*
import com.example.fishid.data.repository.NilaRepository
import com.example.fishid.data.repository.QueryFilter
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.launch

class OperationsViewModel(private val repository: NilaRepository) : ViewModel() {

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

    var onDataChanged: (() -> Unit)? = null

    init {
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch {
            repository.getLocations().onSuccess { locations = it }
            repository.getPonds().onSuccess { ponds = it }
            repository.getCycles().onSuccess { cycles = it }
            loadAllModules()
        }
    }

    fun updateFilter(newFilter: QueryFilter) {
        filter = newFilter
        loadAllModules()
    }

    fun loadAllModules() {
        loadFeedings()
        loadHarvests()
    }

    fun loadFeedings() {
        viewModelScope.launch {
            feedingsState = UiState.Loading
            repository.getFeedings(filter)
                .onSuccess { feedingsState = UiState.Success(it) }
                .onFailure { feedingsState = UiState.Error(it.message ?: "Gagal memuat riwayat pakan") }
        }
    }

    fun loadHarvests() {
        viewModelScope.launch {
            harvestsState = UiState.Loading
            repository.getHarvests(filter)
                .onSuccess { harvestsState = UiState.Success(it) }
                .onFailure { harvestsState = UiState.Error(it.message ?: "Gagal memuat hasil panen") }
        }
    }

    fun saveFeeding(editingId: Long?, req: FeedingRequest, baseVersion: Int = 1) {
        if (actionState is UiState.Loading) return
        viewModelScope.launch {
            actionState = UiState.Loading
            val res = if (editingId == null) {
                repository.createFeeding(req)
            } else {
                repository.updateFeeding(editingId, req, baseVersion)
            }
            res.onSuccess { feed ->
                actionState = UiState.Success(
                    if (feed.isPendingSync) {
                        "Mode offline: pakan disimpan di antrean lokal & akan disinkronkan saat online"
                    } else {
                        "Aktivitas pakan berhasil disimpan ke server"
                    }
                )
                loadFeedings()
                onDataChanged?.invoke()
            }.onFailure {
                actionState = UiState.Error(it.message ?: "Gagal menyimpan pakan")
            }
        }
    }

    fun deleteFeeding(id: Long) = runMutation(
        action = { repository.deleteFeeding(id) },
        successMsg = "Catatan pakan dihapus",
        onDone = {
            loadFeedings()
            onDataChanged?.invoke()
        }
    )

    fun saveHarvest(editingId: Long?, req: HarvestRequest, onHarvestChanged: () -> Unit = {}) = runMutation(
        action = { if (editingId == null) repository.createHarvest(req) else repository.updateHarvest(editingId, req) },
        successMsg = "Hasil panen tersimpan ke server",
        onDone = {
            refreshAll()
            onHarvestChanged()
            onDataChanged?.invoke()
        }
    )

    fun deleteHarvest(id: Long, onHarvestChanged: () -> Unit = {}) = runMutation(
        action = { repository.deleteHarvest(id) },
        successMsg = "Data panen dihapus",
        onDone = {
            refreshAll()
            onHarvestChanged()
            onDataChanged?.invoke()
        }
    )

    private fun <T> runMutation(
        action: suspend () -> Result<T>,
        successMsg: String,
        onDone: () -> Unit
    ) {
        if (actionState is UiState.Loading) return
        viewModelScope.launch {
            actionState = UiState.Loading
            action()
                .onSuccess {
                    actionState = UiState.Success(successMsg)
                    onDone()
                }
                .onFailure {
                    actionState = UiState.Error(it.message ?: "Operasi gagal")
                }
        }
    }

    fun clearActionState() {
        actionState = UiState.Idle
    }
}
