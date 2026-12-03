package com.avans.rentacar.organizations

import com.avans.rentacar.api.ApiError
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToLong

@Serializable
data class ReportRow(
    val carId: Int,
    val brand: String,
    val licensePlate: String,
    val reservations: Int,
    val trips: Int,
    val totalKm: Long,
    val averageScore: Double? = null,
    val tcoPerYear: Double,
)

enum class ReportColumn(val label: String, val weight: Float = 1f) {
    Brand("brand", 1.6f),
    Plate("license plate", 1.3f),
    Reservations("reservations"),
    Trips("trips"),
    Km("total km"),
    Score("avg score"),
    Cost("cost / year", 1.3f);

    val numeric get() = this != Brand && this != Plate

    fun text(row: ReportRow): String = when (this) {
        Brand -> row.brand.lowercase()
        Plate -> row.licensePlate
        Reservations -> row.reservations.toString()
        Trips -> row.trips.toString()
        Km -> kilometres(row.totalKm)
        Score -> scoreText(row.averageScore)
        Cost -> euros(row.tcoPerYear)
    }

    fun key(row: ReportRow): Comparable<*>? = when (this) {
        Brand -> row.brand.lowercase()
        Plate -> row.licensePlate.lowercase()
        Reservations -> row.reservations
        Trips -> row.trips
        Km -> row.totalKm
        Score -> row.averageScore
        Cost -> row.tcoPerYear
    }
}

data class ReportSort(val column: ReportColumn? = null, val descending: Boolean = false) {
    fun tap(next: ReportColumn) =
        if (next == column) copy(descending = !descending) else ReportSort(next, descending = next.numeric)
}

fun List<ReportRow>.sortedBy(sort: ReportSort): List<ReportRow> {
    val column = sort.column ?: return this
    val (known, unknown) = partition { column.key(it) != null }
    val order = compareBy<ReportRow> { column.key(it) }
    return known.sortedWith(if (sort.descending) order.reversed() else order) + unknown
}

fun totalsOf(rows: List<ReportRow>): ReportRow {
    val scored = rows.filter { it.averageScore != null && it.trips > 0 }
    val scoredTrips = scored.sumOf { it.trips }
    return ReportRow(
        carId = 0,
        brand = "all cars",
        licensePlate = carCount(rows.size),
        reservations = rows.sumOf { it.reservations },
        trips = rows.sumOf { it.trips },
        totalKm = rows.sumOf { it.totalKm },
        averageScore = if (scoredTrips == 0) null else oneDecimal(scored.sumOf { it.averageScore!! * it.trips } / scoredTrips),
        tcoPerYear = rows.sumOf { it.tcoPerYear },
    )
}

fun carCount(cars: Int) = if (cars == 1) "1 car" else "$cars cars"

fun euros(amount: Double): String {
    val cents = abs((amount * 100).roundToLong())
    val sign = if (amount < 0 && cents > 0) "-" else ""
    return "$sign€${grouped(cents / 100)}.${(cents % 100).toString().padStart(2, '0')}"
}

fun kilometres(km: Long) = "${grouped(km)} km"

fun scoreText(score: Double?) = score?.let { oneDecimal(it).toString() } ?: "–"

private fun oneDecimal(value: Double) = (value * 10).roundToLong() / 10.0

private fun grouped(value: Long) = value.toString().reversed().chunked(3).joinToString(",").reversed()

fun reportFileName(organizationId: Int) = "fleet-report-organization-$organizationId.csv"

fun reportError(e: ApiError): ApiError = when (e.status) {
    403 -> ApiError("Only members of this organization can see its fleet report.", status = 403)
    404 -> ApiError("This organization doesn't exist.", status = 404)
    else -> e
}
