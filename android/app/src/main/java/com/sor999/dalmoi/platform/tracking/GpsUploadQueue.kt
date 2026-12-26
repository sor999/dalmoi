package com.sor999.dalmoi.platform.tracking

import com.sor999.dalmoi.domain.model.ApiFailure
import com.sor999.dalmoi.domain.model.ApiFailureKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay

/** Uploads samples in order, holding later samples back while the oldest one is retried. */
internal class GpsUploadQueue(
    private val elapsedMillis: () -> Long,
    private val submit: suspend (GpsSample) -> Boolean,
) {
    private class Entry(val sample: GpsSample, val capturedAtMillis: Long)

    private val entries = Channel<Entry>(CAPACITY, BufferOverflow.DROP_OLDEST)
    private var lastSequence = -1L

    fun offer(sample: GpsSample, capturedAtMillis: Long) {
        if (sample.sequence <= lastSequence) return
        lastSequence = sample.sequence
        entries.trySend(Entry(sample, capturedAtMillis))
    }

    /** Runs until cancelled, or throws the failure that means this run can no longer accept locations. */
    suspend fun drain(onResult: (GpsSample, Boolean) -> Unit, onFailure: () -> Unit) {
        for (entry in entries) {
            // The server rejects older samples, so retrying them would only delay fresh ones.
            while (elapsedMillis() - entry.capturedAtMillis < MAX_AGE_MILLIS) {
                try {
                    // Resending the same event ID is idempotent even when only the response was lost.
                    onResult(entry.sample, submit(entry.sample))
                    break
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (failure.endsTracking()) throw failure
                    onFailure()
                    if (!failure.isRetryable()) break
                    delay(RETRY_DELAY_MILLIS)
                }
            }
        }
    }

    private fun Exception.isRetryable() =
        this !is ApiFailure || (kind != ApiFailureKind.InvalidInput && kind != ApiFailureKind.Conflict)

    companion object {
        const val MAX_AGE_MILLIS = 120_000L
        const val RETRY_DELAY_MILLIS = 5_000L
        private const val CAPACITY = 128
    }
}

internal fun Exception.endsTracking(): Boolean {
    if (this !is ApiFailure) return false
    return when (kind) {
        ApiFailureKind.Unauthorized, ApiFailureKind.Forbidden, ApiFailureKind.NotFound -> true
        else -> code == "PARTICIPANT_NOT_RUNNING" || code == "SESSION_NOT_RUNNING"
    }
}
