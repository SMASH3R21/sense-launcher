package com.senselauncher.intelligence

import com.senselauncher.data.db.AppFeedbackEntity
import com.senselauncher.data.db.AppTransitionEntity
import com.senselauncher.data.db.LaunchEventEntity
import com.senselauncher.data.db.UsageDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class UsageTracker(
    private val dao: UsageDao,
    private val contextSignalProvider: ContextSignalProvider
) {
    private val transitionWindowMillis = 20 * 60 * 1000L // 20 minutes
    private val retentionDays = 120L

    suspend fun recordLaunch(
        packageName: String,
        source: LaunchSource
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val latest = dao.getLatestEvent()

        // Treat previous app as a transition cue only if launched recently
        val previousPackage = if (
            latest != null &&
            latest.packageName != packageName &&
            (now - latest.timestamp) <= transitionWindowMillis
        ) {
            latest.packageName
        } else {
            null
        }

        val snapshot = contextSignalProvider.capture(
            previousPackage = previousPackage,
            nowMillis = now
        )

        dao.insertLaunchEvent(
            LaunchEventEntity(
                packageName = packageName,
                timestamp = snapshot.timestamp,
                hourOfDay = snapshot.hourOfDay,
                dayOfWeek = snapshot.dayOfWeek,
                isWeekend = snapshot.isWeekend,
                previousPackage = previousPackage,
                isCharging = snapshot.isCharging,
                batteryPercent = snapshot.batteryPercent,
                networkType = snapshot.networkType,
                headphonesConnected = snapshot.headphonesConnected,
                source = source.name
            )
        )

        // Update bigram transition count
        if (previousPackage != null) {
            val existingTransitions = dao.getTransitionsFrom(previousPackage)
            val match = existingTransitions.firstOrNull { it.toPackage == packageName }
            dao.upsertTransition(
                AppTransitionEntity(
                    fromPackage = previousPackage,
                    toPackage = packageName,
                    count = (match?.count ?: 0) + 1,
                    lastOccurredAt = now
                )
            )
        }

        // Update implicit feedback counters
        val existingFb = dao.getFeedback(packageName) ?: AppFeedbackEntity(packageName = packageName)
        dao.upsertFeedback(
            existingFb.copy(
                predictionTaps = existingFb.predictionTaps + if (source == LaunchSource.PREDICTION) 1 else 0,
                totalLaunches = existingFb.totalLaunches + 1,
                lastLaunchedAt = now
            )
        )

        // Keep DB lean (120-day rolling window)
        val cutoff = now - (retentionDays * 86_400_000L)
        dao.pruneOldEvents(cutoff)
    }

    suspend fun recordPredictionImpressions(packageNames: List<String>) = withContext(Dispatchers.IO) {
        for (pkg in packageNames) {
            val existing = dao.getFeedback(pkg) ?: AppFeedbackEntity(packageName = pkg)
            dao.upsertFeedback(
                existing.copy(predictionImpressions = existing.predictionImpressions + 1)
            )
        }
    }

    suspend fun getLatestLaunchedPackage(): String? = withContext(Dispatchers.IO) {
        dao.getLatestEvent()?.packageName
    }

    suspend fun resetAllData() = withContext(Dispatchers.IO) {
        dao.clearLaunchEvents()
        dao.clearFeedback()
        dao.clearTransitions()
    }
}
