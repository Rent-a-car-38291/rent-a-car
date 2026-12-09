package com.avans.rentacar.api

import androidx.compose.ui.graphics.ImageBitmap
import com.avans.rentacar.cars.Car
import com.avans.rentacar.cars.CarDetails
import com.avans.rentacar.cars.CarRatings
import com.avans.rentacar.defaultServerUrl
import com.avans.rentacar.cars.CarQuery
import com.avans.rentacar.cars.Daypart
import com.avans.rentacar.cars.Quote
import io.ktor.client.HttpClient
import io.ktor.client.plugins.UserAgent
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.decodeToImageBitmap

const val PageSize = 20

/** The API sends more fields than the app reads. */
val ApiJson = Json { ignoreUnknownKeys = true }

/**
 * A failed call, with a [message] to show as is. [unreachable] when the server did not answer at all,
 * otherwise the HTTP [status] and, for a 429, the seconds in [retryAfter].
 */
class ApiError(message: String, val unreachable: Boolean = false, val status: Int = 0, val retryAfter: Int? = null) : Exception(message)

/** The logged-in account, from `GET /accounts/me`. */
@Serializable
data class Account(val id: Int, val name: String, val email: String, val bonusPoints: Int = 0)

@Serializable
private class Registration(val name: String, val email: String, val password: String)

@Serializable
private class Credentials(val email: String, val password: String)

@Serializable
private class TokenBody(val token: String)

@Serializable
private class Availability(val freeDayparts: List<String>)

@Serializable
private class ReserveBody(val date: String, val daypart: String)

/** One page of a list and how many there are in total (the API's X-Total-Count). */
data class Page<T>(val items: List<T>, val total: Int)

// Every error from the API has this body.
@Serializable
private class ErrorBody(val message: String)

@Serializable
private class CostPerKm(val costPerKm: Double)

/**
 * Talks to the rent-a-car API. Every call throws [ApiError] when it fails, nothing else.
 * Keeps the login token in [store] and sends it with every call to the API, never to another server. When the server refuses that token (401),
 * the login has expired: the token is dropped and [onSessionExpired] runs.
 */
