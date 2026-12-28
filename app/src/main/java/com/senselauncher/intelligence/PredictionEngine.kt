package com.senselauncher.intelligence

import com.senselauncher.data.db.AppFeedbackEntity
import com.senselauncher.data.db.AppTransitionEntity
import com.senselauncher.data.db.LaunchEventEntity
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Pure on-device multi-signal ranking engine.
 * Combines:
 *  - Circular time-of-day affinity (Gaussian kernel with sigma = 1.6 hours)
 *  - Day-of-week & weekend routine affinity
 *  - Bigram Markov transition probability ("what you open next")
 *  - Environmental context (headphones, charging, Wi-Fi vs cellular)
 *  - Exponentially time-decayed overall frequency
 *  - Implicit feedback (CTR from prediction taps vs impressions)
 */
class PredictionEngine(
    private val halfLifeDays: Double = 14.0
) {
    private val millisPerDay = 86_400_000.0
    private val decayLambda = ln(2.0) / max(1.0, halfLifeDays)

    fun rankApps(
        installedPackages: Set<String>,
        excludedPackages: Set<String>,
        events: List<LaunchEventEntity>,
        transitionsFromPrevious: List<AppTransitionEntity>,
        feedbackByPackage: Map<String, AppFeedbackEntity>,
        context: ContextSnapshot,
        useContextSignals: Boolean = true,
        useSequenceLearning: Boolean = true,
        limit: Int = 5,
        labelLookup: (String) -> String = { it }
    ): List<PredictionResult> {
        if (installedPackages.isEmpty()) return emptyList()

        val eligibleSet = if (excludedPackages.isEmpty()) {
            installedPackages
        } else {
            installedPackages.filterTo(HashSet()) { it !in excludedPackages }
        }
        if (eligibleSet.isEmpty()) return emptyList()

        val eventsByPkg = events
            .filter { it.packageName in eligibleSet }
            .groupBy { it.packageName }

        val eligibleTransitions = transitionsFromPrevious.filter { it.toPackage in eligibleSet }
        val totalTransitionCount = eligibleTransitions
            .sumOf { it.count }
            .toDouble()

        val transitionMap = eligibleTransitions.associateBy { it.toPackage }

        // Pre-compute max raw frequency for normalization
        val rawResults = eligibleSet.mapNotNull { pkg ->
            val pkgEvents = eventsByPkg[pkg].orEmpty()
            val transition = transitionMap[pkg]
            if (pkgEvents.isEmpty() && transition == null) return@mapNotNull null

            var recencySum = 0.0
            var timeWeightedSum = 0.0
            var dayWeightedSum = 0.0
            var contextWeightedSum = 0.0

            var headphoneMatches = 0.0
            var chargingMatches = 0.0
            var networkMatches = 0.0

            for (ev in pkgEvents) {
                val ageDays = max(0.0, (context.timestamp - ev.timestamp) / millisPerDay)
                val decay = exp(-decayLambda * ageDays)
                recencySum += decay

                // Circular distance on 24-hour clock
                val hourDist = circularHourDistance(ev.hourOfDay, context.hourOfDay)
                val hourKernel = exp(-(hourDist * hourDist) / (2.0 * 1.6 * 1.6))
                timeWeightedSum += decay * hourKernel

                // Day of week + weekend alignment
                val dayMatch = when {
                    ev.dayOfWeek == context.dayOfWeek -> 1.0
                    ev.isWeekend == context.isWeekend -> 0.55
                    else -> 0.15
                }
                dayWeightedSum += decay * dayMatch

                if (useContextSignals) {
                    var ctx = 0.0
                    if (context.headphonesConnected && ev.headphonesConnected) {
                        ctx += 0.55
                        headphoneMatches += decay
                    }
                    if (context.isCharging && ev.isCharging) {
                        ctx += 0.25
                        chargingMatches += decay
                    }
                    if (ev.networkType == context.networkType && context.networkType != "OFFLINE") {
                        ctx += 0.20
                        networkMatches += decay
                    }
                    contextWeightedSum += decay * ctx
                }
            }

            // Normalize conditional affinities with light smoothing
            val smoothDenom = recencySum + 1.5
            val timeAffinity = (timeWeightedSum / smoothDenom)
            val dayAffinity = (dayWeightedSum / smoothDenom)
            val contextScore = if (useContextSignals) (contextWeightedSum / smoothDenom) else 0.0

            // Bigram sequence score (Markov transition from previous app)
            val sequenceScore = if (useSequenceLearning && transition != null && totalTransitionCount > 0.0) {
                val ageDays = max(0.0, (context.timestamp - transition.lastOccurredAt) / millisPerDay)
                val transDecay = exp(-decayLambda * ageDays)
                (transition.count.toDouble() / (totalTransitionCount + 1.0)) * (0.4 + 0.6 * transDecay)
            } else {
                0.0
            }

            // Log-compressed recency-weighted frequency prior
            val freqScore = ln(1.0 + recencySum) / 4.0

            // Implicit feedback multiplier from prediction taps vs impressions
            val fb = feedbackByPackage[pkg]
            val feedbackMultiplier = if (fb != null && fb.predictionImpressions >= 4) {
                val ctr = fb.predictionTaps.toDouble() / fb.predictionImpressions.toDouble()
                // Smoothly scale between 0.85 (ignored often) and 1.25 (tapped often)
                (0.85 + min(0.40, ctr * 0.8)).coerceIn(0.85, 1.25)
            } else {
                1.0
            }

            val baseScore =
                timeAffinity * 0.34 +
                    sequenceScore * 0.30 +
                    freqScore * 0.20 +
                    dayAffinity * 0.10 +
                    contextScore * 0.16

            val finalScore = baseScore * feedbackMultiplier

            // Build human-readable explanations
            val reasons = buildList {
                if (useSequenceLearning && transition != null && transition.count >= 2 && context.previousPackage != null) {
                    add("Often opened after ${labelLookup(context.previousPackage)}")
                }
                if (timeAffinity >= 0.48) {
                    add("Frequently used around ${formatHour(context.hourOfDay)}")
                }
                if (useContextSignals && context.headphonesConnected && headphoneMatches >= 0.7) {
                    add("Headphones connected")
                }
                if (useContextSignals && context.isCharging && chargingMatches >= 0.9) {
                    add("Often used while charging")
                }
                if (dayAffinity >= 0.55 && pkgEvents.size >= 3) {
                    add(if (context.isWeekend) "Weekend routine" else "Weekday routine")
                }
                if (isEmpty() && recencySum > 0.5) {
                    add("Recently active")
                }
            }

            PredictionResult(
                packageName = pkg,
                score = finalScore,
                confidence = 0f, // populated after max-normalization
                reasons = reasons,
                breakdown = ScoreBreakdown(
                    timeAffinity = timeAffinity,
                    dayAffinity = dayAffinity,
                    sequenceScore = sequenceScore,
                    contextScore = contextScore,
                    recencyFrequency = freqScore,
                    feedbackMultiplier = feedbackMultiplier
                )
            )
        }

        val sorted = rawResults.sortedByDescending { it.score }.take(limit)
        val topScore = sorted.firstOrNull()?.score ?: 1.0
        val denom = max(topScore, 0.001)

        return sorted.map { res ->
            res.copy(confidence = (res.score / denom).toFloat().coerceIn(0f, 1f))
        }
    }

    /**
     * Computes summary insights for the Insights screen.
     */
    fun computeInsights(
        events: List<LaunchEventEntity>,
        topTransitions: List<AppTransitionEntity>
    ): LauncherInsights {
        val total = events.size
        val activeApps = events.map { it.packageName }.toSet().size

        val peakHour = events
            .groupingBy { it.hourOfDay }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key

        val mostUsed = events
            .groupingBy { it.packageName }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(5)
            .map { it.key to it.value }

        val transitions = topTransitions.map {
            TransitionInsight(
                fromPackage = it.fromPackage,
                toPackage = it.toPackage,
                count = it.count
            )
        }

        return LauncherInsights(
            totalLaunches = total,
            activeAppsLearned = activeApps,
            peakHour = peakHour,
            topTransitions = transitions,
            mostUsedPackages = mostUsed
        )
    }

    companion object {
        fun circularHourDistance(a: Int, b: Int): Double {
            val diff = abs(a - b)
            return min(diff, 24 - diff).toDouble()
        }

        fun formatHour(hour24: Int): String {
            return when {
                hour24 == 0 -> "12 AM"
                hour24 < 12 -> "$hour24 AM"
                hour24 == 12 -> "12 PM"
                else -> "${hour24 - 12} PM"
            }
        }
    }
}
