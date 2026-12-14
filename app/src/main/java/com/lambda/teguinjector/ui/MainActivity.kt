package com.lambda.teguinjector.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.ComposeMaterial3Flags
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lambda.teguinjector.ui.navigation.AppNavHost
import com.lambda.teguinjector.ui.theme.AppTheme
import com.lambda.teguinjector.ui.util.LocalDateStyle
import com.lambda.teguinjector.ui.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels { MainViewModel.Factory }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        window.isNavigationBarContrastEnforced = false
        ComposeMaterial3Flags.isCheckboxStylingFixEnabled = true
        setContent {
            val useSystemFont by viewModel.useSystemFont.collectAsStateWithLifecycle()
            AppTheme(useSystemFont = useSystemFont) {
                val dateStyle by viewModel.dateStyle.collectAsStateWithLifecycle()
                CompositionLocalProvider(LocalDateStyle provides dateStyle) { AppNavHost(viewModel) }
            }
        }
        if (savedInstanceState == null) {
            viewModel.handleUpdateIntent(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        viewModel.handleUpdateIntent(intent)
    }
}
