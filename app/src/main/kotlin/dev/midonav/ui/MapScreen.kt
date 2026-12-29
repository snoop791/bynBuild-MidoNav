package dev.midonav.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import dev.midonav.routing.instructions.TurnModifier
import dev.midonav.search.PlaceCategory
import kotlinx.datetime.toLocalDateTime
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.util.Locale

private const val ROUTE_SOURCE = "midonav-route"
private const val ROUTE_CASING_LAYER = "midonav-route-casing"
private const val ROUTE_LAYER = "midonav-route-line"
private const val START_SOURCE = "midonav-start"
private const val END_SOURCE = "midonav-end"
private const val LOCATION_SOURCE = "midonav-location"

/**
 * Full-screen modern map (Google/Organic-Maps style): floating search bar
 * with category chips on top, pill map controls on the right, a prominent
 * route/navigation card at the bottom, and the live maneuver HUD while
 * navigating. Uses a downloaded offline region when available, otherwise
 * the keyless online OpenFreeMap style.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MapScreen(
    vm: AppViewModel,
    onOpenSearch: (String?) -> Unit = {},
    onOpenRoute: () -> Unit = {},
    onOpenOffline: () -> Unit = {},
    onOpenMenu: () -> Unit = {},
) {
    val context = LocalContext.current
    val location by vm.location.collectAsState()
    val activeRoute by vm.activeRoute.collectAsState()
    val navState by vm.navState.collectAsState()
    val installed by vm.installedRegions.collectAsState()
    val uiLanguage by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val nightMode by vm.preferences.nightMode.collectAsState(initial = "auto")
    val voiceLanguage by vm.preferences.voiceLanguage.collectAsState(initial = AppLanguage.EN)
    val dark = nightMode == "night" || (nightMode == "auto" && isSystemInDarkTheme())

    var follow by remember { mutableStateOf(true) }
    var followCentered by remember { mutableStateOf(false) }
    var recenterTick by remember { mutableIntStateOf(0) }
    var listenersAttached by remember { mutableStateOf(false) }
    val routeDestination by vm.routeDestination.collectAsState()
    val scope = rememberCoroutineScope()
    var threeD by remember { mutableStateOf(false) }
    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleRef by remember { mutableStateOf<Style?>(null) }
    var cameraInitialized by remember { mutableStateOf(false) }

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
                else -> Unit
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose {
            activity?.lifecycle?.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    // (Re)load style when day/night changes or a region download finishes.
    LaunchedEffect(dark, installed) {
        mapView.getMapAsync { map ->
            mapRef = map
            // The map must stay freely pannable/zoomable: gestures always on,
            // and a user gesture stops the GPS-follow camera from fighting back.
            map.uiSettings.apply {
                isScrollGesturesEnabled = true
                isZoomGesturesEnabled = true
                isRotateGesturesEnabled = true
                isTiltGesturesEnabled = true
            }
            if (!listenersAttached) {
                listenersAttached = true
                map.addOnCameraMoveStartedListener { reason ->
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                        follow = false
                        followCentered = false
                    }
                }
                // Long-press anywhere: use that point as the route destination.
                map.addOnMapLongClickListener { latLng ->
                    val point = dev.midonav.core.model.LatLng(latLng.latitude, latLng.longitude)
                    vm.setRouteDestination(point, formatCoords(point))
                    true
                }
            }
            val meta = vm.regionManager.installedMetas().minByOrNull { it.area }
            val tiles = meta?.let { vm.regionManager.tilesFile(it.regionId) }
            if (tiles != null) {
                val template = "mbtiles://${tiles.absolutePath}/{z}/{x}/{y}"
                map.setStyle(MapStyles.packStyle(template, dark, meta?.maxZoom ?: 14)) { style ->
                    styleRef = style
                    applyRouteToStyle(style, activeRoute)
                    applyLocationToStyle(style, location)
                    applyTargetToStyle(style, routeDestination?.first)
                }
            } else {
                map.setStyle(MapStyles.ONLINE_STYLE_URL) { style ->
                    styleRef = style
                    applyRouteToStyle(style, activeRoute)
                    applyLocationToStyle(style, location)
                    applyTargetToStyle(style, routeDestination?.first)
                }
            }
            if (!cameraInitialized) {
                cameraInitialized = true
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
    }

    LaunchedEffect(activeRoute) {
        styleRef?.let { applyRouteToStyle(it, activeRoute) }
    }

    LaunchedEffect(location, styleRef) {
        styleRef?.let { applyLocationToStyle(it, location) }
    }

    LaunchedEffect(routeDestination, styleRef) {
        styleRef?.let { applyTargetToStyle(it, routeDestination?.first) }
    }

    LaunchedEffect(location, follow, threeD, recenterTick, navState != null) {
        val fix = location ?: return@LaunchedEffect
        if (!follow) return@LaunchedEffect
        val map = mapRef ?: return@LaunchedEffect
        if (navState != null) {
            // Tight follow only during active navigation (bearing + tilt).
            val zoom = map.cameraPosition.zoom.takeIf { it > 0 } ?: 16.0
            map.animateCamera(CameraUpdateFactory.newCameraPosition(cameraPositionFor(fix, threeD, zoom)), 500)
        } else if (!followCentered) {
            // Center once when following is (re)enabled; afterwards the camera
            // belongs to the user (pan/zoom are never overridden by GPS fixes).
            followCentered = true
            val zoom = map.cameraPosition.zoom.takeIf { it >= 10.0 } ?: 15.0
            map.animateCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder()
                        .target(LatLng(fix.position.latitude, fix.position.longitude))
                        .zoom(zoom)
                        .bearing(0.0)
                        .tilt(if (threeD) 45.0 else 0.0)
                        .build(),
                ),
                600,
            )
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())

        // ----- top: search pill + category chips -----
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
            Card(
                onClick = { onOpenSearch(null) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        l(uiLanguage, "Suchen oder Ziel eingeben …", "Search or enter a destination …"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier.size(34.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("M", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp,
                modifier = Modifier.clickable { onOpenMenu() },
            ) {
                Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Menu, contentDescription = null, modifier = Modifier.size(30.dp))
                }
            }
            }

            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                categoryChips(uiLanguage).forEach { (category, icon, label) ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 4.dp,
                        modifier = Modifier.clickable {
                            vm.searchNearbyCategory(category)
                            onOpenSearch(category)
                        },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(icon, contentDescription = null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(6.dp))
                            Text(label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            val favBarEnabled = remember {
                context.getSharedPreferences("midonav_ui", android.content.Context.MODE_PRIVATE)
                    .getBoolean("fav_bar", true)
            }
            val favorites by vm.favorites.collectAsState()
            if (favBarEnabled && favorites.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    favorites.take(6).forEach { fav ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 4.dp,
                            modifier = Modifier.clickable {
                                vm.setRouteDestination(
                                    dev.midonav.core.model.LatLng(fav.lat, fav.lon), fav.name,
                                )
                                onOpenRoute()
                            },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.Favorite, contentDescription = null,
                                    Modifier.size(16.dp), tint = Color(0xFFE5487E),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(fav.name, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }

            if (installed.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.clickable { onOpenOffline() },
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle, contentDescription = null,
                            Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            l(uiLanguage, "Offline-Karte aktiv: ${installed.first().name}", "Offline map active: ${installed.first().name}"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }

        // ----- left: layers + compass -----
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = 12.dp, bottom = 190.dp)
                .shadow(4.dp, RoundedCornerShape(24.dp)),
        ) {
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
                Column {
                    IconButton(onClick = {
                        scope.launch { vm.preferences.setNightMode(if (dark) "day" else "night") }
                    }) {
                        Icon(Icons.Filled.Layers, contentDescription = l(uiLanguage, "Kartenstil Tag/Nacht", "Map style day/night"))
                    }
                    IconButton(onClick = {
                        follow = true
                        followCentered = false
                        recenterTick++
                    }) {
                        Icon(Icons.Filled.Navigation, contentDescription = l(uiLanguage, "Position bestimmen", "Center on my position"))
                    }
                }
            }
        }

        // ----- right: map controls -----
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.End,
        ) {
            val controlModifier = Modifier.shadow(4.dp, RoundedCornerShape(24.dp))
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, modifier = controlModifier) {
                Column {
                    IconButton(onClick = {
                        // GPS button: (re)center on the current position.
                        follow = true
                        followCentered = false
                        recenterTick++
                    }) {
                        Icon(
                            Icons.Filled.MyLocation, contentDescription = l(uiLanguage, "GPS folgen", "Follow GPS"),
                            tint = if (follow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = {
                        threeD = !threeD
                        if (follow) {
                            followCentered = false
                            recenterTick++
                        }
                    }) {
                        Icon(
                            Icons.Filled.Navigation, contentDescription = "3D",
                            tint = if (threeD) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, modifier = controlModifier) {
                Column {
                    IconButton(onClick = { mapRef?.animateCamera(CameraUpdateFactory.zoomIn()) }) {
                        Icon(Icons.Filled.Add, contentDescription = l(uiLanguage, "Vergrößern", "Zoom in"))
                    }
                    IconButton(onClick = { mapRef?.animateCamera(CameraUpdateFactory.zoomOut()) }) {
                        Icon(Icons.Filled.Remove, contentDescription = l(uiLanguage, "Verkleinern", "Zoom out"))
                    }
                }
            }
        }

        // ----- bottom: attribution + route/navigation card -----
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                MapStyles.ATTRIBUTION,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )

            val homePlace by vm.homePlace.collectAsState()
            val workPlace by vm.workPlace.collectAsState()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                HomeWorkPill(
                    icon = Icons.Filled.Home,
                    label = homePlace?.second?.takeIf { it.isNotBlank() }
                        ?: l(uiLanguage, "Nach Hause", "Home"),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val home = homePlace
                        if (home != null) {
                            vm.setRouteDestination(home.first, home.second.ifBlank { "Zuhause" })
                            onOpenRoute()
                        } else {
                            vm.setPendingHomeWork("home")
                            onOpenSearch(null)
                        }
                    },
                    onLongClick = { vm.clearHomeWork("home") },
                )
                HomeWorkPill(
                    icon = Icons.Filled.Work,
                    label = workPlace?.second?.takeIf { it.isNotBlank() }
                        ?: l(uiLanguage, "Zur Arbeit", "Work"),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val work = workPlace
                        if (work != null) {
                            vm.setRouteDestination(work.first, work.second.ifBlank { "Arbeit" })
                            onOpenRoute()
                        } else {
                            vm.setPendingHomeWork("work")
                            onOpenSearch(null)
                        }
                    },
                    onLongClick = { vm.clearHomeWork("work") },
                )
            }
            Spacer(Modifier.size(2.dp))

            val instruction = navState?.nextInstruction
            if (instruction != null) {
                // Live navigation maneuver card (dark, like modern nav apps)
                Surface(shape = RoundedCornerShape(28.dp), color = Color(0xFF101E33), shadowElevation = 8.dp) {
                    Column(Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(54.dp).clip(CircleShape).background(Color(0xFF1E3A5F)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    maneuverIcon(instruction.modifier),
                                    contentDescription = null,
                                    Modifier.size(30.dp),
                                    tint = Color.White,
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    InstructionLocalizer.localize(
                                        instruction, voiceLanguage, navState?.nextInstructionDistanceMeters,
                                    ),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                )
                                val eta = activeRoute?.let { formatEta(it) }
                                Text(
                                    buildString {
                                        append("${formatKm(navState?.remainingMeters ?: 0.0)} km")
                                        eta?.let { append(" · ${l(uiLanguage, "Ankunft", "Arrive")} $it") }
                                        navState?.speedLimitKmh?.let { append(" · Limit $it km/h") }
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFFB9CBE4),
                                )
                            }
                        }
                        Spacer(Modifier.size(14.dp))
                        Button(
                            onClick = { vm.stopNavigation() },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD64545)),
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(l(uiLanguage, "Navigation beenden", "End navigation"), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else if (activeRoute != null) {
                val route = activeRoute!!
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                ) {
                    Column(Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(48.dp).clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Filled.Navigation, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${formatDuration(route.durationSeconds)} · ${formatKm(route.distanceMeters)} km",
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                Text(
                                    l(uiLanguage, "Ankunft", "ETA") + " ${formatEta(route)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { vm.clearActiveRoute() }) {
                                Icon(Icons.Filled.Close, contentDescription = l(uiLanguage, "Route schließen", "Close route"))
                            }
                        }
                        Spacer(Modifier.size(14.dp))
                        Button(
                            onClick = { vm.startNavigation(route, "car") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                l(uiLanguage, "Navigation starten", "Start navigation"),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                    }
                }
            } else {
                // Invite cards: plan a route or download the home region.
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Card(
                        onClick = onOpenRoute,
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Navigation, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    l(uiLanguage, "Route planen", "Plan a route"),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    l(uiLanguage, "Ziel eingeben", "Enter destination"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (installed.isEmpty()) {
                        Card(
                            onClick = onOpenOffline,
                            shape = RoundedCornerShape(24.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Download, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        l(uiLanguage, "Offline-Karte", "Offline map"),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        l(uiLanguage, "Region laden", "Download region"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Current speed bubble while navigating / moving
        val speed = navState?.currentSpeedMps ?: location?.speedMps
        if (speed != null && (navState != null || speed > 0.5)) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 14.dp, bottom = 190.dp)
                    .size(62.dp),
            ) {
                Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text("${(speed * 3.6).toInt()}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("km/h", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeWorkPill(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 6.dp,
        modifier = modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

private data class CategoryChip(val category: String, val icon: ImageVector, val label: String)

private fun categoryChips(lang: AppLanguage): List<CategoryChip> = listOf(
    CategoryChip(PlaceCategory.FUEL, Icons.Filled.LocalGasStation, l(lang, "Tanken", "Fuel")),
    CategoryChip(PlaceCategory.RESTAURANT, Icons.Filled.Restaurant, l(lang, "Essen", "Food")),
    CategoryChip(PlaceCategory.CAFE, Icons.Filled.LocalCafe, l(lang, "Café", "Cafe")),
    CategoryChip(PlaceCategory.PARKING, Icons.Filled.LocalParking, l(lang, "Parken", "Parking")),
    CategoryChip(PlaceCategory.CHARGING, Icons.Filled.EvStation, l(lang, "Ladestation", "EV charging")),
    CategoryChip(PlaceCategory.HOTEL, Icons.Filled.Hotel, l(lang, "Hotels", "Hotels")),
    CategoryChip(PlaceCategory.STATION, Icons.Filled.Train, l(lang, "Bahnhof", "Station")),
    CategoryChip(PlaceCategory.SHOP, Icons.Filled.ShoppingBag, l(lang, "Shoppen", "Shopping")),
)

private fun PlaceCategory.sTrainsCategory(): String = STATION

private fun maneuverIcon(modifier: TurnModifier?): ImageVector = when (modifier) {
    TurnModifier.LEFT, TurnModifier.SLIGHT_LEFT, TurnModifier.SHARP_LEFT -> Icons.Filled.TurnLeft
    TurnModifier.RIGHT, TurnModifier.SLIGHT_RIGHT, TurnModifier.SHARP_RIGHT -> Icons.Filled.TurnRight
    else -> Icons.Filled.ArrowUpward
}

private fun cameraPositionFor(fix: LocationFix, threeD: Boolean, zoom: Double = 16.0): CameraPosition =
    CameraPosition.Builder()
        .target(LatLng(fix.position.latitude, fix.position.longitude))
        .zoom(zoom)
        .bearing(fix.bearingDeg ?: 0.0)
        .tilt(if (threeD) 45.0 else 0.0)
        .build()

private fun pointCollection(point: dev.midonav.core.model.LatLng?): FeatureCollection =
    if (point != null) {
        FeatureCollection.fromFeatures(
            listOf(Feature.fromGeometry(Point.fromLngLat(point.longitude, point.latitude))),
        )
    } else {
        FeatureCollection.fromFeatures(emptyList())
    }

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
        style.addLayerBelow(
            LineLayer(ROUTE_CASING_LAYER, ROUTE_SOURCE).withProperties(
                PropertyFactory.lineColor("#FFFFFF"),
                PropertyFactory.lineWidth(10f),
                PropertyFactory.lineOpacity(0.9f),
            ),
            ROUTE_LAYER,
        )
        style.addLayer(
            LineLayer(ROUTE_LAYER, ROUTE_SOURCE).withProperties(
                PropertyFactory.lineColor("#1E96FC"),
                PropertyFactory.lineWidth(6f),
                PropertyFactory.lineOpacity(0.98f),
            ),
        )
        style.addSource(GeoJsonSource(START_SOURCE, pointCollection(points.firstOrNull())))
        style.addLayer(
            CircleLayer("midonav-start-circle", START_SOURCE).withProperties(
                PropertyFactory.circleRadius(9f),
                PropertyFactory.circleColor("#1E96FC"),
                PropertyFactory.circleStrokeWidth(3f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
            ),
        )
        style.addSource(GeoJsonSource(END_SOURCE, pointCollection(points.lastOrNull())))
        style.addLayer(
            CircleLayer("midonav-end-circle", END_SOURCE).withProperties(
                PropertyFactory.circleRadius(9f),
                PropertyFactory.circleColor("#D64545"),
                PropertyFactory.circleStrokeWidth(3f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
            ),
        )
    } else {
        existing.setGeoJson(featureCollection)
        (style.getSource(START_SOURCE) as? GeoJsonSource)?.setGeoJson(pointCollection(points.firstOrNull()))
        (style.getSource(END_SOURCE) as? GeoJsonSource)?.setGeoJson(pointCollection(points.lastOrNull()))
    }
}

private const val TARGET_SOURCE = "midonav-target"

private fun applyTargetToStyle(style: Style, point: dev.midonav.core.model.LatLng?) {
    val collection = pointCollection(point)
    val existing = style.getSource(TARGET_SOURCE) as? GeoJsonSource
    if (existing == null) {
        style.addSource(GeoJsonSource(TARGET_SOURCE, collection))
        style.addLayer(
            CircleLayer("midonav-target-circle", TARGET_SOURCE).withProperties(
                PropertyFactory.circleRadius(11f),
                PropertyFactory.circleColor("#D64545"),
                PropertyFactory.circleStrokeWidth(4f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
            ),
        )
    } else {
        existing.setGeoJson(collection)
    }
}

private fun applyLocationToStyle(style: Style, fix: LocationFix?) {
    val collection = pointCollection(fix?.position)
    val existing = style.getSource(LOCATION_SOURCE) as? GeoJsonSource
    if (existing == null) {
        style.addSource(GeoJsonSource(LOCATION_SOURCE, collection))
        style.addLayer(
            CircleLayer("midonav-location-circle", LOCATION_SOURCE).withProperties(
                PropertyFactory.circleRadius(10f),
                PropertyFactory.circleColor("#2E7CF6"),
                PropertyFactory.circleStrokeWidth(4f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
            ),
        )
    } else {
        existing.setGeoJson(collection)
    }
}

internal fun formatKm(meters: Double): String = String.format(Locale.getDefault(), "%.1f", meters / 1000.0)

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
