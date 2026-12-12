package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CallLogDao {
    @Query("SELECT * FROM brilliant_call_logs ORDER BY timestamp DESC LIMIT 200")
    fun observeAll(): Flow<List<BrilliantCallLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: BrilliantCallLogEntity): Long

    @Query("UPDATE brilliant_call_logs SET durationSec = :durationSec, callType = :callType WHERE id = :id")
    suspend fun updateCallOutcome(id: Long, durationSec: Long, callType: Int)

    @Query("SELECT EXISTS(SELECT 1 FROM brilliant_call_logs WHERE number = :number AND callType = :callType AND timestamp BETWEEN :minTs AND :maxTs)")
    suspend fun existsSimilar(number: String, callType: Int, minTs: Long, maxTs: Long): Boolean

    @Query("DELETE FROM brilliant_call_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM brilliant_call_logs")
    suspend fun clearAll()
}

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorite_contacts ORDER BY addedAt ASC")
    fun observeAll(): Flow<List<FavoriteContactEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(fav: FavoriteContactEntity)

    @Query("DELETE FROM favorite_contacts WHERE numberKey = :key")
    suspend fun deleteByKey(key: String)

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_contacts WHERE numberKey = :key)")
    suspend fun exists(key: String): Boolean
}
