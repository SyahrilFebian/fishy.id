package com.example.fishid.ui.navigation

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.fishid.data.local.OfflineQueueEntry
import com.example.fishid.data.local.TokenManager
import com.example.fishid.data.model.SubscriptionSummaryDto
import com.example.fishid.data.repository.AuthRepository
import com.example.fishid.data.repository.NilaRepository
import com.example.fishid.data.sync.SyncStatusUi
import com.example.fishid.ui.components.ConflictResolutionDialog
import com.example.fishid.ui.components.SyncStatusBanner
import com.example.fishid.ui.screens.auth.AuthScreen
import com.example.fishid.ui.screens.auth.AuthViewModel
import com.example.fishid.ui.screens.chatbot.ChatbotScreen
import com.example.fishid.ui.screens.chatbot.ChatbotViewModel
import com.example.fishid.ui.screens.cost.CostViewModel
import com.example.fishid.ui.screens.dashboard.DashboardQuickAction
import com.example.fishid.ui.screens.dashboard.DashboardScreen
import com.example.fishid.ui.screens.dashboard.DashboardViewModel
import com.example.fishid.ui.screens.developer.DeveloperScreen
import com.example.fishid.ui.screens.farm.FarmManagementScreen
import com.example.fishid.ui.screens.farm.FarmMutationKind
import com.example.fishid.ui.screens.farm.FarmSubTab
import com.example.fishid.ui.screens.farm.FarmViewModel
import com.example.fishid.ui.screens.notes.CatatanScreen
import com.example.fishid.ui.screens.notes.CatatanSubTab
import com.example.fishid.ui.screens.operations.HarvestMutationEffect
import com.example.fishid.ui.screens.operations.OperationsViewModel
import com.example.fishid.ui.screens.operations.OpsSubTab
import com.example.fishid.ui.screens.profile.EditProfileScreen
import com.example.fishid.ui.screens.profile.ProfileScreen
import com.example.fishid.ui.screens.profile.ProfileViewModel
import com.example.fishid.ui.screens.report.ReportScreen
import com.example.fishid.ui.screens.report.ReportViewModel
import com.example.fishid.ui.screens.splash.SplashScreen
import com.example.fishid.ui.screens.subscription.SubscriptionScreen
import com.example.fishid.ui.screens.subscription.SubscriptionViewModel
import com.example.fishid.ui.theme.NilaBlueContainer
import com.example.fishid.ui.theme.NilaBluePrimary
import com.example.fishid.ui.theme.NilaGreenContainer
import com.example.fishid.ui.theme.NilaGreenSecondary
import com.example.fishid.ui.theme.NilaOutline
import kotlinx.coroutines.launch

private object Routes {
    const val SPLASH = "splash"
    const val AUTH = "auth"
    const val MAIN = "main"
    const val CHATBOT = "chatbot"
    const val SUBSCRIPTION = "subscription"
    const val PROFILE = "profile"
    const val EDIT_PROFILE = "edit_profile"
    const val DEVELOPER = "developer"
}

private enum class MainTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Beranda", Icons.Rounded.Home),
    FARM("Kolam", Icons.Rounded.Water),
    NOTES("Catatan", Icons.Rounded.EditNote),
    REPORTS("Laporan", Icons.Rounded.Assessment)
}

