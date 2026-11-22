package com.avans.rentacar.cars

import kotlinx.serialization.Serializable

const val MinQuoteKm = 1.0
const val MaxQuoteKm = 10_000.0
const val QuoteDistanceError = "Enter a distance between 1 and 10,000 km."

/** GET /cars/{id}/quote: the energy for the distance plus the rental rate, in EUR. */
@Serializable
data class Quote(val distanceKm: Double, val energyCost: Double, val rentalRate: Double, val total: Double)

// The same plain decimals the API accepts; "1e3", "0x10" or "10,000" are not a distance.
private val DistancePattern = Regex("\\d+(\\.\\d+)?")

/** The distance typed in the field, or null when it is not a number from 1 to 10,000 km. */
fun parseDistance(input: String): Double? =
    input.trim().takeIf(DistancePattern::matches)?.toDoubleOrNull()?.takeIf { it in MinQuoteKm..MaxQuoteKm }

/** "A trip of 120 km in this car costs about €48.20." */
fun Quote.sentence(): String = "A trip of ${grouped(distanceKm)} km in this car costs about ${euros(total)}."

// 120.0 as "120", 12.5 as "12.5", 2500 as "2,500".
private fun grouped(km: Double): String {
    val text = decimal(km)
    return grouped(text.substringBefore('.').toLong()) + text.drop(text.substringBefore('.').length)
}
