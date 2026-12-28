package com.senselauncher.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sense_prefs")

data class UserSettings(
    val dockEntries: List<DockEntry> = emptyList(),
    val hiddenPackages: Set<String> = emptySet(),
    val useContextSignals: Boolean = true,
    val useSequenceLearning: Boolean = true,
    val predictionSlots: Int = 5,
    val decayHalfLifeDays: Int = 14,
    val showPredictionReasons: Boolean = true,
    val hasBootstrappedHistory: Boolean = false,
    val refreshRateMode: RefreshRateMode = RefreshRateMode.ADAPTIVE_120,
    val pullDownAction: PullDownAction = PullDownAction.SPLIT
) {
    val pinnedDockPackages: Set<String>
        get() = dockEntries.filterIsInstance<DockEntry.App>().map { it.packageName }.toSet()

    val dockStorageKeys: Set<String>
        get() = dockEntries.map { it.storageKey }.toSet()
}

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val PINNED_DOCK = stringSetPreferencesKey("pinned_dock")
        val PINNED_DOCK_ORDERED = stringPreferencesKey("pinned_dock_ordered")
        val HIDDEN_APPS = stringSetPreferencesKey("hidden_apps")
        val USE_CONTEXT_SIGNALS = booleanPreferencesKey("use_context_signals")
        val USE_SEQUENCE_LEARNING = booleanPreferencesKey("use_sequence_learning")
        val PREDICTION_SLOTS = intPreferencesKey("prediction_slots")
        val DECAY_HALF_LIFE_DAYS = intPreferencesKey("decay_half_life_days")
        val SHOW_REASONS = booleanPreferencesKey("show_reasons")
        val HAS_BOOTSTRAPPED = booleanPreferencesKey("has_bootstrapped")
        val REFRESH_RATE_MODE = stringPreferencesKey("refresh_rate_mode")
        val PULL_DOWN_ACTION = stringPreferencesKey("pull_down_action")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val orderedRaw = prefs[Keys.PINNED_DOCK_ORDERED]
        val dockEntries = if (orderedRaw != null) {
            DockEntry.deserializeList(orderedRaw)
        } else {
            // Migrate legacy unordered string set on read
            prefs[Keys.PINNED_DOCK]?.toList()?.sorted()?.map { DockEntry.App(it) } ?: emptyList()
        }

        val refreshMode = prefs[Keys.REFRESH_RATE_MODE]
            ?.let { name -> RefreshRateMode.entries.firstOrNull { it.name == name } }
            ?: RefreshRateMode.ADAPTIVE_120

        val pullDownAction = prefs[Keys.PULL_DOWN_ACTION]
            ?.let { name -> PullDownAction.entries.firstOrNull { it.name == name } }
            ?: PullDownAction.SPLIT

        UserSettings(
            dockEntries = dockEntries,
            hiddenPackages = prefs[Keys.HIDDEN_APPS] ?: emptySet(),
            useContextSignals = prefs[Keys.USE_CONTEXT_SIGNALS] ?: true,
            useSequenceLearning = prefs[Keys.USE_SEQUENCE_LEARNING] ?: true,
            predictionSlots = prefs[Keys.PREDICTION_SLOTS] ?: 5,
            decayHalfLifeDays = prefs[Keys.DECAY_HALF_LIFE_DAYS] ?: 14,
            showPredictionReasons = prefs[Keys.SHOW_REASONS] ?: true,
            hasBootstrappedHistory = prefs[Keys.HAS_BOOTSTRAPPED] ?: false,
            refreshRateMode = refreshMode,
            pullDownAction = pullDownAction
        )
    }

    /**
     * Toggles a dock entry (app or shortcut/service) while preserving insertion order.
     * Returns true if added/removed, false if the dock is already at MAX_DOCK_ITEMS.
     */
    suspend fun toggleDockEntry(entry: DockEntry): Boolean {
        var changed = true
        context.dataStore.edit { prefs ->
            val current = readOrderedDockEntries(prefs).toMutableList()
            val idx = current.indexOfFirst { it.storageKey == entry.storageKey }
            if (idx >= 0) {
                current.removeAt(idx)
            } else if (current.size < DockEntry.MAX_DOCK_ITEMS) {
                current.add(entry)
            } else {
                changed = false
                return@edit
            }
            prefs[Keys.PINNED_DOCK_ORDERED] = DockEntry.serializeList(current)
            prefs[Keys.PINNED_DOCK] = current.filterIsInstance<DockEntry.App>()
                .map { it.packageName }
                .toSet()
        }
        return changed
    }

    suspend fun togglePinnedDock(packageName: String): Boolean {
        return toggleDockEntry(DockEntry.App(packageName))
    }

    suspend fun removeDockEntry(entry: DockEntry) {
        context.dataStore.edit { prefs ->
            val current = readOrderedDockEntries(prefs).filterNot { it.storageKey == entry.storageKey }
            prefs[Keys.PINNED_DOCK_ORDERED] = DockEntry.serializeList(current)
            prefs[Keys.PINNED_DOCK] = current.filterIsInstance<DockEntry.App>()
                .map { it.packageName }
                .toSet()
        }
    }

    suspend fun toggleHidden(packageName: String) {
        context.dataStore.edit { prefs ->
            val current = (prefs[Keys.HIDDEN_APPS] ?: emptySet()).toMutableSet()
            if (current.contains(packageName)) {
                current.remove(packageName)
            } else {
                current.add(packageName)
            }
            prefs[Keys.HIDDEN_APPS] = current
        }
    }

    suspend fun setUseContextSignals(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_CONTEXT_SIGNALS] = enabled }
    }

    suspend fun setUseSequenceLearning(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_SEQUENCE_LEARNING] = enabled }
    }

    suspend fun setPredictionSlots(count: Int) {
        context.dataStore.edit { it[Keys.PREDICTION_SLOTS] = count.coerceIn(4, 8) }
    }

    suspend fun setShowPredictionReasons(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_REASONS] = enabled }
    }

    suspend fun setHasBootstrapped(done: Boolean) {
        context.dataStore.edit { it[Keys.HAS_BOOTSTRAPPED] = done }
    }

    suspend fun setRefreshRateMode(mode: RefreshRateMode) {
        context.dataStore.edit { it[Keys.REFRESH_RATE_MODE] = mode.name }
    }

    suspend fun setPullDownAction(action: PullDownAction) {
        context.dataStore.edit { it[Keys.PULL_DOWN_ACTION] = action.name }
    }

    suspend fun resetLearningState() {
        context.dataStore.edit { it[Keys.HAS_BOOTSTRAPPED] = false }
    }

    private fun readOrderedDockEntries(prefs: Preferences): List<DockEntry> {
        val orderedRaw = prefs[Keys.PINNED_DOCK_ORDERED]
        return if (orderedRaw != null) {
            DockEntry.deserializeList(orderedRaw)
        } else {
            prefs[Keys.PINNED_DOCK]?.toList()?.sorted()?.map { DockEntry.App(it) } ?: emptyList()
        }
    }
}
