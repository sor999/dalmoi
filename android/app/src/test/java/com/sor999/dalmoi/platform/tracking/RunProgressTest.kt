package com.sor999.dalmoi.platform.tracking

import com.sor999.dalmoi.domain.model.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Test

class RunProgressTest {
    @Test fun firstPointHasNoDistanceAndLaterPointsAccumulate() {
        val first = RunProgress(sessionId = 1).advancedTo(GeoPoint(37.0, 127.0))
        assertEquals(0.0, first.distanceMeters, 0.0)

        // 0.001 degrees of latitude is 111.195 m on the server's mean Earth radius.
        val moved = first.advancedTo(GeoPoint(37.001, 127.0))
        assertEquals(111.195, moved.distanceMeters, 0.01)
        assertEquals(222.390, moved.advancedTo(GeoPoint(37.0, 127.0)).distanceMeters, 0.01)
    }
}
