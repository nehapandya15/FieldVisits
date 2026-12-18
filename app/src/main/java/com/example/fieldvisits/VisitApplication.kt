package com.example.fieldvisits

import android.app.Application
import androidx.room.Room
import com.example.fieldvisits.data.FakeVisitEndpoint
import com.example.fieldvisits.data.VisitDatabase
import com.example.fieldvisits.data.VisitRepository
import kotlinx.coroutines.Dispatchers
import java.time.Clock

class VisitApplication : Application() {
    val endpoint by lazy { FakeVisitEndpoint() }
    private val database by lazy {
        Room.databaseBuilder(this, VisitDatabase::class.java, "visits.db").build()
    }
    val repository by lazy {
        VisitRepository(database.visitDao(), endpoint, Clock.systemDefaultZone(), Dispatchers.IO)
    }
}
