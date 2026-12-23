package com.senselauncher

import android.graphics.Color
import android.os.Bundle
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.senselauncher.intelligence.LaunchSource
import com.senselauncher.system.PullDownTarget
import com.senselauncher.system.SystemPanelHelper
import com.senselauncher.ui.LauncherSurface
import com.senselauncher.ui.LauncherViewModel
import com.senselauncher.ui.RefreshRateController
import com.senselauncher.ui.components.AppContextSheet
import com.senselauncher.ui.components.DockShortcutContextSheet
import com.senselauncher.ui.screens.AppDrawerScreen
import com.senselauncher.ui.screens.HomeScreen
import com.senselauncher.ui.screens.InsightsScreen
import com.senselauncher.ui.theme.SenseLauncherTheme
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

private enum class HomeVerticalGesture {
    NONE,
    DRAWER_UP,
    SHADE_DOWN
}

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels {
        LauncherViewModel.Factory((application as SenseLauncherApp).container)
    }

    private lateinit var refreshRateController: RefreshRateController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        refreshRateController = RefreshRateController(this) { summary ->
            viewModel.updateRefreshRateSummary(summary)
        }

        setContent {
            SenseLauncherTheme {
                LauncherRoot(
                    viewModel = viewModel,
                    onAnimationActiveChanged = refreshRateController::setContinuousAnimation,
                    onRefreshRateModeChanged = refreshRateController::setMode
                )
            }
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev?.actionMasked == MotionEvent.ACTION_DOWN || ev?.actionMasked == MotionEvent.ACTION_MOVE) {
            refreshRateController.onUserInteraction()
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onResume() {
        super.onResume()
        refreshRateController.onResume()
        viewModel.onResume()
    }

    override fun onPause() {
        refreshRateController.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        refreshRateController.onDestroy()
        super.onDestroy()
    }
}

