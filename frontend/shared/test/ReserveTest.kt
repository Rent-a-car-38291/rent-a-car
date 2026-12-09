package com.avans.rentacar

import com.avans.rentacar.api.Api
import com.avans.rentacar.api.ApiError
import com.avans.rentacar.api.MemoryTokenStore
import com.avans.rentacar.cars.Daypart
import com.avans.rentacar.reserve.fullDate
import com.avans.rentacar.reserve.hasStarted
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.content.TextContent
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReserveTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun `free dayparts asks for the date and reads the free ones`() = runTest {
        var path = ""
        val api = Api("http://api", MemoryTokenStore("abc"), MockEngine { request ->
            path = request.url.encodedPath + "?" + request.url.encodedQuery
            respond("""{"carId":7,"date":"2026-11-22","freeDayparts":["MORNING","EVENING"]}""", headers = json)
        })

        val free = api.freeDayparts(7, LocalDate(2026, 11, 22))

        assertEquals("/cars/7/availability?date=2026-11-22", path)
        assertEquals(listOf(Daypart.MORNING, Daypart.EVENING), free)
    }

    @Test
    fun `reserve posts the day and daypart, and a taken slot is a 409`() = runTest {
        var sentBody = ""
        var method: HttpMethod? = null
        val api = Api("http://api", MemoryTokenStore("abc"), MockEngine { request ->
            method = request.method
            sentBody = (request.body as TextContent).text
            respond("", HttpStatusCode.Conflict)
        })

        val error = assertFailsWith<ApiError> { api.reserve(7, LocalDate(2026, 11, 22), Daypart.AFTERNOON) }

        assertEquals(HttpMethod.Post, method)
        assertTrue(sentBody.contains("\"date\":\"2026-11-22\"") && sentBody.contains("\"daypart\":\"AFTERNOON\""), sentBody)
        assertEquals(409, error.status)
    }

    @Test
    fun `the date reads like the design`() {
        assertEquals("Wed 11 Nov 2026", fullDate(LocalDate(2026, 11, 11)))
    }

    @Test
    fun `a daypart that has begun today can't be reserved, later ones and other days can`() {
        val today = LocalDate(2026, 11, 22)
        val oneOClock = LocalDateTime(2026, 11, 22, 13, 0)
        assertTrue(hasStarted(Daypart.MORNING, today, oneOClock))
        assertTrue(hasStarted(Daypart.AFTERNOON, today, oneOClock))
        assertFalse(hasStarted(Daypart.EVENING, today, oneOClock))
        assertFalse(hasStarted(Daypart.MORNING, LocalDate(2026, 11, 23), oneOClock))
        assertTrue(hasStarted(Daypart.EVENING, LocalDate(2026, 11, 21), oneOClock))
    }
}
