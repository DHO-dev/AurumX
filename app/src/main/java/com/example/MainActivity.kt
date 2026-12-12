package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.ui.AurumXApp
import com.example.ui.XauViewModel
import com.example.ui.theme.AurumXTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val viewModel: XauViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            AurumXTheme(darkTheme = uiState.settings.darkTheme) {
                AurumXApp(
                    viewModel = viewModel,
                    uiState = uiState
                )
            }
        }
    }
}
