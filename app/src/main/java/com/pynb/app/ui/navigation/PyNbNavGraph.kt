package com.pynb.app.ui.navigation

import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.window.core.layout.WindowSizeClass
import com.pynb.app.R
import com.pynb.app.ui.console.ConsoleRoute
import com.pynb.app.ui.files.FilesRoute
import com.pynb.app.ui.notebook.NotebookRoute
import com.pynb.app.ui.settings.SettingsRoute

private enum class TopDestination(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
) {
    FILES("files", R.string.tab_files, Icons.Outlined.Folder),
    CONSOLE("console", R.string.tab_console, Icons.Outlined.Terminal),
    SETTINGS("settings", R.string.tab_settings, Icons.Outlined.Settings),
}

private const val ROUTE_NOTEBOOK = "notebook/{fileName}"

@Composable
fun PyNbNavHost(snackbarHostState: SnackbarHostState? = null) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isTopLevel = TopDestination.entries.any { dest ->
        currentDestination?.hierarchy?.any { it.route == dest.route } == true
    }

    val windowSizeClass = currentWindowAdaptiveInfo().windowSizeClass
    val useNavRail = windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)

    Scaffold(
        snackbarHost = {
            if (snackbarHostState != null) {
                SnackbarHost(snackbarHostState)
            }
        },
        bottomBar = {
            if (isTopLevel && !useNavRail) {
                NavigationBar {
                    TopDestination.entries.forEach { dest ->
                        val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(dest.icon, contentDescription = stringResource(dest.labelRes)) },
                            label = { Text(stringResource(dest.labelRes)) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            if (isTopLevel && useNavRail) {
                NavigationRail {
                    TopDestination.entries.forEach { dest ->
                        val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                        NavigationRailItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(dest.icon, contentDescription = stringResource(dest.labelRes)) },
                            label = { Text(stringResource(dest.labelRes)) },
                        )
                    }
                }
            }

            NavHost(
                navController = navController,
                startDestination = TopDestination.FILES.route,
                modifier = Modifier.weight(1f),
                enterTransition = { fadeIn(tween(150)) },
                exitTransition = { fadeOut(tween(120)) },
                popEnterTransition = { fadeIn(tween(150)) },
                popExitTransition = { fadeOut(tween(120)) },
            ) {
                composable(TopDestination.FILES.route) {
                    FilesRoute(
                        onOpenNotebook = { fileName ->
                            navController.navigate("notebook/${Uri.encode(fileName)}")
                        },
                    )
                }
                composable(TopDestination.CONSOLE.route) {
                    ConsoleRoute()
                }
                composable(TopDestination.SETTINGS.route) {
                    SettingsRoute()
                }
                composable(
                    route = ROUTE_NOTEBOOK,
                    arguments = listOf(navArgument("fileName") { type = NavType.StringType }),
                    enterTransition = {
                        slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 3 } +
                            fadeIn(tween(180))
                    },
                    exitTransition = {
                        slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { it / 3 } +
                            fadeOut(tween(150))
                    },
                    popEnterTransition = { fadeIn(tween(160)) },
                    popExitTransition = {
                        slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { it / 3 } +
                            fadeOut(tween(140))
                    },
                ) {
                    NotebookRoute(onNavigateBack = { navController.popBackStack() })
                }
            }
        }
    }
}
