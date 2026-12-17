package com.example.reservations

import com.example.accounts.UserRepository
import com.example.database.TestDatabase
import com.example.database.useTestDatabase
import com.example.images.ImageRepository
import com.example.images.ImageType
import com.example.trips.TripRepository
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

// The car's brand and first photo in a reservation row (GET /reservations) and a trip row (GET /trips, GET /cars/{id}/trips).
class CarInRowsRoutesTest {
    private val reservations = ReservationRepository(TestDatabase.dataSource)
    private val trips = TripRepository(TestDatabase.dataSource)
    private val images = ImageRepository(TestDatabase.dataSource, TestDatabase.imagesDirectory)
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    @BeforeTest
    fun reset() = UserRepository(TestDatabase.dataSource).clear() // and with the users their cars, reservations and trips

    private class User(val id: Int, val token: String)

    private fun withApp(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        useTestDatabase()
        application { module() }
        block()
    }

    private suspend fun HttpClient.postJson(path: String, body: String, token: String? = null) =
        post(path) {
            token?.let { bearerAuth(it) }
            contentType(ContentType.Application.Json)
            setBody(body)
        }

    private suspend fun HttpResponse.rows() = Json.parseToJsonElement(bodyAsText()).jsonArray.map { it.jsonObject }

    private suspend fun HttpClient.signUp(email: String): User {
        val id = Json.parseToJsonElement(postJson("/accounts", """{"name":"Jan","email":"$email","password":"supersecret"}""").bodyAsText()).jsonObject["id"]!!.jsonPrimitive.int
        val login = postJson("/login", """{"email":"$email","password":"supersecret"}""")
        return User(id, Json.parseToJsonElement(login.bodyAsText()).jsonObject["token"]!!.jsonPrimitive.content)
    }

    // A car of its own, so no other test's photos end up on it.
    private suspend fun HttpClient.addCar(owner: User, brand: String, licensePlate: String): Int {
        val response = postJson("/cars", """{
            "type":"BEV","brand":"$brand","licensePlate":"$licensePlate","mileage":1,"rate":45.5,
            "location":{"latitude":52.3,"longitude":4.9},"doors":4,"bodyStyle":"Sedan","modelYear":2024,
            "power":150,"transmission":"Automatic","color":"Blue","capacity":75.0,"consumption":16.2}""", owner.token)
        assertEquals(HttpStatusCode.Created, response.status)
        return Json.parseToJsonElement(response.bodyAsText()).jsonObject["id"]!!.jsonPrimitive.int
    }

    private fun reserve(carId: Int, user: User, daysAgo: Long = 1) =
        reservations.reserve(carId, user.id, LocalDate.now(ZONE).minusDays(daysAgo), Daypart.MORNING)!!.id

    private fun photo(carId: Int): String = images.add(carId, ImageType.PNG, png)!!.url

    private fun JsonObject.brand() = this["carBrand"]!!.jsonPrimitive.content
    private fun JsonObject.photoUrl() = this["carPhotoUrl"]!!.jsonPrimitive.contentOrNull

    @Test
    fun AReservationRowHasTheBrandAndTheFirstPhotoOfItsOwnCar() = withApp {
        val jan = client.signUp("jan@example.com")
        val tesla = client.addCar(jan, "Tesla Model 3", "ROW-1")
        val kia = client.addCar(jan, "Kia EV6", "ROW-2")
        val first = photo(tesla)
        photo(tesla) // a second photo does not replace the first
        val teslaReservation = reserve(tesla, jan, daysAgo = 2)
        val kiaReservation = reserve(kia, jan)

        val rows = client.get("/reservations") { bearerAuth(jan.token) }.rows().associateBy { it["id"]!!.jsonPrimitive.int }

        assertEquals("Tesla Model 3", rows[teslaReservation]!!.brand())
        assertEquals(first, rows[teslaReservation]!!.photoUrl())
        assertEquals("Kia EV6", rows[kiaReservation]!!.brand())
        assertNull(rows[kiaReservation]!!.photoUrl()) // a car without photos
    }

    @Test
    fun ReservationRowsKeepTheirFilterOrderAndPagingWithTheCarAdded() = withApp {
        val jan = client.signUp("jan@example.com")
        val car = client.addCar(jan, "Tesla Model 3", "ROW-3")
        val older = reserve(car, jan, daysAgo = 2)
        val newer = reserve(car, jan, daysAgo = 1)

        val response = client.get("/reservations?limit=1") { bearerAuth(jan.token) }

        assertEquals("2", response.headers["X-Total-Count"])
        assertEquals(listOf(newer), response.rows().map { it["id"]!!.jsonPrimitive.int })
        assertEquals(listOf(older), client.get("/reservations?limit=1&offset=1") { bearerAuth(jan.token) }.rows().map { it["id"]!!.jsonPrimitive.int })
    }

    @Test
    fun ATripRowHasTheBrandAndTheFirstPhotoOfItsCar() = withApp {
        val jan = client.signUp("jan@example.com")
        val tesla = client.addCar(jan, "Tesla Model 3", "ROW-4")
        val kia = client.addCar(jan, "Kia EV6", "ROW-5")
        val first = photo(tesla)
        photo(tesla)
        trips.record(reserve(tesla, jan, daysAgo = 2), jan.id, 10, 100, 0)
        trips.record(reserve(kia, jan), jan.id, 10, 100, 0)

        val rows = client.get("/trips") { bearerAuth(jan.token) }.rows().associateBy { it["carId"]!!.jsonPrimitive.int }

        assertEquals(2, rows.size)
        assertEquals("Tesla Model 3", rows[tesla]!!.brand())
        assertEquals(first, rows[tesla]!!.photoUrl())
        assertEquals("Kia EV6", rows[kia]!!.brand())
        assertNull(rows[kia]!!.photoUrl())
    }

    @Test
    fun TheTripsOfACarHaveTheBrandAndPhotoToo() = withApp {
        val jan = client.signUp("jan@example.com")
        val car = client.addCar(jan, "Tesla Model 3", "ROW-6")
        val first = photo(car)
        trips.record(reserve(car, jan), jan.id, 10, 100, 0)

        val row = client.get("/cars/$car/trips") { bearerAuth(jan.token) }.rows().single()

        assertEquals("Tesla Model 3", row.brand())
        assertEquals(first, row.photoUrl())
    }
}
