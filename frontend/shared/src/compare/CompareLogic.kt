package com.avans.rentacar.compare

import com.avans.rentacar.cars.TypeComparison
import kotlin.math.roundToLong

/** The distance range the comparison accepts, in km. */
const val MinCompareKm = 1.0
const val MaxCompareKm = 10_000.0

/** The distance the person types, or null when it is not a number in range. A comma works as a decimal point too. */
fun parseDistance(text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in MinCompareKm..MaxCompareKm }

/** "€5.25". */
fun formatEuro(value: Double): String = "€" + twoDecimals(value)

/** "13.80 kg". */
fun formatKg(value: Double): String = twoDecimals(value) + " kg"

// Values are never negative here, so no sign to handle.
private fun twoDecimals(value: Double): String {
    val cents = (value * 100).roundToLong()
    return "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
}

/** The types with the lowest [value]; ties all count. Nothing is marked when fewer than two types are compared. */
fun lowestTypes(types: List<TypeComparison>, value: (TypeComparison) -> Double): Set<String> {
    if (types.size < 2) return emptySet()
    val lowest = types.minOf(value)
    return types.filter { value(it) == lowest }.map { it.type }.toSet()
}
