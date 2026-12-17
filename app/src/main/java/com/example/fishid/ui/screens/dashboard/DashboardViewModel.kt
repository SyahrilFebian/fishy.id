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
import com.example.fishid.data.repository.NilaRepository
import com.example.fishid.data.repository.QueryFilter
import com.example.fishid.ui.state.UiState
import kotlinx.coroutines.launch

class DashboardViewModel(private val repository: NilaRepository) : ViewModel() {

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

    init {
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch {
            repository.getLocations().onSuccess { locations = it }
            repository.getPonds().onSuccess { ponds = it }
            repository.getCycles().onSuccess { cycles = it }
            loadSummary()
        }
    }

    fun updateFilter(newFilter: QueryFilter) {
        filter = newFilter
        loadSummary()
    }

    fun loadSummary() {
        viewModelScope.launch {
            summaryState = UiState.Loading
            repository.getFeedings(filter)
                .onSuccess { recentFeedings = it.take(3) }
            repository.getDashboardSummary(filter)
                .onSuccess { summaryState = UiState.Success(it) }
                .onFailure { summaryState = UiState.Error(it.message ?: "Gagal memuat ringkasan") }
        }
    }
}
