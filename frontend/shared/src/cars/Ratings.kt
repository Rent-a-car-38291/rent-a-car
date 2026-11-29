package com.avans.rentacar.cars

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** GET /cars/{id}/ratings: all ratings of a car, the average is null without ratings. */
@Serializable
data class CarRatings(val averageRating: Double? = null, val ratingCount: Int, val ratings: List<Rating>)

@Serializable
data class Rating(val id: Int, val stars: Int, val comment: String? = null)

/** "4.3 from 12 ratings", "5.0 from 1 rating", or "No ratings yet." */
fun CarRatings.summary(): String {
    val average = averageRating ?: return "No ratings yet."
    // One decimal always, like the rating on the search cards.
    val tenths = (average * 10).roundToInt()
    return "${tenths / 10}.${tenths % 10} from $ratingCount ${if (ratingCount == 1) "rating" else "ratings"}"
}

/** Five stars, filled up to [stars]: "★★★☆☆". */
fun stars(stars: Int): String = "★".repeat(stars.coerceIn(0, 5)) + "☆".repeat(5 - stars.coerceIn(0, 5))
