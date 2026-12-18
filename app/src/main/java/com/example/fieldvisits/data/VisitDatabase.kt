package com.example.fieldvisits.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(entities = [Visit::class], version = 1, exportSchema = false)
@TypeConverters(SyncStatusConverter::class)
abstract class VisitDatabase : RoomDatabase() {
    abstract fun visitDao(): VisitDao
}
