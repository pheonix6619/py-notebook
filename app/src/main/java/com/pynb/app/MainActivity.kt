package com.pynb.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pynb.app.data.OtaNotificationPublisher
import com.pynb.app.domain.model.ThemeMode
import com.pynb.app.domain.usecase.ObserveSettingsUseCase
import com.pynb.app.ui.navigation.PyNbNavHost
import com.pynb.app.ui.theme.PyNbTheme
import com.pynb.app.ui.update.UpdatePromptHost
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var observeSettingsUseCase: ObserveSettingsUseCase

    private val openUpdateFromNotification = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeUpdateNotificationIntent(intent)
        enableEdgeToEdge()
        setContent {
            val settings by observeSettingsUseCase().collectAsStateWithLifecycle()
            val openUpdateSignal by openUpdateFromNotification.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                )
                onDispose {}
            }
            PyNbTheme(settings = settings) {
                PyNbNavHost(snackbarHostState = snackbarHostState)
                UpdatePromptHost(
                    openFromNotificationSignal = openUpdateSignal,
                    onOpenFromNotificationHandled = {
                        openUpdateFromNotification.update { false }
                    },
                    onShowMessage = { message ->
                        scope.launch { snackbarHostState.showSnackbar(message) }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeUpdateNotificationIntent(intent)
    }

    private fun consumeUpdateNotificationIntent(incoming: Intent?) {
        if (incoming?.getBooleanExtra(OtaNotificationPublisher.EXTRA_OPEN_UPDATE_POPUP, false) == true) {
            incoming.removeExtra(OtaNotificationPublisher.EXTRA_OPEN_UPDATE_POPUP)
            openUpdateFromNotification.update { true }
        }
    }
}
