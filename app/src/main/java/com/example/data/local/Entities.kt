package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "brilliant_call_logs")
data class BrilliantCallLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val number: String,
    val displayName: String? = null,
    val callType: Int, // 1 = Incoming, 2 = Outgoing, 3 = Missed, 5 = Rejected
    val timestamp: Long = System.currentTimeMillis(),
    val durationSec: Long = 0L,
    val source: String = "BRILLIANT_OUT", // BRILLIANT_OUT, BRILLIANT_IN
    val rateNote: String? = null
)

@Entity(tableName = "favorite_contacts")
data class FavoriteContactEntity(
    @PrimaryKey val numberKey: String,
    val name: String,
    val number: String,
    val colorIndex: Int = 0,
    val addedAt: Long = System.currentTimeMillis()
)
