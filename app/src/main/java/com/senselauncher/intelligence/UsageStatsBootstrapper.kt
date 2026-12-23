package com.senselauncher.intelligence

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import com.senselauncher.data.db.AppTransitionEntity
import com.senselauncher.data.db.LaunchEventEntity
import com.senselauncher.data.db.UsageDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * Bootstraps the local learning database from Android's UsageStatsManager
 * when the user grants Usage Access, so predictions are smart on Day 1.
 */
class UsageStatsBootstrapper(
    private val context: Context,
    private val dao: UsageDao
) {
    fun hasUsageAccessPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    suspend fun importRecentHistory(daysBack: Int = 21): Int = withContext(Dispatchers.IO) {
        if (!hasUsageAccessPermission()) return@withContext 0
        if (dao.countImportedHistory() > 0) return@withContext 0

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return@withContext 0

        val endTime = System.currentTimeMillis()
        val startTime = endTime - (daysBack.toLong() * 86_400_000L)
        val usageEvents = usm.queryEvents(startTime, endTime) ?: return@withContext 0

        val event = UsageEvents.Event()
        val importedEvents = mutableListOf<LaunchEventEntity>()
        val transitionCounts = mutableMapOf<Pair<String, String>, Pair<Int, Long>>()

        var previousPkg: String? = null
        var previousTs = 0L
        val calendar = Calendar.getInstance()
        val ownPackage = context.packageName

        while (usageEvents.hasNextEvent()) {
            usageEvents.getNextEvent(event)
            val isResume = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            } else {
                @Suppress("DEPRECATION")
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            }
            val pkg = event.packageName ?: continue

            if (!isResume || pkg == ownPackage) continue
            // Deduplicate rapid same-app activity transitions within 15 seconds
            if (pkg == previousPkg && (event.timeStamp - previousTs) < 15_000L) continue

            val validPrevious = if (
                previousPkg != null &&
                previousPkg != pkg &&
                (event.timeStamp - previousTs) <= 20 * 60 * 1000L
            ) {
                previousPkg
            } else {
                null
            }

            calendar.timeInMillis = event.timeStamp
            val hour = calendar.get(Calendar.HOUR_OF_DAY)
            val dow = calendar.get(Calendar.DAY_OF_WEEK)
            val isWeekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY

            importedEvents.add(
                LaunchEventEntity(
                    packageName = pkg,
                    timestamp = event.timeStamp,
                    hourOfDay = hour,
                    dayOfWeek = dow,
                    isWeekend = isWeekend,
                    previousPackage = validPrevious,
                    isCharging = false,
                    batteryPercent = -1,
                    networkType = "UNKNOWN",
                    headphonesConnected = false,
                    source = LaunchSource.SYSTEM_HISTORY.name
                )
            )

            if (validPrevious != null) {
                val key = validPrevious to pkg
                val prev = transitionCounts[key]
                transitionCounts[key] = ((prev?.first ?: 0) + 1) to event.timeStamp
            }

            previousPkg = pkg
            previousTs = event.timeStamp
        }

        // Keep at most the most recent 1,500 events to stay ultra-lightweight
        val trimmed = if (importedEvents.size > 1500) {
            importedEvents.takeLast(1500)
        } else {
            importedEvents
        }

        if (trimmed.isNotEmpty()) {
            dao.insertLaunchEvents(trimmed)
        }

        for ((pair, stats) in transitionCounts) {
            dao.upsertTransition(
                AppTransitionEntity(
                    fromPackage = pair.first,
                    toPackage = pair.second,
                    count = stats.first,
                    lastOccurredAt = stats.second
                )
            )
        }

        trimmed.size
    }
}
