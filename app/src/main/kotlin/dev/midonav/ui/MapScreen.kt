package dev.midonav.ui

import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.Menu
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
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.midonav.core.locale.AppLanguage
import dev.midonav.maps.MapStyles
import dev.midonav.navigation.LocationFix
import dev.midonav.navigation.NavState
import dev.midonav.navigation.NavigationController
import dev.midonav.routing.RouteResult
import dev.midonav.routing.instructions.InstructionLocalizer
import dev.midonav.routing.instructions.TurnModifier
import dev.midonav.search.PlaceCategory
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
import org.maplibre.android.style.layers.Property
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
private const val TARGET_SOURCE = "midonav-target"

private val NavGlassDark = Color(0xE80D1726)
private val NavGlassBorder = Color(0x26FFFFFF)
private val NavAccentBlue = Color(0xFF2EA4FF)
private val NavAccentCyan = Color(0xFF39D2E8)
private val NavStopRed = Color(0xFFE04848)

/**
 * Full-screen professional map screen:
 *
 * - **Idle mode**: Clean, uncluttered layout with one floating search bar,
 *   a single horizontal quick-chip row (Home/Work, favorites, categories),
 *   one unified control pill on the right, and a minimal bottom route bar.
 *
 * - **Immersive navigation mode** (`navState != null`): Everything disappears
 *   except the map, the route, and a sleek bottom progress line showing
 *   driven/remaining kilometers and percentage of the total trip.
 *   Tapping anywhere on the map toggles ONLY the essential bars (top maneuver
 *   banner, minimal recenter/3D/voice pill, speed bubble, and End button),
 *   which auto-hide after 6 seconds.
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
    val voiceEnabled by vm.preferences.voiceEnabled.collectAsState(initial = true)
    val dark = nightMode == "night" || (nightMode == "auto" && isSystemInDarkTheme())
    val isNavigating = navState != null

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

    // Zen navigation controls: hidden immediately on start, shown on tap, auto-hide after 6s
    var navBarsVisible by remember { mutableStateOf(false) }
    var navBarsInteractionTick by remember { mutableIntStateOf(0) }

    // Keep latest navigation state readable inside MapLibre callbacks
    val latestIsNavigating = remember { mutableStateOf(isNavigating) }
    latestIsNavigating.value = isNavigating

    // Reset overlay visibility when navigation starts or stops
    LaunchedEffect(isNavigating) {
        navBarsVisible = false
        if (isNavigating) {
            follow = true
            threeD = true
            followCentered = false
            recenterTick++
        }
    }

    // Auto-hide essential navigation bars after 6 seconds of inactivity
    LaunchedEffect(isNavigating, navBarsVisible, navBarsInteractionTick) {
        if (isNavigating && navBarsVisible) {
            delay(6000)
            navBarsVisible = false
        }
    }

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
            map.uiSettings.apply {
                isScrollGesturesEnabled = true
                isZoomGesturesEnabled = true
                isRotateGesturesEnabled = true
                isTiltGesturesEnabled = true
                isCompassEnabled = false
            }
            if (!listenersAttached) {
                listenersAttached = true
                map.addOnCameraMoveStartedListener { reason ->
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                        follow = false
                        followCentered = false
                    }
                }
                // Tap map during active navigation: toggle ONLY the essential bars
                map.addOnMapClickListener {
                    if (latestIsNavigating.value) {
                        navBarsVisible = !navBarsVisible
                        if (navBarsVisible) navBarsInteractionTick++
                        true
                    } else {
                        false
                    }
                }
                // Long-press anywhere: set as route destination (when not navigating)
                map.addOnMapLongClickListener { latLng ->
                    if (!latestIsNavigating.value) {
                        val point = dev.midonav.core.model.LatLng(latLng.latitude, latLng.longitude)
                        vm.setRouteDestination(point, formatCoords(point))
                        true
                    } else {
                        false
                    }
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

    // Hide default MapLibre chrome cleanly during immersive navigation so nothing clutters the map
    LaunchedEffect(mapRef, isNavigating) {
        mapRef?.uiSettings?.apply {
            isLogoEnabled = !isNavigating
            isAttributionEnabled = !isNavigating
            if (!isNavigating) {
                setLogoMargins(28, 0, 0, 260)
                setAttributionMargins(220, 0, 0, 260)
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

    LaunchedEffect(location, follow, threeD, recenterTick, isNavigating) {
        val fix = location ?: return@LaunchedEffect
        if (!follow) return@LaunchedEffect
        val map = mapRef ?: return@LaunchedEffect
        if (isNavigating) {
            val zoom = map.cameraPosition.zoom.takeIf { it >= 12.0 } ?: 16.5
            map.animateCamera(CameraUpdateFactory.newCameraPosition(cameraPositionFor(fix, threeD, zoom)), 500)
        } else if (!followCentered) {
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

        // =====================================================================
        // 1. IDLE / EXPLORE MODE (clean, uncluttered, spacious)
        // =====================================================================
        AnimatedVisibility(
            visible = !isNavigating,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
                // ----- Top: single floating search pill + one unified chip row -----
                Column(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)),
                            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        ) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(21.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    l(uiLanguage, "Ziel suchen …", "Search destination …"),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(listOf(NavAccentBlue, Color(0xFF1368C4))),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "M",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                            shadowElevation = 8.dp,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .size(50.dp)
                                .clickable { onOpenMenu() },
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Menu,
                                    contentDescription = l(uiLanguage, "Menü", "Menu"),
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }

                    // Single compact scrollable quick-action row (Home/Work + Favorites + Categories)
                    val homePlace by vm.homePlace.collectAsState()
                    val workPlace by vm.workPlace.collectAsState()
                    val favorites by vm.favorites.collectAsState()
                    val favBarEnabled = remember {
                        context.getSharedPreferences("midonav_ui", android.content.Context.MODE_PRIVATE)
                            .getBoolean("fav_bar", true)
                    }

                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        QuickChip(
                            icon = Icons.Filled.Home,
                            label = homePlace?.second?.takeIf { it.isNotBlank() }?.substringBefore("—")?.trim()
                                ?: l(uiLanguage, "Zuhause", "Home"),
                            tint = MaterialTheme.colorScheme.primary,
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
                        QuickChip(
                            icon = Icons.Filled.Work,
                            label = workPlace?.second?.takeIf { it.isNotBlank() }?.substringBefore("—")?.trim()
                                ?: l(uiLanguage, "Arbeit", "Work"),
                            tint = MaterialTheme.colorScheme.secondary,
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
                        if (favBarEnabled && favorites.isNotEmpty()) {
                            favorites.take(3).forEach { fav ->
                                QuickChip(
                                    icon = Icons.Filled.Favorite,
                                    label = fav.name,
                                    tint = Color(0xFFE5487E),
                                    onClick = {
                                        vm.setRouteDestination(
                                            dev.midonav.core.model.LatLng(fav.lat, fav.lon),
                                            fav.name,
                                        )
                                        onOpenRoute()
                                    },
                                )
                            }
                        }
                        categoryChips(uiLanguage).forEach { (category, icon, label) ->
                            QuickChip(
                                icon = icon,
                                label = label,
                                tint = MaterialTheme.colorScheme.primary,
                                onClick = {
                                    vm.searchNearbyCategory(category)
                                    onOpenSearch(category)
                                },
                            )
                        }
                    }

                    if (installed.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                            modifier = Modifier.clickable { onOpenOffline() },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    installed.first().name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // ----- Right: ONE unified control pill (left side stays completely open) -----
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    shadowElevation = 6.dp,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 12.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(
                            onClick = {
                                follow = true
                                followCentered = false
                                recenterTick++
                            },
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                Icons.Filled.MyLocation,
                                contentDescription = l(uiLanguage, "GPS folgen", "Follow GPS"),
                                tint = if (follow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(
                            onClick = {
                                threeD = !threeD
                                if (follow) {
                                    followCentered = false
                                    recenterTick++
                                }
                            },
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                Icons.Filled.Navigation,
                                contentDescription = "3D",
                                tint = if (threeD) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch { vm.preferences.setNightMode(if (dark) "day" else "night") }
                            },
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                Icons.Filled.Layers,
                                contentDescription = l(uiLanguage, "Tag/Nacht", "Day/night"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        HorizontalDivider(
                            Modifier.width(24.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                        )
                        IconButton(
                            onClick = { mapRef?.animateCamera(CameraUpdateFactory.zoomIn()) },
                            modifier = Modifier.size(42.dp),
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = l(uiLanguage, "Vergrößern", "Zoom in"),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(
                            onClick = { mapRef?.animateCamera(CameraUpdateFactory.zoomOut()) },
                            modifier = Modifier.size(42.dp),
                        ) {
                            Icon(
                                Icons.Filled.Remove,
                                contentDescription = l(uiLanguage, "Verkleinern", "Zoom out"),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                // ----- Bottom: minimal route preview card OR sleek compact CTA -----
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (activeRoute != null) {
                        val route = activeRoute!!
                        Card(
                            shape = RoundedCornerShape(26.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f)),
                            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Filled.Navigation,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "${formatDuration(route.durationSeconds)} · ${formatKm(route.distanceMeters)} km",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            "${l(uiLanguage, "Ankunft", "ETA")} ${formatEta(route)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = { vm.clearActiveRoute() }) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = l(uiLanguage, "Route schließen", "Close route"),
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = { vm.startNavigation(route, "car") },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = NavAccentBlue),
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        l(uiLanguage, "Navigation starten", "Start navigation"),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = onOpenRoute,
                                shape = RoundedCornerShape(22.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = NavAccentBlue),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp),
                            ) {
                                Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    l(uiLanguage, "Route planen", "Plan route"),
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                            if (installed.isEmpty()) {
                                Surface(
                                    onClick = onOpenOffline,
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                                    shadowElevation = 6.dp,
                                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                                    modifier = Modifier.height(50.dp),
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            Icons.Filled.Download,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(19.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            l(uiLanguage, "Offline", "Offline"),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // =====================================================================
        // 2. IMMERSIVE ACTIVE NAVIGATION MODE
        //    Default: ONLY map + route + sleek bottom km/% progress line
        //    On tap:  Reveals ONLY the essential bars (auto-hides after 6s)
        // =====================================================================
        val currentNav = navState
        if (currentNav != null) {
            val totalMeters = activeRoute?.distanceMeters?.takeIf { it > 0.0 } ?: currentNav.remainingMeters.coerceAtLeast(1.0)
            val remainingMeters = currentNav.remainingMeters.coerceIn(0.0, totalMeters)
            val drivenMeters = (totalMeters - remainingMeters).coerceIn(0.0, totalMeters)
            val progressFraction = (drivenMeters / totalMeters).toFloat().coerceIn(0f, 1f)
            val progressPercent = (progressFraction * 100f).toInt().coerceIn(0, 100)
            val animatedProgress by animateFloatAsState(
                targetValue = progressFraction,
                animationSpec = tween(durationMillis = 450),
                label = "trip-progress",
            )
            val eta = activeRoute?.let { formatEta(it) }
            val speedKmh = ((currentNav.currentSpeedMps ?: location?.speedMps) ?: 0.0) * 3.6
            val instruction = currentNav.nextInstruction

            // ----- TOP (ONLY on tap): compact essential maneuver banner -----
            AnimatedVisibility(
                visible = navBarsVisible && instruction != null,
                enter = slideInVertically { -it } + fadeIn(tween(200)),
                exit = slideOutVertically { -it } + fadeOut(tween(200)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (instruction != null) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = NavGlassDark,
                        shadowElevation = 12.dp,
                        border = BorderStroke(1.dp, NavGlassBorder),
                        modifier = Modifier.clickable { navBarsInteractionTick++ },
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(50.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(NavAccentBlue.copy(alpha = 0.2f))
                                    .border(1.dp, NavAccentBlue.copy(alpha = 0.55f), RoundedCornerShape(16.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    maneuverIcon(instruction.modifier),
                                    contentDescription = null,
                                    Modifier.size(28.dp),
                                    tint = Color.White,
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    InstructionLocalizer.localize(
                                        instruction,
                                        voiceLanguage,
                                        currentNav.nextInstructionDistanceMeters,
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                currentNav.nextInstructionDistanceMeters?.takeIf { it > 0 }?.let { dist ->
                                    Text(
                                        if (dist >= 1000) "${formatKm(dist)} km" else "${dist.toInt()} m",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = NavAccentCyan,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            currentNav.speedLimitKmh?.let { limit ->
                                Spacer(Modifier.width(10.dp))
                                Box(
                                    Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                        .border(4.dp, Color(0xFFD63636), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "$limit",
                                        color = Color(0xFF111111),
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 15.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ----- RIGHT (ONLY on tap): minimal recenter / 3D / voice pill -----
            AnimatedVisibility(
                visible = navBarsVisible,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(200)),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = NavGlassDark,
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, NavGlassBorder),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(onClick = {
                            follow = true
                            followCentered = false
                            recenterTick++
                            navBarsInteractionTick++
                        }) {
                            Icon(
                                Icons.Filled.MyLocation,
                                contentDescription = l(uiLanguage, "Zentrieren", "Recenter"),
                                tint = if (follow) NavAccentCyan else Color.White.copy(alpha = 0.75f),
                            )
                        }
                        IconButton(onClick = {
                            threeD = !threeD
                            if (follow) {
                                followCentered = false
                                recenterTick++
                            }
                            navBarsInteractionTick++
                        }) {
                            Icon(
                                Icons.Filled.Navigation,
                                contentDescription = "3D",
                                tint = if (threeD) NavAccentCyan else Color.White.copy(alpha = 0.75f),
                            )
                        }
                        IconButton(onClick = {
                            val next = !voiceEnabled
                            NavigationController.voiceEnabled = next
                            scope.launch { vm.preferences.setVoiceEnabled(next) }
                            navBarsInteractionTick++
                        }) {
                            Icon(
                                if (voiceEnabled) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                                contentDescription = l(uiLanguage, "Sprache", "Voice"),
                                tint = if (voiceEnabled) Color.White else Color(0xFFFF8A80),
                            )
                        }
                    }
                }
            }

            // ----- BOTTOM: ALWAYS shows the sleek km/% trip progress line! -----
            //       When tapped (`navBarsVisible`), expands to show speed + End button.
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AnimatedVisibility(
                    visible = navBarsVisible,
                    enter = slideInVertically { it / 2 } + fadeIn(tween(180)),
                    exit = slideOutVertically { it / 2 } + fadeOut(tween(160)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // Compact live speed bubble
                        Surface(
                            shape = CircleShape,
                            color = NavGlassDark,
                            shadowElevation = 8.dp,
                            border = BorderStroke(1.dp, NavGlassBorder),
                            modifier = Modifier.size(56.dp),
                        ) {
                            Column(
                                Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    "${speedKmh.toInt()}",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp,
                                    lineHeight = 18.sp,
                                )
                                Text(
                                    "km/h",
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 9.sp,
                                    lineHeight = 10.sp,
                                )
                            }
                        }

                        // Prominent End Navigation button
                        Button(
                            onClick = { vm.stopNavigation() },
                            shape = RoundedCornerShape(22.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NavStopRed),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp),
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                l(uiLanguage, "Navigation beenden", "End navigation"),
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                }

                // Always-visible sleek bottom progress line (km + % of total trip)
                TripProgressLine(
                    progress = animatedProgress,
                    percent = progressPercent,
                    drivenMeters = drivenMeters,
                    remainingMeters = remainingMeters,
                    totalMeters = totalMeters,
                    eta = eta,
                    onClick = {
                        navBarsVisible = !navBarsVisible
                        if (navBarsVisible) navBarsInteractionTick++
                    },
                )
            }
        }
    }
}

/**
 * Ultra-clean minimal bottom progress line for active navigation.
 * Shows the animated percentage bar + driven/total km + remaining km + ETA.
 */
