package com.pynb.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pynb.app.domain.usecase.ObserveSettingsUseCase
import com.pynb.app.ui.navigation.PyNbNavHost
import com.pynb.app.ui.theme.PyNbTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var observeSettingsUseCase: ObserveSettingsUseCase

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by observeSettingsUseCase().collectAsStateWithLifecycle()
            PyNbTheme(settings = settings) {
                PyNbNavHost()
            }
        }
    }
}
