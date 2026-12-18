package com.example.fieldvisits.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class VisitRepositoryTest {
    @Test
    fun offlineSaveIsRetainedAsFailed() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dao = FakeVisitDao()
        val endpoint = FakeVisitEndpoint(delayMillis = 0).apply { offlineMode = true }
        val repository = repository(dao, endpoint, dispatcher)

        val saved = repository.saveVisit("Corner Shop", "Sale", null)
        val allSynced = repository.syncPending()

        assertFalse(allSynced)
        val stored = dao.find(saved.id)
        assertNotNull(stored)
        assertEquals(SyncStatus.FAILED, stored?.status)
        assertEquals(1, stored?.attempts)
        assertEquals("No signal", stored?.lastError)
    }

    @Test
    fun failedVisitCanBeRetriedSuccessfully() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dao = FakeVisitDao()
        val endpoint = FakeVisitEndpoint(delayMillis = 0).apply { offlineMode = true }
        val repository = repository(dao, endpoint, dispatcher)
        val saved = repository.saveVisit("Corner Shop", "Sale", null)

        assertFalse(repository.syncPending())
        endpoint.offlineMode = false
        assertTrue(repository.syncPending())

        val stored = dao.find(saved.id)
        assertEquals(SyncStatus.SYNCED, stored?.status)
        assertEquals(1, stored?.attempts)
        assertEquals(null, stored?.lastError)
    }

    @Test
    fun retryingAnAcceptedVisitDoesNotCreateADuplicate() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dao = FakeVisitDao()
        val endpoint = FakeVisitEndpoint(delayMillis = 0)
        val repository = repository(dao, endpoint, dispatcher)
        val saved = repository.saveVisit("Corner Shop", "Sale", null)

        assertTrue(repository.syncPending())
        dao.updateSyncState(saved.id, SyncStatus.PENDING, saved.attempts, null)
        assertTrue(repository.syncPending())

        assertEquals(1, endpoint.acceptedCount)
        assertEquals(setOf(saved.id), endpoint.acceptedIds)
    }

    @Test
    fun retryLoopUsesExponentialBackoffCappedAtSixtySecondsAndStopsWhenSynced() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dao = FakeVisitDao()
        dao.insert(visit())
        val endpoint = FakeVisitEndpoint(delayMillis = 0).apply { offlineMode = true }
        val repository = repository(dao, endpoint, dispatcher)

        repository.restartSyncLoop(this)
        runCurrent()
        assertEquals(1, dao.findAll().single().attempts)

        advanceTimeBy(1_999); runCurrent()
        assertEquals(1, dao.findAll().single().attempts)
        advanceTimeBy(1); runCurrent() // t = 2s
        assertEquals(2, dao.findAll().single().attempts)
        advanceTimeBy(4_000); runCurrent() // t = 6s
        assertEquals(3, dao.findAll().single().attempts)
        advanceTimeBy(8_000); runCurrent() // t = 14s
        assertEquals(4, dao.findAll().single().attempts)
        advanceTimeBy(16_000); runCurrent() // t = 30s
        assertEquals(5, dao.findAll().single().attempts)
        advanceTimeBy(32_000); runCurrent() // t = 62s
        assertEquals(6, dao.findAll().single().attempts)
        advanceTimeBy(60_000); runCurrent() // t = 122s; delay capped
        assertEquals(7, dao.findAll().single().attempts)

        endpoint.offlineMode = false
        advanceTimeBy(60_000); runCurrent() // t = 182s, next attempt succeeds
        assertEquals(SyncStatus.SYNCED, dao.findAll().single().status)
        val syncedAttempts = dao.findAll().single().attempts
        advanceTimeBy(180_000); runCurrent()
        assertEquals(syncedAttempts, dao.findAll().single().attempts)
        repository.stopSyncLoop()
    }

    @Test
    fun todayRangeUsesLocalMidnightBoundaries() {
        val zone = ZoneId.of("America/Los_Angeles")
        val clock = Clock.fixed(Instant.parse("2025-03-08T20:00:00Z"), zone)
        val range = todayRange(clock, zone)
        val localMidnight = Instant.parse("2025-03-08T08:00:00Z").toEpochMilli()
        val justBeforeMidnight = localMidnight - 1

        assertEquals(localMidnight, range.startInclusive)
        assertTrue(justBeforeMidnight < range.startInclusive)
        assertTrue(localMidnight >= range.startInclusive && localMidnight < range.endExclusive)
    }

    private fun repository(
        dao: FakeVisitDao,
        endpoint: FakeVisitEndpoint,
        dispatcher: kotlinx.coroutines.CoroutineDispatcher,
    ) = VisitRepository(
        dao = dao,
        endpoint = endpoint,
        clock = Clock.fixed(Instant.parse("2025-03-08T20:00:00Z"), ZoneId.of("America/Los_Angeles")),
        dispatcher = dispatcher,
    )

    private fun visit(id: String = "visit-1") = Visit(
        id = id,
        shopName = "Corner Shop",
        outcome = "Sale",
        createdAt = 1L,
    )

    private class FakeVisitDao : VisitDao {
        private val visits = MutableStateFlow<List<Visit>>(emptyList())

        override suspend fun insert(visit: Visit) {
            visits.value = visits.value + visit
        }

        override fun observeVisitsForDay(startInclusive: Long, endExclusive: Long): Flow<List<Visit>> =
            MutableStateFlow(
                visits.value.filter { it.createdAt >= startInclusive && it.createdAt < endExclusive }
                    .sortedByDescending { it.createdAt },
            )

        override suspend fun getAllNotSynced(): List<Visit> =
            visits.value.filter { it.status != SyncStatus.SYNCED }.sortedBy { it.createdAt }

        override suspend fun updateSyncState(
            id: String,
            status: SyncStatus,
            attempts: Int,
            lastError: String?,
        ) {
            visits.value = visits.value.map { visit ->
                if (visit.id == id) visit.copy(status = status, attempts = attempts, lastError = lastError)
                else visit
            }
        }

        fun find(id: String): Visit? = visits.value.firstOrNull { it.id == id }
        fun findAll(): List<Visit> = visits.value
    }
}
