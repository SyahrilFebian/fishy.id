package com.example.fishid.ui.screens.report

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

enum class ReportKind(val key: String, val title: String) {
    PROFIT("keuangan", "Keuangan & Evaluasi"),
    COST("biaya", "Biaya Produksi"),
    FEEDING("pakan", "Penggunaan Pakan"),
    HARVEST("panen", "Hasil Panen"),
    COMPARE("perbandingan", "Perbandingan Siklus")
}

class ReportViewModel(private val repository: NilaRepository) : ViewModel() {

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

    init {
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch {
            repository.getLocations().onSuccess { locations = it }
            repository.getPonds().onSuccess { ponds = it }
            repository.getCycles().onSuccess { cycles = it }
            loadReport()
        }
    }

    fun selectKind(kind: ReportKind) {
        selectedKind = kind
        loadReport()
    }

    fun updateFilter(newFilter: QueryFilter) {
        filter = newFilter
        loadReport()
    }

    fun loadReport() {
        viewModelScope.launch {
            reportState = UiState.Loading
            repository.getReports(selectedKind.key, filter)
                .onSuccess { reportState = UiState.Success(it) }
                .onFailure { reportState = UiState.Error(it.message ?: "Gagal memuat laporan") }
        }
    }
}
