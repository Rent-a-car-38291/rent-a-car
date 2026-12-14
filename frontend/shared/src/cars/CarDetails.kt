package com.avans.rentacar.cars

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * A car as GET /cars/{id} returns it. One class for the three types: the type-specific fields are
 * null for the other types (the API names them after the unit, see [energyFacts]).
 */
@Serializable
data class CarDetails(
    val id: Int,
    val type: String,
    val ownerId: Int? = null,
    val organizationId: Int? = null,
    val brand: String,
    val licensePlate: String,
    val mileage: Int,
    val status: String,
    val rate: Double,
    val location: Location,
    val doors: Int,
    val bodyStyle: String,
    val modelYear: Int,
    val power: Int,
    val transmission: String,
    val color: String,
    val serviceDue: Boolean = false,
    val images: List<String> = emptyList(),
    val averageRating: Double? = null,
    val fuelType: String? = null,
    val tankCapacityLitres: Double? = null,
    val consumptionLitresPer100Km: Double? = null,
    val batteryCapacityKwh: Double? = null,
    val consumptionKwhPer100Km: Double? = null,
    val tankCapacityKg: Double? = null,
    val consumptionKgPer100Km: Double? = null,
) {
    val inMaintenance: Boolean get() = status == "Maintenance"
    val kind: CarKind? get() = CarKind.entries.find { it.api == type }
}

@Serializable
data class Location(val latitude: Double, val longitude: Double)

/** One fact on Car detail: a small label and its value. */
data class Fact(val label: String, val value: String)

/** The facts every car has, in the order the page shows them. */
fun CarDetails.facts(costPerKm: Double?): List<Fact> = listOf(
    Fact("type", kind?.label ?: type.lowercase()),
    Fact("license plate", licensePlate),
    Fact("body style", bodyStyle.lowercase()),
    Fact("doors", "$doors"),
    Fact("model year", "$modelYear"),
    Fact("power", "$power kW"),
    Fact("gearbox", transmission.lowercase()),
    Fact("color", color.lowercase()),
    Fact("mileage", "${grouped(mileage.toLong())} km"),
    Fact("rate", "${euros(rate)} per daypart"),
    Fact("cost per km", costPerKm?.let { euros(it) } ?: "unavailable"),
) + energyFacts()

/**
 * What differs per type: combustion has a fuel type, tank in litres and consumption in l/100 km,
 * electric a battery in kWh and kWh/100 km, hydrogen a tank in kg and kg/100 km.
 */
fun CarDetails.energyFacts(): List<Fact> = when (kind) {
    CarKind.Combustion -> listOfNotNull(
        fuelType?.let { Fact("fuel", it.lowercase()) },
        tankCapacityLitres?.let { Fact("tank", "${decimal(it)} l") },
        consumptionLitresPer100Km?.let { Fact("consumption", "${decimal(it)} l/100 km") },
    )
    CarKind.Electric -> listOfNotNull(
        batteryCapacityKwh?.let { Fact("battery", "${decimal(it)} kWh") },
        consumptionKwhPer100Km?.let { Fact("consumption", "${decimal(it)} kWh/100 km") },
    )
    CarKind.Hydrogen -> listOfNotNull(
        tankCapacityKg?.let { Fact("tank", "${decimal(it)} kg") },
        consumptionKgPer100Km?.let { Fact("consumption", "${decimal(it)} kg/100 km") },
    )
    null -> emptyList()
}

/** 64300 as "64,300". */
fun grouped(n: Long): String {
    val digits = abs(n).toString().reversed().chunked(3).joinToString(",").reversed()
    return if (n < 0) "-$digits" else digits
}

/** Money as the pages show it: "€1,048.20", always two decimals. */
fun euros(amount: Double): String {
    val cents = (amount * 100).roundToLong()
    val sign = if (cents < 0) "-" else ""
    return "$sign€${grouped(abs(cents) / 100)}.${(abs(cents) % 100).toString().padStart(2, '0')}"
}

/** At most one decimal and none when it is whole: 77.4, 35, 0.9. */
fun decimal(value: Double): String {
    val tenths = (value * 10).roundToLong()
    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${abs(tenths % 10)}"
}
