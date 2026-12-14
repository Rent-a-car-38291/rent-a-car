package com.avans.rentacar.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import com.avans.rentacar.api.Api
import com.avans.rentacar.api.ApiError
import com.avans.rentacar.cars.CarDetails
import com.avans.rentacar.cars.CarRatings
import com.avans.rentacar.cars.euros
import com.avans.rentacar.cars.facts
import com.avans.rentacar.cars.summary
import com.avans.rentacar.components.ErrorBanner
import com.avans.rentacar.components.PrimaryButton
import com.avans.rentacar.components.SecondaryButton
import com.avans.rentacar.components.SidebarBreakpoint
import com.avans.rentacar.components.StatusTag
import com.avans.rentacar.components.TagTone
import com.avans.rentacar.components.WaveLine
import com.avans.rentacar.theme.AcidShapes
import com.avans.rentacar.theme.AcidTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private class Loaded(val car: CarDetails, val costPerKm: Double?, val ratings: CarRatings?)

/**
 * Page 5, car detail: everyone can see it. Mobile: the gallery on top, Reserve fixed at the bottom,
 * ratings as their own page and the trip quote in a sheet. Desktop: gallery, map and ratings left,
 * facts, Reserve and the quote panel right. [onManage] adds "Manage" (your car or your organization's).
 */
@Composable
fun CarDetailScreen(api: Api, id: Int, onBack: () -> Unit, onReserve: () -> Unit, onManage: (() -> Unit)? = null) {
    var loaded by remember { mutableStateOf<Loaded?>(null) }
    var error by remember { mutableStateOf<ApiError?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var ratingsOpen by remember { mutableStateOf(false) }
    var quoteOpen by remember { mutableStateOf(false) }

    LaunchedEffect(id, attempt) {
        error = null
        try {
            // The car is needed; cost per km and ratings are not, so their failure only blanks their own part.
            loaded = coroutineScope {
                val car = async { api.car(id) }
                val cost = async { orNull { api.costPerKm(id) } }
                val ratings = async { orNull { api.ratings(id) } }
                Loaded(car.await(), cost.await(), ratings.await())
            }
        } catch (e: ApiError) {
            error = e
        }
    }

    val page = Page(api, loaded, error, { attempt++ }, onBack, onReserve, onManage)
    BoxWithConstraints(Modifier.fillMaxSize().background(AcidTheme.colors.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val l = loaded
        when {
            maxWidth >= SidebarBreakpoint -> Wide(page)
            ratingsOpen && l != null -> RatingsPage(l.ratings) { ratingsOpen = false }
            else -> Narrow(page, onQuote = { quoteOpen = true }, onRatings = { ratingsOpen = true })
        }
        if (quoteOpen && l != null && maxWidth < SidebarBreakpoint) QuoteSheet(api, l.car.id) { quoteOpen = false }
    }
}

// What both layouts need, so they don't take nine parameters each.
private class Page(
    val api: Api,
    val loaded: Loaded?,
    val error: ApiError?,
    val retry: () -> Unit,
    val onBack: () -> Unit,
    val onReserve: () -> Unit,
    val onManage: (() -> Unit)?,
)

@Composable
private fun Narrow(p: Page, onQuote: () -> Unit, onRatings: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SecondaryButton("Back", p.onBack)
            p.error?.let { ErrorBanner(it, p.api, p.retry) }
            val l = p.loaded
            if (l == null) {
                if (p.error == null) Skeleton(photoHeight = 240)
                return@Column
            }
            Gallery(p.api, l.car.images, 240.dp)
            Title(l)
            Facts(l)
            CarMap(p.api, l.car.location)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Calculate a trip", onQuote)
                SecondaryButton("See ratings", onRatings)
            }
            p.onManage?.let { SecondaryButton("Manage", it) }
        }
        p.loaded?.let { ReserveBar(it.car, p.onReserve) }
    }
}

