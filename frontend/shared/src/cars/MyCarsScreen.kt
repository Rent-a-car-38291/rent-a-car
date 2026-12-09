package com.avans.rentacar.cars

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import com.avans.rentacar.components.OutlineCard
import com.avans.rentacar.components.SecondaryButton
import com.avans.rentacar.components.StatusTag
import com.avans.rentacar.components.TagTone
import com.avans.rentacar.components.ErrorBanner
import com.avans.rentacar.theme.AcidTheme
import kotlinx.coroutines.launch

/** The private cars the logged-in user offers: photo block, brand, plate, summary and status, a page at a time. */
@Composable
fun MyCarsScreen(api: Api) {
    var cars by remember { mutableStateOf(emptyList<Car>()) }
    var total by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<ApiError?>(null) }
    val scope = rememberCoroutineScope()

    // Loads the page from offset on: the first page replaces the list, the next ones are added to it.
    fun load(offset: Int) = scope.launch {
        loading = true
        error = null
        try {
            val page = api.myCars(offset)
            cars = if (offset == 0) page.items else cars + page.items
            total = page.total
        } catch (e: ApiError) {
            error = e
        }
        loading = false
    }
    LaunchedEffect(Unit) { load(0) }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(240.dp),
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        full { Text("my cars", style = AcidTheme.type.headline) }
        error?.let { e -> full { ErrorBanner(e, api) { load(cars.size) } } }
        when {
            loading && cars.isEmpty() -> items(4) { SkeletonCard() }
            !loading && error == null && cars.isEmpty() -> full { Text("You don't offer a car yet.", style = AcidTheme.type.body) }
            else -> items(cars, key = { it.id }) { MyCarCard(it) }
        }
        if (!loading && error == null && cars.size < total) {
            full { SecondaryButton("Load more", onClick = { load(cars.size) }) }
        }
    }
}

private fun LazyGridScope.full(content: @Composable () -> Unit) = item(span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun MyCarCard(car: Car) {
    OutlineCard(Modifier.fillMaxWidth()) {
        // shortcut: a block in the photo color until the car list sends a photo
        Box(Modifier.fillMaxWidth().height(140.dp).background(AcidTheme.colors.photo))
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(car.brand.lowercase(), style = AcidTheme.type.title, maxLines = 1, modifier = Modifier.weight(1f))
                car.status?.let { StatusTag(it.lowercase(), if (it == "Maintenance") TagTone.Off else TagTone.Neutral) }
            }
            car.licensePlate?.let { Text(it, style = AcidTheme.type.mono, color = AcidTheme.colors.muted, maxLines = 1) }
            Text(car.summary, style = AcidTheme.type.mono, color = AcidTheme.colors.muted, maxLines = 1)
        }
    }
}

@Composable
private fun SkeletonCard() {
    val photo = AcidTheme.colors.photo
    OutlineCard(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(140.dp).background(photo))
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth(0.6f).height(18.dp).background(photo))
            Box(Modifier.fillMaxWidth(0.8f).height(12.dp).background(photo))
        }
    }
}
