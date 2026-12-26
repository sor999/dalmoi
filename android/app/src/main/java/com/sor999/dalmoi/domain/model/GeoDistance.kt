package com.sor999.dalmoi.domain.model

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val EARTH_RADIUS_METERS = 6_371_008.8

// Matches the server's settlement formula so that live and settled distances agree.
fun GeoPoint.distanceMetersTo(end: GeoPoint): Double {
    val halfLat = sin(Math.toRadians(end.latitude - latitude) / 2)
    val halfLon = sin(Math.toRadians(end.longitude - longitude) / 2)
    val h = halfLat * halfLat +
        cos(Math.toRadians(latitude)) * cos(Math.toRadians(end.latitude)) * halfLon * halfLon
    return EARTH_RADIUS_METERS * 2 * asin(sqrt(h.coerceIn(0.0, 1.0)))
}
