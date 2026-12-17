package com.example.trips

import com.example.parsePaging
import com.example.reservations.Daypart
import io.ktor.http.Parameters
import kotlinx.serialization.Serializable
import java.time.LocalDate

// The date is an ISO date (2026-10-12) like on a reservation. carBrand and carPhotoUrl (the car's first photo, a url under
// /images, null when it has none) let the list show the car without another call.
@Serializable
data class TripHistoryItem(
    val id: Int, val reservationId: Int, val carId: Int, val date: String, val daypart: Daypart, val distanceKm: Int, val score: Int,
    val startedAt: String?, val durationMinutes: Int?, val carBrand: String, val carPhotoUrl: String?,
)

// from and to are inclusive dates of the reservation.
data class TripFilter(val from: LocalDate?, val to: LocalDate?, val limit: Int, val offset: Int)

// Failure when a value is invalid (not an ISO date, a limit or offset outside the paging rules, or from after to).
fun parseTripFilter(query: Parameters): Result<TripFilter> = runCatching {
    val from = query["from"]?.let(LocalDate::parse)
    val to = query["to"]?.let(LocalDate::parse)
    val paging = requireNotNull(parsePaging(query))
    require(from == null || to == null || !from.isAfter(to))
    TripFilter(from, to, paging.limit, paging.offset)
}
