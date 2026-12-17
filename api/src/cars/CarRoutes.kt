package com.example.cars

import com.example.accounts.User
import com.example.page
import com.example.parsePaging
import com.example.respondError
import com.example.setTotalCount
import com.example.images.ImageRepository
import com.example.organizations.OrganizationRepository
import com.example.ratings.RatingRepository
import com.example.reservations.ReservationRepository
import com.example.reservations.ZONE
import com.example.reservations.parseFreeSlot
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.*
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.util.getOrFail
import kotlinx.serialization.json.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

internal fun Double.roundTo(decimals: Int) = BigDecimal.valueOf(this).setScale(decimals, RoundingMode.HALF_UP).toDouble()

// A car as JSON with extra fields next to its own.
// Like Ktor's JSON, which sends fields that have their default value (0 prices, a last service equal to the mileage) too.
private val carJson = Json { encodeDefaults = true }

private fun Car.toJson(extra: Map<String, JsonElement>) = JsonObject(carJson.encodeToJsonElement(Car.serializer(), this).jsonObject + extra)

// reservations is optional like images: without it the date and daypart parameters are ignored. Without ratings there is no averageRating.
fun Application.configureCars(
    repository: CarRepository,
    organizations: OrganizationRepository,
    images: ImageRepository? = null,
    reservations: ReservationRepository? = null,
    ratings: RatingRepository? = null,
) {
    routing {
        get("/cars") {
            val query = call.request.queryParameters
            val slot = parseFreeSlot(query["date"], query["daypart"], LocalDate.now(ZONE)).getOrElse {
                call.respond(HttpStatusCode.BadRequest)
                return@get
            }
            // filterCars validates the other parameters first, so an invalid request doesn't reach the reservations.
            var cars = filterCars(repository.allCars(), query)
            if (cars != null && slot != null && reservations != null) {
                val reserved = reservations.reservedCarIds(slot.date, slot.daypart)
                cars = cars.filter { it.status != CarStatus.Maintenance && it.id !in reserved }
            }
            val paging = parsePaging(query)
            if (cars == null || paging == null) {
                call.respond(HttpStatusCode.BadRequest)
                return@get
            }
            call.setTotalCount(cars.size)
            val pageOfCars = cars.page(paging)
            if (ratings == null && images == null) {
                call.respond(pageOfCars)
            } else {
                val averages = ratings?.averages().orEmpty() // one query for all cars
                val photos = images?.firstPhotoUrls(pageOfCars.map { it.id }).orEmpty() // one query for the cars on this page
                call.respond(JsonArray(pageOfCars.map { car ->
                    car.toJson(buildMap {
                        if (ratings != null) put("averageRating", JsonPrimitive(averages[car.id]))
                        if (images != null) put("photoUrl", JsonPrimitive(photos[car.id]))
                    })
                }))
            }
        }

        // A constant segment wins over /cars/{id}, so this stays public like the other cost routes.
        get("/cars/compare") {
            val distanceKm = parseQuoteDistance(call.request.queryParameters["distanceKm"])
            if (distanceKm == null) call.respond(HttpStatusCode.BadRequest)
            else call.respond(compareTypes(repository.allCars(), distanceKm, EnergyPrices.STANDARD))
        }

        get("/cars/{id}/cost-per-km") {
            val id = call.parameters["id"]?.toIntOrNull()
            if (id == null) {
                call.respond(HttpStatusCode.BadRequest)
                return@get
            }
            val car = repository.findCar(id)
            if (car == null) call.respond(HttpStatusCode.NotFound)
            else call.respond(CostPerKmResponse(id, car.costPerKm(EnergyPrices.STANDARD).roundTo(4), "EUR"))
        }

        get("/cars/{id}/quote") {
            val id = call.parameters["id"]?.toIntOrNull()
            val distanceKm = parseQuoteDistance(call.request.queryParameters["distanceKm"])
            if (id == null || distanceKm == null) {
                call.respond(HttpStatusCode.BadRequest)
                return@get
            }
            val car = repository.findCar(id)
            if (car == null) call.respond(HttpStatusCode.NotFound) else call.respond(car.quote(distanceKm, EnergyPrices.STANDARD))
        }

        // Public: everyone may see a car, like its cost per km, quote and ratings.
        get("/cars/{id}") {
            val id = call.parameters["id"]

            if (id == null) {
                call.respondError(HttpStatusCode.BadRequest, "ID is missing")
                return@get
            }

            // Check if ID is numeric value
            val carId = id.toIntOrNull()
            if (carId == null) {
                call.respondError(HttpStatusCode.BadRequest, "ID must be of numeric value")
                return@get
            }

            // Get car from database
            val car = repository.findCar(carId)
            if (car == null) {
                call.respondError(HttpStatusCode.NotFound, "Car with ID $id not found")
                return@get
            }

            // Return JSON response, with serviceDue and, when those are set up, the photo urls and the average rating.
            val extra = buildMap<String, JsonElement> {
                put("serviceDue", JsonPrimitive(car.serviceDue))
                images?.let { put("images", JsonArray(it.forCar(carId).map { image -> JsonPrimitive(image.url) })) }
                ratings?.let { put("averageRating", JsonPrimitive(it.averages(carId)[carId])) }
            }
            call.respond(car.toJson(extra))
        }

        authenticate {
            // Every member may see the organization's cars: every member may manage them, like the report.
            get("/organizations/{id}/cars") {
                val id = call.parameters.getOrFail<Int>("id")
                val paging = parsePaging(call.request.queryParameters)
                when {
                    !organizations.exists(id) -> call.respond(HttpStatusCode.NotFound)
                    organizations.findMembership(id, call.principal<User>()!!.id) == null -> call.respond(HttpStatusCode.Forbidden)
                    paging == null -> call.respond(HttpStatusCode.BadRequest)
                    else -> {
                        val cars = repository.carsOfOrganization(id)
                        call.setTotalCount(cars.size)
                        val averages = ratings?.averages().orEmpty() // one query for all cars
                        val pageOfCars = cars.page(paging)
                        val photos = images?.firstPhotoUrls(pageOfCars.map { it.id }).orEmpty()
                        call.respond(JsonArray(pageOfCars.map { car ->
                            car.toJson(buildMap {
                                put("serviceDue", JsonPrimitive(car.serviceDue))
                                if (ratings != null) put("averageRating", JsonPrimitive(averages[car.id]))
                                if (images != null) put("photoUrl", JsonPrimitive(photos[car.id]))
                            })
                        }))
                    }
                }
            }

            post("/cars") {
                val user = call.principal<User>()!!
                val request = call.receive<AddCarRequest>()
                // An organization car needs a member; an unknown organization has none.
                if (request.organizationId != null && organizations.findMembership(request.organizationId, user.id) == null) {
                    call.respond(HttpStatusCode.Forbidden)
                    return@post
                }
                // toCar rejects invalid or missing fields with an IllegalArgumentException.
                val car = runCatching {
                    request.toCar(ownerId = user.id.takeIf { request.organizationId == null }, organizationId = request.organizationId)
                }.getOrNull()
                if (car == null) {
                    call.respond(HttpStatusCode.BadRequest)
                    return@post
                }
                try {
                    call.respond(HttpStatusCode.Created, message = repository.addCar(car))
                } catch (e: LicensePlateTakenException) {
                    call.respond(HttpStatusCode.Conflict)
                }
            }

            // Owner, or a member for an organization car.
            get("/cars/{id}/tco") {
                val id = call.parameters["id"]?.toIntOrNull()
                val car = id?.let(repository::findCar)
                when {
                    id == null -> call.respond(HttpStatusCode.BadRequest)
                    car == null -> call.respond(HttpStatusCode.NotFound)
                    !canManage(call.principal<User>()!!, car, organizations) -> call.respond(HttpStatusCode.Forbidden)
                    else -> {
                        val raw = call.request.queryParameters["kmPerYear"]
                        val kmPerYear = if (raw == null) STANDARD_KM_PER_YEAR else raw.toIntOrNull()?.takeIf { it >= 0 }
                        if (kmPerYear == null) call.respond(HttpStatusCode.BadRequest)
                        else call.respond(TcoResponse(id, kmPerYear, car.tcoPerYear(kmPerYear, EnergyPrices.STANDARD).roundTo(2), "EUR"))
                    }
                }
            }

            // Sets the last service to the current mileage.
            put("/cars/{id}/service") {
                val id = call.parameters["id"]?.toIntOrNull()
                val car = id?.let(repository::findCar)
                when {
                    id == null -> call.respond(HttpStatusCode.BadRequest)
                    car == null -> call.respond(HttpStatusCode.NotFound)
                    !canManage(call.principal<User>()!!, car, organizations) -> call.respond(HttpStatusCode.Forbidden)
                    // false when the car was deleted meanwhile
                    repository.markServiced(id) -> call.respond(HttpStatusCode.NoContent)
                    else -> call.respond(HttpStatusCode.NotFound)
                }
            }

            put("/cars/{id}") {
                val id = call.parameters.getOrFail<Int>("id")
                val existing = repository.findCar(id)
                when {
                    existing == null -> call.respond(HttpStatusCode.NotFound)
                    !canManage(call.principal<User>()!!, existing, organizations) -> call.respond(HttpStatusCode.Forbidden)
                    else -> {
                        val request = call.receive<AddCarRequest>()
                        // toCar rejects invalid fields with an IllegalArgumentException.
                        val car = runCatching { request.toCar(existing.ownerId, id, existing, existing.organizationId) }.getOrNull()
                        // A car can't change type or move to another owner or organization.
                        if (car == null || request.type != existing.type || (request.organizationId ?: existing.organizationId) != existing.organizationId) {
                            call.respond(HttpStatusCode.BadRequest)
                            return@put
                        }
                        car.status = existing.status // the request has no status
                        // null when the car was deleted meanwhile
                        try {
                            repository.updateCar(car)?.let { call.respond(it) } ?: call.respond(HttpStatusCode.NotFound)
                        } catch (e: LicensePlateTakenException) {
                            call.respond(HttpStatusCode.Conflict)
                        }
                    }
                }
            }

            delete("/cars/{id}") {
                val user = call.principal<User>()!!
                val id = call.parameters["id"]

                if (id == null) {
                    call.respondError(HttpStatusCode.BadRequest, "ID is missing")
                    return@delete
                }

                val carId = id.toIntOrNull()
                if (carId == null) {
                    call.respondError(HttpStatusCode.BadRequest, "ID must be of numeric value")
                    return@delete
                }

                val car = repository.findCar(carId)
                val photos = images?.forCar(carId).orEmpty()
                when {
                    car == null -> call.respondError(HttpStatusCode.NotFound, "Car with ID $id not found")
                    !canDelete(user, car, organizations) -> call.respond(HttpStatusCode.Forbidden)
                    // false when the car was deleted meanwhile
                    repository.deleteCarById(carId) -> {
                        images?.deleteFiles(photos)
                        call.respond(HttpStatusCode.NoContent)
                    }
                    else -> call.respondError(HttpStatusCode.NotFound, "Car with ID $id not found")
                }
            }
        }
    }
}
