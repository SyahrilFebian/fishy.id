package com.example.fishid

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.fishid.ui.navigation.AppNavGraph
import com.example.fishid.ui.theme.FishIdTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as FishIdApplication).container

        setContent {
            FishIdTheme {
                AppNavGraph(
                    tokenManager = container.tokenManager,
                    authRepository = container.authRepository,
                    nilaRepository = container.nilaRepository,
                    onSessionStarted = { container.onSessionStarted() },
                    onSessionEnded = { container.onSessionEnded() }
                )
            }
        }
    }
}