@Composable
private fun Wide(p: Page) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        SecondaryButton("Back", p.onBack)
        p.error?.let { ErrorBanner(it, p.api, p.retry) }
        val l = p.loaded
        if (l == null) {
            if (p.error == null) Skeleton(photoHeight = 400)
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Gallery(p.api, l.car.images, 400.dp)
                CarMap(p.api, l.car.location)
                WaveLine(Modifier.clipToBounds())
                Text("ratings", style = AcidTheme.type.mono, color = AcidTheme.colors.muted)
                RatingsOrUnavailable(l.ratings)
            }
            // A fixed width: the extra space goes to the photos, never to longer lines.
            Column(Modifier.width(380.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Title(l, large = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Price(l.car)
                    Box(Modifier.weight(1f)) { ReserveAction(l.car, p.onReserve) }
                }
                p.onManage?.let { SecondaryButton("Manage", it) }
                Facts(l)
                Column(Modifier.fillMaxWidth().background(AcidTheme.colors.surface, AcidShapes.card).padding(20.dp)) {
                    QuoteForm(p.api, l.car.id)
                }
            }
        }
    }
}

/** Brand, "electric · suv · automatic", the state tags and the rating. */
@Composable
private fun Title(l: Loaded, large: Boolean = false) {
    val car = l.car
    val t = AcidTheme.type
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(car.brand.lowercase(), style = if (large) t.display else t.headline)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (car.inMaintenance) StatusTag("maintenance", TagTone.Off)
            if (car.serviceDue) StatusTag("service due", TagTone.Attention)
            Text(l.ratings?.let { if (it.averageRating == null) it.summary() else "★ ${it.summary()}" } ?: "ratings unavailable", style = t.mono, color = AcidTheme.colors.muted)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Facts(l: Loaded) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), maxItemsInEachRow = 2) {
        l.car.facts(l.costPerKm).forEach { f -> Box(Modifier.weight(1f)) { FactLine(f.label, f.value) } }
    }
}

@Composable
private fun Price(car: CarDetails) {
    Column {
        Text(euros(car.rate), style = AcidTheme.type.number)
        Text("per daypart", style = AcidTheme.type.mono, color = AcidTheme.colors.muted)
    }
}

/** "Reserve", or the reason there is none. */
@Composable
private fun ReserveAction(car: CarDetails, onReserve: () -> Unit) {
    if (car.inMaintenance) Text("This car is in maintenance.", style = AcidTheme.type.label)
    else PrimaryButton("Reserve", onReserve, Modifier.fillMaxWidth())
}

@Composable
private fun ReserveBar(car: CarDetails, onReserve: () -> Unit) {
    val c = AcidTheme.colors
    Column(Modifier.fillMaxWidth().background(c.bg)) {
        Box(Modifier.fillMaxWidth().height(AcidShapes.outline).background(c.fg))
        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Price(car)
            Box(Modifier.weight(1f)) { ReserveAction(car, onReserve) }
        }
    }
}

/** Page 6 on mobile: its own page over Car detail. */
@Composable
private fun RatingsPage(ratings: CarRatings?, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        SecondaryButton("Back to the car", onBack)
        Text("ratings", style = AcidTheme.type.headline)
        RatingsOrUnavailable(ratings)
    }
}

/** A call the page can do without: its failure gives null instead of an error for the whole page. */
private suspend fun <T> orNull(call: suspend () -> T): T? = try { call() } catch (e: ApiError) { null }

/** The rating list, or a line saying it could not be loaded. */
@Composable
private fun RatingsOrUnavailable(ratings: CarRatings?) {
    if (ratings == null) Text("ratings unavailable", style = AcidTheme.type.mono, color = AcidTheme.colors.muted)
    else RatingsList(ratings)
}

/** Page 7 on mobile: a sheet over Car detail. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuoteSheet(api: Api, carId: Int, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = AcidTheme.colors.bg) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 32.dp)) { QuoteForm(api, carId) }
    }
}

@Composable
private fun Skeleton(photoHeight: Int) {
    val photo = AcidTheme.colors.photo
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.fillMaxWidth().height(photoHeight.dp).background(photo, AcidShapes.card))
        Box(Modifier.fillMaxWidth(0.5f).height(30.dp).background(photo, AcidShapes.badge))
        repeat(4) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.weight(1f).height(32.dp).background(photo, AcidShapes.badge))
                Box(Modifier.weight(1f).height(32.dp).background(photo, AcidShapes.badge))
            }
        }
    }
}
