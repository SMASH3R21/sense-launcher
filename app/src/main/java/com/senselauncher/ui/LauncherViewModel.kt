package com.senselauncher.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.senselauncher.AppContainer
import com.senselauncher.data.apps.AppCategory
import com.senselauncher.data.apps.AppInfo
import com.senselauncher.data.apps.AppRepository
import com.senselauncher.data.prefs.UserSettings
import com.senselauncher.intelligence.ContextSnapshot
import com.senselauncher.intelligence.LaunchSource
import com.senselauncher.intelligence.LauncherInsights
import com.senselauncher.intelligence.PredictionEngine
import com.senselauncher.intelligence.PredictionResult
import com.senselauncher.intelligence.SmartSearch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LauncherSurface {
    HOME,
    DRAWER,
    INSIGHTS
}

data class LauncherUiState(
    val surface: LauncherSurface = LauncherSurface.HOME,
    val isLoading: Boolean = true,
    val allApps: List<AppInfo> = emptyList(),
    val visibleApps: List<AppInfo> = emptyList(),
    val predictions: List<PredictionResult> = emptyList(),
    val dockApps: List<AppInfo> = emptyList(),
    val allScores: Map<String, Double> = emptyMap(),
    val searchQuery: String = "",
    val mathResult: String? = null,
    val selectedCategory: AppCategory = AppCategory.ALL,
    val searchResults: List<AppInfo> = emptyList(),
    val contextSnapshot: ContextSnapshot? = null,
    val settings: UserSettings = UserSettings(),
    val hasUsageAccess: Boolean = false,
    val isDefaultLauncher: Boolean = false,
    val insights: LauncherInsights? = null,
    val selectedAppForSheet: AppInfo? = null,
    val importedCountBanner: Int? = null
)

class LauncherViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val _uiState = MutableStateFlow(LauncherUiState())
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    private val appByPackage = mutableMapOf<String, AppInfo>()
    private var latestSettings = UserSettings()
    private var lastImpressionKey: String = ""

    init {
        viewModelScope.launch {
            container.preferences.settingsFlow.collectLatest { settings ->
                latestSettings = settings
                _uiState.update { it.copy(settings = settings) }
                refreshIntelligenceAndLists()
            }
        }
        viewModelScope.launch {
            AppRepository.packageChanges.collectLatest {
                loadAppsAndRefresh()
            }
        }
        loadAppsAndRefresh()
    }

    fun onResume() {
        val hasUsage = container.usageStatsBootstrapper.hasUsageAccessPermission()
        val isDefault = container.appRepository.isDefaultLauncher()
        _uiState.update {
            it.copy(
                hasUsageAccess = hasUsage,
                isDefaultLauncher = isDefault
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

    fun loadAppsAndRefresh() {
        viewModelScope.launch {
            val apps = container.appRepository.loadLaunchableApps()
            appByPackage.clear()
            apps.forEach { appByPackage[it.packageName] = it }

            _uiState.update {
                it.copy(
                    allApps = apps,
                    isLoading = false,
                    hasUsageAccess = container.usageStatsBootstrapper.hasUsageAccessPermission(),
                    isDefaultLauncher = container.appRepository.isDefaultLauncher()
                )
            }
            refreshIntelligenceAndLists()
        }
    }

    fun refreshIntelligenceAndLists() {
        viewModelScope.launch {
            val settings = latestSettings
            val allApps = _uiState.value.allApps
            if (allApps.isEmpty()) return@launch

            val visibleApps = allApps.filter { it.packageName !in settings.hiddenPackages }
            val visiblePkgSet = visibleApps.map { it.packageName }.toSet()

            val prevPkg = container.usageTracker.getLatestLaunchedPackage()
            val ctx = container.contextSignalProvider.capture(previousPackage = prevPkg)

            val since = ctx.timestamp - (60L * 86_400_000L) // last 60 days
            val events = container.database.usageDao().getEventsSince(since)
            val transitionsFromPrev = if (prevPkg != null) {
                container.database.usageDao().getTransitionsFrom(prevPkg)
            } else {
                emptyList()
            }
            val feedbackMap = container.database.usageDao().getAllFeedback().associateBy { it.packageName }
            val topTransitions = container.database.usageDao().getTopTransitions()

            val engine = PredictionEngine(halfLifeDays = settings.decayHalfLifeDays.toDouble())

            // Full ranking for search boost & cold-start dock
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
                labelLookup = { pkg -> appByPackage[pkg]?.label ?: pkg }
            )
            val scoreMap = fullRanked.associate { it.packageName to it.score }

            // Dock apps: user pinned first, or fallback to top learned apps / first few installed apps
            val dockApps = if (settings.pinnedDockPackages.isNotEmpty()) {
                settings.pinnedDockPackages.mapNotNull { appByPackage[it] }.take(5)
            } else {
                val learned = fullRanked.mapNotNull { appByPackage[it.packageName] }.take(4)
                if (learned.size >= 4) {
                    learned
                } else {
                    (learned + visibleApps).distinctBy { it.packageName }.take(4)
                }
            }
            val dockPkgSet = dockApps.map { it.packageName }.toSet()

            // Home predictions exclude dock & hidden apps so suggestions are always fresh and useful
            val homePredictions = engine.rankApps(
                installedPackages = visiblePkgSet,
                excludedPackages = dockPkgSet,
                events = events,
                transitionsFromPrevious = transitionsFromPrev,
                feedbackByPackage = feedbackMap,
                context = ctx,
                useContextSignals = settings.useContextSignals,
                useSequenceLearning = settings.useSequenceLearning,
                limit = settings.predictionSlots,
                labelLookup = { pkg -> appByPackage[pkg]?.label ?: pkg }
            )

            // Record lightweight impression once per unique suggestion set & hour
            val impKey = "${ctx.hourOfDay}|${homePredictions.joinToString(",") { it.packageName }}"
            if (homePredictions.isNotEmpty() && impKey != lastImpressionKey) {
                lastImpressionKey = impKey
                container.usageTracker.recordPredictionImpressions(homePredictions.map { it.packageName })
            }

            val insights = engine.computeInsights(events, topTransitions)

            val query = _uiState.value.searchQuery
            val category = _uiState.value.selectedCategory
            val filtered = computeDrawerResults(visibleApps, query, category, scoreMap)

            _uiState.update {
                it.copy(
                    visibleApps = visibleApps,
                    predictions = homePredictions,
                    dockApps = dockApps,
                    allScores = scoreMap,
                    contextSnapshot = ctx,
                    insights = insights,
                    searchResults = filtered,
                    mathResult = SmartSearch.evaluateMath(query)
                )
            }
        }
    }

    fun getApp(packageName: String): AppInfo? = appByPackage[packageName]

    fun getPredictionFor(packageName: String): PredictionResult? {
        return _uiState.value.predictions.firstOrNull { it.packageName == packageName }
    }

    fun navigateTo(surface: LauncherSurface) {
        _uiState.update {
            it.copy(
                surface = surface,
                searchQuery = if (surface == LauncherSurface.HOME) "" else it.searchQuery
            )
        }
    }

    fun onSearchQueryChanged(query: String) {
        val state = _uiState.value
        val filtered = computeDrawerResults(state.visibleApps, query, state.selectedCategory, state.allScores)
        _uiState.update {
            it.copy(
                searchQuery = query,
                searchResults = filtered,
                mathResult = SmartSearch.evaluateMath(query)
            )
        }
    }

    fun onCategorySelected(category: AppCategory) {
        val state = _uiState.value
        val filtered = computeDrawerResults(state.visibleApps, state.searchQuery, category, state.allScores)
        _uiState.update {
            it.copy(
                selectedCategory = category,
                searchResults = filtered
            )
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

    fun openWebSearch(query: String) {
        if (query.isNotBlank()) {
            container.appRepository.openWebSearch(query)
        }
    }

    fun showAppSheet(app: AppInfo) {
        _uiState.update { it.copy(selectedAppForSheet = app) }
    }

    fun dismissAppSheet() {
        _uiState.update { it.copy(selectedAppForSheet = null) }
    }

    fun togglePinToDock(packageName: String) {
        viewModelScope.launch {
            container.preferences.togglePinnedDock(packageName)
            dismissAppSheet()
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

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LauncherViewModel(container) as T
        }
    }
}