private data class MenuHistoryEntry(
    val tab: MainTab,
    val farmSubTab: FarmSubTab,
    val catatanSubTab: CatatanSubTab
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavGraph(
    tokenManager: TokenManager,
    authRepository: AuthRepository,
    nilaRepository: NilaRepository,
    onSessionStarted: () -> Unit = {},
    onSessionEnded: () -> Unit = {}
) {
    val navController = rememberNavController()
    val coroutineScope = rememberCoroutineScope()

    var sessionNonce by remember { mutableIntStateOf(if (tokenManager.isLoggedIn()) 1 else 0) }
    val activeProfileVm = remember(sessionNonce) {
        if (sessionNonce > 0) ProfileViewModel(authRepository, tokenManager) else null
    }
    var activeSubscription by remember(sessionNonce) {
        mutableStateOf<SubscriptionSummaryDto?>(tokenManager.getCachedSubscription())
    }
    var externalRecordNonce by remember(sessionNonce) { mutableIntStateOf(0) }

    fun performLogout() {
        coroutineScope.launch {
            authRepository.logout()
            activeSubscription = null
            onSessionEnded()
            navController.navigate(Routes.AUTH) {
                popUpTo(navController.graph.id) { inclusive = true }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.SPLASH,
        enterTransition = {
            slideInHorizontally(
                initialOffsetX = { fullWidth -> fullWidth / 4 },
                animationSpec = tween(260)
            ) + fadeIn(animationSpec = tween(260))
        },
        exitTransition = {
            slideOutHorizontally(
                targetOffsetX = { fullWidth -> -fullWidth / 6 },
                animationSpec = tween(220)
            ) + fadeOut(animationSpec = tween(220))
        },
        popEnterTransition = {
            slideInHorizontally(
                initialOffsetX = { fullWidth -> -fullWidth / 4 },
                animationSpec = tween(260)
            ) + fadeIn(animationSpec = tween(260))
        },
        popExitTransition = {
            slideOutHorizontally(
                targetOffsetX = { fullWidth -> fullWidth / 4 },
                animationSpec = tween(220)
            ) + fadeOut(animationSpec = tween(220))
        }
    ) {
        composable(
            route = Routes.SPLASH,
            enterTransition = { fadeIn(animationSpec = tween(150)) },
            exitTransition = { fadeOut(animationSpec = tween(220)) }
        ) {
            SplashScreen(
                isLoggedIn = tokenManager.isLoggedIn(),
                onNavigateNext = { loggedIn ->
                    val target = if (loggedIn) Routes.MAIN else Routes.AUTH
                    navController.navigate(target) {
                        popUpTo(Routes.SPLASH) { inclusive = true }
                    }
                }
            )
        }

        composable(
            route = Routes.AUTH,
            enterTransition = { fadeIn(animationSpec = tween(240)) },
            exitTransition = { fadeOut(animationSpec = tween(220)) }
        ) {
            val authViewModel = remember { AuthViewModel(authRepository) }
            AuthScreen(
                viewModel = authViewModel,
                currentBaseUrl = tokenManager.getBaseUrl(),
                onSaveBaseUrl = { tokenManager.saveBaseUrl(it) },
                isEmulator = tokenManager.isEmulatorDevice(),
                onResetBaseUrl = {
                    tokenManager.resetBaseUrlToAuto()
                    tokenManager.getBaseUrl()
                },
                onAuthenticated = {
                    sessionNonce += 1
                    onSessionStarted()
                    navController.navigate(Routes.MAIN) {
                        popUpTo(Routes.AUTH) { inclusive = true }
                    }
                }
            )
        }

        composable(
            route = Routes.MAIN,
            enterTransition = { fadeIn(animationSpec = tween(240)) }
        ) {
            val context = LocalContext.current
            val profileVm = activeProfileVm ?: remember { ProfileViewModel(authRepository, tokenManager) }
            val dashboardVm = remember { DashboardViewModel(nilaRepository) }
            val farmVm = remember { FarmViewModel(nilaRepository, autoLoad = false) }
            val costVm = remember { CostViewModel(nilaRepository, autoLoad = false) }
            val opsVm = remember { OperationsViewModel(nilaRepository, autoLoad = false) }
            val reportVm = remember { ReportViewModel(nilaRepository, autoLoad = false) }

            val syncStatus by nilaRepository.syncManager.syncState.collectAsState()

            var currentTab by remember { mutableStateOf(MainTab.DASHBOARD) }
            var farmSubTab by remember { mutableStateOf(FarmSubTab.PONDS) }
            var catatanSubTab by remember { mutableStateOf(CatatanSubTab.COSTS) }
            var subscriptionDirty by remember { mutableStateOf(false) }
            var lastAppliedExternalNonce by remember { mutableIntStateOf(externalRecordNonce) }

            val currentTabState = rememberUpdatedState(currentTab)
            val farmSubTabState = rememberUpdatedState(farmSubTab)
            val catatanSubTabState = rememberUpdatedState(catatanSubTab)

            fun markAllTabsDirty() {
                dashboardVm.markDirty(includeSupporting = true)
                farmVm.markDirty(fullRefresh = true)
                costVm.markDirty(includeSupporting = true)
                opsVm.markDirty(feedings = true, harvests = true, supporting = true)
                reportVm.markDirty(includeSupporting = true)
                subscriptionDirty = true
            }

            fun refreshCurrentVisibleTab(includeSubscription: Boolean = false, silent: Boolean = false) {
                when (currentTabState.value) {
                    MainTab.DASHBOARD -> dashboardVm.refreshIfStale(silent = silent)
                    MainTab.FARM -> farmVm.refreshIfNeeded(farmSubTabState.value, silent = silent)
                    MainTab.NOTES -> when (catatanSubTabState.value) {
                        CatatanSubTab.COSTS -> costVm.refreshIfDirty(silent = silent)
                        CatatanSubTab.FEEDING -> opsVm.refreshIfDirty(OpsSubTab.FEEDING, silent = silent)
                        CatatanSubTab.HARVEST -> opsVm.refreshIfDirty(OpsSubTab.HARVEST, silent = silent)
                    }
                    MainTab.REPORTS -> reportVm.refreshIfNeeded(silent = silent)
                }
                if (includeSubscription) {
                    subscriptionDirty = false
                    coroutineScope.launch {
                        nilaRepository.getSubscriptionOverview().onSuccess { activeSubscription = it.subscription }
                    }
                }
            }

            LaunchedEffect(externalRecordNonce) {
                if (externalRecordNonce > lastAppliedExternalNonce) {
                    lastAppliedExternalNonce = externalRecordNonce
                    markAllTabsDirty()
                    refreshCurrentVisibleTab()
                }
            }

            LaunchedEffect(currentTab) {
                if (subscriptionDirty && (currentTab == MainTab.DASHBOARD || currentTab == MainTab.FARM)) {
                    subscriptionDirty = false
                    nilaRepository.getSubscriptionOverview().onSuccess { activeSubscription = it.subscription }
                }
            }

            var lastHandledSyncSeq by remember { mutableLongStateOf(nilaRepository.syncManager.syncCompletedSeq.value) }
            LaunchedEffect(nilaRepository.syncManager) {
                nilaRepository.syncManager.syncCompletedSeq.collect { seq ->
                    if (seq > lastHandledSyncSeq) {
                        lastHandledSyncSeq = seq
                        val subWasDirty = subscriptionDirty
                        markAllTabsDirty()
                        subscriptionDirty = subWasDirty
                        profileVm.markDirty()
                        refreshCurrentVisibleTab(includeSubscription = subWasDirty)
                        if (!profileVm.profileError.isNullOrBlank()) {
                            profileVm.refreshIfStale()
                        }
                    }
                }
            }

            LaunchedEffect(Unit) {
                profileVm.onProfileUpdated = { updatedUser ->
                    updatedUser.subscription?.let { activeSubscription = it }
                }
                farmVm.onFarmMutation = { kind ->
                    costVm.updateSupportingData(farmVm.locations, farmVm.ponds, farmVm.cycles)
                    opsVm.updateSupportingData(farmVm.locations, farmVm.ponds, farmVm.cycles)
                    reportVm.updateSupportingData(farmVm.locations, farmVm.ponds, farmVm.cycles)
                    dashboardVm.markDirty(includeSupporting = true)
                    reportVm.markDirty(includeSupporting = true)
                    costVm.markDirty(includeSupporting = false)
                    opsVm.markDirty(feedings = true, harvests = true, supporting = false)
                    if (kind == FarmMutationKind.POND) {
                        subscriptionDirty = true
                        if (farmVm.filterLocationId == null && farmVm.searchQuery.isBlank()) {
                            activeSubscription = activeSubscription?.copy(pondsUsed = farmVm.ponds.size)
                        }
                    }
                }
                costVm.onDataChanged = {
                    dashboardVm.markDirty(includeSupporting = false)
                    reportVm.markDirty(includeSupporting = false)
                    farmVm.markComparisonsDirty()
                }
                opsVm.onDataChanged = {
                    dashboardVm.markDirty(includeSupporting = false)
                    reportVm.markDirty(includeSupporting = false)
                    farmVm.markComparisonsDirty()
                }
                opsVm.onHarvestMutation = { effect ->
                    when (effect) {
                        is HarvestMutationEffect.Saved -> {
                            val h = effect.harvest
                            if (!effect.isEdit) {
                                farmVm.applyExternalHarvestChange(
                                    cycleId = h.cycleId,
                                    pondId = h.pondId,
                                    cycleStatus = h.cycleStatus ?: "dipanen",
                                    pondStatus = h.pondStatus ?: "kosong",
                                    endDate = h.harvestDate,
                                    activeCycleCode = null
                                )
                            } else {
                                farmVm.markDirty(fullRefresh = false)
                            }
                        }
                        is HarvestMutationEffect.Deleted -> {
                            val h = effect.harvest
                            if (h != null) {
                                farmVm.applyExternalHarvestChange(
                                    cycleId = h.cycleId,
                                    pondId = h.pondId,
                                    cycleStatus = "aktif",
                                    pondStatus = "aktif",
                                    endDate = null,
                                    activeCycleCode = h.cycleCode
                                )
                            } else {
                                farmVm.markDirty(fullRefresh = true)
                            }
                        }
                    }
                    farmVm.markComparisonsDirty()
                    costVm.updateSupportingData(farmVm.locations, farmVm.ponds, farmVm.cycles)
                    dashboardVm.markDirty(includeSupporting = true)
                    reportVm.markDirty(includeSupporting = true)
                }
                onSessionStarted()
                nilaRepository.getSubscriptionOverview().onSuccess { activeSubscription = it.subscription }
                nilaRepository.syncManager.triggerStartupSyncIfNeeded()
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            var hasBackgrounded by remember { mutableStateOf(false) }
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> {
                            hasBackgrounded = true
                        }
                        Lifecycle.Event.ON_RESUME -> {
                            if (hasBackgrounded) {
                                hasBackgrounded = false
                                nilaRepository.syncManager.onAppForegrounded()
                                refreshCurrentVisibleTab(includeSubscription = subscriptionDirty)
                                profileVm.refreshIfStale(maxAgeMs = 30_000L)
                            }
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val menuBackStack = remember { mutableStateListOf<MenuHistoryEntry>() }
            var lastBackPressTime by remember { mutableLongStateOf(0L) }

            var openAddCostTrigger by remember { mutableIntStateOf(0) }
            var openAddOpsTrigger by remember { mutableIntStateOf(0) }
            var showQuickAddSheet by remember { mutableStateOf(false) }
            var showGlobalConflictDialog by remember { mutableStateOf(false) }

            fun navigateToMenu(
                targetTab: MainTab = currentTab,
                targetFarmSubTab: FarmSubTab = farmSubTab,
                targetCatatanSubTab: CatatanSubTab = catatanSubTab
            ) {
                val currentEntry = MenuHistoryEntry(currentTab, farmSubTab, catatanSubTab)
                val nextEntry = MenuHistoryEntry(targetTab, targetFarmSubTab, targetCatatanSubTab)
                if (currentEntry != nextEntry) {
                    if (menuBackStack.lastOrNull() != currentEntry) {
                        menuBackStack.add(currentEntry)
                        if (menuBackStack.size > 30) {
                            menuBackStack.removeAt(0)
                        }
                    }
                    currentTab = targetTab
                    farmSubTab = targetFarmSubTab
                    catatanSubTab = targetCatatanSubTab
                }
            }

            fun navigateToQuickEntry(subTab: CatatanSubTab, openForm: Boolean = true) {
                navigateToMenu(targetTab = MainTab.NOTES, targetCatatanSubTab = subTab)
                if (openForm) {
                    when (subTab) {
                        CatatanSubTab.COSTS -> openAddCostTrigger += 1
                        CatatanSubTab.FEEDING, CatatanSubTab.HARVEST -> openAddOpsTrigger += 1
                    }
                }
            }

            BackHandler(enabled = true) {
                when {
                    showQuickAddSheet -> showQuickAddSheet = false
                    menuBackStack.isNotEmpty() -> {
                        val previous = menuBackStack.removeAt(menuBackStack.lastIndex)
                        currentTab = previous.tab
                        farmSubTab = previous.farmSubTab
                        catatanSubTab = previous.catatanSubTab
                    }
                    currentTab != MainTab.DASHBOARD -> {
                        currentTab = MainTab.DASHBOARD
                    }
                    else -> {
                        val now = System.currentTimeMillis()
                        if (now - lastBackPressTime <= 2000L) {
                            (context as? Activity)?.finish()
                        } else {
                            lastBackPressTime = now
                            Toast.makeText(
                                context,
                                "Tekan kembali sekali lagi untuk keluar",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 700.dp

                if (useNavRail) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            header = {
                                FloatingActionButton(
                                    onClick = { showQuickAddSheet = true },
                                    containerColor = NilaGreenSecondary,
                                    contentColor = Color.White,
                                    shape = CircleShape,
                                    modifier = Modifier.padding(top = 8.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Catat Cepat")
                                }
                            }
                        ) {
                            MainTab.entries.forEach { tab ->
                                NavigationRailItem(
                                    selected = currentTab == tab,
                                    onClick = { navigateToMenu(targetTab = tab) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = NilaBluePrimary,
                                        selectedTextColor = NilaBluePrimary,
                                        indicatorColor = NilaBlueContainer
                                    )
                                )
                            }
                            NavigationRailItem(
                                selected = false,
                                onClick = { navController.navigate(Routes.CHATBOT) },
                                icon = { Icon(Icons.Rounded.SmartToy, contentDescription = "Chatbot") },
                                label = { Text("Chatbot") }
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            MainTabContent(
                                tab = currentTab,
                                farmSubTab = farmSubTab,
                                onSelectFarmSubTab = { navigateToMenu(targetFarmSubTab = it) },
                                catatanSubTab = catatanSubTab,
                                onSelectCatatanSubTab = { navigateToMenu(targetCatatanSubTab = it) },
                                openAddCostTrigger = openAddCostTrigger,
                                openAddOpsTrigger = openAddOpsTrigger,
                                userName = profileVm.user.name.ifBlank { tokenManager.getUserName() },
                                userAvatarBytes = profileVm.avatarBytes,
                                currentBaseUrl = tokenManager.getBaseUrl(),
                                onSaveBaseUrl = { newUrl ->
                                    tokenManager.saveBaseUrl(newUrl)
                                    profileVm.onServerConfigChanged()
                                    markAllTabsDirty()
                                },
                                isEmulator = tokenManager.isEmulatorDevice(),
                                onResetBaseUrl = {
                                    tokenManager.resetBaseUrlToAuto()
                                    profileVm.onServerConfigChanged()
                                    markAllTabsDirty()
                                    tokenManager.getBaseUrl()
                                },
                                syncStatus = syncStatus,
                                subscription = activeSubscription,
                                onSyncNow = { nilaRepository.syncManager.triggerSyncAsync() },
                                onResolveConflict = { entry, useLocal ->
                                    coroutineScope.launch {
                                        nilaRepository.syncManager.resolveConflict(entry, useLocal)
                                    }
                                },
                                onShowConflictDialog = { showGlobalConflictDialog = true },
                                dashboardVm = dashboardVm,
                                farmVm = farmVm,
                                costVm = costVm,
                                opsVm = opsVm,
                                reportVm = reportVm,
                                onQuickAction = { action ->
                                    when (action) {
                                        DashboardQuickAction.FEEDING ->
                                            navigateToQuickEntry(CatatanSubTab.FEEDING, openForm = false)
                                        DashboardQuickAction.HARVEST_OR_SALE ->
                                            navigateToQuickEntry(CatatanSubTab.HARVEST, openForm = true)
                                    }
                                },
                                onOpenProfile = { navController.navigate(Routes.PROFILE) },
                                onOpenNotes = { navigateToMenu(targetTab = MainTab.NOTES) },
                                onOpenChatbot = { navController.navigate(Routes.CHATBOT) },
                                onOpenSubscription = { navController.navigate(Routes.SUBSCRIPTION) },
                                onLogout = { performLogout() }
                            )
                        }
                    }
                } else {
                    Scaffold(
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        bottomBar = {
                            NilaBottomBarWithCenterFab(
                                currentTab = currentTab,
                                onSelectTab = { navigateToMenu(targetTab = it) },
                                onQuickAddClick = { showQuickAddSheet = true }
                            )
                        }
                    ) { innerPadding ->
                        Box(modifier = Modifier.padding(innerPadding)) {
                            MainTabContent(
                                tab = currentTab,
                                farmSubTab = farmSubTab,
                                onSelectFarmSubTab = { navigateToMenu(targetFarmSubTab = it) },
                                catatanSubTab = catatanSubTab,
                                onSelectCatatanSubTab = { navigateToMenu(targetCatatanSubTab = it) },
                                openAddCostTrigger = openAddCostTrigger,
                                openAddOpsTrigger = openAddOpsTrigger,
                                userName = profileVm.user.name.ifBlank { tokenManager.getUserName() },
                                userAvatarBytes = profileVm.avatarBytes,
                                currentBaseUrl = tokenManager.getBaseUrl(),
                                onSaveBaseUrl = { newUrl ->
                                    tokenManager.saveBaseUrl(newUrl)
                                    profileVm.onServerConfigChanged()
                                    markAllTabsDirty()
                                },
                                isEmulator = tokenManager.isEmulatorDevice(),
                                onResetBaseUrl = {
                                    tokenManager.resetBaseUrlToAuto()
                                    profileVm.onServerConfigChanged()
                                    markAllTabsDirty()
                                    tokenManager.getBaseUrl()
                                },
                                syncStatus = syncStatus,
                                subscription = activeSubscription,
                                onSyncNow = { nilaRepository.syncManager.triggerSyncAsync() },
                                onResolveConflict = { entry, useLocal ->
                                    coroutineScope.launch {
                                        nilaRepository.syncManager.resolveConflict(entry, useLocal)
                                    }
                                },
                                onShowConflictDialog = { showGlobalConflictDialog = true },
                                dashboardVm = dashboardVm,
                                farmVm = farmVm,
                                costVm = costVm,
                                opsVm = opsVm,
                                reportVm = reportVm,
                                onQuickAction = { action ->
                                    when (action) {
                                        DashboardQuickAction.FEEDING ->
                                            navigateToQuickEntry(CatatanSubTab.FEEDING, openForm = false)
                                        DashboardQuickAction.HARVEST_OR_SALE ->
                                            navigateToQuickEntry(CatatanSubTab.HARVEST, openForm = true)
                                    }
                                },
                                onOpenProfile = { navController.navigate(Routes.PROFILE) },
                                onOpenNotes = { navigateToMenu(targetTab = MainTab.NOTES) },
                                onOpenChatbot = { navController.navigate(Routes.CHATBOT) },
                                onOpenSubscription = { navController.navigate(Routes.SUBSCRIPTION) },
                                onLogout = { performLogout() }
                            )
                        }
                    }
                }
            }

            if (showQuickAddSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showQuickAddSheet = false },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    QuickAddSheetContent(
                        onOpenChatbot = {
                            showQuickAddSheet = false
                            navController.navigate(Routes.CHATBOT)
                        },
                        onSelectEntry = { subTab ->
                            showQuickAddSheet = false
                            navigateToQuickEntry(subTab, openForm = true)
                        }
                    )
                }
            }

            if (showGlobalConflictDialog && syncStatus.conflicts.isNotEmpty()) {
                ConflictResolutionDialog(
                    conflicts = syncStatus.conflicts,
                    onResolve = { entry, useLocal ->
                        coroutineScope.launch {
                            nilaRepository.syncManager.resolveConflict(entry, useLocal)
                            showGlobalConflictDialog = false
                        }
                    },
                    onDismiss = { showGlobalConflictDialog = false }
                )
            }
        }

        composable(Routes.CHATBOT) {
            val chatbotVm = remember { ChatbotViewModel(nilaRepository) }
            ChatbotScreen(
                viewModel = chatbotVm,
                onBack = { navController.popBackStack() },
                onOpenSubscription = { navController.navigate(Routes.SUBSCRIPTION) },
                onRecordSaved = { externalRecordNonce += 1 }
            )
        }

        composable(Routes.SUBSCRIPTION) {
            val subVm = remember { SubscriptionViewModel(nilaRepository, authRepository, tokenManager) }
            val initialSubscription = remember { tokenManager.getCachedSubscription() }
            DisposableEffect(Unit) {
                onDispose {
                    val latestSubscription = tokenManager.getCachedSubscription()
                    if (latestSubscription != initialSubscription) {
                        activeSubscription = latestSubscription
                        activeProfileVm?.refreshFromCache()
                        externalRecordNonce += 1
                    }
                    nilaRepository.syncManager.retryIfPendingOrErrored()
                }
            }
            SubscriptionScreen(
                viewModel = subVm,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.PROFILE) {
            val profileVm = activeProfileVm ?: remember { ProfileViewModel(authRepository, tokenManager) }
            val profileSyncStatus by nilaRepository.syncManager.syncState.collectAsState()
            var showProfileConflictDialog by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                if (activeSubscription == null) {
                    nilaRepository.getSubscriptionOverview().onSuccess { activeSubscription = it.subscription }
                }
            }
            LaunchedEffect(profileVm.user.subscription) {
                profileVm.user.subscription?.let { activeSubscription = it }
            }
            ProfileScreen(
                viewModel = profileVm,
                subscription = profileVm.user.subscription ?: activeSubscription,
                syncStatus = profileSyncStatus,
                onSyncNow = { nilaRepository.syncManager.triggerSyncAsync() },
                onResolveConflicts = { showProfileConflictDialog = true },
                onBack = { navController.popBackStack() },
                onEditProfile = { navController.navigate(Routes.EDIT_PROFILE) },
                onOpenSubscription = { navController.navigate(Routes.SUBSCRIPTION) },
                onOpenDeveloper = { navController.navigate(Routes.DEVELOPER) },
                onLogout = { performLogout() }
            )
            if (showProfileConflictDialog && profileSyncStatus.conflicts.isNotEmpty()) {
                ConflictResolutionDialog(
                    conflicts = profileSyncStatus.conflicts,
                    onResolve = { entry, useLocal ->
                        coroutineScope.launch {
                            nilaRepository.syncManager.resolveConflict(entry, useLocal)
                            showProfileConflictDialog = false
                        }
                    },
                    onDismiss = { showProfileConflictDialog = false }
                )
            }
        }

        composable(Routes.EDIT_PROFILE) {
            val profileVm = activeProfileVm ?: remember { ProfileViewModel(authRepository, tokenManager) }
            DisposableEffect(Unit) {
                onDispose {
                    profileVm.clearSaveState()
                    profileVm.clearPhotoState()
                }
            }
            EditProfileScreen(
                viewModel = profileVm,
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable(Routes.DEVELOPER) {
            DeveloperScreen(
                onBack = { navController.popBackStack() }
            )
        }
    }
}

@Composable
private fun NilaBottomBarWithCenterFab(
    currentTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    onQuickAddClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 6.dp
    ) {
        Column {
            HorizontalDivider(thickness = 1.dp, color = NilaOutline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(66.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                BottomNavSlot(
                    tab = MainTab.DASHBOARD,
                    selected = currentTab == MainTab.DASHBOARD,
                    onClick = { onSelectTab(MainTab.DASHBOARD) },
                    modifier = Modifier.weight(1f)
                )
                BottomNavSlot(
                    tab = MainTab.FARM,
                    selected = currentTab == MainTab.FARM,
                    onClick = { onSelectTab(MainTab.FARM) },
                    modifier = Modifier.weight(1f)
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onQuickAddClick() }
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .shadow(elevation = 4.dp, shape = CircleShape)
                            .clip(CircleShape)
                            .background(NilaGreenSecondary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Catat Cepat",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Catat Cepat",
                        style = MaterialTheme.typography.labelSmall,
                        color = NilaGreenSecondary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                BottomNavSlot(
                    tab = MainTab.NOTES,
                    selected = currentTab == MainTab.NOTES,
                    onClick = { onSelectTab(MainTab.NOTES) },
                    modifier = Modifier.weight(1f)
                )
                BottomNavSlot(
                    tab = MainTab.REPORTS,
                    selected = currentTab == MainTab.REPORTS,
                    onClick = { onSelectTab(MainTab.REPORTS) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun BottomNavSlot(
    tab: MainTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (selected) NilaBluePrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = tab.label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private data class QuickSheetOption(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val subTab: CatatanSubTab
)

@Composable
private fun QuickAddSheetContent(
    onOpenChatbot: () -> Unit,
    onSelectEntry: (CatatanSubTab) -> Unit
) {
    val options = listOf(
        QuickSheetOption(
            title = "Catat Pakan Harian",
            subtitle = "Jenis pakan, berat (kg), biaya & jam pemberian",
            icon = Icons.Rounded.Restaurant,
            accent = NilaBluePrimary,
            subTab = CatatanSubTab.FEEDING
        ),
        QuickSheetOption(
            title = "Catat Biaya Produksi",
            subtitle = "Benih, pakan, obat & pengeluaran lain",
            icon = Icons.Rounded.AccountBalanceWallet,
            accent = NilaBluePrimary,
            subTab = CatatanSubTab.COSTS
        ),
        QuickSheetOption(
            title = "Catat Hasil Panen",
            subtitle = "Panen total: bobot panen (kg), jumlah ikan & harga per kg",
            icon = Icons.Rounded.SetMeal,
            accent = NilaGreenSecondary,
            subTab = CatatanSubTab.HARVEST
        )
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Catat Cepat Budidaya",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Catat lewat Chatbot otomatis atau pilih formulir pencatatan manual (mendukung Mode Offline)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Highlighted Chatbot option
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = NilaBlueContainer.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, NilaBluePrimary.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { onOpenChatbot() }
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(NilaBluePrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.SmartToy, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Catat Otomatis via Chatbot", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Contoh: \"Pakan 10 kg, Rp100.000, kolam B\"", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = NilaBluePrimary)
            }
        }

        options.forEach { item ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, NilaOutline),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelectEntry(item.subTab) }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (item.accent == NilaGreenSecondary) NilaGreenContainer
                                else item.accent.copy(alpha = 0.12f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = item.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun MainTabContent(
    tab: MainTab,
    farmSubTab: FarmSubTab,
    onSelectFarmSubTab: (FarmSubTab) -> Unit,
    catatanSubTab: CatatanSubTab,
    onSelectCatatanSubTab: (CatatanSubTab) -> Unit,
    openAddCostTrigger: Int,
    openAddOpsTrigger: Int,
    userName: String,
    userAvatarBytes: ByteArray?,
    currentBaseUrl: String,
    onSaveBaseUrl: (String) -> Unit,
    isEmulator: Boolean = false,
    onResetBaseUrl: (() -> String)? = null,
    syncStatus: SyncStatusUi,
    subscription: SubscriptionSummaryDto?,
    onSyncNow: () -> Unit,
    onResolveConflict: (OfflineQueueEntry, Boolean) -> Unit,
    onShowConflictDialog: () -> Unit,
    dashboardVm: DashboardViewModel,
    farmVm: FarmViewModel,
    costVm: CostViewModel,
    opsVm: OperationsViewModel,
    reportVm: ReportViewModel,
    onQuickAction: (DashboardQuickAction) -> Unit,
    onOpenProfile: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenChatbot: () -> Unit,
    onOpenSubscription: () -> Unit,
    onLogout: () -> Unit
) {
    when (tab) {
        MainTab.DASHBOARD -> DashboardScreen(
            userName = userName,
            userAvatarBytes = userAvatarBytes,
            currentBaseUrl = currentBaseUrl,
            onSaveBaseUrl = onSaveBaseUrl,
            isEmulator = isEmulator,
            onResetBaseUrl = onResetBaseUrl,
            viewModel = dashboardVm,
            syncStatus = syncStatus,
            subscription = subscription,
            onSyncNow = onSyncNow,
            onResolveConflict = onResolveConflict,
            onQuickAction = onQuickAction,
            onOpenProfile = onOpenProfile,
            onOpenNotes = onOpenNotes,
            onOpenChatbot = onOpenChatbot,
            onOpenSubscription = onOpenSubscription,
            onLogout = onLogout
        )
        MainTab.FARM -> FarmManagementScreen(
            viewModel = farmVm,
            subTab = farmSubTab,
            onSelectSubTab = onSelectFarmSubTab,
            subscription = subscription,
            syncStatus = syncStatus,
            onSyncNow = onSyncNow,
            onResolveConflicts = onShowConflictDialog,
            onOpenSubscription = onOpenSubscription
        )
        MainTab.NOTES -> CatatanScreen(
            selectedTab = catatanSubTab,
            onSelectTab = onSelectCatatanSubTab,
            openAddCostTrigger = openAddCostTrigger,
            openAddOpsTrigger = openAddOpsTrigger,
            costViewModel = costVm,
            opsViewModel = opsVm,
            syncStatus = syncStatus,
            onSyncNow = onSyncNow,
            onResolveConflicts = onShowConflictDialog,
            onHarvestChanged = {}
        )
        MainTab.REPORTS -> ReportScreen(
            viewModel = reportVm,
            isOnline = syncStatus.isOnline,
            syncStatus = syncStatus,
            onSyncNow = onSyncNow,
            onResolveConflicts = onShowConflictDialog,
            onOpenSubscription = onOpenSubscription
        )
    }
}
