package com.avans.rentacar.bookings

import com.avans.rentacar.cars.Daypart
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable

enum class ReservationStatus(val label: String) {
    RESERVED("reserved"),
    COMPLETED("done"),
    CANCELLED("cancelled"),
}

/** One row of `GET /reservations`. The car's brand and photo arrive with #159; until then they are null. */
@Serializable
data class Reservation(
    val id: Int,
    val carId: Int,
    val date: LocalDate,
    val daypart: Daypart,
    val status: ReservationStatus,
    val carBrand: String? = null,
    val carPhotoUrl: String? = null,
) {
    val carName: String get() = carBrand?.lowercase() ?: "car $carId"
}

/** The three tabs of page 10, each one status of the API. */
enum class BookingTab(val status: ReservationStatus, val label: String, val empty: String) {
    Upcoming(ReservationStatus.RESERVED, "upcoming", "Nothing booked yet."),
    Done(ReservationStatus.COMPLETED, "done", "No trips driven yet."),
    Cancelled(ReservationStatus.CANCELLED, "cancelled", "Nothing cancelled."),
}

/** "Wed 11 Nov 2026", as every page shows a date. */
fun dateText(date: LocalDate): String {
    val day = date.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
    val month = date.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
    return "$day ${date.day} $month ${date.year}"
}

/** "Wed 11 Nov 2026 · morning · 06:00 to 12:00". */
fun whenText(r: Reservation): String = "${dateText(r.date)} · ${r.daypart.label} · ${r.daypart.hours}"

/** An upcoming reservation whose daypart is going on right now. [now] is local time, like the API's dayparts. */
fun isNow(r: Reservation, now: LocalDateTime): Boolean {
    // The dayparts are six hours each from 06:00, in order: morning, afternoon, evening.
    val from = 6 + r.daypart.ordinal * 6
    return r.status == ReservationStatus.RESERVED && r.date == now.date && now.hour in from until from + 6
}
