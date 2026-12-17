package com.avans.rentacar.cars

import kotlinx.serialization.Serializable

/** One car type as GET /cars/compare returns it. [type] is the API's name ("BEV", "ICE", "FCEV"). */
@Serializable
data class TypeComparison(val type: String, val cars: Int, val averageCost: Double, val co2Kg: Double)

/** GET /cars/compare: the types that have cars, with the cost and CO2 of [distanceKm] in EUR and kg. */
@Serializable
data class CompareResponse(val distanceKm: Double, val types: List<TypeComparison>, val currency: String)
