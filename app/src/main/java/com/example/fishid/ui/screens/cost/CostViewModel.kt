package com.example.fishid.ui.screens.cost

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

class CostViewModel(private val repository: NilaRepository) : ViewModel() {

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

    var onDataChanged: (() -> Unit)? = null

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            repository.getLocations().onSuccess { locations = it }
            repository.getPonds().onSuccess { ponds = it }
            repository.getCycles().onSuccess { cycles = it }
            loadCosts()
        }
    }

    fun updateFilter(newFilter: QueryFilter) {
        filter = newFilter
        loadCosts()
    }

    fun loadCosts() {
        viewModelScope.launch {
            costsState = UiState.Loading
            repository.getCosts(filter)
                .onSuccess { costsState = UiState.Success(it) }
                .onFailure { costsState = UiState.Error(it.message ?: "Gagal memuat biaya produksi") }
        }
    }

    fun saveCost(editingId: Long?, request: ProductionCostRequest, baseVersion: Int = 1) {
        if (actionState is UiState.Loading) return
        viewModelScope.launch {
            actionState = UiState.Loading
            val res = if (editingId == null) {
                repository.createCost(request)
            } else {
                repository.updateCost(editingId, request, baseVersion)
            }
            res.onSuccess {
                actionState = UiState.Success(
                    if (it.isPendingSync) {
                        "Mode offline: biaya \"${it.itemName}\" disimpan di antrean lokal & akan disinkronkan saat online"
                    } else {
                        "Biaya \"${it.itemName}\" berhasil disimpan ke server"
                    }
                )
                loadCosts()
                onDataChanged?.invoke()
            }.onFailure {
                actionState = UiState.Error(it.message ?: "Gagal menyimpan biaya")
            }
        }
    }

    fun deleteCost(cost: ProductionCostDto) {
        if (actionState is UiState.Loading) return
        viewModelScope.launch {
            actionState = UiState.Loading
            repository.deleteCost(cost.id)
                .onSuccess {
                    actionState = UiState.Success("Biaya berhasil dihapus")
                    loadCosts()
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
}
