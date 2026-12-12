package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [BrilliantCallLogEntity::class, FavoriteContactEntity::class],
    version = 1,
    exportSchema = false
)
abstract class PhoneDatabase : RoomDatabase() {
    abstract fun callLogDao(): CallLogDao
    abstract fun favoriteDao(): FavoriteDao

    companion object {
        @Volatile
        private var instance: PhoneDatabase? = null

        fun get(context: Context): PhoneDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PhoneDatabase::class.java,
                    "brilliant_phone.db"
                ).build().also { instance = it }
            }
        }
    }
}
