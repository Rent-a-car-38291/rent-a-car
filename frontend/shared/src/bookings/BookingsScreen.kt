package com.avans.rentacar.bookings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.avans.rentacar.api.Api
import com.avans.rentacar.api.ApiError
import com.avans.rentacar.components.AcidChip
import com.avans.rentacar.components.ErrorBanner
import com.avans.rentacar.components.PrimaryButton
import com.avans.rentacar.components.SecondaryButton
import com.avans.rentacar.components.StatTile
import com.avans.rentacar.components.StatusTag
import com.avans.rentacar.components.TagTone
import com.avans.rentacar.theme.AcidShapes
import com.avans.rentacar.theme.AcidTheme
import com.avans.rentacar.theme.Acid
import com.avans.rentacar.theme.Ink
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

// From this content width the chosen reservation shows next to the list.
private val DetailColumnBreakpoint = 720.dp

/**
 * Page 10, my reservations: Upcoming, Done and Cancelled, more rows while scrolling. On a narrow screen a row opens
 * on its own, on a wide one next to the list. [onFindCar] goes to car search, [onLogIn] is for a visitor.
 */
@Composable
fun BookingsScreen(api: Api, onFindCar: () -> Unit, onLogIn: () -> Unit) {
    if (api.token == null) {
        Column(Modifier.fillMaxSize().background(AcidTheme.colors.bg).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("bookings", style = AcidTheme.type.headline)
            Text("Log in to see your bookings.", style = AcidTheme.type.body)
            PrimaryButton("Log in", onLogIn)
        }
        return
    }
    var tab by remember { mutableStateOf(BookingTab.Upcoming) }
    var rows by remember { mutableStateOf(emptyList<Reservation>()) }
    var total by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<ApiError?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var chosen by remember { mutableStateOf<Reservation?>(null) }
    val now = remember(rows) { Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()) }
    val list = rememberLazyListState()

    LaunchedEffect(tab, attempt) {
        loading = true
        error = null
        rows = emptyList()
        chosen = null
        try {
            val page = api.reservations(tab.status)
            rows = page.items
            total = page.total
        } catch (e: ApiError) {
            error = e
        }
        loading = false
    }

    // The next page when the last rows come into view. Keyed on the tab so switching cancels it.
    val nearEnd by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= list.layoutInfo.totalItemsCount - 3 } == true } }
    LaunchedEffect(nearEnd, rows.size, total, tab) {
        if (nearEnd && !loading && error == null && rows.size in 1 until total) {
            loading = true
            try {
                rows = rows + api.reservations(tab.status, offset = rows.size).items
            } catch (e: ApiError) {
                error = e
            }
            loading = false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(AcidTheme.colors.bg)) {
        val wide = maxWidth >= DetailColumnBreakpoint
        val open = chosen
        if (!wide && open != null) {
            ReservationPane(open, now, onBack = { chosen = null })
            return@BoxWithConstraints
        }
        val shown = if (wide) chosen ?: rows.firstOrNull() else null
        Row(Modifier.fillMaxSize()) {
            LazyColumn(
                state = list,
                modifier = (if (wide) Modifier.width(400.dp) else Modifier.weight(1f)).fillMaxHeight(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { Text("bookings", style = AcidTheme.type.headline) }
                item { Tabs(tab) { tab = it } }
                error?.let { e -> item { ErrorBanner(e, api) { attempt++ } } }
                when {
                    loading && rows.isEmpty() -> items(3) { SkeletonRow() }
                    !loading && error == null && rows.isEmpty() -> item { Empty(tab, onFindCar) }
                    else -> items(rows, key = { it.id }) { r -> ReservationRow(r, isNow(r, now), selected = r == shown) { chosen = r } }
                }
                if (rows.size in 1 until total) item {
                    Text(if (loading) "loading more…" else "showing ${rows.size} of $total", style = AcidTheme.type.mono, color = AcidTheme.colors.muted)
                }
            }
            if (wide) {
                Box(Modifier.weight(1f).fillMaxHeight().border(AcidShapes.outline, AcidTheme.colors.line)) {
                    shown?.let { ReservationPane(it, now, onBack = null) }
                }
            }
        }
    }
}

@Composable
private fun Tabs(selected: BookingTab, onSelect: (BookingTab) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (t in BookingTab.entries) AcidChip(t.label, t == selected, { onSelect(t) }, Modifier.weight(1f))
    }
}

/** Photo, car, when and status. Lime when its daypart is going on now. */
@Composable
private fun ReservationRow(r: Reservation, now: Boolean, selected: Boolean, onClick: () -> Unit) {
    val c = AcidTheme.colors
    // Dark text on lime in both modes: lime is never text on a light background.
    val (bg, fg, muted) = if (now) Triple(Acid, Ink, Ink) else Triple(c.surface, c.fg, c.muted)
    Row(
        Modifier.fillMaxWidth()
            .clip(AcidShapes.card)
            .background(bg)
            .border(if (selected) 2.5.dp else AcidShapes.outline, if (selected || now) c.fg else c.line, AcidShapes.card)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // shortcut: a block in the photo color; show carPhotoUrl once the image loader of #201 is on main
        Box(Modifier.width(64.dp).height(52.dp).background(c.photo, AcidShapes.badge))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(r.carName, style = AcidTheme.type.title, color = fg, maxLines = 1)
            Text(whenText(r), style = AcidTheme.type.mono, color = muted)
        }
        if (now) Text("now", style = AcidTheme.type.mono, color = Acid, modifier = Modifier.background(Ink, AcidShapes.pill).padding(horizontal = 10.dp, vertical = 3.dp))
        else StatusTag(r.status.label, if (r.status == ReservationStatus.CANCELLED) TagTone.Off else TagTone.Neutral)
    }
}

/** The chosen reservation: the car, date, daypart and status. [onBack] on a narrow screen. */
// shortcut: only the facts; cancel, start trip and the rating are page 11 (#182)
@Composable
private fun ReservationPane(r: Reservation, now: LocalDateTime, onBack: (() -> Unit)?) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp).widthIn(max = 560.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (onBack != null) SecondaryButton("Back", onBack)
        Box(Modifier.fillMaxWidth().height(200.dp).background(AcidTheme.colors.photo, AcidShapes.card))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(r.carName, style = AcidTheme.type.headline, modifier = Modifier.weight(1f, fill = false))
            StatusTag(if (isNow(r, now)) "now" else r.status.label, if (isNow(r, now)) TagTone.Now else TagTone.Neutral)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("date", dateText(r.date), Modifier.weight(1f))
            StatTile(r.daypart.label, r.daypart.hours, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SkeletonRow() {
    val photo = AcidTheme.colors.photo
    Row(
        Modifier.fillMaxWidth().clip(AcidShapes.card).border(AcidShapes.outline, AcidTheme.colors.line, AcidShapes.card).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(64.dp).height(52.dp).background(photo, AcidShapes.badge))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth(0.5f).height(16.dp).background(photo, AcidShapes.badge))
            Box(Modifier.fillMaxWidth(0.8f).height(12.dp).background(photo, AcidShapes.badge))
        }
    }
}

/** What is missing, and for Upcoming the way forward. */
@Composable
private fun Empty(tab: BookingTab, onFindCar: () -> Unit) {
    Column(Modifier.padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tab.empty, style = AcidTheme.type.body)
        if (tab == BookingTab.Upcoming) PrimaryButton("Find a car", onFindCar)
    }
}
