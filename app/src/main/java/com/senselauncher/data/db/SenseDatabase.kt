package com.senselauncher.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        LaunchEventEntity::class,
        AppFeedbackEntity::class,
        AppTransitionEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SenseDatabase : RoomDatabase() {
    abstract fun usageDao(): UsageDao

    companion object {
        @Volatile
        private var instance: SenseDatabase? = null

        fun getInstance(context: Context): SenseDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SenseDatabase::class.java,
                    "sense_launcher.db"
                ).fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
