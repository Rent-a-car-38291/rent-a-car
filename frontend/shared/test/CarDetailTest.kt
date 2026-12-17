package com.avans.rentacar

import com.avans.rentacar.api.ApiJson
import com.avans.rentacar.cars.CarDetails
import com.avans.rentacar.cars.CarRatings
import com.avans.rentacar.cars.Fact
import com.avans.rentacar.cars.Quote
import com.avans.rentacar.cars.energyFacts
import com.avans.rentacar.cars.euros
import com.avans.rentacar.cars.facts
import com.avans.rentacar.cars.parseDistance
import com.avans.rentacar.cars.sentence
import com.avans.rentacar.cars.stars
import com.avans.rentacar.cars.summary
import com.avans.rentacar.detail.tileAt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CarDetailTest {
    // GET /cars/{id} as the API sends it, with the type-specific fields of each type.
    private fun car(type: String, energy: String, status: String = "Available") = ApiJson.decodeFromString<CarDetails>(
        """{"type":"$type","id":3,"ownerId":null,"organizationId":1,"brand":"Skoda Octavia","licensePlate":"R-774-AV","mileage":98400,"lastServiceKm":98400,
           "status":"$status","rate":36.0,"location":{"latitude":51.5857,"longitude":4.7932},"doors":5,"bodyStyle":"Stationwagon","modelYear":2020,
           "power":110,"transmission":"Automatic","color":"Silver",$energy,"purchasePrice":28000.0,"insurancePerYear":820.0,"roadTaxPerYear":540.0,
           "maintenancePerYear":610.0,"serviceDue":true,"images":["/images/a.png","/images/b.png"],"averageRating":4.3}""",
    )

    private val combustion = car("ICE", """"fuelType":"Diesel","tankCapacityLitres":45.0,"consumptionLitresPer100Km":4.6""")
    private val electric = car("BEV", """"batteryCapacityKwh":77.4,"consumptionKwhPer100Km":16.5""")
    private val hydrogen = car("FCEV", """"tankCapacityKg":5.6,"consumptionKgPer100Km":0.84""", status = "Maintenance")

    @Test
    fun `combustion shows fuel type tank size and consumption`() {
        assertEquals(listOf(Fact("fuel", "diesel"), Fact("tank", "45 l"), Fact("consumption", "4.6 l/100 km")), combustion.energyFacts())
    }

    @Test
    fun `electric shows battery size and consumption`() {
        assertEquals(listOf(Fact("battery", "77.4 kWh"), Fact("consumption", "16.5 kWh/100 km")), electric.energyFacts())
    }

    @Test
    fun `hydrogen shows tank size and consumption`() {
        assertEquals(listOf(Fact("tank", "5.6 kg"), Fact("consumption", "0.8 kg/100 km")), hydrogen.energyFacts())
    }

    @Test
    fun `every car shows the common facts then its own`() {
        val facts = combustion.facts(costPerKm = 0.0828).associate { it.label to it.value }
        assertEquals("combustion", facts["type"])
        assertEquals("R-774-AV", facts["license plate"])
        assertEquals("98,400 km", facts["mileage"])
        assertEquals("110 kW", facts["power"])
        assertEquals("€36.00 per daypart", facts["rate"])
        assertEquals("€0.08", facts["cost per km"])
        assertEquals("diesel", facts["fuel"])
    }

    @Test
    fun `cost per km says unavailable when it could not be loaded`() {
        assertEquals("unavailable", combustion.facts(costPerKm = null).single { it.label == "cost per km" }.value)
    }

    @Test
    fun `status service and photos come from the API`() {
        assertFalse(combustion.inMaintenance)
        assertTrue(hydrogen.inMaintenance)
        assertTrue(combustion.serviceDue)
        assertEquals(listOf("/images/a.png", "/images/b.png"), combustion.images)
    }

    @Test
    fun `a distance is a plain number from 1 to 10000 km`() {
        assertEquals(120.0, parseDistance("120"))
        assertEquals(12.5, parseDistance(" 12.5 "))
        assertEquals(1.0, parseDistance("1"))
        assertEquals(10_000.0, parseDistance("10000"))
        for (bad in listOf("", "0", "0.5", "10000.5", "10001", "-5", "abc", "1e3", "10,000", "12,5", "0x10", "12."))
            assertNull(parseDistance(bad), bad)
    }

    @Test
    fun `money has two decimals and thousands`() {
        assertEquals("€48.20", euros(48.2))
        assertEquals("€0.07", euros(0.0728))
        assertEquals("€1,048.00", euros(1048.0))
        assertEquals("€0.00", euros(0.0))
    }

    @Test
    fun `the quote sentence`() {
        assertEquals("A trip of 120 km in this car costs about €48.20.", Quote(120.0, 12.2, 36.0, 48.2).sentence())
        assertEquals("A trip of 2,500.5 km in this car costs about €1,036.00.", Quote(2500.5, 1000.0, 36.0, 1036.0).sentence())
    }

    @Test
    fun `ratings summary and stars`() {
        assertEquals("4.3 from 12 ratings", CarRatings(4.3, 12, emptyList()).summary())
        assertEquals("5.0 from 1 rating", CarRatings(5.0, 1, emptyList()).summary())
        assertEquals("No ratings yet.", CarRatings(null, 0, emptyList()).summary())
        assertEquals("★★★☆☆", stars(3))
    }

    @Test
    fun `the map tile of Breda at zoom 15`() {
        val tile = tileAt(51.5857, 4.7932, 15)
        assertEquals(16820, tile.x)
        assertEquals(10884, tile.y)
        assertEquals(0.29f, tile.fx, 0.01f)
        assertEquals(0.74f, tile.fy, 0.01f)
    }
}