@Composable
private fun TripProgressLine(
    progress: Float,
    percent: Int,
    drivenMeters: Double,
    remainingMeters: Double,
    totalMeters: Double,
    eta: String?,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = NavGlassDark,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, NavGlassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Track with glowing gradient fill
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.16f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress.coerceAtLeast(0.01f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(NavAccentBlue, NavAccentCyan),
                            ),
                        ),
                )
            }

            // Crisp single-row telemetry: percentage | driven / total km | remaining · ETA
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "$percent %",
                        color = NavAccentCyan,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                    )
                    Text(
                        "${formatKm(drivenMeters)} / ${formatKm(totalMeters)} km",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Text(
                    buildString {
                        append("${formatKm(remainingMeters)} km")
                        eta?.let { append(" · $it") }
                    },
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickChip(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shadowElevation = 4.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = if (onLongClick != null) {
            Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
        } else {
            Modifier.clickable(onClick = onClick)
        },
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, Modifier.size(16.dp), tint = tint)
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private data class CategoryChip(val category: String, val icon: ImageVector, val label: String)

private fun categoryChips(lang: AppLanguage): List<CategoryChip> = listOf(
    CategoryChip(PlaceCategory.FUEL, Icons.Filled.LocalGasStation, l(lang, "Tanken", "Fuel")),
    CategoryChip(PlaceCategory.RESTAURANT, Icons.Filled.Restaurant, l(lang, "Essen", "Food")),
    CategoryChip(PlaceCategory.CAFE, Icons.Filled.LocalCafe, l(lang, "Café", "Cafe")),
    CategoryChip(PlaceCategory.PARKING, Icons.Filled.LocalParking, l(lang, "Parken", "Parking")),
    CategoryChip(PlaceCategory.CHARGING, Icons.Filled.EvStation, l(lang, "Laden", "EV")),
    CategoryChip(PlaceCategory.HOTEL, Icons.Filled.Hotel, l(lang, "Hotels", "Hotels")),
    CategoryChip(PlaceCategory.STATION, Icons.Filled.Train, l(lang, "Bahnhof", "Station")),
    CategoryChip(PlaceCategory.SHOP, Icons.Filled.ShoppingBag, l(lang, "Shoppen", "Shop")),
)

private fun maneuverIcon(modifier: TurnModifier?): ImageVector = when (modifier) {
    TurnModifier.LEFT, TurnModifier.SLIGHT_LEFT, TurnModifier.SHARP_LEFT -> Icons.Filled.TurnLeft
    TurnModifier.RIGHT, TurnModifier.SLIGHT_RIGHT, TurnModifier.SHARP_RIGHT -> Icons.Filled.TurnRight
    else -> Icons.Filled.ArrowUpward
}

private fun cameraPositionFor(fix: LocationFix, threeD: Boolean, zoom: Double = 16.5): CameraPosition =
    CameraPosition.Builder()
        .target(LatLng(fix.position.latitude, fix.position.longitude))
        .zoom(zoom)
        .bearing(fix.bearingDeg ?: 0.0)
        .tilt(if (threeD) 48.0 else 0.0)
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
                PropertyFactory.lineWidth(11f),
                PropertyFactory.lineOpacity(0.92f),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            ),
            ROUTE_LAYER,
        )
        style.addLayer(
            LineLayer(ROUTE_LAYER, ROUTE_SOURCE).withProperties(
                PropertyFactory.lineColor("#1E96FC"),
                PropertyFactory.lineWidth(6.5f),
                PropertyFactory.lineOpacity(0.98f),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            ),
        )
        style.addSource(GeoJsonSource(START_SOURCE, pointCollection(points.firstOrNull())))
        style.addLayer(
            CircleLayer("midonav-start-circle", START_SOURCE).withProperties(
                PropertyFactory.circleRadius(8f),
                PropertyFactory.circleColor("#1E96FC"),
                PropertyFactory.circleStrokeWidth(3f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
            ),
        )
        style.addSource(GeoJsonSource(END_SOURCE, pointCollection(points.lastOrNull())))
        style.addLayer(
            CircleLayer("midonav-end-circle", END_SOURCE).withProperties(
                PropertyFactory.circleRadius(10f),
                PropertyFactory.circleColor("#E04848"),
                PropertyFactory.circleStrokeWidth(3.5f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
            ),
        )
    } else {
        existing.setGeoJson(featureCollection)
        (style.getSource(START_SOURCE) as? GeoJsonSource)?.setGeoJson(pointCollection(points.firstOrNull()))
        (style.getSource(END_SOURCE) as? GeoJsonSource)?.setGeoJson(pointCollection(points.lastOrNull()))
    }
}

private fun applyTargetToStyle(style: Style, point: dev.midonav.core.model.LatLng?) {
    val collection = pointCollection(point)
    val existing = style.getSource(TARGET_SOURCE) as? GeoJsonSource
    if (existing == null) {
        style.addSource(GeoJsonSource(TARGET_SOURCE, collection))
        style.addLayer(
            CircleLayer("midonav-target-circle", TARGET_SOURCE).withProperties(
                PropertyFactory.circleRadius(11f),
                PropertyFactory.circleColor("#E04848"),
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
