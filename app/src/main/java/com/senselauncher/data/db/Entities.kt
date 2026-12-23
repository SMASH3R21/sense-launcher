package com.senselauncher.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "launch_events",
    indices = [
        Index("packageName"),
        Index("timestamp"),
        Index(value = ["hourOfDay", "dayOfWeek"])
    ]
)
data class LaunchEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val packageName: String,
    val timestamp: Long,
    val hourOfDay: Int,           // 0..23
    val dayOfWeek: Int,           // Calendar.SUNDAY (1)..Calendar.SATURDAY (7)
    val isWeekend: Boolean,
    val previousPackage: String?, // For bigram sequence learning
    val isCharging: Boolean,
    val batteryPercent: Int,
    val networkType: String,      // "WIFI", "CELLULAR", "OFFLINE"
    val headphonesConnected: Boolean,
    val source: String            // "PREDICTION", "DOCK", "SEARCH", "DRAWER", "SYSTEM_HISTORY"
)

@Entity(tableName = "app_feedback")
data class AppFeedbackEntity(
    @PrimaryKey val packageName: String,
    val predictionTaps: Int = 0,
    val predictionImpressions: Int = 0,
    val totalLaunches: Int = 0,
    val lastLaunchedAt: Long = 0L
)

@Entity(
    tableName = "app_transitions",
    primaryKeys = ["fromPackage", "toPackage"]
)
data class AppTransitionEntity(
    val fromPackage: String,
    val toPackage: String,
    val count: Int,
    val lastOccurredAt: Long
)
