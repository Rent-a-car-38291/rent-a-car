package com.avans.rentacar

import com.avans.rentacar.account.RegisterErrors
import com.avans.rentacar.account.registerErrors
import com.avans.rentacar.account.waitText
import com.avans.rentacar.api.Api
import com.avans.rentacar.api.ApiError
import com.avans.rentacar.api.MemoryTokenStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountTest {
    @Test
    fun `register checks the fields like the API does`() {
        assertEquals(RegisterErrors(), registerErrors("Sanne", " sanne@rent-a-car.test ", "drive-calmly"))
        assertEquals(
            RegisterErrors("Enter your name.", "Enter a valid email address.", "Use at least 8 characters."),
            registerErrors("  ", "sanne@test", "1234567"),
        )
        assertEquals("Use at most 128 characters.", registerErrors("Sanne", "s@x.nl", "a".repeat(129)).password)
        assertNull(registerErrors("Sanne", "s@x.nl", "a".repeat(128)).password)
    }

    @Test
    fun `the wait after too many attempts rounds up to whole minutes`() {
        assertEquals("Too many attempts. Try again in 4 minutes.", waitText(181))
        assertEquals("Too many attempts. Try again in 1 minute.", waitText(5))
        assertEquals("Too many attempts. Try again in 15 minutes.", waitText(900))
    }

    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val me = """{"id":3,"name":"Sanne","email":"sanne@rent-a-car.test","bonusPoints":0}"""

    @Test
    fun `logging in keeps the token and sends it with the next calls`() = runTest {
        val store = MemoryTokenStore()
        var sent: String? = null
        val api = Api("http://api", store, MockEngine { request ->
            if (request.url.encodedPath == "/login") respond("""{"token":"abc"}""", headers = json)
            else respond(me, headers = json).also { sent = request.headers[HttpHeaders.Authorization] }
        })

        api.logIn("sanne@rent-a-car.test", "drive-calmly")

        assertEquals("abc", store.load())
        assertEquals("Sanne", api.me().name)
        assertEquals("Bearer abc", sent)
    }

    @Test
    fun `a refused token logs out and says the session expired`() = runTest {
        val store = MemoryTokenStore("old")
        var expired = 0
        val api = Api("http://api", store, MockEngine { respond("""{"error":"unauthorized","message":"x"}""", HttpStatusCode.Unauthorized, json) })
        api.onSessionExpired = { expired++ }

        assertFalse(api.checkLogin())
        assertNull(api.token)
        assertNull(store.load())
        assertEquals(1, expired)
    }

    @Test
    fun `a wrong password is a 401 too, but not an expired session`() = runTest {
        var expired = 0
        val api = Api("http://api", MemoryTokenStore(), MockEngine {
            respond("""{"error":"unauthorized","message":"Wrong email or password."}""", HttpStatusCode.Unauthorized, json)
        })
        api.onSessionExpired = { expired++ }

        val error = assertFailsWith<ApiError> { api.logIn("sanne@rent-a-car.test", "wrong") }
        assertEquals(401, error.status)
        assertEquals(0, expired)
    }

    @Test
    fun `too many attempts carries the wait from Retry-After`() = runTest {
        val api = Api("http://api", MemoryTokenStore(), MockEngine {
            respond("""{"error":"too_many_requests","message":"x"}""", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "240"))
        })

        val error = assertFailsWith<ApiError> { api.logIn("sanne@rent-a-car.test", "wrong") }
        assertEquals(429, error.status)
        assertEquals(240, error.retryAfter)
    }

    @Test
    fun `a stored login stays when the server can't be reached`() = runTest {
        val api = Api("http://api", MemoryTokenStore("abc"), MockEngine { throw Exception("offline") })

        assertTrue(api.checkLogin())
        assertEquals("abc", api.token)
    }

    @Test
    fun `another server never gets the token, and its 401 is not an expired login`() = runTest {
        var sent: String? = "not called"
        var expired = 0
        val api = Api("http://api", MemoryTokenStore("abc"), MockEngine { request ->
            sent = request.headers[HttpHeaders.Authorization]
            respond("", HttpStatusCode.Unauthorized)
        })
        api.onSessionExpired = { expired++ }

        assertFailsWith<ApiError> { api.image("http://api.example.com/1/2/3.png") }

        assertNull(sent)
        assertEquals("abc", api.token)
        assertEquals(0, expired)
    }
}
