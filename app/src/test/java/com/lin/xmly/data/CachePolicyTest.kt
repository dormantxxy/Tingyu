package com.lin.xmly.data

import java.io.EOFException
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CachePolicyTest {
    @Test fun concurrentReservationsAndExactFit() {
        val budget = AudioBudget()
        budget.configure(100, 10)
        budget.reserve(1, 60)
        assertThrows(CacheFull::class.java) { budget.reserve(2, 31) }
        budget.reserve(2, 30)
        budget.commit(1, 60) {}
        budget.commit(2, 30) {}
        assertThrows(CacheFull::class.java) { budget.reserve(3, 1) }
    }

    @Test fun chunkedTransferCancelAndRetry() {
        val budget = AudioBudget()
        budget.configure(100, 0)
        budget.reserve(1, 70)
        budget.reserve(1, 90)
        budget.reserve(2, 10)
        assertThrows(CacheFull::class.java) { budget.reserve(1, 91) }
        budget.release(1)
        budget.reserve(3, 90)
        budget.release(1)
        assertThrows(CacheFull::class.java) { budget.reserve(4, 1) }
    }

    @Test fun lowerLimitDuringDownloadNeverPublishesOrEvicts() {
        val budget = AudioBudget()
        budget.configure(0, 80)
        budget.reserve(1, 120)
        budget.configure(100, 80)
        var published = false
        assertThrows(CacheFull::class.java) { budget.commit(1, 120) { published = true } }
        assertFalse(published)
        budget.release(1)
        budget.configure(0, 80)
        budget.commit(2, 120) { published = true }
        assertTrue(published)
    }

    @Test fun failedMoveDoesNotConsumeBudget() {
        val budget = AudioBudget()
        budget.configure(12, 2)
        assertThrows(IllegalStateException::class.java) { budget.commit(1, 10) { error("rename") } }
        budget.release(1)
        budget.commit(2, 10) {}
    }

    @Test fun retriesAfterShortReadAndServerError() = runBlocking {
        val waits = mutableListOf<Long>()
        val retries = mutableListOf<Int>()
        var attempts = 0
        val bytes = retryCacheDownload(::isTemporaryFailure, { retries.add(it) }, { waits.add(it) }) {
            when (++attempts) {
                1 -> throw EOFException()
                2 -> throw CacheHttpError(503)
                else -> 88L
            }
        }
        assertEquals(88L, bytes)
        assertEquals(listOf(1, 2), retries)
        assertEquals(listOf(1000L, 3000L), waits)
    }

    @Test fun retryBoundAndPermanentFailures() {
        var attempts = 0
        assertThrows(SocketTimeoutException::class.java) {
            runBlocking {
                retryCacheDownload<Unit>(::isTemporaryFailure, {}, {}) {
                    attempts++
                    throw SocketTimeoutException()
                }
            }
        }
        assertEquals(3, attempts)
        for (error in listOf(CacheFull(), CacheHttpError(403), CacheHttpError(401), CacheHttpError(404))) {
            assertFalse(isTemporaryFailure(error))
        }
    }

    @Test fun userCancellationNeverRetries() {
        var attempts = 0
        assertThrows(CancellationException::class.java) {
            runBlocking {
                retryCacheDownload<Unit>({ true }, {}, {}) {
                    attempts++
                    throw CancellationException()
                }
            }
        }
        assertEquals(1, attempts)
    }
}
