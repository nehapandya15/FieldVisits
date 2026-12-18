package com.example.fieldvisits.data

import kotlinx.coroutines.delay
import java.io.IOException

/** In-memory endpoint with stable, idempotent acceptance by visit UUID. */
class FakeVisitEndpoint(
    private val delayMillis: Long = 300L,
    /** When set, every Nth request fails. Null disables deterministic failures. */
    var failEveryNth: Int? = null,
) {
    @Volatile
    var offlineMode: Boolean = false

    private val lock = Any()
    private val accepted = mutableSetOf<String>()
    private var requestCount = 0

    val acceptedIds: Set<String>
        get() = synchronized(lock) { accepted.toSet() }

    val acceptedCount: Int
        get() = synchronized(lock) { accepted.size }

    suspend fun upload(visit: Visit): Result<Unit> {
        if (delayMillis > 0) delay(delayMillis)

        return synchronized(lock) {
            when {
                offlineMode -> Result.failure(IOException("No signal"))
                visit.id in accepted -> Result.success(Unit)
                else -> {
                    requestCount += 1
                    val failureInterval = failEveryNth
                    if (failureInterval != null && failureInterval > 0 && requestCount % failureInterval == 0) {
                        Result.failure(IOException("Simulated endpoint failure"))
                    } else {
                        accepted += visit.id
                        Result.success(Unit)
                    }
                }
            }
        }
    }
}
