package com.example.fishid.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.fishid.data.model.CycleDto
import com.example.fishid.data.model.LocationDto
import com.example.fishid.data.model.PondDto
import com.example.fishid.data.repository.QueryFilter
import com.example.fishid.ui.theme.NilaBlueContainer
import com.example.fishid.ui.theme.NilaBluePrimary
import com.example.fishid.ui.theme.NilaOnBlueContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScopeFilterBar(
    filter: QueryFilter,
    locations: List<LocationDto>,
    ponds: List<PondDto>,
    cycles: List<CycleDto>,
    onFilterChange: (QueryFilter) -> Unit,
    showSearch: Boolean = false,
    searchPlaceholder: String = "Cari data...",
    showCategoryFilter: Boolean = false,
    showDateRange: Boolean = false
) {
    var expandedFilters by remember { mutableStateOf(false) }

    val filteredPonds = remember(ponds, filter.locationId) {
        if (filter.locationId == null) ponds else ponds.filter { it.locationId == filter.locationId }
    }
    val filteredCycles = remember(cycles, filter.locationId, filter.pondId) {
        cycles.filter { c ->
            (filter.locationId == null || c.locationId == filter.locationId) &&
                (filter.pondId == null || c.pondId == filter.pondId)
        }
    }

    val hasActiveFilter = filter.locationId != null || filter.pondId != null || filter.cycleId != null ||
        filter.category != null || !filter.startDate.isNullOrBlank() || !filter.endDate.isNullOrBlank()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showSearch) {
            OutlinedTextField(
                value = filter.search.orEmpty(),
                onValueChange = { onFilterChange(filter.copy(search = it)) },
                placeholder = { Text(searchPlaceholder) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = NilaBluePrimary) },
                trailingIcon = {
                    if (!filter.search.isNullOrEmpty()) {
                        IconButton(onClick = { onFilterChange(filter.copy(search = "")) }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Bersihkan")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = NilaBluePrimary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = expandedFilters || hasActiveFilter,
                onClick = { expandedFilters = !expandedFilters },
                leadingIcon = {
                    Icon(Icons.Rounded.FilterList, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text(if (expandedFilters) "Tutup Filter" else "Filter Lokasi / Kolam") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = NilaBlueContainer,
                    selectedLabelColor = NilaOnBlueContainer,
                    selectedLeadingIconColor = NilaBluePrimary
                )
            )

            if (hasActiveFilter) {
                AssistChip(
                    onClick = {
                        onFilterChange(QueryFilter(search = filter.search))
                    },
                    label = { Text("Reset Filter") }
                )
            }
        }

        if (expandedFilters) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SimpleDropdownSelector(
                        label = "Lokasi Budidaya",
                        selectedText = locations.find { it.id == filter.locationId }?.name ?: "Semua Lokasi",
                        options = listOf(null to "Semua Lokasi") + locations.map { it.id to it.name },
                        onSelect = { locId ->
                            onFilterChange(filter.copy(locationId = locId, pondId = null, cycleId = null))
                        }
                    )

                    SimpleDropdownSelector(
                        label = "Kolam",
                        selectedText = filteredPonds.find { it.id == filter.pondId }?.let { "${it.code} - ${it.name}" }
                            ?: "Semua Kolam",
                        options = listOf(null to "Semua Kolam") + filteredPonds.map { it.id to "${it.code} - ${it.name}" },
                        onSelect = { pId ->
                            onFilterChange(filter.copy(pondId = pId, cycleId = null))
                        }
                    )

                    SimpleDropdownSelector(
                        label = "Siklus Budidaya",
                        selectedText = filteredCycles.find { it.id == filter.cycleId }?.let { "${it.cycleCode} (${it.name})" }
                            ?: "Semua Siklus",
                        options = listOf(null to "Semua Siklus") + filteredCycles.map { it.id to "${it.cycleCode} (${it.name})" },
                        onSelect = { cId ->
                            onFilterChange(filter.copy(cycleId = cId))
                        }
                    )

                    if (showCategoryFilter) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = filter.category == null,
                                onClick = { onFilterChange(filter.copy(category = null)) },
                                label = { Text("Semua Kategori") }
                            )
                            ALL_COST_CATEGORIES.forEach { cat ->
                                FilterChip(
                                    selected = filter.category == cat,
                                    onClick = { onFilterChange(filter.copy(category = cat)) },
                                    label = { Text(costCategoryLabel(cat)) }
                                )
                            }
                        }
                    }

                    if (showDateRange) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = filter.startDate.orEmpty(),
                                onValueChange = { onFilterChange(filter.copy(startDate = it)) },
                                label = { Text("Dari (YYYY-MM-DD)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = filter.endDate.orEmpty(),
                                onValueChange = { onFilterChange(filter.copy(endDate = it)) },
                                label = { Text("Sampai (YYYY-MM-DD)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SimpleDropdownSelector(
    label: String,
    selectedText: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selectedText,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        onSelect(value)
                        expanded = false
                    }
                )
            }
        }
    }
}
