package com.sor999.dalmoi.platform.tracking

import com.sor999.dalmoi.domain.model.ApiFailure
import com.sor999.dalmoi.domain.model.ApiFailureKind
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GpsUploadQueueTest {
    private val attempts = mutableListOf<GpsSample>()
    private val accepted = mutableListOf<Long>()
    private var failures = 0

    private fun sample(sequence: Long) = GpsSample("event-$sequence", sequence, 37.5, 127.0, 5.0, "time-$sequence")

    private fun TestScope.queue(failure: (GpsSample) -> Exception?) = GpsUploadQueue({ currentTime }) { sample ->
        attempts += sample
        failure(sample)?.let { throw it }
        true
    }

    private suspend fun GpsUploadQueue.collect() = drain(
        onResult = { sample, valid -> if (valid) accepted += sample.sequence },
        onFailure = { failures++ },
    )

    @Test fun reconnectResendsSameEventsInOrder() = runTest {
        var online = false
        val queue = queue { if (online) null else IOException() }
        backgroundScope.launch { queue.collect() }
        (1L..3L).forEach { queue.offer(sample(it), currentTime) }
        runCurrent()
        assertEquals(emptyList<Long>(), accepted)
        assertEquals(1, failures)

        online = true
        advanceTimeBy(GpsUploadQueue.RETRY_DELAY_MILLIS + 1)
        assertEquals(listOf(1L, 2L, 3L), accepted)
        assertEquals(attempts[0], attempts[1])
    }

    @Test fun samplesTooOldForServerAreDropped() = runTest {
        var online = false
        val queue = queue { if (online) null else IOException() }
        backgroundScope.launch { queue.collect() }
        queue.offer(sample(1), currentTime)
        advanceTimeBy(GpsUploadQueue.MAX_AGE_MILLIS - 1_000)
        queue.offer(sample(2), currentTime)
        advanceTimeBy(2_000)
        online = true
        advanceTimeBy(GpsUploadQueue.RETRY_DELAY_MILLIS + 1)
        assertEquals(listOf(2L), accepted)
    }

    @Test fun rejectedSampleDoesNotBlockNext() = runTest {
        val queue = queue { if (it.sequence == 1L) ApiFailure(ApiFailureKind.InvalidInput) else null }
        backgroundScope.launch { queue.collect() }
        queue.offer(sample(1), currentTime)
        queue.offer(sample(2), currentTime)
        runCurrent()
        assertEquals(listOf(1L, 2L), attempts.map { it.sequence })
        assertEquals(listOf(2L), accepted)
    }

    @Test fun repeatedOrReversedSequenceIsIgnored() = runTest {
        val queue = queue { null }
        backgroundScope.launch { queue.collect() }
        listOf(2L, 2L, 1L, 3L).forEach { queue.offer(sample(it), currentTime) }
        runCurrent()
        assertEquals(listOf(2L, 3L), accepted)
    }

    @Test fun finishedRunStopsUploading() = runTest {
        val finished = ApiFailure(ApiFailureKind.Conflict, "PARTICIPANT_NOT_RUNNING")
        val queue = queue { finished }
        var thrown: Exception? = null
        backgroundScope.launch {
            try {
                queue.collect()
            } catch (failure: ApiFailure) {
                thrown = failure
            }
        }
        queue.offer(sample(1), currentTime)
        queue.offer(sample(2), currentTime)
        runCurrent()
        assertSame(finished, thrown)
        assertEquals(1, attempts.size)
    }
}
