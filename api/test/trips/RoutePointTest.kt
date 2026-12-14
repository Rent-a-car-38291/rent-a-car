package com.example.trips

import kotlin.test.*

class RoutePointTest {
    @Test
    fun TheEdgesOfTheWorldAreValid() {
        assertTrue(RoutePoint(-90.0, -180.0).isValid())
        assertTrue(RoutePoint(90.0, 180.0).isValid())
        assertTrue(RoutePoint(0.0, 0.0).isValid())
    }

    @Test
    fun ALatitudeBeyondThePolesIsInvalid() {
        assertFalse(RoutePoint(-90.0001, 5.0).isValid())
        assertFalse(RoutePoint(90.0001, 5.0).isValid())
    }

    @Test
    fun ALongitudeBeyondTheDateLineIsInvalid() {
        assertFalse(RoutePoint(52.0, -180.0001).isValid())
        assertFalse(RoutePoint(52.0, 180.0001).isValid())
    }

    @Test
    fun NotANumberOrInfinityIsInvalid() {
        assertFalse(RoutePoint(Double.NaN, 5.0).isValid())
        assertFalse(RoutePoint(52.0, Double.POSITIVE_INFINITY).isValid())
    }
}
