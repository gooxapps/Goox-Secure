package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.CompanionViewModel
import com.example.ui.CompanionViewModelFactory
import com.example.ui.GooxCompanionRoot
import com.example.ui.theme.GooxCompanionTheme

class MainActivity : ComponentActivity() {

    private val viewModel: CompanionViewModel by viewModels {
        val container = (application as GooxCompanionApp).container
        CompanionViewModelFactory(container.repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        setContent {
            GooxCompanionTheme(darkTheme = false) {
                GooxCompanionRoot(
                    viewModel = viewModel,
                    enableLaunchSplash = true,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshRuntimeStatus()
    }
}
