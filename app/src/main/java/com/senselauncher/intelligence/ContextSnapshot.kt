package com.senselauncher.intelligence

enum class LaunchSource {
    PREDICTION,
    DOCK,
    SEARCH,
    DRAWER,
    SYSTEM_HISTORY
}

data class ContextSnapshot(
    val timestamp: Long,
    val hourOfDay: Int,
    val dayOfWeek: Int,
    val isWeekend: Boolean,
    val previousPackage: String?,
    val isCharging: Boolean,
    val batteryPercent: Int,
    val networkType: String, // "WIFI", "CELLULAR", "OFFLINE"
    val headphonesConnected: Boolean
)

data class PredictionResult(
    val packageName: String,
    val score: Double,
    val confidence: Float,        // 0f..1f normalized
    val reasons: List<String>,    // Human-readable explanations
    val breakdown: ScoreBreakdown
)

data class ScoreBreakdown(
    val timeAffinity: Double,
    val dayAffinity: Double,
    val sequenceScore: Double,
    val contextScore: Double,
    val recencyFrequency: Double,
    val feedbackMultiplier: Double
)

data class LauncherInsights(
    val totalLaunches: Int,
    val activeAppsLearned: Int,
    val peakHour: Int?,
    val topTransitions: List<TransitionInsight>,
    val mostUsedPackages: List<Pair<String, Int>>
)

data class TransitionInsight(
    val fromPackage: String,
    val toPackage: String,
    val count: Int
)
