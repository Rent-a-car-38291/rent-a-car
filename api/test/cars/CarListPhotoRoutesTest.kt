package com.example.cars

import com.example.accounts.UserRepository
import com.example.database.TestDatabase
import com.example.database.useTestDatabase
import com.example.images.ImageRepository
import com.example.images.ImageType
import com.example.organizations.OrganizationRepository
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
import kotlin.test.*

// The first photo of each car (photoUrl) in GET /cars and GET /organizations/{id}/cars.
class CarListPhotoRoutesTest {
    private val images = ImageRepository(TestDatabase.dataSource, TestDatabase.imagesDirectory)
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    // Also after: the cars made here would otherwise stay in GET /cars for test classes that expect only the sample cars.
    @BeforeTest
    @AfterTest
    fun reset() {
        OrganizationRepository(TestDatabase.dataSource).clear() // also removes the organization cars
        UserRepository(TestDatabase.dataSource).clear() // and with the users their cars
    }

    private fun withApp(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        useTestDatabase()
        application { module() }
        block()
    }

    private suspend fun HttpClient.postJson(path: String, body: String = "", token: String? = null) =
        post(path) {
            token?.let { bearerAuth(it) }
            contentType(ContentType.Application.Json)
            setBody(body)
        }

    private suspend fun HttpResponse.json() = Json.parseToJsonElement(bodyAsText())

    private suspend fun HttpClient.signUp(email: String): String {
        postJson("/accounts", """{"name":"Jan","email":"$email","password":"supersecret"}""")
        return postJson("/login", """{"email":"$email","password":"supersecret"}""").json().jsonObject["token"]!!.jsonPrimitive.content
    }

    // A car of its own, so no other test's photos end up on it.
    private suspend fun HttpClient.addCar(token: String, licensePlate: String, organizationId: Int? = null): Int {
        val response = postJson("/cars", """{
            "type":"BEV","brand":"Test Motors","licensePlate":"$licensePlate","mileage":1,"rate":45.5,
            "location":{"latitude":52.3,"longitude":4.9},"doors":4,"bodyStyle":"Sedan","modelYear":2024,
            "power":150,"transmission":"Automatic","color":"Blue","capacity":75.0,"consumption":16.2
            ${organizationId?.let { ""","organizationId":$it""" } ?: ""}}""", token)
        assertEquals(HttpStatusCode.Created, response.status)
        return response.json().jsonObject["id"]!!.jsonPrimitive.int
    }

    private fun photo(carId: Int): String = images.add(carId, ImageType.PNG, png)!!.url

    // Every page of GET /cars, so the test does not depend on how many sample cars come before ours.
    private suspend fun HttpClient.allListedCars(): Map<Int, JsonObject> {
        val cars = mutableMapOf<Int, JsonObject>()
        var offset = 0
        do {
            val page = get("/cars?limit=100&offset=$offset").json().jsonArray.map { it.jsonObject }
            page.forEach { cars[it["id"]!!.jsonPrimitive.int] = it }
            offset += 100
        } while (page.size == 100)
        return cars
    }

    private fun JsonObject.photoUrl() = this["photoUrl"]!!.jsonPrimitive.contentOrNull

    @Test
    fun EveryCarInTheListHasItsFirstPhotoOrNull() = withApp {
        val jan = client.signUp("jan@example.com")
        val withPhotos = client.addCar(jan, "LST-1")
        val withoutPhotos = client.addCar(jan, "LST-2")
        val first = photo(withPhotos)
        photo(withPhotos) // a second photo does not replace the first

        val cars = client.allListedCars()

        assertEquals(first, cars[withPhotos]!!.photoUrl())
        assertNull(cars[withoutPhotos]!!.photoUrl())
        assertTrue(cars[withoutPhotos]!!.containsKey("photoUrl")) // there, but null
        assertTrue(cars.values.all { it.containsKey("photoUrl") && it.containsKey("averageRating") })
    }

    @Test
    fun TheListNeedsNoLoginForThePhotos() = withApp {
        val jan = client.signUp("jan@example.com")
        val car = client.addCar(jan, "LST-3")
        val first = photo(car)

        val listed = client.allListedCars()[car]!!

        assertEquals(first, listed.photoUrl())
        assertEquals(HttpStatusCode.OK, client.get(first).status)
    }

    @Test
    fun APageAndAFilterStillGiveEachCarItsOwnPhoto() = withApp {
        val jan = client.signUp("jan@example.com")
        val cars = (1..3).map { client.addCar(jan, "LST-P$it") }
        val photos = cars.associateWith { photo(it) }

        // Only electric sedans, one per page: every page has the photo of the car on it.
        val total = client.get("/cars?type=BEV&bodyStyle=Sedan&limit=1").headers["X-Total-Count"]!!.toInt()
        val seen = (0 until total).map { offset ->
            client.get("/cars?type=BEV&bodyStyle=Sedan&limit=1&offset=$offset").json().jsonArray.single().jsonObject
        }.associateBy { it["id"]!!.jsonPrimitive.int }

        cars.forEach { assertEquals(photos[it], seen[it]!!.photoUrl()) }
    }

    @Test
    fun TheOrganizationCarsHaveTheirFirstPhotoToo() = withApp {
        val admin = client.signUp("admin@example.com")
        val organizationId = client.postJson("/organizations", """{"name":"Rent Co"}""", admin).json().jsonObject["id"]!!.jsonPrimitive.int
        val withPhoto = client.addCar(admin, "LST-O1", organizationId)
        val withoutPhoto = client.addCar(admin, "LST-O2", organizationId)
        val first = photo(withPhoto)

        val cars = client.get("/organizations/$organizationId/cars") { bearerAuth(admin) }.json().jsonArray
            .associate { it.jsonObject["id"]!!.jsonPrimitive.int to it.jsonObject }

        assertEquals(first, cars[withPhoto]!!.photoUrl())
        assertNull(cars[withoutPhoto]!!.photoUrl())
    }
}
