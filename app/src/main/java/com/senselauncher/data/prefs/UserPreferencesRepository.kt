package com.senselauncher.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sense_prefs")

data class UserSettings(
    val pinnedDockPackages: List<String> = emptyList(),
    val hiddenPackages: Set<String> = emptySet(),
    val useContextSignals: Boolean = true,
    val useSequenceLearning: Boolean = true,
    val predictionSlots: Int = 5,
    val decayHalfLifeDays: Int = 14,
    val showPredictionReasons: Boolean = true,
    val hasBootstrappedHistory: Boolean = false
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val PINNED_DOCK = stringSetPreferencesKey("pinned_dock")
        val HIDDEN_APPS = stringSetPreferencesKey("hidden_apps")
        val USE_CONTEXT_SIGNALS = booleanPreferencesKey("use_context_signals")
        val USE_SEQUENCE_LEARNING = booleanPreferencesKey("use_sequence_learning")
        val PREDICTION_SLOTS = intPreferencesKey("prediction_slots")
        val DECAY_HALF_LIFE_DAYS = intPreferencesKey("decay_half_life_days")
        val SHOW_REASONS = booleanPreferencesKey("show_reasons")
        val HAS_BOOTSTRAPPED = booleanPreferencesKey("has_bootstrapped")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            pinnedDockPackages = prefs[Keys.PINNED_DOCK]?.toList()?.sorted() ?: emptyList(),
            hiddenPackages = prefs[Keys.HIDDEN_APPS] ?: emptySet(),
            useContextSignals = prefs[Keys.USE_CONTEXT_SIGNALS] ?: true,
            useSequenceLearning = prefs[Keys.USE_SEQUENCE_LEARNING] ?: true,
            predictionSlots = prefs[Keys.PREDICTION_SLOTS] ?: 5,
            decayHalfLifeDays = prefs[Keys.DECAY_HALF_LIFE_DAYS] ?: 14,
            showPredictionReasons = prefs[Keys.SHOW_REASONS] ?: true,
            hasBootstrappedHistory = prefs[Keys.HAS_BOOTSTRAPPED] ?: false
        )
    }

    suspend fun togglePinnedDock(packageName: String) {
        context.dataStore.edit { prefs ->
            val current = (prefs[Keys.PINNED_DOCK] ?: emptySet()).toMutableSet()
            if (current.contains(packageName)) {
                current.remove(packageName)
            } else if (current.size < 5) {
                current.add(packageName)
            }
            prefs[Keys.PINNED_DOCK] = current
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

    suspend fun resetLearningState() {
        context.dataStore.edit { it[Keys.HAS_BOOTSTRAPPED] = false }
    }
}