@Composable
private fun LauncherRoot(
    viewModel: LauncherViewModel,
    onAnimationActiveChanged: (Boolean) -> Unit,
    onRefreshRateModeChanged: (com.senselauncher.data.prefs.RefreshRateMode) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val haptics = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    val drawerProgress = remember { Animatable(0f) }
    val pullDownOffset = remember { Animatable(0f) }
    val drawerGridState = rememberLazyGridState()

    var containerHeightPx by remember { mutableFloatStateOf(1f) }
    var containerWidthPx by remember { mutableFloatStateOf(1f) }
    var isDrawerDragging by remember { mutableStateOf(false) }
    var focusSearchOnOpen by remember { mutableStateOf(false) }
    var activePullDownTarget by remember { mutableStateOf<PullDownTarget?>(null) }

    val latestPullDownAction by rememberUpdatedState(state.settings.pullDownAction)
    val latestSurface by rememberUpdatedState(state.surface)

    val pullTriggerPx = remember(density) { with(density) { 56.dp.toPx() } }
    val pullMaxPx = remember(density) { with(density) { 78.dp.toPx() } }
    val touchSlop = viewConfig.touchSlop

    // Sync refresh rate mode preference into the controller
    LaunchedEffect(state.settings.refreshRateMode) {
        onRefreshRateModeChanged(state.settings.refreshRateMode)
    }

    // Keep 120 Hz active throughout transitions, rubber-band pulls, and grid flings
    LaunchedEffect(drawerProgress, pullDownOffset, drawerGridState) {
        snapshotFlow {
            drawerProgress.isRunning || pullDownOffset.isRunning || drawerGridState.isScrollInProgress
        }.collect { active ->
            onAnimationActiveChanged(active)
        }
    }

    // Show transient feedback (e.g., dock full, added shortcut, shade hint)
    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        viewModel.consumeStatusMessage()
    }

    val drawerSpring = remember {
        spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 460f
        )
    }

    val openSearch: () -> Unit = remember(scope, viewModel, drawerProgress, drawerSpring) {
        {
            focusSearchOnOpen = true
            viewModel.navigateTo(LauncherSurface.DRAWER)
            scope.launch {
                drawerProgress.animateTo(1f, animationSpec = drawerSpring)
            }
        }
    }

    val closeDrawer: () -> Unit = remember(scope, viewModel, drawerProgress, drawerSpring, focusManager, keyboardController) {
        {
            focusSearchOnOpen = false
            keyboardController?.hide()
            focusManager.clearFocus()
            scope.launch {
                drawerProgress.animateTo(0f, animationSpec = drawerSpring)
                viewModel.navigateTo(LauncherSurface.HOME)
                drawerGridState.scrollToItem(0)
            }
        }
    }

    // Handle external navigation changes cleanly (e.g., if state.surface changes)
    LaunchedEffect(state.surface) {
        when (state.surface) {
            LauncherSurface.DRAWER -> {
                if (drawerProgress.targetValue < 0.5f && !isDrawerDragging) {
                    drawerProgress.animateTo(1f, animationSpec = drawerSpring)
                }
            }
            LauncherSurface.HOME -> {
                if (drawerProgress.targetValue > 0.5f && !isDrawerDragging) {
                    drawerProgress.animateTo(0f, animationSpec = drawerSpring)
                }
            }
            LauncherSurface.INSIGHTS -> Unit
        }
    }

    val isDrawerShowing = drawerProgress.value > 0.001f || isDrawerDragging || state.surface == LauncherSurface.DRAWER

    BackHandler(enabled = state.surface != LauncherSurface.HOME || drawerProgress.value > 0.05f) {
        if (state.surface == LauncherSurface.INSIGHTS) {
            viewModel.navigateTo(LauncherSurface.HOME)
        } else {
            closeDrawer()
        }
    }

    val drawerNestedScroll = remember(drawerProgress, drawerGridState, scope, drawerSpring) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val p = drawerProgress.value
                val dragRange = (containerHeightPx * 0.62f).coerceAtLeast(1f)
                if (p < 0.999f && available.y != 0f && source == NestedScrollSource.UserInput) {
                    isDrawerDragging = true
                    val next = (p - available.y / dragRange).coerceIn(0f, 1f)
                    val consumedY = (p - next) * dragRange
                    scope.launch { drawerProgress.snapTo(next) }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput &&
                    available.y > 0f &&
                    drawerGridState.firstVisibleItemIndex == 0 &&
                    drawerGridState.firstVisibleItemScrollOffset == 0
                ) {
                    isDrawerDragging = true
                    val dragRange = (containerHeightPx * 0.62f).coerceAtLeast(1f)
                    val next = (drawerProgress.value - available.y / dragRange).coerceIn(0f, 1f)
                    scope.launch { drawerProgress.snapTo(next) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (drawerProgress.value < 0.999f) {
                    isDrawerDragging = false
                    val dragRange = (containerHeightPx * 0.62f).coerceAtLeast(1f)
                    val normVel = (-available.y / dragRange).coerceIn(-6f, 6f)
                    val shouldClose = available.y > 900f || (available.y >= -400f && drawerProgress.value < 0.72f)
                    if (shouldClose) {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        drawerProgress.animateTo(0f, initialVelocity = normVel, animationSpec = drawerSpring)
                        viewModel.navigateTo(LauncherSurface.HOME)
                        drawerGridState.scrollToItem(0)
                    } else {
                        drawerProgress.animateTo(1f, initialVelocity = normVel, animationSpec = drawerSpring)
                    }
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                if (size.height > 0) containerHeightPx = size.height.toFloat()
                if (size.width > 0) containerWidthPx = size.width.toFloat()
            }
    ) {
        // Base layer: Home Screen with GPU-only scale/fade/rubber-band transforms
        HomeScreen(
            state = state,
            appLookup = viewModel::getApp,
            pullDownProgress = {
                if (pullTriggerPx > 0f) (pullDownOffset.value / pullTriggerPx).coerceIn(0f, 1.3f) else 0f
            },
            pullDownLabel = {
                activePullDownTarget?.let { target ->
                    if (pullDownOffset.value >= pullTriggerPx * 0.45f) {
                        "Release for ${target.label}"
                    } else {
                        target.label
                    }
                }
            },
            onLaunchApp = viewModel::launchApp,
            onLongPressApp = viewModel::showAppSheet,
            onLaunchDockItem = viewModel::launchDockItem,
            onLongPressDockItem = { item ->
                if (item.entry is com.senselauncher.data.prefs.DockEntry.Shortcut) {
                    viewModel.showDockShortcutSheet(item)
                } else {
                    item.parentApp?.let(viewModel::showAppSheet)
                }
            },
            onOpenSearch = openSearch,
            onOpenInsights = { viewModel.navigateTo(LauncherSurface.INSIGHTS) },
            onRequestUsageAccess = viewModel::openUsageAccessSettings,
            onDismissImportBanner = viewModel::dismissImportBanner,
            modifier = Modifier
                .graphicsLayer {
                    val p = drawerProgress.value
                    val scale = 1f - 0.06f * p
                    scaleX = scale
                    scaleY = scale
                    alpha = (1f - 0.72f * p).coerceIn(0f, 1f)
                    translationY = pullDownOffset.value * 0.35f
                }
                .pointerInput(Unit) {
                    val velocityTracker = VelocityTracker()
                    var gesture = HomeVerticalGesture.NONE
                    var totalDragY = 0f
                    var pullTarget: PullDownTarget? = null
                    var shadeTriggered = false

                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            velocityTracker.resetTracking()
                            gesture = HomeVerticalGesture.NONE
                            totalDragY = 0f
                            shadeTriggered = false
                            val normalizedX = (startOffset.x / containerWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            pullTarget = SystemPanelHelper.resolvePullDownTarget(
                                action = latestPullDownAction,
                                normalizedX = normalizedX
                            )
                            activePullDownTarget = pullTarget
                        },
                        onVerticalDrag = { change, dragAmount ->
                            if (latestSurface != LauncherSurface.HOME) return@detectVerticalDragGestures
                            velocityTracker.addPointerInputChange(change)
                            totalDragY += dragAmount

                            if (gesture == HomeVerticalGesture.NONE) {
                                when {
                                    totalDragY < -touchSlop -> {
                                        gesture = HomeVerticalGesture.DRAWER_UP
                                        focusSearchOnOpen = false
                                        isDrawerDragging = true
                                    }
                                    totalDragY > touchSlop && pullTarget != null -> {
                                        gesture = HomeVerticalGesture.SHADE_DOWN
                                    }
                                }
                            }

                            when (gesture) {
                                HomeVerticalGesture.DRAWER_UP -> {
                                    val dragRange = (containerHeightPx * 0.62f).coerceAtLeast(1f)
                                    val progress = (-totalDragY / dragRange).coerceIn(0f, 1f)
                                    scope.launch { drawerProgress.snapTo(progress) }
                                }
                                HomeVerticalGesture.SHADE_DOWN -> {
                                    val damped = min(totalDragY.coerceAtLeast(0f) * 0.52f, pullMaxPx)
                                    scope.launch { pullDownOffset.snapTo(damped) }
                                    if (!shadeTriggered && damped >= pullTriggerPx * 0.58f) {
                                        shadeTriggered = true
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                                HomeVerticalGesture.NONE -> Unit
                            }
                        },
                        onDragEnd = {
                            val velocityY = velocityTracker.calculateVelocity().y
                            when (gesture) {
                                HomeVerticalGesture.DRAWER_UP -> {
                                    isDrawerDragging = false
                                    val shouldOpen = velocityY < -650f || (velocityY <= 450f && drawerProgress.value > 0.28f)
                                    if (shouldOpen) {
                                        viewModel.navigateTo(LauncherSurface.DRAWER)
                                        scope.launch {
                                            drawerProgress.animateTo(
                                                targetValue = 1f,
                                                initialVelocity = (-velocityY / containerHeightPx).coerceIn(-4f, 6f),
                                                animationSpec = drawerSpring
                                            )
                                        }
                                    } else {
                                        scope.launch {
                                            drawerProgress.animateTo(0f, animationSpec = drawerSpring)
                                        }
                                    }
                                }
                                HomeVerticalGesture.SHADE_DOWN -> {
                                    val target = pullTarget
                                    val shouldExpand = target != null && (
                                        pullDownOffset.value >= pullTriggerPx * 0.55f || velocityY > 900f
                                        )
                                    if (shouldExpand) {
                                        val expanded = SystemPanelHelper.expand(context, target)
                                        if (!expanded) {
                                            viewModel.showStatusMessage(
                                                "Enable Pull-Down Fallback in Insights → Display & Gestures"
                                            )
                                        }
                                    }
                                    scope.launch {
                                        pullDownOffset.animateTo(0f, animationSpec = drawerSpring)
                                        activePullDownTarget = null
                                    }
                                }
                                HomeVerticalGesture.NONE -> {
                                    isDrawerDragging = false
                                    activePullDownTarget = null
                                }
                            }
                            gesture = HomeVerticalGesture.NONE
                        },
                        onDragCancel = {
                            isDrawerDragging = false
                            gesture = HomeVerticalGesture.NONE
                            activePullDownTarget = null
                            scope.launch {
                                if (drawerProgress.value > 0f && latestSurface == LauncherSurface.HOME) {
                                    drawerProgress.animateTo(0f, animationSpec = drawerSpring)
                                }
                                if (pullDownOffset.value > 0f) {
                                    pullDownOffset.animateTo(0f, animationSpec = drawerSpring)
                                }
                            }
                        }
                    )
                }
        )

        // Overlay layer: Interactive spring-driven App Drawer
        if (isDrawerShowing) {
            AppDrawerScreen(
                state = state,
                gridState = drawerGridState,
                nestedScrollConnection = drawerNestedScroll,
                appLookup = viewModel::getApp,
                focusSearchOnOpen = focusSearchOnOpen,
                onSearchFocusConsumed = { focusSearchOnOpen = false },
                onSearchChanged = viewModel::onSearchQueryChanged,
                onCategorySelected = viewModel::onCategorySelected,
                onLaunchApp = viewModel::launchApp,
                onLongPressApp = viewModel::showAppSheet,
                onWebSearch = viewModel::openWebSearch,
                onClose = closeDrawer,
                modifier = Modifier
                    .graphicsLayer {
                        val p = drawerProgress.value
                        translationY = (1f - p) * size.height
                        alpha = (p * 1.45f).coerceIn(0f, 1f)
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { /* Consume background taps so Home icons beneath cannot fire */ }
                    }
            )
        }

        // Overlay layer: Insights & Settings
        AnimatedVisibility(
            visible = state.surface == LauncherSurface.INSIGHTS,
            enter = slideInVertically(
                initialOffsetY = { it / 5 },
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 460f)
            ) + fadeIn(animationSpec = spring(stiffness = 460f)),
            exit = slideOutVertically(
                targetOffsetY = { it / 5 },
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 460f)
            ) + fadeOut(animationSpec = spring(stiffness = 460f))
        ) {
            InsightsScreen(
                state = state,
                appLookup = viewModel::getApp,
                accessibilityFallbackEnabled = SystemPanelHelper.isAccessibilityFallbackEnabled(),
                onBack = { viewModel.navigateTo(LauncherSurface.HOME) },
                onRequestDefaultLauncher = viewModel::requestDefaultLauncher,
                onOpenUsageAccess = viewModel::openUsageAccessSettings,
                onOpenAccessibilitySettings = { SystemPanelHelper.openAccessibilitySettings(context) },
                onRefreshRateModeChanged = viewModel::setRefreshRateMode,
                onPullDownActionChanged = viewModel::setPullDownAction,
                onToggleContextSignals = viewModel::setUseContextSignals,
                onToggleSequenceLearning = viewModel::setUseSequenceLearning,
                onToggleShowReasons = viewModel::setShowPredictionReasons,
                onPredictionSlotsChanged = viewModel::setPredictionSlots,
                onUnhideApp = viewModel::toggleHidden,
                onResetData = viewModel::resetAllLearnedData,
                modifier = Modifier.pointerInput(Unit) {
                    detectTapGestures { /* Consume background taps */ }
                }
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
            shortcuts = state.selectedAppShortcuts,
            shortcutsLoading = state.selectedAppShortcutsLoading,
            hasShortcutAccess = state.hasShortcutAccess,
            dockStorageKeys = state.settings.dockStorageKeys,
            onDismiss = viewModel::dismissAppSheet,
            onTogglePin = { viewModel.togglePinToDock(selectedApp.packageName) },
            onLaunchShortcut = viewModel::launchShortcut,
            onToggleShortcutInDock = viewModel::toggleShortcutInDock,
            onRequestDefaultLauncher = {
                viewModel.dismissAppSheet()
                viewModel.requestDefaultLauncher()
            },
            onToggleHide = { viewModel.toggleHidden(selectedApp.packageName) },
            onAppInfo = { viewModel.openAppInfo(selectedApp.packageName) },
            onUninstall = { viewModel.uninstallApp(selectedApp.packageName) }
        )
    }

    val selectedDockShortcut = state.selectedDockShortcutForSheet
    if (selectedDockShortcut != null) {
        DockShortcutContextSheet(
            item = selectedDockShortcut,
            onDismiss = viewModel::dismissAppSheet,
            onLaunchShortcut = {
                viewModel.dismissAppSheet()
                viewModel.launchDockItem(selectedDockShortcut)
            },
            onOpenParentApp = {
                val pkg = selectedDockShortcut.entry.packageName
                viewModel.dismissAppSheet()
                viewModel.launchApp(pkg, LaunchSource.DOCK)
            },
            onRemoveFromDock = {
                viewModel.removeDockEntry(selectedDockShortcut.entry)
            },
            onAppInfo = {
                viewModel.openAppInfo(selectedDockShortcut.entry.packageName)
            }
        )
    }
}
