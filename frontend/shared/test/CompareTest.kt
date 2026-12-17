package com.avans.rentacar

import com.avans.rentacar.cars.TypeComparison
import com.avans.rentacar.compare.formatEuro
import com.avans.rentacar.compare.formatKg
import com.avans.rentacar.compare.lowestTypes
import com.avans.rentacar.compare.parseDistance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CompareTest {
    @Test
    fun `a distance in range parses, with a comma as decimal point too`() {
        assertEquals(12.5, parseDistance("12,5"))
        assertEquals(10_000.0, parseDistance("10000"))
    }

    @Test
    fun `a distance outside 1 to 10000 km or not a number is rejected`() {
        assertNull(parseDistance("0"))
        assertNull(parseDistance("10001"))
        assertNull(parseDistance("far"))
        assertNull(parseDistance(""))
    }

    @Test
    fun `money and CO2 show two decimals`() {
        assertEquals("€5.25", formatEuro(5.25))
        assertEquals("€12.00", formatEuro(12.0))
        assertEquals("13.80 kg", formatKg(13.8))
    }

    @Test
    fun `the cheapest type is marked, and all tied types count`() {
        val types = listOf(
            TypeComparison("BEV", 3, 9.0, 0.0),
            TypeComparison("ICE", 2, 7.5, 40.0),
            TypeComparison("FCEV", 1, 7.5, 12.0),
        )
        assertEquals(setOf("ICE", "FCEV"), lowestTypes(types) { it.averageCost })
        assertEquals(setOf("BEV"), lowestTypes(types) { it.co2Kg })
    }

    @Test
    fun `the only available type is both cheapest and cleanest`() {
        val onlyType = listOf(TypeComparison("BEV", 1, 9.0, 0.0))

        assertEquals(setOf("BEV"), lowestTypes(onlyType) { it.averageCost })
        assertEquals(setOf("BEV"), lowestTypes(onlyType) { it.co2Kg })
    }
}
