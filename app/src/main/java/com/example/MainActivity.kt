package com.example

import android.content.ActivityNotFoundException
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.SystemShortcutType
import com.example.model.AppTab
import com.example.model.ThemeMode
import com.example.ui.CleanerViewModel
import com.example.ui.components.CleanResultDialog
import com.example.ui.screens.CleanScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.MonitorScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.TinhGonAppTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: CleanerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val darkTheme = when (state.preferences.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            TinhGonAppTheme(darkTheme = darkTheme) {
                TinhGonApp(viewModel = viewModel)
            }
        }
    }
}

private data class NavDestination(
    val tab: AppTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val Destinations = listOf(
    NavDestination(
        tab = AppTab.DASHBOARD,
        labelRes = R.string.nav_dashboard,
        selectedIcon = Icons.Rounded.Speed,
        unselectedIcon = Icons.Outlined.Speed,
        testTag = "nav_dashboard"
    ),
    NavDestination(
        tab = AppTab.MONITOR,
        labelRes = R.string.nav_monitor,
        selectedIcon = Icons.Rounded.ShowChart,
        unselectedIcon = Icons.Outlined.ShowChart,
        testTag = "nav_monitor"
    ),
    NavDestination(
        tab = AppTab.CLEAN,
        labelRes = R.string.nav_clean,
        selectedIcon = Icons.Rounded.CleaningServices,
        unselectedIcon = Icons.Outlined.CleaningServices,
        testTag = "nav_clean"
    ),
    NavDestination(
        tab = AppTab.SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Rounded.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_settings"
    )
)

@Composable
private fun TinhGonApp(viewModel: CleanerViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val shortcutUnavailableMsg = stringResource(R.string.shortcut_unavailable)

    // Pause background metric polling immediately when the app leaves the foreground
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onStart()
                Lifecycle.Event.ON_STOP -> viewModel.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onStop()
        }
    }

    // Show transient messages via snackbar
    LaunchedEffect(state.snackMessage) {
        val msg = state.snackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackMessage()
    }

    // Return to Dashboard when pressing system Back from secondary tabs
    BackHandler(enabled = state.activeTab != AppTab.DASHBOARD) {
        viewModel.selectTab(AppTab.DASHBOARD)
    }

    val openShortcut: (SystemShortcutType) -> Unit = { type ->
        try {
            context.startActivity(viewModel.buildShortcutIntent(type))
        } catch (_: ActivityNotFoundException) {
            scope.launch { snackbarHostState.showSnackbar(shortcutUnavailableMsg) }
        } catch (_: Exception) {
            scope.launch { snackbarHostState.showSnackbar(shortcutUnavailableMsg) }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        Destinations.forEach { dest ->
                            val selected = state.activeTab == dest.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(text = stringResource(dest.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        Destinations.forEach { dest ->
                            val selected = state.activeTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(text = stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    if (state.isInitialLoading) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 640.dp)
                        ) {
                            when (state.activeTab) {
                                AppTab.DASHBOARD -> DashboardScreen(
                                    snapshot = state.snapshot,
                                    preferences = state.preferences,
                                    isCleaning = state.isCleaning,
                                    isScanning = state.isScanning,
                                    cleanProgressLabel = state.cleanProgressLabel,
                                    onQuickClean = viewModel::runQuickClean,
                                    onRescan = { viewModel.refreshSnapshot(showSpinner = true) },
                                    onBoostRam = { viewModel.runTargetedClean(includeRam = true) },
                                    onCleanStorage = { viewModel.selectTab(AppTab.CLEAN) },
                                    onOptimizeCpu = { viewModel.runTargetedClean(includeCpu = true) }
                                )

                                AppTab.MONITOR -> MonitorScreen(
                                    snapshot = state.snapshot,
                                    samples = state.telemetrySamples,
                                    chargeChartMode = state.chargeChartMode,
                                    onSelectChargeChartMode = viewModel::setChargeChartMode,
                                    onResetCharts = viewModel::clearTelemetrySamples
                                )

                                AppTab.CLEAN -> CleanScreen(
                                    snapshot = state.snapshot,
                                    selection = state.selection,
                                    hasSafFolder = !state.preferences.selectedSafUri.isNullOrBlank(),
                                    ultraLiteMode = state.preferences.ultraLiteMode,
                                    isCleaning = state.isCleaning,
                                    onToggleAppCache = viewModel::toggleAppCacheSelection,
                                    onToggleSafJunk = viewModel::toggleSafJunkSelection,
                                    onToggleSafApk = viewModel::toggleSafApkSelection,
                                    onToggleSafResidual = viewModel::toggleSafResidualSelection,
                                    onToggleCleanItem = viewModel::toggleCleanItem,
                                    onSafFolderPicked = viewModel::onSafFolderPicked,
                                    onClearSafFolder = viewModel::clearSafFolder,
                                    onCleanStorageOnly = viewModel::runStorageClean,
                                    onBoostRamOnly = { viewModel.runTargetedClean(includeRam = true) },
                                    onOptimizeCpuOnly = { viewModel.runTargetedClean(includeCpu = true) },
                                    onOpenShortcut = openShortcut
                                )

                                AppTab.SETTINGS -> SettingsScreen(
                                    snapshot = state.snapshot,
                                    preferences = state.preferences,
                                    onToggleUltraLite = viewModel::setUltraLiteMode,
                                    onToggleAutoTrim = viewModel::setAutoTrimOnLaunch,
                                    onToggleSmartAlerts = viewModel::setSmartAlertsEnabled,
                                    onShowMessage = viewModel::showSnackMessage,
                                    onSelectTheme = viewModel::setThemeMode,
                                    onClearHistory = viewModel::clearHistory
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.showResultDialog && state.latestResult != null) {
        CleanResultDialog(
            result = state.latestResult!!,
            onDismiss = viewModel::dismissResultDialog
        )
    }
}
