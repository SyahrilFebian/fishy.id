package com.example.fishid

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.fishid.data.local.OfflineDatabase
import com.example.fishid.data.local.TokenManager
import com.example.fishid.data.remote.RetrofitClient
import com.example.fishid.data.repository.AuthRepository
import com.example.fishid.data.repository.NilaRepository
import com.example.fishid.data.sync.ConnectivityMonitor
import com.example.fishid.data.sync.SyncManager
import com.example.fishid.ui.navigation.AppNavGraph
import com.example.fishid.ui.theme.FishIdTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val tokenManager = TokenManager(applicationContext)
        val offlineDb = OfflineDatabase(applicationContext)
        val connectivityMonitor = ConnectivityMonitor(applicationContext)
        val apiService = RetrofitClient.create(
            tokenProvider = { tokenManager.getToken() },
            baseUrlProvider = { tokenManager.getBaseUrl() },
            candidateBaseUrlsProvider = { tokenManager.getCandidateBaseUrls() },
            onWorkingBaseUrlFound = { workingUrl -> tokenManager.rememberWorkingBaseUrl(workingUrl) }
        )
        val imageFetcher = RetrofitClient.createAuthenticatedImageFetcher(
            tokenProvider = { tokenManager.getToken() },
            baseUrlProvider = { tokenManager.getBaseUrl() },
            candidateBaseUrlsProvider = { tokenManager.getCandidateBaseUrls() },
            onWorkingBaseUrlFound = { workingUrl -> tokenManager.rememberWorkingBaseUrl(workingUrl) }
        )
        val syncManager = SyncManager(apiService, offlineDb, tokenManager, connectivityMonitor)
        val authRepository = AuthRepository(apiService, tokenManager, imageFetcher)
        val nilaRepository =
            NilaRepository(apiService, offlineDb, tokenManager, connectivityMonitor, syncManager)

        setContent {
            FishIdTheme {
                AppNavGraph(
                    tokenManager = tokenManager,
                    authRepository = authRepository,
                    nilaRepository = nilaRepository
                )
            }
        }

    }
}
