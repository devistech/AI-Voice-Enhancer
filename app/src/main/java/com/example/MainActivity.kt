package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.preferences.OutputQuality
import com.example.ui.AppViewModel
import com.example.ui.EnhancementAlertDialog
import com.example.ui.components.AdMobBannerContainer
import com.example.ui.navigation.DebugRoute
import com.example.ui.navigation.HomeRoute
import com.example.ui.navigation.ProcessingRoute
import com.example.ui.navigation.RecentEnhancementsRoute
import com.example.ui.navigation.ResultsRoute
import com.example.ui.navigation.SettingsRoute
import com.example.ui.navigation.SplashRoute
import com.example.ui.screens.DebugScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ProcessingScreen
import com.example.ui.screens.RecentEnhancementsScreen
import com.example.ui.screens.ResultsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.theme.AIAudioEnhancersTheme
import com.example.ui.theme.LocalReduceMotion

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AIAudioEnhancersApp()
        }
    }
}

private data class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Any,
    val testTag: String
)

@Composable
fun AIAudioEnhancersApp(
    viewModel: AppViewModel = viewModel()
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()

    AIAudioEnhancersTheme(
        themeMode = preferences.themeMode,
        dynamicColor = preferences.dynamicColorEnabled
    ) {
        val navController = rememberNavController()
        val reduceMotion = LocalReduceMotion.current
        val context = LocalContext.current
        val animDuration = if (reduceMotion) 0 else 280

        val stats by viewModel.stats.collectAsStateWithLifecycle()
        val recentEnhancements by viewModel.recentEnhancements.collectAsStateWithLifecycle()
        val allEnhancements by viewModel.allEnhancements.collectAsStateWithLifecycle()
        val selectedAudio by viewModel.selectedAudio.collectAsStateWithLifecycle()
        val selectedQualityOverride by viewModel.selectedQualityOverride.collectAsStateWithLifecycle()
        val processingState by viewModel.processingState.collectAsStateWithLifecycle()
        val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
        val recordingState by viewModel.recordingState.collectAsStateWithLifecycle()
        val sampleTestState by viewModel.sampleTestState.collectAsStateWithLifecycle()
        val modelStatusInfo by viewModel.modelStatusInfo.collectAsStateWithLifecycle()
        val modelValidationState by viewModel.modelValidationState.collectAsStateWithLifecycle()
        val pipelineLogs by viewModel.pipelineLogs.collectAsStateWithLifecycle()
        val activeAlertDialog by viewModel.alertDialog.collectAsStateWithLifecycle()
        val dspFallbackNotice by viewModel.dspFallbackNotice.collectAsStateWithLifecycle()
        val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

        val snackbarHostState = remember { SnackbarHostState() }
        LaunchedEffect(snackbarMessage) {
            if (snackbarMessage != null) {
                snackbarHostState.showSnackbar(snackbarMessage!!)
                viewModel.consumeSnackbar()
            }
        }

        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentDest = navBackStackEntry?.destination

        val showMainChrome = currentDest?.let { dest ->
            dest.hasRoute<HomeRoute>() ||
                dest.hasRoute<RecentEnhancementsRoute>() ||
                dest.hasRoute<SettingsRoute>()
        } ?: false

        val mainTabs = remember {
            listOf(
                MainTab("Studio", Icons.Rounded.GraphicEq, Icons.Outlined.GraphicEq, HomeRoute, "nav_tab_home"),
                MainTab("History", Icons.Rounded.History, Icons.Outlined.History, RecentEnhancementsRoute, "nav_tab_history"),
                MainTab("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, SettingsRoute, "nav_tab_settings")
            )
        }

        fun navigateToTab(route: Any) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (showMainChrome && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        mainTabs.forEach { tab ->
                            val selected = when (tab.route) {
                                HomeRoute -> currentDest.hasRoute<HomeRoute>()
                                RecentEnhancementsRoute -> currentDest.hasRoute<RecentEnhancementsRoute>()
                                SettingsRoute -> currentDest.hasRoute<SettingsRoute>()
                                else -> false
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Scaffold(
                    modifier = Modifier.weight(1f),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (showMainChrome) {
                            Column(
                                modifier = Modifier.navigationBarsPadding()
                            ) {
                                AdMobBannerContainer()
                                if (!useRail) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    NavigationBar(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        tonalElevation = 0.dp,
                                        windowInsets = WindowInsets(0, 0, 0, 0)
                                    ) {
                                        mainTabs.forEach { tab ->
                                            val selected = when (tab.route) {
                                                HomeRoute -> currentDest.hasRoute<HomeRoute>()
                                                RecentEnhancementsRoute -> currentDest.hasRoute<RecentEnhancementsRoute>()
                                                SettingsRoute -> currentDest.hasRoute<SettingsRoute>()
                                                else -> false
                                            }
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = { navigateToTab(tab.route) },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = tab.label
                                                    )
                                                },
                                                label = {
                                                    Text(
                                                        text = tab.label,
                                                        style = MaterialTheme.typography.labelMedium
                                                    )
                                                },
                                                colors = NavigationBarItemDefaults.colors(
                                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                                ),
                                                modifier = Modifier.testTag(tab.testTag)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(if (showMainChrome) innerPadding else androidx.compose.foundation.layout.PaddingValues(0.dp))
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = SplashRoute,
                            enterTransition = {
                                fadeIn(tween(animDuration, easing = EaseInOutCubic)) +
                                    slideInHorizontally(tween(animDuration, easing = EaseInOutCubic)) { it / 16 }
                            },
                            exitTransition = {
                                fadeOut(tween(animDuration, easing = EaseInOutCubic)) +
                                    slideOutHorizontally(tween(animDuration, easing = EaseInOutCubic)) { -it / 16 }
                            },
                            popEnterTransition = {
                                fadeIn(tween(animDuration, easing = EaseInOutCubic)) +
                                    slideInHorizontally(tween(animDuration, easing = EaseInOutCubic)) { -it / 16 }
                            },
                            popExitTransition = {
                                fadeOut(tween(animDuration, easing = EaseInOutCubic)) +
                                    slideOutHorizontally(tween(animDuration, easing = EaseInOutCubic)) { it / 16 }
                            }
                        ) {
                            composable<SplashRoute> {
                                SplashScreen(
                                    onFinished = {
                                        navController.navigate(HomeRoute) {
                                            popUpTo<SplashRoute> { inclusive = true }
                                        }
                                    }
                                )
                            }

                            composable<HomeRoute> {
                                HomeScreen(
                                    stats = stats,
                                    recentEnhancements = recentEnhancements,
                                    selectedAudio = selectedAudio,
                                    selectedQuality = selectedQualityOverride ?: preferences.outputQuality,
                                    recordingState = recordingState,
                                    dspFallbackNotice = dspFallbackNotice,
                                    onDismissDspNotice = viewModel::dismissDspFallbackNotice,
                                    onAudioPicked = viewModel::onAudioUriPicked,
                                    onClearSelectedAudio = viewModel::clearSelectedAudio,
                                    onQualitySelected = { q: OutputQuality -> viewModel.setQualityOverride(q) },
                                    onStartEnhancement = {
                                        viewModel.startEnhancement(
                                            onNavigateToProcessing = {
                                                navController.navigate(ProcessingRoute)
                                            },
                                            onCompleted = { _ -> }
                                        )
                                    },
                                    onStartRecording = viewModel::startMicRecording,
                                    onStopRecording = viewModel::stopMicRecording,
                                    onCancelRecording = viewModel::cancelMicRecording,
                                    onMicPermissionDenied = viewModel::onMicPermissionDenied,
                                    onOpenRecentDetail = { id ->
                                        navController.navigate(ResultsRoute(id))
                                    },
                                    onOpenAllRecent = {
                                        navigateToTab(RecentEnhancementsRoute)
                                    }
                                )
                            }

                            composable<ProcessingRoute> {
                                ProcessingScreen(
                                    processingState = processingState,
                                    canShowAds = preferences.canShowAds,
                                    onCancelConfirmed = {
                                        viewModel.cancelEnhancement()
                                        navController.popBackStack()
                                    },
                                    onCompletedNavigate = { enhancementId ->
                                        viewModel.resetProcessingState()
                                        navController.navigate(ResultsRoute(enhancementId)) {
                                            popUpTo<ProcessingRoute> { inclusive = true }
                                        }
                                    },
                                    onErrorDismiss = {
                                        viewModel.resetProcessingState()
                                        navController.popBackStack()
                                    }
                                )
                            }

                            composable<ResultsRoute> { backStackEntry ->
                                val route = backStackEntry.toRoute<ResultsRoute>()
                                val enhancement by viewModel.getEnhancementFlow(route.enhancementId)
                                    .collectAsStateWithLifecycle(initialValue = null)

                                ResultsScreen(
                                    enhancement = enhancement,
                                    playbackState = playbackState,
                                    canShowAds = preferences.canShowAds,
                                    snackbarMessage = snackbarMessage,
                                    onConsumeSnackbar = viewModel::consumeSnackbar,
                                    onLoadPlayback = viewModel::loadForPlayback,
                                    onTogglePlayPause = viewModel::togglePlayPause,
                                    onSetEnhancedMode = viewModel::setEnhancedMode,
                                    onSeekFraction = viewModel::seekToFraction,
                                    onPausePlayback = viewModel::pausePlayback,
                                    onShare = { entity -> viewModel.shareEnhancement(context, entity) },
                                    onSaveToUri = { entity, uri -> viewModel.saveEnhancementToDocument(entity, uri) },
                                    onDelete = viewModel::deleteEnhancement,
                                    onEnhanceAnother = {
                                        viewModel.releasePlayback()
                                        navController.navigate(HomeRoute) {
                                            popUpTo<HomeRoute> { inclusive = true }
                                        }
                                    },
                                    onBack = {
                                        viewModel.releasePlayback()
                                        navController.popBackStack()
                                    }
                                )
                            }

                            composable<RecentEnhancementsRoute> {
                                RecentEnhancementsScreen(
                                    enhancements = allEnhancements,
                                    canShowAds = preferences.canShowAds,
                                    onOpenDetail = { id ->
                                        navController.navigate(ResultsRoute(id))
                                    },
                                    onShare = { entity -> viewModel.shareEnhancement(context, entity) },
                                    onDelete = viewModel::deleteEnhancement,
                                    onBackToEnhance = {
                                        navigateToTab(HomeRoute)
                                    }
                                )
                            }

                            composable<SettingsRoute> {
                                SettingsScreen(
                                    preferences = preferences,
                                    appVersion = BuildConfig.VERSION_NAME,
                                    sampleTestState = sampleTestState,
                                    onSelectFormat = viewModel::setOutputFormat,
                                    onSelectQuality = viewModel::setOutputQuality,
                                    onSelectTheme = viewModel::setThemeMode,
                                    onToggleDynamicColor = viewModel::setDynamicColorEnabled,
                                    onAutoSaveFolderSelected = { uri -> viewModel.setAutoSaveTreeUri(context, uri) },
                                    onRunSampleTest = viewModel::runDiagnosticSampleTest,
                                    onOpenDebugScreen = { navController.navigate(DebugRoute) },
                                    onResetStats = viewModel::resetAllStats
                                )
                            }

                            composable<DebugRoute> {
                                DebugScreen(
                                    modelStatus = modelStatusInfo,
                                    validationState = modelValidationState,
                                    sampleTestState = sampleTestState,
                                    pipelineLogs = pipelineLogs,
                                    onRunDiagnosticTest = viewModel::runDiagnosticTestSuite,
                                    onExportLogs = viewModel::exportLogsToUri,
                                    onResetModelCache = viewModel::resetModelCache,
                                    onClearLogs = viewModel::clearPipelineLogs,
                                    onBack = { navController.popBackStack() }
                                )
                            }
                        }
                    }
                }
            }
        }

        val currentAlert = activeAlertDialog
        if (currentAlert != null) {
            val (title, body) = when (currentAlert) {
                is EnhancementAlertDialog.ModelLoadError ->
                    "Enhancement Model Error" to (currentAlert.message + (currentAlert.details?.let { "\n\nDetails: $it" } ?: ""))
                is EnhancementAlertDialog.QuietOutputError ->
                    "Enhancement Failed" to currentAlert.message
                is EnhancementAlertDialog.SlowProcessingWarning ->
                    "Slow Processing Notice" to currentAlert.message
                is EnhancementAlertDialog.OriginalFallbackWarning ->
                    "Enhancement Fallback" to currentAlert.message
            }
            AlertDialog(
                onDismissRequest = viewModel::dismissAlertDialog,
                title = { Text(title) },
                text = { Text(body) },
                confirmButton = {
                    TextButton(
                        onClick = viewModel::dismissAlertDialog,
                        modifier = Modifier.testTag("pipeline_alert_ok_button")
                    ) {
                        Text("OK")
                    }
                }
            )
        }
    }
}