class Api(
    var baseUrl: String = defaultServerUrl(),
    private val store: TokenStore = MemoryTokenStore(),
    engine: HttpClientEngine? = null, // a mock in tests
) {
    private val client = (if (engine == null) HttpClient() else HttpClient(engine)).config {
        // The map tiles of OpenStreetMap need an agent that names the app (browsers send their own).
        install(UserAgent) { agent = "rent-a-car (Avans student project)" }
        install(createClientPlugin("LoginToken") {
            // Only to this API: never to another server, like the map tiles.
            onRequest { request, _ -> if (isApi(request.url.buildString())) token?.let { request.bearerAuth(it) } }
        })
    }
    var token: String? = store.load()
        private set
    var onSessionExpired: () -> Unit = {}
    // shortcut: photos are kept in memory until the app closes; add a disk cache if loading them gets slow
    private val images = mutableMapOf<String, ImageBitmap>()

    /** `POST /accounts`: 409 when the email is taken. Doesn't log in, [logIn] does. */
    suspend fun register(name: String, email: String, password: String) {
        send { client.post("$baseUrl/accounts") { json(Registration(name, email, password)) } }
    }

    /** `POST /login`, then keeps the token: 401 for a wrong email or password, 429 with [ApiError.retryAfter]. */
    suspend fun logIn(email: String, password: String) {
        val response = send { client.post("$baseUrl/login") { json(Credentials(email, password)) } }
        val token = decode { ApiJson.decodeFromString<TokenBody>(response.bodyAsText()).token }
        store.save(token)
        this.token = token
    }

    /**
     * Whether the stored login still works. A refused token comes back false (and [onSessionExpired] runs);
     * no answer from the server keeps the person logged in, so the app still opens offline.
     */
    suspend fun checkLogin(): Boolean {
        if (token == null) return false
        try { me() } catch (e: ApiError) { }
        return token != null
    }

    /** `GET /accounts/me`: who the token belongs to. */
    suspend fun me(): Account {
        val response = send { client.get("$baseUrl/accounts/me") }
        return decode { ApiJson.decodeFromString<Account>(response.bodyAsText()) }
    }

    suspend fun cars(query: CarQuery, offset: Int = 0, limit: Int = PageSize): Page<Car> {
        val response = send { client.get("$baseUrl/cars") { query.params(offset, limit).forEach { (k, v) -> parameter(k, v) } } }
        val cars = decode { ApiJson.decodeFromString<List<Car>>(response.bodyAsText()) }
        return Page(cars, response.headers["X-Total-Count"]?.toIntOrNull() ?: cars.size)
    }

    /** `GET /accounts/me/cars`: the private cars of the logged-in user, one page at a time. */
    suspend fun myCars(offset: Int = 0, limit: Int = PageSize): Page<Car> {
        val response = send { client.get("$baseUrl/accounts/me/cars") { parameter("offset", offset); parameter("limit", limit) } }
        val cars = decode { ApiJson.decodeFromString<List<Car>>(response.bodyAsText()) }
        return Page(cars, response.headers["X-Total-Count"]?.toIntOrNull() ?: cars.size)
    }

    suspend fun car(id: Int): CarDetails = getJson("$baseUrl/cars/$id")

    suspend fun costPerKm(id: Int): Double = getJson<CostPerKm>("$baseUrl/cars/$id/cost-per-km").costPerKm

    suspend fun ratings(id: Int): CarRatings = getJson("$baseUrl/cars/$id/ratings")

    suspend fun quote(id: Int, distanceKm: Double): Quote = getJson("$baseUrl/cars/$id/quote?distanceKm=$distanceKm")

    /** `GET /cars/{id}/availability`: the dayparts of the date that are still free (none while in Maintenance). */
    suspend fun freeDayparts(id: Int, date: LocalDate): List<Daypart> {
        val names = getJson<Availability>("$baseUrl/cars/$id/availability?date=$date").freeDayparts
        return names.mapNotNull { name -> Daypart.entries.find { it.name == name } }
    }

    /** `POST /cars/{id}/reservations`: 409 when someone else took the slot meanwhile. */
    suspend fun reserve(id: Int, date: LocalDate, daypart: Daypart) {
        send { client.post("$baseUrl/cars/$id/reservations") { json(ReserveBody(date.toString(), daypart.name)) } }
    }

    /**
     * A PNG or JPEG as a bitmap: the API's "/images/…" paths or a full url. Ktor fetches the bytes and
     * Compose decodes them, which works the same on Android, iOS and the web.
     */
    suspend fun image(url: String): ImageBitmap {
        val full = if (url.startsWith("http")) url else "$baseUrl$url"
        images[full]?.let { return it }
        val bytes = send { client.get(full) }.bodyAsBytes()
        return decode { bytes.decodeToImageBitmap() }.also { images[full] = it }
    }

    private suspend inline fun <reified T> getJson(url: String): T {
        val response = send { client.get(url) }
        return decode { ApiJson.decodeFromString<T>(response.bodyAsText()) }
    }

    // The slash stops "http://api" from also matching "http://api.example.com".
    private fun isApi(url: String) = url.startsWith(baseUrl.trimEnd('/') + "/")

    private inline fun <reified T> HttpRequestBuilder.json(body: T) {
        contentType(ContentType.Application.Json)
        setBody(ApiJson.encodeToString(body))
    }

    private suspend fun send(request: suspend () -> HttpResponse): HttpResponse {
        val sentToken = token
        val response = try {
            request()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Throwable, not Exception: on the web a failed fetch arrives as a JavaScript error.
            throw ApiError("Can't reach the server at $baseUrl. Check your connection and try again.", unreachable = true)
        }
        if (!response.status.isSuccess()) {
            // Only a refused token means the login expired; a 401 without one is a wrong password.
            if (response.status == HttpStatusCode.Unauthorized && sentToken != null && isApi(response.call.request.url.toString())) {
                store.save(null)
                token = null
                onSessionExpired()
            }
            val message = runCatching { ApiJson.decodeFromString<ErrorBody>(response.bodyAsText()).message }.getOrNull()
            throw ApiError(
                message ?: "Something went wrong (${response.status.value}). Try again.",
                status = response.status.value,
                retryAfter = response.headers[HttpHeaders.RetryAfter]?.toIntOrNull(),
            )
        }
        return response
    }

    private inline fun <T> decode(block: () -> T): T = try {
        block()
    } catch (e: Exception) {
        throw ApiError("The server sent something the app doesn't understand. Try again later.")
    }
}
