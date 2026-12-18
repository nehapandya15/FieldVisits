package com.example.fieldvisits.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import java.util.UUID

/** Sync state for a locally stored visit. */
enum class SyncStatus { PENDING, SYNCED, FAILED }

class SyncStatusConverter {
    @TypeConverter
    fun fromSyncStatus(status: SyncStatus): String = status.name

    @TypeConverter
    fun toSyncStatus(value: String): SyncStatus = SyncStatus.valueOf(value)
}

@Entity(tableName = "visits")
@TypeConverters(SyncStatusConverter::class)
data class Visit(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val shopName: String,
    val outcome: String,
    val note: String? = null,
    val createdAt: Long,
    val status: SyncStatus = SyncStatus.PENDING,
    val attempts: Int = 0,
    val lastError: String? = null,
)
