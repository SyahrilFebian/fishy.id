package com.example.fishid.ui.screens.farm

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

class FarmViewModel(private val repository: NilaRepository) : ViewModel() {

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

    var onDataChanged: (() -> Unit)? = null

    init {
        refreshAll()
    }

    fun refreshAll() {
        loadLocations()
        loadPonds()
        loadCycles()
        loadComparisons()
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
        loadComparisons()
    }

    fun loadLocations() {
        viewModelScope.launch {
            locationsState = UiState.Loading
            repository.getLocations(searchQuery)
                .onSuccess {
                    locations = it
                    locationsState = UiState.Success(it)
                }
                .onFailure { locationsState = UiState.Error(it.message ?: "Gagal memuat lokasi") }
        }
    }

    fun loadPonds() {
        viewModelScope.launch {
            pondsState = UiState.Loading
            repository.getPonds(filterLocationId, searchQuery)
                .onSuccess {
                    ponds = it
                    pondsState = UiState.Success(it)
                }
                .onFailure { pondsState = UiState.Error(it.message ?: "Gagal memuat kolam") }
        }
    }

    fun loadCycles() {
        viewModelScope.launch {
            cyclesState = UiState.Loading
            repository.getCycles(
                QueryFilter(
                    locationId = filterLocationId,
                    pondId = filterPondId,
                    search = searchQuery
                ),
                status = filterCycleStatus
            ).onSuccess {
                cycles = it
                cyclesState = UiState.Success(it)
                if (selectedCompareIds.isEmpty() && it.isNotEmpty()) {
                    selectedCompareIds = it.take(2).map { c -> c.id }.toSet()
                    loadComparisons()
                }
            }.onFailure {
                cyclesState = UiState.Error(it.message ?: "Gagal memuat siklus")
            }
        }
    }

    fun loadComparisons() {
        viewModelScope.launch {
            comparisonState = UiState.Loading
            repository.compareCycles(cycleIds = selectedCompareIds.toList())
                .onSuccess { comparisonState = UiState.Success(it) }
                .onFailure { comparisonState = UiState.Error(it.message ?: "Gagal memuat perbandingan") }
        }
    }

    // Location CRUD
    fun saveLocation(editingId: Long?, request: LocationRequest) {
        if (actionState is UiState.Loading) return
        viewModelScope.launch {
            actionState = UiState.Loading
            val res = if (editingId == null) {
                repository.createLocation(request)
            } else {
                repository.updateLocation(editingId, request)
            }
            res.onSuccess {
                actionState = UiState.Success("Lokasi \"${it.name}\" tersimpan")
                refreshAll()
                onDataChanged?.invoke()
            }.onFailure {
                actionState = UiState.Error(it.message ?: "Gagal menyimpan lokasi")
            }
        }
    }

    fun deleteLocation(loc: LocationDto) {
        if (actionState is UiState.Loading) return
        viewModelScope.launch {
            actionState = UiState.Loading
            repository.deleteLocation(loc.id)
                .onSuccess {
                    actionState = UiState.Success("Lokasi \"${loc.name}\" dihapus")
                    refreshAll()
                    onDataChanged?.invoke()
                }
                .onFailure { actionState = UiState.Error(it.message ?: "Gagal menghapus lokasi") }
        }
    }

    // Pond CRUD
    fun savePond(editingId: Long?, request: PondRequest) {
        if (actionState is UiState.Loading) return
        viewModelScope.launch {
            actionState = UiState.Loading
            val res = if (editingId == null) {
                repository.createPond(request)
            } else {
                repository.updatePond(editingId, request)
            }
            res.onSuccess {
                actionState = UiState.Success("Kolam \"${it.name}\" tersimpan")
                refreshAll()
                onDataChanged?.invoke()
            }.onFailure {
                actionState = UiState.Error(it.message ?: "Gagal menyimpan kolam")
            }
        }
    }

    fun deletePond(pond: PondDto) {
        if (actionState is UiState.Loading) return
        viewModelScope.launch {
            actionState = UiState.Loading
            repository.deletePond(pond.id)
                .onSuccess {
                    actionState = UiState.Success("Kolam \"${pond.name}\" dihapus")
                    refreshAll()
                    onDataChanged?.invoke()
                }
                .onFailure { actionState = UiState.Error(it.message ?: "Gagal menghapus kolam") }
        }
    }

    // Cycle CRUD
    fun saveCycle(editingId: Long?, request: CycleRequest) {
        if (actionState is UiState.Loading) return
        viewModelScope.launch {
            actionState = UiState.Loading
            val res = if (editingId == null) {
                repository.createCycle(request)
            } else {
                repository.updateCycle(editingId, request)
            }
            res.onSuccess {
                actionState = UiState.Success("Siklus \"${it.cycleCode}\" tersimpan")
                refreshAll()
                onDataChanged?.invoke()
            }.onFailure {
                actionState = UiState.Error(it.message ?: "Gagal menyimpan siklus")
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
        viewModelScope.launch {
            actionState = UiState.Loading
            repository.updateCycleStatus(cycle.id, nextStatus)
                .onSuccess {
                    actionState = UiState.Success("Status siklus diperbarui")
                    refreshAll()
                    onDataChanged?.invoke()
                }
                .onFailure { actionState = UiState.Error(it.message ?: "Gagal mengubah status siklus") }
        }
    }

    fun deleteCycle(cycle: CycleDto) {
        if (actionState is UiState.Loading) return
        viewModelScope.launch {
            actionState = UiState.Loading
            repository.deleteCycle(cycle.id)
                .onSuccess {
                    actionState = UiState.Success("Siklus \"${cycle.cycleCode}\" dihapus")
                    refreshAll()
                    onDataChanged?.invoke()
                }
                .onFailure { actionState = UiState.Error(it.message ?: "Gagal menghapus siklus") }
        }
    }

    fun clearActionState() {
        actionState = UiState.Idle
    }
}
