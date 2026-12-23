package com.senselauncher.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface UsageDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLaunchEvent(event: LaunchEventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLaunchEvents(events: List<LaunchEventEntity>)

    @Query("SELECT * FROM launch_events WHERE timestamp >= :sinceTimestamp ORDER BY timestamp DESC")
    suspend fun getEventsSince(sinceTimestamp: Long): List<LaunchEventEntity>

    @Query("SELECT * FROM launch_events ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatestEvent(): LaunchEventEntity?

    @Query("SELECT COUNT(*) FROM launch_events")
    fun observeTotalLaunchCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM launch_events WHERE source = 'SYSTEM_HISTORY'")
    suspend fun countImportedHistory(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFeedback(feedback: AppFeedbackEntity)

    @Query("SELECT * FROM app_feedback WHERE packageName = :packageName")
    suspend fun getFeedback(packageName: String): AppFeedbackEntity?

    @Query("SELECT * FROM app_feedback")
    suspend fun getAllFeedback(): List<AppFeedbackEntity>

    @Query("SELECT * FROM app_transitions WHERE fromPackage = :fromPackage ORDER BY count DESC")
    suspend fun getTransitionsFrom(fromPackage: String): List<AppTransitionEntity>

    @Query("SELECT * FROM app_transitions ORDER BY count DESC LIMIT 10")
    suspend fun getTopTransitions(): List<AppTransitionEntity>

    @Query("SELECT * FROM app_transitions")
    suspend fun getAllTransitions(): List<AppTransitionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransition(transition: AppTransitionEntity)

    @Query("DELETE FROM launch_events WHERE timestamp < :olderThanTimestamp")
    suspend fun pruneOldEvents(olderThanTimestamp: Long)

    @Query("DELETE FROM launch_events")
    suspend fun clearLaunchEvents()

    @Query("DELETE FROM app_feedback")
    suspend fun clearFeedback()

    @Query("DELETE FROM app_transitions")
    suspend fun clearTransitions()
}
