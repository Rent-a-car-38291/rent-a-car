package com.avans.rentacar

import com.avans.rentacar.api.Api
import com.avans.rentacar.api.MemoryTokenStore
import com.avans.rentacar.bookings.Reservation
import com.avans.rentacar.bookings.ReservationStatus
import com.avans.rentacar.bookings.dateText
import com.avans.rentacar.bookings.isNow
import com.avans.rentacar.bookings.whenText
import com.avans.rentacar.cars.Daypart
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BookingsTest {
    private val wed = LocalDate(2026, 11, 11)
    private val morning = Reservation(1, 7, wed, Daypart.MORNING, ReservationStatus.RESERVED)

    @Test
    fun `dates read as Wed 11 Nov 2026`() {
        assertEquals("Wed 11 Nov 2026", dateText(wed))
        assertEquals("Wed 11 Nov 2026 · morning · 06:00 to 12:00", whenText(morning))
    }

    @Test
    fun `a reservation is now only during its own daypart on its own day`() {
        assertFalse(isNow(morning, LocalDateTime(2026, 11, 11, 5, 59)))
        assertTrue(isNow(morning, LocalDateTime(2026, 11, 11, 6, 0)))
        assertTrue(isNow(morning, LocalDateTime(2026, 11, 11, 11, 59)))
        assertFalse(isNow(morning, LocalDateTime(2026, 11, 11, 12, 0)))
        assertFalse(isNow(morning, LocalDateTime(2026, 11, 12, 8, 0)))
        val evening = morning.copy(daypart = Daypart.EVENING)
        assertTrue(isNow(evening, LocalDateTime(2026, 11, 11, 23, 59)))
        assertFalse(isNow(morning.copy(status = ReservationStatus.CANCELLED), LocalDateTime(2026, 11, 11, 8, 0)))
    }

    @Test
    fun `the list asks for one status and reads rows with and without the car`() = runTest {
        var query = ""
        val api = Api("http://api", MemoryTokenStore("abc"), MockEngine { request ->
            query = request.url.encodedQuery
            respond(
                """[{"id":1,"carId":7,"userId":2,"date":"2026-11-11","daypart":"MORNING","status":"RESERVED","carBrand":"Tesla Model 3","carPhotoUrl":"/images/a.jpg"},
                    {"id":2,"carId":9,"userId":2,"date":"2026-11-13","daypart":"EVENING","status":"RESERVED"}]""",
                headers = headersOf(HttpHeaders.ContentType to listOf("application/json"), "X-Total-Count" to listOf("34")),
            )
        })
        val page = api.reservations(ReservationStatus.RESERVED, offset = 20)
        assertEquals("status=RESERVED&limit=20&offset=20", query)
        assertEquals(34, page.total)
        assertEquals(listOf("tesla model 3", "car 9"), page.items.map { it.carName })
        assertEquals(Daypart.EVENING, page.items[1].daypart)
    }
}
