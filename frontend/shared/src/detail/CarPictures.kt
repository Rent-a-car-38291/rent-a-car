package com.avans.rentacar.detail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.avans.rentacar.api.Api
import com.avans.rentacar.api.ApiError
import com.avans.rentacar.cars.Location
import com.avans.rentacar.components.AcidChip
import com.avans.rentacar.theme.Acid
import com.avans.rentacar.theme.AcidShapes
import com.avans.rentacar.theme.AcidTheme
import com.avans.rentacar.theme.Ink
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.tan

const val MaxPhotos = 10

/** An image from the API or the web; the photo color shows while it loads or when it can't be loaded. */
@Composable
fun RemoteImage(api: Api, url: String, description: String, modifier: Modifier = Modifier) {
    val image by produceState<ImageBitmap?>(null, url) { value = try { api.image(url) } catch (e: ApiError) { null } }
    Box(modifier.background(AcidTheme.colors.photo)) {
        image?.let { Image(it, description, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}

/** Up to [MaxPhotos] photos to swipe through, with numbered chips to jump (and to click on the web). */
@Composable
fun Gallery(api: Api, urls: List<String>, height: Dp, modifier: Modifier = Modifier) {
    val c = AcidTheme.colors
    val photos = urls.take(MaxPhotos)
    if (photos.isEmpty()) {
        Box(modifier.fillMaxWidth().height(height).background(c.photo, AcidShapes.card), contentAlignment = Alignment.Center) {
            Text("No photos of this car yet.", color = c.muted)
        }
        return
    }
    val pager = rememberPagerState { photos.size }
    val scope = rememberCoroutineScope()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalPager(pager, Modifier.fillMaxWidth().height(height).clip(AcidShapes.card).border(AcidShapes.outline, c.fg, AcidShapes.card)) { page ->
            RemoteImage(api, photos[page], "Photo ${page + 1} of ${photos.size}", Modifier.fillMaxSize())
        }
        if (photos.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                photos.indices.forEach { i -> AcidChip("${i + 1}", pager.currentPage == i, { scope.launch { pager.animateScrollToPage(i) } }) }
            }
        }
    }
}

/** An OpenStreetMap tile ([x], [y]) and where in it a point is, as a fraction of its size. */
data class TilePosition(val x: Int, val y: Int, val fx: Float, val fy: Float)

/** The standard web map tile that holds a latitude and longitude at [zoom]. */
fun tileAt(latitude: Double, longitude: Double, zoom: Int): TilePosition {
    val n = 1 shl zoom
    val x = (longitude + 180) / 360 * n
    val lat = latitude * PI / 180
    val y = (1 - ln(tan(lat) + 1 / cos(lat)) / PI) / 2 * n
    return TilePosition(floor(x).toInt(), floor(y).toInt(), (x - floor(x)).toFloat(), (y - floor(y)).toFloat())
}

private const val MapZoom = 15

/**
 * Where the car is: one OpenStreetMap tile with a lime pin. No map library: the tile is an image like
 * the photos. shortcut: a pin near a tile's edge sits near the map's edge, load the neighbouring tiles if that bothers.
 */
@Composable
fun CarMap(api: Api, location: Location, modifier: Modifier = Modifier) {
    val c = AcidTheme.colors
    val tile = remember(location) { tileAt(location.latitude, location.longitude, MapZoom) }
    val image by produceState<ImageBitmap?>(null, tile) {
        value = try { api.image("https://tile.openstreetmap.org/$MapZoom/${tile.x}/${tile.y}.png") } catch (e: ApiError) { null }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("where it is", style = AcidTheme.type.mono, color = c.muted)
        Box(Modifier.fillMaxWidth().height(180.dp).clip(AcidShapes.card).background(c.photo).border(AcidShapes.outline, c.fg, AcidShapes.card)) {
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Map of where the car is" }) {
                val side = size.width
                // The tile fills the width; shift it up so the pin sits in the middle, without showing past its edges.
                val top = (size.height / 2 - tile.fy * side).coerceIn(minOf(size.height - side, 0f), 0f)
                image?.let { drawImage(it, dstOffset = IntOffset(0, top.roundToInt()), dstSize = IntSize(side.roundToInt(), side.roundToInt())) }
                val pin = Offset(tile.fx * side, top + tile.fy * side)
                drawCircle(Ink, 11.dp.toPx(), pin)
                drawCircle(Acid, 7.dp.toPx(), pin)
            }
            Text(
                "© OpenStreetMap",
                style = AcidTheme.type.mono,
                color = Ink,
                modifier = Modifier.align(Alignment.BottomEnd).background(Color.White.copy(alpha = 0.85f)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}
