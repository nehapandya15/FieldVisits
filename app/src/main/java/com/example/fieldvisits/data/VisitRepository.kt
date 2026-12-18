package com.example.fieldvisits.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Clock
import java.util.UUID

class VisitRepository(
    private val dao: VisitDao,
    private val endpoint: FakeVisitEndpoint,
    private val clock: Clock,
    private val dispatcher: CoroutineDispatcher,
) {
    private val syncMutex = Mutex()
    private val loopLock = Any()
    private var retryJob: Job? = null

    suspend fun saveVisit(shopName: String, outcome: String, note: String?): Visit = withContext(dispatcher) {
        Visit(
            id = UUID.randomUUID().toString(),
            shopName = shopName,
            outcome = outcome,
            note = note,
            createdAt = clock.millis(),
            status = SyncStatus.PENDING,
        ).also { dao.insert(it) }
    }

    fun observeToday(): Flow<List<Visit>> {
        val range = todayRange(clock, clock.zone)
        return dao.observeVisitsForDay(range.startInclusive, range.endExclusive)
    }

    /** Syncs every currently pending or failed visit. True means no non-synced rows remain. */
    suspend fun syncPending(): Boolean = withContext(dispatcher) {
        syncMutex.withLock {
            val visits = dao.getAllNotSynced()
            for (visit in visits) {
                val result = try {
                    endpoint.upload(visit)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Result.failure(error)
                }

                result.fold(
                    onSuccess = {
                        dao.updateSyncState(visit.id, SyncStatus.SYNCED, visit.attempts, null)
                    },
                    onFailure = { error ->
                        dao.updateSyncState(
                            visit.id,
                            SyncStatus.FAILED,
                            visit.attempts + 1,
                            error.message ?: error::class.java.simpleName,
                        )
                    },
                )
            }
            dao.getAllNotSynced().isEmpty()
        }
    }

    /**
     * Starts or restarts the retry loop in the caller-owned scope. Restarting cancels the
     * current loop and resets its first wait to two seconds. The sync mutex serializes any
     * in-flight sync with its replacement loop.
     */
    fun restartSyncLoop(scope: CoroutineScope) {
        synchronized(loopLock) {
            retryJob?.cancel()
            retryJob = scope.launch(dispatcher) {
                var backoffMillis = INITIAL_BACKOFF_MILLIS
                while (true) {
                    if (syncPending()) return@launch
                    delay(backoffMillis)
                    backoffMillis = (backoffMillis * 2).coerceAtMost(MAX_BACKOFF_MILLIS)
                }
            }
        }
    }

    fun stopSyncLoop() {
        synchronized(loopLock) {
            retryJob?.cancel()
            retryJob = null
        }
    }

    companion object {
        private const val INITIAL_BACKOFF_MILLIS = 2_000L
        private const val MAX_BACKOFF_MILLIS = 60_000L
    }
}
