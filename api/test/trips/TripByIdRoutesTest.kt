package com.example.trips

import com.example.accounts.UserRepository
import com.example.cars.CarStatus
import com.example.cars.PostgresCarRepository
import com.example.database.TestDatabase
import com.example.database.useTestDatabase
import com.example.reservations.Daypart
import com.example.reservations.ReservationRepository
import com.example.reservations.ZONE
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.*
import org.jetbrains.amper.ktor.module
import java.time.LocalDate
import kotlin.test.*

class TripByIdRoutesTest {
    private val car = PostgresCarRepository(TestDatabase.dataSource).allCars().first { it.status == CarStatus.Available }.id
    private val today = LocalDate.now(ZONE)

    @BeforeTest
    fun reset() = UserRepository(TestDatabase.dataSource).clear()

    private class Renter(val id: Int, val token: String)

    private fun withApp(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        useTestDatabase()
        application { module() }
        block()
    }

    private suspend fun HttpClient.signUp(email: String): Renter {
        val registration = post("/accounts") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Jan","email":"$email","password":"supersecret"}""")
        }
        val id = Json.parseToJsonElement(registration.bodyAsText()).jsonObject["id"]!!.jsonPrimitive.int
        val login = post("/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"$email","password":"supersecret"}""")
        }
        return Renter(id, Json.parseToJsonElement(login.bodyAsText()).jsonObject["token"]!!.jsonPrimitive.content)
    }

    // A reservation straight in the database; a test makes at most three per date.
    private var reservations = 0
    private fun reserve(renter: Renter, date: LocalDate = today): Int =
        ReservationRepository(TestDatabase.dataSource).reserve(car, renter.id, date, Daypart.entries[reservations++ % Daypart.entries.size])!!.id

    private val route = """[{"latitude":52.3676,"longitude":4.9041},{"latitude":52.0907,"longitude":5.1214}]"""

    // Starts and ends a trip of 40 km with 1 hard acceleration and 1 hard brake and the route; returns the trip id.
    private suspend fun HttpClient.drive(renter: Renter, reservation: Int = reserve(renter)): Int {
        post("/reservations/$reservation/trip/start") { bearerAuth(renter.token) }
        val response = post("/reservations/$reservation/trip/end") {
            bearerAuth(renter.token)
            contentType(ContentType.Application.Json)
            setBody("""{"distanceKm":40,"hardAccelerations":1,"hardBrakes":1,"route":$route}""")
        }
        assertEquals(HttpStatusCode.Created, response.status)
        return Json.parseToJsonElement(response.bodyAsText()).jsonObject["trip"]!!.jsonObject["id"]!!.jsonPrimitive.int
    }

    private suspend fun HttpClient.trip(id: Any, token: String? = null): HttpResponse = get("/trips/$id") { token?.let { bearerAuth(it) } }

    private suspend fun HttpResponse.json() = Json.parseToJsonElement(bodyAsText()).jsonObject

    @Test
    fun AnEndedTripGives200WithItsNumbersPointsAndRoute() = withApp {
        val jan = client.signUp("jan@example.com")
        val reservation = reserve(jan)
        val id = client.drive(jan, reservation)

        val response = client.trip(id, jan.token)

        assertEquals(HttpStatusCode.OK, response.status)
        val json = response.json()
        assertEquals(id, json["id"]!!.jsonPrimitive.int)
        assertEquals(reservation, json["reservationId"]!!.jsonPrimitive.int)
        assertEquals(car, json["carId"]!!.jsonPrimitive.int)
        assertEquals(today.toString(), json["date"]!!.jsonPrimitive.content)
        assertEquals("MORNING", json["daypart"]!!.jsonPrimitive.content)
        assertEquals(40, json["distanceKm"]!!.jsonPrimitive.int)
        assertEquals(1, json["hardAccelerations"]!!.jsonPrimitive.int)
        assertEquals(1, json["hardBrakes"]!!.jsonPrimitive.int)
        // 2 events on 40 km is 5 per 100 km: 100 - 25 = 75, and 40 km * 75 / 100 = 30 points.
        assertEquals(75, json["score"]!!.jsonPrimitive.int)
        assertEquals(30, json["pointsAwarded"]!!.jsonPrimitive.int)
        assertNotNull(json["startedAt"]!!.jsonPrimitive.contentOrNull)
        assertEquals(1, json["durationMinutes"]!!.jsonPrimitive.int)
        assertEquals(Json.parseToJsonElement(route), json["route"])
    }

    @Test
    fun TheEndOfATripAlsoAnswersTheHardAccelerationsAndBrakes() = withApp {
        val jan = client.signUp("jan@example.com")
        val reservation = reserve(jan)
        client.post("/reservations/$reservation/trip/start") { bearerAuth(jan.token) }

        val trip = client.post("/reservations/$reservation/trip/end") {
            bearerAuth(jan.token)
            contentType(ContentType.Application.Json)
            setBody("""{"distanceKm":40,"hardAccelerations":2,"hardBrakes":3}""")
        }.json()["trip"]!!.jsonObject

        assertEquals(2, trip["hardAccelerations"]!!.jsonPrimitive.int)
        assertEquals(3, trip["hardBrakes"]!!.jsonPrimitive.int)
    }

    @Test
    fun ATripSentInOneCallHasNoTimesAndAnEmptyRouteWithoutOne() = withApp {
        val jan = client.signUp("jan@example.com")
        val created = client.post("/reservations/${reserve(jan)}/trip") {
            bearerAuth(jan.token)
            contentType(ContentType.Application.Json)
            setBody("""{"distanceKm":10,"hardAccelerations":0,"hardBrakes":2}""")
        }.json()
        val id = created["trip"]!!.jsonObject["id"]!!.jsonPrimitive.int

        val json = client.trip(id, jan.token).json()

        assertEquals(JsonNull, json["startedAt"])
        assertEquals(JsonNull, json["durationMinutes"])
        assertEquals(0, json["hardAccelerations"]!!.jsonPrimitive.int)
        assertEquals(2, json["hardBrakes"]!!.jsonPrimitive.int)
        assertEquals(created["pointsAwarded"], json["pointsAwarded"])
        assertEquals(JsonArray(emptyList()), json["route"])
    }

    @Test
    fun ATripRecordedBeforeTheHardEventsWereStoredGivesNullForThem() = withApp {
        val jan = client.signUp("jan@example.com")
        // Like an older trip: recorded without the hard accelerations and brakes.
        val (trip) = TripRepository(TestDatabase.dataSource).record(reserve(jan, today.minusDays(1)), jan.id, 10, 100, 10)!!

        val json = client.trip(trip.id, jan.token).json()

        assertEquals(JsonNull, json["hardAccelerations"])
        assertEquals(JsonNull, json["hardBrakes"])
        assertEquals(10, json["pointsAwarded"]!!.jsonPrimitive.int)
    }

    @Test
    fun SomeoneElsesTripGives403() = withApp {
        val jan = client.signUp("jan@example.com")
        val piet = client.signUp("piet@example.com")
        val id = client.drive(jan)

        assertEquals(HttpStatusCode.Forbidden, client.trip(id, piet.token).status)
    }

    @Test
    fun TripByIdAnswers401400And404() = withApp {
        val jan = client.signUp("jan@example.com")
        val id = client.drive(jan)

        assertEquals(HttpStatusCode.Unauthorized, client.trip(id).status)
        assertEquals(HttpStatusCode.BadRequest, client.trip("abc", jan.token).status)
        assertEquals(HttpStatusCode.NotFound, client.trip(id + 1000, jan.token).status)
    }
}
