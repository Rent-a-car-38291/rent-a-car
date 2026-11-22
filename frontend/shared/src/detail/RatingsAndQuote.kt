package com.avans.rentacar.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.avans.rentacar.api.Api
import com.avans.rentacar.api.ApiError
import com.avans.rentacar.cars.CarRatings
import com.avans.rentacar.cars.Quote
import com.avans.rentacar.cars.QuoteDistanceError
import com.avans.rentacar.cars.euros
import com.avans.rentacar.cars.parseDistance
import com.avans.rentacar.cars.sentence
import com.avans.rentacar.cars.stars
import com.avans.rentacar.cars.summary
import com.avans.rentacar.components.AcidTextField
import com.avans.rentacar.components.ErrorBanner
import com.avans.rentacar.components.OutlineCard
import com.avans.rentacar.components.SecondaryButton
import com.avans.rentacar.components.StatTile
import com.avans.rentacar.theme.AcidTheme
import kotlinx.coroutines.launch

/** Page 6: "4.3 from 12 ratings", then every rating with its stars and comment. */
@Composable
fun RatingsList(ratings: CarRatings) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(ratings.summary(), style = AcidTheme.type.title)
        ratings.ratings.forEach { r ->
            OutlineCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stars(r.stars), style = AcidTheme.type.label, modifier = Modifier.semantics { contentDescription = "${r.stars} of 5 stars" })
                    r.comment?.let { Text(it) }
                }
            }
        }
    }
}

/**
 * Page 7: a distance in, the energy cost, rental rate and total out. The distance is checked here first,
 * so the API's 400 (which has no message) only comes when the app and the API disagree.
 */
@Composable
fun QuoteForm(api: Api, carId: Int) {
    var input by remember { mutableStateOf("") }
    var fieldError by remember { mutableStateOf<String?>(null) }
    var quote by remember { mutableStateOf<Quote?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<ApiError?>(null) }
    val scope = rememberCoroutineScope()
    val calculate: () -> Unit = {
        val km = parseDistance(input)
        fieldError = if (km == null) QuoteDistanceError else null
        if (km != null) scope.launch {
            loading = true
            error = null
            try {
                quote = api.quote(carId, km)
            } catch (e: ApiError) {
                error = e
            }
            loading = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("calculate a trip", style = AcidTheme.type.title)
        error?.let { ErrorBanner(it, api, calculate) }
        AcidTextField(
            input, { input = it; fieldError = null }, "distance in km",
            placeholder = "120",
            error = fieldError,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        SecondaryButton(if (loading) "Calculating…" else "Calculate", calculate, enabled = !loading)
        quote?.let { q ->
            Text(q.sentence())
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FactLine("energy cost", euros(q.energyCost))
                    FactLine("rental rate", euros(q.rentalRate))
                }
                StatTile("total", euros(q.total))
            }
        }
    }
}

@Composable
internal fun FactLine(label: String, value: String) {
    Column {
        Text(label, style = AcidTheme.type.mono, color = AcidTheme.colors.muted)
        Text(value)
    }
}
