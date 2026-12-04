package com.avans.rentacar.compare

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.avans.rentacar.api.Api
import com.avans.rentacar.api.ApiError
import com.avans.rentacar.cars.CarKind
import com.avans.rentacar.cars.CompareResponse
import com.avans.rentacar.cars.TypeComparison
import com.avans.rentacar.components.AcidTextField
import com.avans.rentacar.components.ErrorBanner
import com.avans.rentacar.components.OutlineCard
import com.avans.rentacar.components.PrimaryButton
import com.avans.rentacar.components.SecondaryButton
import com.avans.rentacar.components.StatusTag
import com.avans.rentacar.components.TagTone
import com.avans.rentacar.theme.AcidShapes
import com.avans.rentacar.theme.AcidTheme

// Below this width the three car types stack as cards; above it they sit side by side with charts.
private val ColumnBreakpoint = 720.dp

/** Page 8, compare car types: the cost and CO2 of one distance per car type. [onBack] returns to car search. */
@Composable
fun CompareScreen(api: Api, onBack: () -> Unit) {
    var text by remember { mutableStateOf("100") }
    var km by remember { mutableStateOf(100.0) }
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<CompareResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<ApiError?>(null) }

    LaunchedEffect(km, attempt) {
        loading = true
        error = null
        result = null
        try {
            result = api.compare(km)
        } catch (e: ApiError) {
            error = e
        }
        loading = false
    }

    val retry: () -> Unit = { attempt++ }
    val distanceError = if (parseDistance(text) == null) "Enter a distance between 1 and 10,000 km." else null
    BoxWithConstraints(Modifier.fillMaxSize().background(AcidTheme.colors.bg)) {
        val wide = maxWidth >= ColumnBreakpoint
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("compare car types", style = AcidTheme.type.headline, modifier = Modifier.weight(1f))
                SecondaryButton("Back", onBack)
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AcidTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = "distance (km)",
                    modifier = Modifier.weight(1f),
                    placeholder = "100",
                    error = distanceError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                PrimaryButton("Compare", onClick = { parseDistance(text)?.let { km = it; attempt++ } })
            }
            error?.let { ErrorBanner(it, api, retry) }
            val response = result
            when {
                loading -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    repeat(3) { Box(Modifier.fillMaxWidth().height(160.dp).background(AcidTheme.colors.photo, AcidShapes.card)) }
                }
                response != null && response.types.isEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("There are no cars to compare yet.", style = AcidTheme.type.body)
                    SecondaryButton("Back to search", onBack)
                }
                response != null -> Results(response, wide)
            }
        }
    }
}

@Composable
private fun Results(response: CompareResponse, wide: Boolean) {
    val byKind = CarKind.entries.map { kind -> kind to response.types.find { it.type == kind.api } }
    val cheapest = lowestTypes(response.types) { it.averageCost }
    val cleanest = lowestTypes(response.types) { it.co2Kg }
    if (wide) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            byKind.forEach { (kind, t) -> TypeCard(kind, t, t?.type in cheapest, t?.type in cleanest, Modifier.weight(1f)) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            BarChart("average cost", byKind.map { (kind, t) -> kind.label to t?.averageCost }, ::formatEuro, Modifier.weight(1f))
            BarChart("co2", byKind.map { (kind, t) -> kind.label to t?.co2Kg }, ::formatKg, Modifier.weight(1f))
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            byKind.forEach { (kind, t) -> TypeCard(kind, t, t?.type in cheapest, t?.type in cleanest, Modifier.fillMaxWidth()) }
        }
    }
}

@Composable
private fun TypeCard(kind: CarKind, comparison: TypeComparison?, cheapest: Boolean, cleanest: Boolean, modifier: Modifier) {
    val c = AcidTheme.colors
    OutlineCard(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(kind.label, style = AcidTheme.type.title)
            Text("${comparison?.cars ?: 0} cars", style = AcidTheme.type.mono, color = c.muted)
            Stat("average cost", comparison?.let { formatEuro(it.averageCost) } ?: "—")
            Stat("co2", comparison?.let { formatKg(it.co2Kg) } ?: "—")
            if (cheapest || cleanest) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cheapest) StatusTag("cheapest", TagTone.Now)
                if (cleanest) StatusTag("cleanest", TagTone.Now)
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(label, style = AcidTheme.type.mono, color = AcidTheme.colors.muted)
        Text(value, style = AcidTheme.type.number)
    }
}

/** One bar per car type; a missing type (null) gets no bar and shows "—". */
@Composable
private fun BarChart(title: String, bars: List<Pair<String, Double?>>, format: (Double) -> String, modifier: Modifier) {
    val c = AcidTheme.colors
    val highest = bars.mapNotNull { it.second }.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = AcidTheme.type.mono, color = c.muted)
        Row(Modifier.fillMaxWidth().height(200.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
            bars.forEach { (label, value) ->
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(value?.let(format) ?: "—", style = AcidTheme.type.label)
                    Box(Modifier.fillMaxWidth().height(130.dp * ((value ?: 0.0) / highest).toFloat()).background(c.fg, AcidShapes.badge))
                    Text(label, style = AcidTheme.type.mono, color = c.muted)
                }
            }
        }
    }
}
