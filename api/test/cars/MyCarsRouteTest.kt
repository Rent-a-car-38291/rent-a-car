package com.example.cars

import com.example.accounts.TokenRepository
import com.example.accounts.UserRepository
import com.example.accounts.configureAccounts
import com.example.accounts.configureSecurity
import com.example.configureErrors
import com.example.configureSerialization
import com.example.database.TestDatabase
import com.example.database.useTestDatabase
import com.example.organizations.OrganizationRepository
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.*

class MyCarsRouteTest {

    private suspend fun HttpClient.signUp(email: String): Pair<Int, String> {
        post("/accounts") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Test User","email":"$email","password":"supersecret"}""")
        }
        val login = post("/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"$email","password":"supersecret"}""")
        }
        val token = Json.parseToJsonElement(login.bodyAsText()).jsonObject["token"]!!.jsonPrimitive.content
        val me = get("/accounts/me") { bearerAuth(token) }
        return Json.parseToJsonElement(me.bodyAsText()).jsonObject["id"]!!.jsonPrimitive.int to token
    }

    private fun ApplicationTestBuilder.setupApp(repository: CarRepository) {
        useTestDatabase()
        UserRepository(TestDatabase.dataSource).clear()
        application {
            configureSerialization()
            configureErrors()
            val users = UserRepository(TestDatabase.dataSource)
            configureSecurity(users, TokenRepository(TestDatabase.dataSource))
            configureAccounts(users, OrganizationRepository(TestDatabase.dataSource), TokenRepository(TestDatabase.dataSource))
            configureCars(repository, OrganizationRepository(TestDatabase.dataSource))
        }
    }

    private fun car(id: Int, ownerId: Int) =
        ICECar(id, ownerId, "Opel", "MY-$id", 0, CarStatus.Available, 30.0, Location(0.0, 0.0), 5, BodyStyle.Hatchback, 2019, 90, Transmission.Manual, "Grey", FuelType.Petrol, 45.0, 6.0)

    @Test
    fun MyCarsListsOnlyTheCarsOwnedByTheUser() = testApplication {
        val repository = InMemoryCarRepository()
        setupApp(repository)
        val (myId, token) = client.signUp("mine@example.com")
        val (otherId, _) = client.signUp("other@example.com")
        repository.cars += car(1, myId)
        repository.cars += car(2, otherId)
        repository.cars += car(3, myId)

        val response = client.get("/accounts/me/cars") { bearerAuth(token) }

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("2", response.headers["X-Total-Count"])
        val ids = Json.parseToJsonElement(response.bodyAsText()).jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.int }
        assertEquals(listOf(1, 3), ids)
    }

    @Test
    fun MyCarsRequiresLogin() = testApplication {
        setupApp(InMemoryCarRepository())
        assertEquals(HttpStatusCode.Unauthorized, client.get("/accounts/me/cars").status)
    }

    @Test
    fun MyCarsRejectsAnInvalidLimit() = testApplication {
        setupApp(InMemoryCarRepository())
        val (_, token) = client.signUp("limit@example.com")
        assertEquals(HttpStatusCode.BadRequest, client.get("/accounts/me/cars?limit=0") { bearerAuth(token) }.status)
    }
}
