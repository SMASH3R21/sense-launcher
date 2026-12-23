package com.senselauncher.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.senselauncher.AppContainer
import com.senselauncher.data.apps.AppCategory
import com.senselauncher.data.apps.AppInfo
import com.senselauncher.data.apps.AppRepository
import com.senselauncher.data.apps.AppShortcutItem
import com.senselauncher.data.apps.ResolvedDockItem
import com.senselauncher.data.prefs.DockEntry
import com.senselauncher.data.prefs.PullDownAction
import com.senselauncher.data.prefs.RefreshRateMode
import com.senselauncher.data.prefs.UserSettings
import com.senselauncher.intelligence.ContextSnapshot
import com.senselauncher.intelligence.LaunchSource
import com.senselauncher.intelligence.LauncherInsights
import com.senselauncher.intelligence.PredictionEngine
import com.senselauncher.intelligence.PredictionResult
import com.senselauncher.intelligence.SmartSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.withContext
import kotlin.math.max

enum class LauncherSurface {
    HOME,
    DRAWER,
    INSIGHTS
}

@Immutable
data class LauncherUiState(
    val surface: LauncherSurface = LauncherSurface.HOME,
    val isLoading: Boolean = true,
    val allApps: List<AppInfo> = emptyList(),
    val appIndex: Map<String, AppInfo> = emptyMap(),
    val visibleApps: List<AppInfo> = emptyList(),
    val predictions: List<PredictionResult> = emptyList(),
    val dockItems: List<ResolvedDockItem> = emptyList(),
    val allScores: Map<String, Double> = emptyMap(),
    val searchQuery: String = "",
    val mathResult: String? = null,
    val selectedCategory: AppCategory = AppCategory.ALL,
    val searchResults: List<AppInfo> = emptyList(),
    val contextSnapshot: ContextSnapshot? = null,
    val settings: UserSettings = UserSettings(),
    val hasUsageAccess: Boolean = false,
    val isDefaultLauncher: Boolean = false,
    val hasShortcutAccess: Boolean = false,
    val insights: LauncherInsights? = null,
    val selectedAppForSheet: AppInfo? = null,
    val selectedAppShortcuts: List<AppShortcutItem> = emptyList(),
    val selectedAppShortcutsLoading: Boolean = false,
    val selectedDockShortcutForSheet: ResolvedDockItem? = null,
    val refreshRateSummary: String = "Adaptive VRR: up to 120 Hz",
    val importedCountBanner: Int? = null,
    val statusMessage: String? = null
)

class LauncherViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val _uiState = MutableStateFlow(LauncherUiState())
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    @Volatile
    private var latestSettings = UserSettings()
    private var lastImpressionKey: String = ""
    private var refreshJob: Job? = null
    private var shortcutLoadJob: Job? = null
    private var searchJob: Job? = null
    private val shortcutIconCache = ConcurrentHashMap<String, ImageBitmap>()

    init {
        viewModelScope.launch {
            container.preferences.settingsFlow.collectLatest { settings ->
                latestSettings = settings
                _uiState.update { it.copy(settings = settings) }
                refreshIntelligenceAndLists()
            }
        }
        viewModelScope.launch {
            AppRepository.packageChanges.collectLatest { changedPkg ->
                if (changedPkg != null) {
                    container.appRepository.invalidatePackageIcons(changedPkg)
                    shortcutIconCache.keys
                        .filter { it.startsWith("$changedPkg:") }
                        .toList()
                        .forEach { shortcutIconCache.remove(it) }
                }
                loadAppsAndRefresh()
            }
        }
        loadAppsAndRefresh()
    }

    fun onResume() {
        val hasUsage = container.usageStatsBootstrapper.hasUsageAccessPermission()
        val isDefault = container.appRepository.isDefaultLauncher()
        val hasShortcuts = container.appRepository.hasShortcutHostPermission()
        _uiState.update {
            it.copy(
                hasUsageAccess = hasUsage,
                isDefaultLauncher = isDefault,
                hasShortcutAccess = hasShortcuts
            )
        }

        if (hasUsage && !latestSettings.hasBootstrappedHistory) {
            viewModelScope.launch {
                val imported = container.usageStatsBootstrapper.importRecentHistory(daysBack = 21)
                container.preferences.setHasBootstrapped(true)
                if (imported > 0) {
                    _uiState.update { it.copy(importedCountBanner = imported) }
                }
                refreshIntelligenceAndLists()
            }
        } else {
            refreshIntelligenceAndLists()
        }
    }

    fun dismissImportBanner() {
        _uiState.update { it.copy(importedCountBanner = null) }
    }

    fun consumeStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun showStatusMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun updateRefreshRateSummary(summary: String) {
        if (_uiState.value.refreshRateSummary != summary) {
            _uiState.update { it.copy(refreshRateSummary = summary) }
        }
    }

    fun loadAppsAndRefresh() {
        viewModelScope.launch {
            val apps = container.appRepository.loadLaunchableApps()
            val index = apps.associateBy { it.packageName }

            _uiState.update {
                it.copy(
                    allApps = apps,
                    appIndex = index,
                    isLoading = false,
                    hasUsageAccess = container.usageStatsBootstrapper.hasUsageAccessPermission(),
                    isDefaultLauncher = container.appRepository.isDefaultLauncher(),
                    hasShortcutAccess = container.appRepository.hasShortcutHostPermission()
                )
            }
            refreshIntelligenceAndLists()
        }
    }

    fun refreshIntelligenceAndLists() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val snapshotState = _uiState.value
            val allApps = snapshotState.allApps
            val appIndex = snapshotState.appIndex
            if (allApps.isEmpty()) return@launch

            val settings = latestSettings
            val query = snapshotState.searchQuery
            val category = snapshotState.selectedCategory

            val computed = withContext(Dispatchers.Default) {
                val visibleApps = allApps.filter { it.packageName !in settings.hiddenPackages }
                val visiblePkgSet = visibleApps.mapTo(HashSet(visibleApps.size)) { it.packageName }

                val prevPkg = container.usageTracker.getLatestLaunchedPackage()
                val ctx = container.contextSignalProvider.capture(previousPackage = prevPkg)

                val since = ctx.timestamp - (60L * 86_400_000L)
                val dao = container.database.usageDao()
                val events = dao.getEventsSince(since)
                val transitionsFromPrev = if (prevPkg != null) {
                    dao.getTransitionsFrom(prevPkg)
                } else {
                    emptyList()
                }
                val feedbackMap = dao.getAllFeedback().associateBy { it.packageName }
                val topTransitions = dao.getTopTransitions()

                val engine = PredictionEngine(halfLifeDays = settings.decayHalfLifeDays.toDouble())

                // Single-pass full ranking used for search boosts, cold-start dock, and home predictions
                val fullRanked = engine.rankApps(
                    installedPackages = visiblePkgSet,
                    excludedPackages = emptySet(),
                    events = events,
                    transitionsFromPrevious = transitionsFromPrev,
                    feedbackByPackage = feedbackMap,
                    context = ctx,
                    useContextSignals = settings.useContextSignals,
                    useSequenceLearning = settings.useSequenceLearning,
                    limit = visiblePkgSet.size.coerceAtLeast(1),
                    labelLookup = { pkg -> appIndex[pkg]?.label ?: pkg }
                )
                val scoreMap = fullRanked.associate { it.packageName to it.score }

                // Resolve pinned dock entries (apps + shortcuts/services) while preserving order
                val dockItems: List<ResolvedDockItem> = if (settings.dockEntries.isNotEmpty()) {
                    settings.dockEntries.mapNotNull { entry ->
                        val parent = appIndex[entry.packageName] ?: return@mapNotNull null
                        when (entry) {
                            is DockEntry.App -> ResolvedDockItem(
                                entry = entry,
                                label = parent.label,
                                icon = parent.icon,
                                parentApp = parent
                            )
                            is DockEntry.Shortcut -> {
                                val key = "${entry.packageName}:${entry.shortcutId}"
                                val icon = shortcutIconCache[key] ?: container.appRepository
                                    .loadShortcutIcon(entry.packageName, entry.shortcutId)
                                    ?.also { shortcutIconCache[key] = it }
                                ResolvedDockItem(
                                    entry = entry,
                                    label = entry.label,
                                    icon = icon ?: parent.icon,
                                    parentApp = parent
                                )
                            }
                        }
                    }.take(DockEntry.MAX_DOCK_ITEMS)
                } else {
                    val learned = fullRanked.mapNotNull { appIndex[it.packageName] }.take(4)
                    val fallbackApps = if (learned.size >= 4) {
                        learned
                    } else {
                        (learned + visibleApps).distinctBy { it.packageName }.take(4)
                    }
                    fallbackApps.map { app ->
                        ResolvedDockItem(
                            entry = DockEntry.App(app.packageName),
                            label = app.label,
                            icon = app.icon,
                            parentApp = app
                        )
                    }
                }

                // Exclude full apps already shown in the dock (keep parent apps visible if only a shortcut is pinned)
                val excludedAppPkgs = dockItems
                    .mapNotNull { (it.entry as? DockEntry.App)?.packageName }
                    .toSet()

                val rawPredictions = fullRanked
                    .filter { it.packageName !in excludedAppPkgs }
                    .take(settings.predictionSlots)

                val topScore = rawPredictions.firstOrNull()?.score ?: 1.0
                val denom = max(topScore, 0.001)
                val homePredictions = rawPredictions.map { pred ->
                    pred.copy(confidence = (pred.score / denom).toFloat().coerceIn(0f, 1f))
                }

                val insights = engine.computeInsights(events, topTransitions)
                val filtered = computeDrawerResults(visibleApps, query, category, scoreMap)

                ComputedHomeState(
                    visibleApps = visibleApps,
                    predictions = homePredictions,
                    dockItems = dockItems,
                    scoreMap = scoreMap,
                    contextSnapshot = ctx,
                    insights = insights,
                    searchResults = filtered,
                    mathResult = SmartSearch.evaluateMath(query)
                )
            }

            // Record lightweight impression once per unique suggestion set & hour
            val impKey = "${computed.contextSnapshot.hourOfDay}|${computed.predictions.joinToString(",") { it.packageName }}"
            if (computed.predictions.isNotEmpty() && impKey != lastImpressionKey) {
                lastImpressionKey = impKey
                viewModelScope.launch {
                    container.usageTracker.recordPredictionImpressions(computed.predictions.map { it.packageName })
                }
            }

            // Preserve any newer search query typed while refresh was running
            val latestState = _uiState.value
            val searchUnchanged = latestState.searchQuery == query && latestState.selectedCategory == category
            _uiState.update {
                it.copy(
                    visibleApps = computed.visibleApps,
                    predictions = computed.predictions,
                    dockItems = computed.dockItems,
                    allScores = computed.scoreMap,
                    contextSnapshot = computed.contextSnapshot,
                    insights = computed.insights,
                    searchResults = if (searchUnchanged) computed.searchResults else computeDrawerResults(
                        computed.visibleApps,
                        it.searchQuery,
                        it.selectedCategory,
                        computed.scoreMap
                    ),
                    mathResult = if (searchUnchanged) computed.mathResult else SmartSearch.evaluateMath(it.searchQuery)
                )
            }
        }
    }

    fun getApp(packageName: String): AppInfo? = _uiState.value.appIndex[packageName]

    fun getPredictionFor(packageName: String): PredictionResult? {
        return _uiState.value.predictions.firstOrNull { it.packageName == packageName }
    }

    fun navigateTo(surface: LauncherSurface) {
        _uiState.update {
            it.copy(
                surface = surface,
                searchQuery = if (surface == LauncherSurface.HOME) "" else it.searchQuery,
                searchResults = if (surface == LauncherSurface.HOME) it.visibleApps else it.searchResults,
                mathResult = if (surface == LauncherSurface.HOME) null else it.mathResult
            )
        }
    }

    fun onSearchQueryChanged(query: String) {
        val snapshot = _uiState.value
        _uiState.update {
            it.copy(
                searchQuery = query,
                mathResult = SmartSearch.evaluateMath(query)
            )
        }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val filtered = withContext(Dispatchers.Default) {
                computeDrawerResults(snapshot.visibleApps, query, snapshot.selectedCategory, snapshot.allScores)
            }
            _uiState.update { current ->
                if (current.searchQuery == query) {
                    current.copy(searchResults = filtered)
                } else {
                    current
                }
            }
        }
    }

    fun onCategorySelected(category: AppCategory) {
        val snapshot = _uiState.value
        _uiState.update { it.copy(selectedCategory = category) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val filtered = withContext(Dispatchers.Default) {
                computeDrawerResults(snapshot.visibleApps, snapshot.searchQuery, category, snapshot.allScores)
            }
            _uiState.update { current ->
                if (current.selectedCategory == category) {
                    current.copy(searchResults = filtered)
                } else {
                    current
                }
            }
        }
    }

    fun launchApp(packageName: String, source: LaunchSource) {
        val launched = container.appRepository.launchApp(packageName)
        if (launched) {
            viewModelScope.launch {
                container.usageTracker.recordLaunch(packageName, source)
                refreshIntelligenceAndLists()
            }
        }
        if (source == LaunchSource.SEARCH) {
            onSearchQueryChanged("")
        }
    }

    fun launchDockItem(item: ResolvedDockItem) {
        when (val entry = item.entry) {
            is DockEntry.App -> launchApp(entry.packageName, LaunchSource.DOCK)
            is DockEntry.Shortcut -> {
                val launched = container.appRepository.launchShortcut(entry.packageName, entry.shortcutId)
                if (launched) {
                    viewModelScope.launch {
                        container.usageTracker.recordLaunch(entry.packageName, LaunchSource.DOCK)
                        refreshIntelligenceAndLists()
                    }
                } else {
                    showStatusMessage("Shortcut \"${entry.label}\" is unavailable — opening app instead")
                    launchApp(entry.packageName, LaunchSource.DOCK)
                }
            }
        }
    }

    fun launchShortcut(shortcut: AppShortcutItem) {
        val launched = container.appRepository.launchShortcut(shortcut.packageName, shortcut.id)
        if (launched) {
            dismissAppSheet()
            viewModelScope.launch {
                container.usageTracker.recordLaunch(shortcut.packageName, LaunchSource.DRAWER)
                refreshIntelligenceAndLists()
            }
        } else {
            showStatusMessage("Unable to launch \"${shortcut.label}\"")
        }
    }

    fun openWebSearch(query: String) {
        if (query.isNotBlank()) {
            container.appRepository.openWebSearch(query)
        }
    }

    fun showAppSheet(app: AppInfo) {
        shortcutLoadJob?.cancel()
        val hasShortcuts = container.appRepository.hasShortcutHostPermission()
        _uiState.update {
            it.copy(
                selectedDockShortcutForSheet = null,
                selectedAppForSheet = app,
                selectedAppShortcuts = emptyList(),
                selectedAppShortcutsLoading = hasShortcuts,
                hasShortcutAccess = hasShortcuts
            )
        }
        if (hasShortcuts) {
            shortcutLoadJob = viewModelScope.launch {
                val shortcuts = container.appRepository.loadAppShortcuts(app.packageName)
                shortcuts.forEach { sc ->
                    if (sc.icon != null) {
                        shortcutIconCache["${sc.packageName}:${sc.id}"] = sc.icon
                    }
                }
                _uiState.update { current ->
                    if (current.selectedAppForSheet?.packageName == app.packageName) {
                        current.copy(
                            selectedAppShortcuts = shortcuts,
                            selectedAppShortcutsLoading = false
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    fun showDockShortcutSheet(item: ResolvedDockItem) {
        shortcutLoadJob?.cancel()
        _uiState.update {
            it.copy(
                selectedAppForSheet = null,
                selectedAppShortcuts = emptyList(),
                selectedAppShortcutsLoading = false,
                selectedDockShortcutForSheet = item
            )
        }
    }

    fun dismissAppSheet() {
        shortcutLoadJob?.cancel()
        _uiState.update {
            it.copy(
                selectedAppForSheet = null,
                selectedAppShortcuts = emptyList(),
                selectedAppShortcutsLoading = false,
                selectedDockShortcutForSheet = null
            )
        }
    }

    fun togglePinToDock(packageName: String) {
        toggleDockEntry(DockEntry.App(packageName), label = getApp(packageName)?.label ?: packageName, closeSheet = true)
    }

    fun toggleShortcutInDock(shortcut: AppShortcutItem) {
        if (shortcut.icon != null) {
            shortcutIconCache["${shortcut.packageName}:${shortcut.id}"] = shortcut.icon
        }
        toggleDockEntry(
            entry = DockEntry.Shortcut(
                packageName = shortcut.packageName,
                shortcutId = shortcut.id,
                label = shortcut.label
            ),
            label = shortcut.label,
            closeSheet = false
        )
    }

    fun removeDockEntry(entry: DockEntry) {
        viewModelScope.launch {
            container.preferences.removeDockEntry(entry)
            dismissAppSheet()
            showStatusMessage("Removed from dock")
        }
    }

    private fun toggleDockEntry(entry: DockEntry, label: String, closeSheet: Boolean) {
        val wasInDock = entry.storageKey in latestSettings.dockStorageKeys
        viewModelScope.launch {
            val changed = container.preferences.toggleDockEntry(entry)
            if (!changed) {
                showStatusMessage("Dock is full (max ${DockEntry.MAX_DOCK_ITEMS} items)")
            } else {
                showStatusMessage(if (wasInDock) "Removed \"$label\" from dock" else "Added \"$label\" to dock")
                if (closeSheet) {
                    dismissAppSheet()
                }
            }
        }
    }

    fun toggleHidden(packageName: String) {
        viewModelScope.launch {
            container.preferences.toggleHidden(packageName)
            dismissAppSheet()
        }
    }

    fun openAppInfo(packageName: String) {
        container.appRepository.openAppInfo(packageName)
        dismissAppSheet()
    }

    fun uninstallApp(packageName: String) {
        container.appRepository.uninstallApp(packageName)
        dismissAppSheet()
    }

    fun requestDefaultLauncher() = container.appRepository.requestDefaultLauncher()

    fun openUsageAccessSettings() = container.appRepository.openUsageAccessSettings()

    fun setUseContextSignals(enabled: Boolean) {
        viewModelScope.launch { container.preferences.setUseContextSignals(enabled) }
    }

    fun setUseSequenceLearning(enabled: Boolean) {
        viewModelScope.launch { container.preferences.setUseSequenceLearning(enabled) }
    }

    fun setShowPredictionReasons(enabled: Boolean) {
        viewModelScope.launch { container.preferences.setShowPredictionReasons(enabled) }
    }

    fun setPredictionSlots(count: Int) {
        viewModelScope.launch { container.preferences.setPredictionSlots(count) }
    }

    fun setRefreshRateMode(mode: RefreshRateMode) {
        viewModelScope.launch { container.preferences.setRefreshRateMode(mode) }
    }

    fun setPullDownAction(action: PullDownAction) {
        viewModelScope.launch { container.preferences.setPullDownAction(action) }
    }

    fun resetAllLearnedData() {
        viewModelScope.launch {
            container.usageTracker.resetAllData()
            container.preferences.resetLearningState()
            lastImpressionKey = ""
            refreshIntelligenceAndLists()
        }
    }

    private fun computeDrawerResults(
        visibleApps: List<AppInfo>,
        query: String,
        category: AppCategory,
        scoreMap: Map<String, Double>
    ): List<AppInfo> {
        val byCategory = if (category == AppCategory.ALL) {
            visibleApps
        } else {
            visibleApps.filter { it.category == category }
        }
        return SmartSearch.searchApps(query, byCategory, scoreMap)
    }

    private data class ComputedHomeState(
        val visibleApps: List<AppInfo>,
        val predictions: List<PredictionResult>,
        val dockItems: List<ResolvedDockItem>,
        val scoreMap: Map<String, Double>,
        val contextSnapshot: ContextSnapshot,
        val insights: LauncherInsights,
        val searchResults: List<AppInfo>,
        val mathResult: String?
    )

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LauncherViewModel(container) as T
        }
    }
}
