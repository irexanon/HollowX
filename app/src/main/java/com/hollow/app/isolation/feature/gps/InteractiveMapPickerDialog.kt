package com.hollow.app.isolation.feature.gps

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hollow.app.isolation.util.MapCoordinateEngine
import com.hollow.app.isolation.util.MapCoordinateEngine.TileProvider
import com.hollow.app.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Interactive zero-API-key multi-source live tile map picker (OpenStreetMap,
 * Carto Voyager, AMap with automatic WGS-84 <-> GCJ-02 conversion) + Nominatim POI search.
 */
@Composable
fun InteractiveMapPickerDialog(
    initialLat: Double,
    initialLon: Double,
    onDismiss: () -> Unit,
    onConfirm: (lat: Double, lon: Double) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    var wgsLat by remember { mutableDoubleStateOf(initialLat.coerceIn(-85.0, 85.0)) }
    var wgsLon by remember { mutableDoubleStateOf(initialLon.coerceIn(-180.0, 180.0)) }
    var zoom by remember { mutableIntStateOf(13) }
    var provider by remember { mutableStateOf(TileProvider.OSM) }

    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<MapCoordinateEngine.GeoSearchResult>>(emptyList()) }

    val loadedTiles = remember { mutableStateMapOf<String, Bitmap>() }

    // Convert WGS-84 to display datum (GCJ-02 for AMap, WGS-84 otherwise)
    val (displayLat, displayLon) = remember(wgsLat, wgsLon, provider) {
        if (provider.usesGcj02) MapCoordinateEngine.wgs84ToGcj02(wgsLat, wgsLon)
        else wgsLat to wgsLon
    }
    val (centerTileX, centerTileY) = remember(displayLat, displayLon, zoom) {
        MapCoordinateEngine.latLonToFractionalTile(displayLat, displayLon, zoom)
    }
    val baseTileX = floor(centerTileX).toInt()
    val baseTileY = floor(centerTileY).toInt()

    LaunchedEffect(provider, zoom, baseTileX, baseTileY) {
        for (dx in -2..2) {
            for (dy in -2..2) {
                val tx = baseTileX + dx
                val ty = baseTileY + dy
                val key = "${provider.name}:$zoom:$tx:$ty"
                if (!loadedTiles.containsKey(key)) {
                    launch {
                        val bmp = MapCoordinateEngine.fetchTileBitmap(provider, zoom, tx, ty)
                        if (bmp != null) {
                            loadedTiles[key] = bmp
                        }
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(vertical = 16.dp)
                .testTag("interactive_map_picker_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Live Map Picker",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Close map picker",
                            tint = scheme.onSurfaceVariant
                        )
                    }
                }

                // Geocoding search bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search city, landmark or address…", maxLines = 1) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("map_search_input")
                    )
                    IconButton(
                        onClick = {
                            if (searchQuery.trim().length >= 2) {
                                isSearching = true
                                scope.launch {
                                    searchResults = MapCoordinateEngine.searchLocations(searchQuery)
                                    isSearching = false
                                }
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("map_search_button")
                    ) {
                        if (isSearching) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search location",
                                tint = scheme.primary
                            )
                        }
                    }
                }

                if (searchResults.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = scheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 140.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            searchResults.take(4).forEachIndexed { idx, res ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            wgsLat = res.latitude
                                            wgsLon = res.longitude
                                            searchResults = emptyList()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LocationOn,
                                        contentDescription = null,
                                        tint = scheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = res.displayName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (idx < minOf(3, searchResults.lastIndex)) {
                                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.4f))
                                }
                            }
                        }
                    }
                }

                // Tile provider selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TileProvider.entries.forEach { p ->
                        FilterChip(
                            selected = provider == p,
                            onClick = { provider = p },
                            label = { Text(p.label, maxLines = 1) },
                            modifier = Modifier.testTag("map_provider_${p.name}")
                        )
                    }
                }

                // Interactive drag-to-pan tile canvas
                val tileSizePx = 256f
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(scheme.surfaceContainerHighest)
                        .pointerInput(zoom, provider) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                val (curDispLat, curDispLon) = if (provider.usesGcj02) {
                                    MapCoordinateEngine.wgs84ToGcj02(wgsLat, wgsLon)
                                } else {
                                    wgsLat to wgsLon
                                }
                                val (fx, fy) = MapCoordinateEngine.latLonToFractionalTile(curDispLat, curDispLon, zoom)
                                val nextFx = fx - (dragAmount.x / tileSizePx)
                                val nextFy = fy - (dragAmount.y / tileSizePx)
                                val (newDispLat, newDispLon) = MapCoordinateEngine.fractionalTileToLatLon(nextFx, nextFy, zoom)
                                val (newWgsLat, newWgsLon) = if (provider.usesGcj02) {
                                    MapCoordinateEngine.gcj02ToWgs84(newDispLat, newDispLon)
                                } else {
                                    newDispLat to newDispLon
                                }
                                wgsLat = newWgsLat
                                wgsLon = newWgsLon
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val halfW = size.width / 2f
                        val halfH = size.height / 2f
                        val tilePxInt = tileSizePx.roundToInt()

                        for (dx in -2..2) {
                            for (dy in -2..2) {
                                val tx = baseTileX + dx
                                val ty = baseTileY + dy
                                val key = "${provider.name}:$zoom:$tx:$ty"
                                val bmp = loadedTiles[key] ?: continue
                                val drawX = (halfW + (tx - centerTileX) * tileSizePx).roundToInt()
                                val drawY = (halfH + (ty - centerTileY) * tileSizePx).roundToInt()
                                drawImage(
                                    image = bmp.asImageBitmap(),
                                    dstOffset = IntOffset(drawX, drawY),
                                    dstSize = IntSize(tilePxInt + 1, tilePxInt + 1)
                                )
                            }
                        }

                        // Center crosshair guide
                        drawLine(
                            color = Color.Black.copy(alpha = 0.25f),
                            start = Offset(halfW - 18f, halfH),
                            end = Offset(halfW + 18f, halfH),
                            strokeWidth = 2f
                        )
                        drawLine(
                            color = Color.Black.copy(alpha = 0.25f),
                            start = Offset(halfW, halfH - 18f),
                            end = Offset(halfW, halfH + 18f),
                            strokeWidth = 2f
                        )
                    }

                    // Center pin icon
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = "Selected pin",
                        tint = scheme.error,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(34.dp)
                    )

                    // Zoom controls
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = scheme.surface.copy(alpha = 0.92f),
                            tonalElevation = 4.dp
                        ) {
                            IconButton(
                                onClick = { zoom = (zoom + 1).coerceAtMost(18) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Zoom in", tint = scheme.onSurface)
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = scheme.surface.copy(alpha = 0.92f),
                            tonalElevation = 4.dp
                        ) {
                            IconButton(
                                onClick = { zoom = (zoom - 1).coerceAtLeast(3) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("−", style = MaterialTheme.typography.titleLarge, color = scheme.onSurface)
                            }
                        }
                    }
                }

                // Live WGS-84 readout
                val coordStr = String.format(Locale.US, "WGS-84: %.5f, %.5f  (Z%d)", wgsLat, wgsLon, zoom)
                Text(
                    text = coordStr,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = scheme.primary
                )

                // Footer buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { onConfirm(wgsLat, wgsLon) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("map_confirm_pin_button")
                    ) {
                        Text("Confirm Pin")
                    }
                }
            }
        }
    }
}
