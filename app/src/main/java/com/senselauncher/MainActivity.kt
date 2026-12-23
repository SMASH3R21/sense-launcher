package com.senselauncher

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.senselauncher.ui.LauncherSurface
import com.senselauncher.ui.LauncherViewModel
import com.senselauncher.ui.components.AppContextSheet
import com.senselauncher.ui.screens.AppDrawerScreen
import com.senselauncher.ui.screens.HomeScreen
import com.senselauncher.ui.screens.InsightsScreen
import com.senselauncher.ui.theme.SenseLauncherTheme

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels {
        LauncherViewModel.Factory((application as SenseLauncherApp).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            SenseLauncherTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                BackHandler(enabled = state.surface != LauncherSurface.HOME) {
                    viewModel.navigateTo(LauncherSurface.HOME)
                }

                AnimatedContent(
                    targetState = state.surface,
                    transitionSpec = {
                        if (targetState == LauncherSurface.HOME) {
                            (fadeIn()).togetherWith(slideOutVertically { it / 4 } + fadeOut())
                        } else {
                            (slideInVertically { it / 4 } + fadeIn()).togetherWith(fadeOut())
                        }
                    },
                    label = "surface_transition"
                ) { surface ->
                    when (surface) {
                        LauncherSurface.HOME -> HomeScreen(
                            state = state,
                            appLookup = viewModel::getApp,
                            onLaunchApp = viewModel::launchApp,
                            onLongPressApp = viewModel::showAppSheet,
                            onOpenDrawer = { viewModel.navigateTo(LauncherSurface.DRAWER) },
                            onOpenInsights = { viewModel.navigateTo(LauncherSurface.INSIGHTS) },
                            onRequestUsageAccess = viewModel::openUsageAccessSettings,
                            onDismissImportBanner = viewModel::dismissImportBanner
                        )

                        LauncherSurface.DRAWER -> AppDrawerScreen(
                            state = state,
                            appLookup = viewModel::getApp,
                            onSearchChanged = viewModel::onSearchQueryChanged,
                            onCategorySelected = viewModel::onCategorySelected,
                            onLaunchApp = viewModel::launchApp,
                            onLongPressApp = viewModel::showAppSheet,
                            onWebSearch = viewModel::openWebSearch,
                            onClose = { viewModel.navigateTo(LauncherSurface.HOME) }
                        )

                        LauncherSurface.INSIGHTS -> InsightsScreen(
                            state = state,
                            appLookup = viewModel::getApp,
                            onBack = { viewModel.navigateTo(LauncherSurface.HOME) },
                            onRequestDefaultLauncher = viewModel::requestDefaultLauncher,
                            onOpenUsageAccess = viewModel::openUsageAccessSettings,
                            onToggleContextSignals = viewModel::setUseContextSignals,
                            onToggleSequenceLearning = viewModel::setUseSequenceLearning,
                            onToggleShowReasons = viewModel::setShowPredictionReasons,
                            onPredictionSlotsChanged = viewModel::setPredictionSlots,
                            onUnhideApp = viewModel::toggleHidden,
                            onResetData = viewModel::resetAllLearnedData
                        )
                    }
                }

                val selectedApp = state.selectedAppForSheet
                if (selectedApp != null) {
                    AppContextSheet(
                        app = selectedApp,
                        isPinned = selectedApp.packageName in state.settings.pinnedDockPackages,
                        isHidden = selectedApp.packageName in state.settings.hiddenPackages,
                        prediction = viewModel.getPredictionFor(selectedApp.packageName),
                        onDismiss = viewModel::dismissAppSheet,
                        onTogglePin = { viewModel.togglePinToDock(selectedApp.packageName) },
                        onToggleHide = { viewModel.toggleHidden(selectedApp.packageName) },
                        onAppInfo = { viewModel.openAppInfo(selectedApp.packageName) },
                        onUninstall = { viewModel.uninstallApp(selectedApp.packageName) }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResume()
    }
}
