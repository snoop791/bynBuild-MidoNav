package dev.midonav.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.midonav.core.locale.AppLanguage
import dev.midonav.maps.MapStyles
import dev.midonav.navigation.LocationFix
import dev.midonav.routing.RouteResult
import dev.midonav.routing.instructions.InstructionLocalizer
import kotlinx.coroutines.launch
import kotlinx.datetime.toLocalDateTime
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val ROUTE_SOURCE = "midonav-route"
private const val ROUTE_LAYER = "midonav-route-line"

/**
 * Full-screen MapLibre vector map with the live navigation HUD.
 * Uses a downloaded region pack's tiles when available, otherwise the
 * keyless online OpenFreeMap style. The route polyline and camera follow
 * are updated from the ViewModel state.
 */
@Composable
fun MapScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val location by vm.location.collectAsState()
    val activeRoute by vm.activeRoute.collectAsState()
    val navState by vm.navState.collectAsState()
    val nightMode by vm.preferences.nightMode.collectAsState(initial = "auto")
    val voiceLanguage by vm.preferences.voiceLanguage.collectAsState(initial = AppLanguage.EN)
    val dark = nightMode == "night" || (nightMode == "auto" && androidx.compose.foundation.isSystemInDarkTheme())

    var follow by remember { mutableStateOf(true) }
    var threeD by remember { mutableStateOf(false) }
    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleRef by remember { mutableStateOf<Style?>(null) }

    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(null) }
    }

    DisposableEffect(mapView) {
        val activity = context as? ComponentActivity
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                // onDestroy is handled exactly once in onDispose below.
                else -> Unit
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose {
            activity?.lifecycle?.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    // (Re)load style when day/night or the installed pack changes.
    LaunchedEffect(dark, vm.installedBackgroundKey()) {
        mapView.getMapAsync { map ->
            mapRef = map
            val tiles = vm.regionManager.installedMetas()
                .minByOrNull { it.area }
                ?.let { vm.regionManager.tilesFile(it.regionId) }
            if (tiles != null) {
                val template = "mbtiles://${tiles.absolutePath}/{z}/{x}/{y}"
                map.setStyle(MapStyles.packStyle(template, dark)) { style ->
                    styleRef = style
                    applyRouteToStyle(style, activeRoute)
                }
            } else {
                map.setStyle(MapStyles.ONLINE_STYLE_URL) { style ->
                    styleRef = style
                    applyRouteToStyle(style, activeRoute)
                }
            }
            val target = location?.position
            map.animateCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder()
                        .target(target?.let { LatLng(it.latitude, it.longitude) } ?: LatLng(51.1804, 6.4423))
                        .zoom(13.0)
                        .build(),
                ),
            )
        }
    }

    LaunchedEffect(activeRoute) {
        styleRef?.let { applyRouteToStyle(it, activeRoute) }
    }

    LaunchedEffect(location, follow, threeD) {
        val fix = location ?: return@LaunchedEffect
        if (!follow) return@LaunchedEffect
        val map = mapRef ?: return@LaunchedEffect
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                cameraPositionFor(fix, threeD),
            ),
            600,
        )
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())

        // Navigation / route info HUD (top)
        val instruction = navState?.nextInstruction
        if (instruction != null) {
            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(16.dp),
            ) {
                Text(
                    InstructionLocalizer.localize(instruction, voiceLanguage, navState?.nextInstructionDistanceMeters),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${formatKm(navState?.remainingMeters ?: 0.0)} km remaining")
                    navState?.speedLimitKmh?.let { Text("Limit $it km/h") }
                    navState?.currentSpeedMps?.let { Text("${(it * 3.6).toInt()} km/h") }
                }
            }
        } else if (activeRoute != null) {
            val route = activeRoute!!
            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(16.dp),
            ) {
                Text(
                    "Route: ${formatKm(route.distanceMeters)} km · ${formatDuration(route.durationSeconds)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text("Tap the play button to start navigation", style = MaterialTheme.typography.bodySmall)
            }
        }

        // Map controls (right)
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FloatingActionButton(onClick = { follow = !follow }) {
                Icon(Icons.Filled.MyLocation, contentDescription = "Follow GPS")
            }
            FloatingActionButton(onClick = { threeD = !threeD }) {
                Icon(Icons.Filled.Navigation, contentDescription = "Toggle 3D")
            }
        }

        // Attribution + primary action (bottom)
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                MapStyles.ATTRIBUTION,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
            if (navState != null) {
                Button(onClick = { vm.stopNavigation() }) {
                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(" Stop")
                }
            } else if (activeRoute != null) {
                Button(onClick = {
                    val route = activeRoute ?: return@Button
                    vm.startNavigation(route, "car")
                }) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(" Navigate")
                }
            }
        }

        // Current speed bubble (bottom-start)
        val speed = navState?.currentSpeedMps ?: location?.speedMps
        if (speed != null) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, bottom = 64.dp)
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${(speed * 3.6).toInt()}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("km/h", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

private fun AppViewModel.installedBackgroundKey(): String =
    regionManager.installedMetas().joinToString(",") { "${it.regionId}@${it.version}" }

private fun cameraPositionFor(fix: LocationFix, threeD: Boolean): CameraPosition =
    CameraPosition.Builder()
        .target(LatLng(fix.position.latitude, fix.position.longitude))
        .zoom(16.0)
        .bearing(fix.bearingDeg ?: 0.0)
        .tilt(if (threeD) 45.0 else 0.0)
        .build()

private fun applyRouteToStyle(style: Style, route: RouteResult?) {
    val points = route?.points.orEmpty()
    val featureCollection = if (points.size >= 2) {
        val lngLats = points.map { Point.fromLngLat(it.longitude, it.latitude) }
        FeatureCollection.fromFeatures(
            listOf(Feature.fromGeometry(LineString.fromLngLats(lngLats))),
        )
    } else {
        FeatureCollection.fromFeatures(emptyList())
    }
    val existing = style.getSource(ROUTE_SOURCE) as? GeoJsonSource
    if (existing == null) {
        style.addSource(GeoJsonSource(ROUTE_SOURCE, featureCollection))
        style.addLayer(
            LineLayer(ROUTE_LAYER, ROUTE_SOURCE).withProperties(
                PropertyFactory.lineColor("#7C5CFF"),
                PropertyFactory.lineWidth(5f),
                PropertyFactory.lineOpacity(0.95f),
            ),
        )
    } else {
        existing.setGeoJson(featureCollection)
    }
}

internal fun formatKm(meters: Double): String = "%.1f".format(meters / 1000.0)

internal fun formatDuration(seconds: Double): String {
    val totalMinutes = (seconds / 60.0).toInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "$hours h $minutes min" else "$minutes min"
}

internal fun formatEta(route: RouteResult): String {
    val end = route.eta()
    val zone = kotlinx.datetime.TimeZone.currentSystemDefault()
    val local = end.toLocalDateTime(zone)
    fun pad(v: Int) = v.toString().padStart(2, '0')
    return "${pad(local.hour)}:${pad(local.minute)}"
}
