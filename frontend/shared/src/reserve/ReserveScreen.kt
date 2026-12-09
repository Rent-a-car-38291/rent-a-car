package com.avans.rentacar.reserve

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.avans.rentacar.api.Api
import com.avans.rentacar.api.ApiError
import com.avans.rentacar.cars.CarDetails
import com.avans.rentacar.cars.Daypart
import com.avans.rentacar.cars.euros
import com.avans.rentacar.components.AcidChip
import com.avans.rentacar.components.PrimaryButton
import com.avans.rentacar.components.SecondaryButton
import com.avans.rentacar.components.StatusTag
import com.avans.rentacar.components.TagTone
import com.avans.rentacar.components.ErrorBanner
import com.avans.rentacar.search.dayLabel
import com.avans.rentacar.theme.AcidTheme
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn

/** "Wed 11 Nov 2026", the date format of the design. */
fun fullDate(date: LocalDate): String =
    "${date.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} ${date.day} ${date.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} ${date.year}"

/** Whether the daypart of that day has begun. The API only refuses past dates, so the page doesn't offer these. */
fun hasStarted(daypart: Daypart, day: LocalDate, now: LocalDateTime): Boolean =
    day < now.date || (day == now.date && now.hour >= daypart.startHour)

/**
 * Page 9, reserve: pick a day of the coming two weeks and a daypart, then reserve. Taken dayparts show "taken".
 * shortcut: days are chips, not a calendar picker, and this is a full page on every screen (no dialog on the desktop yet).
 */
@Composable
fun ReserveScreen(api: Api, carId: Int, onBack: () -> Unit) {
    val today = remember { Clock.System.todayIn(TimeZone.currentSystemDefault()) }
    val days = remember { (0 until 14).map { today.plus(it, DateTimeUnit.DAY) } }
    var car by remember { mutableStateOf<CarDetails?>(null) }
    var day by remember { mutableStateOf(today) }
    var free by remember { mutableStateOf<List<Daypart>?>(null) } // null while loading
    var chosen by remember { mutableStateOf<Daypart?>(null) }
    var error by remember { mutableStateOf<ApiError?>(null) }
    var reserved by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    // The car once, and the free dayparts of the chosen day again on every change or retry.
    LaunchedEffect(day, attempt) {
        error = null
        free = null
        try {
            car = car ?: api.car(carId)
            free = api.freeDayparts(carId, day)
        } catch (e: ApiError) {
            error = e
        }
    }

    // The day is read once: a tap on another day while this runs must not change what was reserved.
    fun reserve(daypart: Daypart) = scope.launch {
        val date = day
        busy = true
        error = null
        try {
            api.reserve(carId, date, daypart)
            reserved = "Reserved. ${fullDate(date)}, ${daypart.label.replaceFirstChar { it.uppercase() }}."
        } catch (e: ApiError) {
            if (e.status == 409) {
                error = ApiError("Someone just took this slot. Pick another.", status = 409)
                chosen = null
                try {
                    if (date == day) free = api.freeDayparts(carId, date)
                } catch (refresh: ApiError) {
                    // keep the old list: the message already says to pick another slot
                }
            } else {
                error = e
            }
        }
        busy = false
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("reserve", style = AcidTheme.type.headline, modifier = Modifier.weight(1f))
            SecondaryButton("Back", onBack)
        }
        car?.let { c ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(c.brand.lowercase(), style = AcidTheme.type.title)
                Text("${euros(c.rate)} per daypart", style = AcidTheme.type.mono, color = AcidTheme.colors.muted)
            }
        }
        error?.let { ErrorBanner(it, api) { attempt++ } }

        val done = reserved
        if (done != null) {
            Text(done, style = AcidTheme.type.body)
            SecondaryButton("Back to the car", onBack)
            return@Column
        }

        Text("day", style = AcidTheme.type.mono, color = AcidTheme.colors.muted)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            days.forEach { d ->
                AcidChip(dayLabel(d, today), selected = d == day, onClick = {
                    day = d
                    chosen = null
                })
            }
        }

        Text("daypart", style = AcidTheme.type.mono, color = AcidTheme.colors.muted)
        val dayparts = free
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        if (dayparts == null) {
            if (error == null) Text("checking the day", style = AcidTheme.type.body)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Daypart.entries.forEach { d ->
                    val started = hasStarted(d, day, now)
                    if (d in dayparts && !started) {
                        AcidChip("${d.label} · ${d.hours}", selected = chosen == d, onClick = { chosen = d })
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${d.label} · ${d.hours}", style = AcidTheme.type.body, color = AcidTheme.colors.muted, modifier = Modifier.weight(1f))
                            StatusTag(if (started) "started" else "taken", TagTone.Off)
                        }
                    }
                }
            }
            when {
                dayparts.isEmpty() -> Text("This car is fully booked on this day.", style = AcidTheme.type.body)
                dayparts.all { hasStarted(it, day, now) } -> Text("No daypart is left on this day. Pick another day.", style = AcidTheme.type.body)
            }
        }

        car?.let { c ->
            PrimaryButton("Reserve for ${euros(c.rate)}", onClick = { chosen?.let { reserve(it) } }, modifier = Modifier.fillMaxWidth(), enabled = chosen != null && !busy)
        }
    }
}
