package com.example.fishid.ui.screens.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.fishid.ui.components.NilaCleanHeader
import com.example.fishid.ui.screens.cost.CostScreen
import com.example.fishid.ui.screens.cost.CostViewModel
import com.example.fishid.ui.screens.operations.OperationsScreen
import com.example.fishid.ui.screens.operations.OperationsViewModel
import com.example.fishid.ui.screens.operations.OpsSubTab
import com.example.fishid.ui.theme.NilaBlueContainer
import com.example.fishid.ui.theme.NilaBluePrimary
import com.example.fishid.ui.theme.NilaGreenSecondary
import com.example.fishid.ui.theme.NilaOnBlueContainer
import com.example.fishid.ui.theme.NilaOutline

enum class CatatanSubTab(val label: String) {
    COSTS("Biaya"),
    FEEDING("Pakan"),
    HARVEST("Panen")
}

@Composable
fun CatatanScreen(
    selectedTab: CatatanSubTab,
    onSelectTab: (CatatanSubTab) -> Unit,
    openAddCostTrigger: Int,
    openAddOpsTrigger: Int,
    costViewModel: CostViewModel,
    opsViewModel: OperationsViewModel,
    onHarvestChanged: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        NilaCleanHeader(
            title = "Catatan & Biaya",
            subtitle = "Biaya produksi, pakan & hasil panen",
            icon = Icons.Rounded.EditNote,
            accentColor = NilaGreenSecondary,
            trailing = {
                IconButton(
                    onClick = {
                        when (selectedTab) {
                            CatatanSubTab.COSTS -> costViewModel.refresh()
                            CatatanSubTab.FEEDING, CatatanSubTab.HARVEST -> opsViewModel.refreshAll()
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Muat ulang",
                        tint = NilaBluePrimary
                    )
                }
            }
        )

        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CatatanSubTab.entries.forEach { tab ->
                        FilterChip(
                            selected = selectedTab == tab,
                            onClick = { onSelectTab(tab) },
                            label = { Text(tab.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NilaBlueContainer,
                                selectedLabelColor = NilaOnBlueContainer
                            )
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = NilaOutline)
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            when (selectedTab) {
                CatatanSubTab.COSTS -> CostScreen(
                    viewModel = costViewModel,
                    showHeader = false,
                    openAddTrigger = openAddCostTrigger
                )
                CatatanSubTab.FEEDING, CatatanSubTab.HARVEST -> {
                    val opsTab = if (selectedTab == CatatanSubTab.FEEDING) OpsSubTab.FEEDING else OpsSubTab.HARVEST
                    OperationsScreen(
                        viewModel = opsViewModel,
                        initialSubTab = opsTab,
                        showHeader = false,
                        showSubTabBar = false,
                        openAddTrigger = openAddOpsTrigger,
                        onHarvestChanged = onHarvestChanged
                    )
                }
            }
        }
    }
}
