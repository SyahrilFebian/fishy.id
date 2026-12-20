package com.example.fishid.di

import android.content.Context
import com.example.fishid.data.local.OfflineDatabase
import com.example.fishid.data.local.TokenManager
import com.example.fishid.data.remote.ApiService
import com.example.fishid.data.remote.RetrofitClient
import com.example.fishid.data.repository.AuthRepository
import com.example.fishid.data.repository.NilaRepository
import com.example.fishid.data.sync.ConnectivityMonitor
import com.example.fishid.data.sync.FishIdSyncScheduler
import com.example.fishid.data.sync.SyncManager

/**
 * Kontainer dependensi tunggal tingkat aplikasi agar UI dan WorkManager berbagi
 * SyncManager, ConnectivityMonitor, OfflineDatabase, dan RetrofitClient yang sama.
 */
class FishIdAppContainer(context: Context) {
    private val appContext = context.applicationContext

    val tokenManager: TokenManager = TokenManager(appContext)
    val offlineDb: OfflineDatabase = OfflineDatabase(appContext)
    val connectivityMonitor: ConnectivityMonitor = ConnectivityMonitor(appContext)

    val apiService: ApiService = RetrofitClient.create(
        tokenProvider = { tokenManager.getToken() },
        baseUrlProvider = { tokenManager.getBaseUrl() },
        candidateBaseUrlsProvider = { tokenManager.getCandidateBaseUrls() },
        onWorkingBaseUrlFound = { workingUrl -> tokenManager.rememberWorkingBaseUrl(workingUrl) }
    )

    val imageFetcher: suspend (String) -> Result<ByteArray> =
        RetrofitClient.createAuthenticatedImageFetcher(
            tokenProvider = { tokenManager.getToken() },
            baseUrlProvider = { tokenManager.getBaseUrl() },
            candidateBaseUrlsProvider = { tokenManager.getCandidateBaseUrls() },
            onWorkingBaseUrlFound = { workingUrl -> tokenManager.rememberWorkingBaseUrl(workingUrl) }
        )

    val syncScheduler: FishIdSyncScheduler = FishIdSyncScheduler(appContext)

    val syncManager: SyncManager = SyncManager(
        api = apiService,
        offlineDb = offlineDb,
        tokenManager = tokenManager,
        connectivityMonitor = connectivityMonitor
    ).apply {
        onPendingQueueDetected = {
            syncScheduler.scheduleImmediateOfflineCatchup()
        }
    }

    val authRepository: AuthRepository = AuthRepository(
        api = apiService,
        tokenManager = tokenManager,
        imageFetcher = imageFetcher,
        connectivityChecker = connectivityMonitor
    )

    val nilaRepository: NilaRepository = NilaRepository(
        api = apiService,
        offlineDb = offlineDb,
        tokenManager = tokenManager,
        connectivityMonitor = connectivityMonitor,
        syncManager = syncManager
    )

    @Volatile
    private var periodicSyncScheduled = false

    init {
        if (tokenManager.isLoggedIn()) {
            ensurePeriodicSyncScheduled()
        }
    }

    private fun ensurePeriodicSyncScheduled() {
        if (!periodicSyncScheduled) {
            periodicSyncScheduled = true
            syncScheduler.schedulePeriodicSync()
        }
    }

    fun onSessionStarted() {
        ensurePeriodicSyncScheduled()
        syncManager.triggerStartupSyncIfNeeded()
    }

    fun onSessionEnded() {
        periodicSyncScheduled = false
        syncScheduler.cancelAllSyncWork()
    }
}
