package com.sor999.dalmoi.platform.tracking

import android.content.Context
import com.sor999.dalmoi.data.remote.apiJson
import com.sor999.dalmoi.domain.model.GeoPoint
import com.sor999.dalmoi.domain.model.distanceMetersTo
import kotlinx.serialization.Serializable

/** Distance over the server-validated points of one run. */
@Serializable
internal data class RunProgress(
    val sessionId: Long,
    val distanceMeters: Double = 0.0,
    val lastLatitude: Double? = null,
    val lastLongitude: Double? = null,
) {
    fun advancedTo(point: GeoPoint): RunProgress {
        val last = if (lastLatitude != null && lastLongitude != null) GeoPoint(lastLatitude, lastLongitude) else null
        return copy(
            distanceMeters = distanceMeters + (last?.distanceMetersTo(point) ?: 0.0),
            lastLatitude = point.latitude,
            lastLongitude = point.longitude,
        )
    }
}

/** Keeps the current run's distance when the system kills and restarts the process. */
internal class RunProgressStore(context: Context) {
    private val preferences = context.getSharedPreferences("run_progress", Context.MODE_PRIVATE)

    fun load(sessionId: Long): RunProgress {
        val saved = preferences.getString(KEY, null)?.let { json ->
            try {
                apiJson.decodeFromString(RunProgress.serializer(), json)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        return saved?.takeIf { it.sessionId == sessionId } ?: RunProgress(sessionId)
    }

    fun save(progress: RunProgress) {
        preferences.edit().putString(KEY, apiJson.encodeToString(RunProgress.serializer(), progress)).apply()
    }

    fun clear() {
        preferences.edit().clear().apply()
    }

    private companion object {
        const val KEY = "progress"
    }
}
