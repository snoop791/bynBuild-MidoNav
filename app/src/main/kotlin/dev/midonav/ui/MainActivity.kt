package dev.midonav.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Directions
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Shapes
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import dev.midonav.core.locale.AppLanguage

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { /* granted (or not): re-request GPS updates so fixes start flowing */ viewModel.restartLocation() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestRuntimePermissions()
        setContent {
            AppRoot(viewModel)
        }
    }

    override fun onResume() {
        super.onResume()
        // Returning from the permission dialog or system location settings:
        // re-register GPS so fixes arrive without an app restart.
        viewModel.restartLocation()
    }

    private fun requestRuntimePermissions() {
        val wanted = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            wanted += Manifest.permission.POST_NOTIFICATIONS
        }
        val missing = wanted.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
    }
}

/** Modern MidoNav palette: petrol green primary, amber accent, deep navy night. */
private val LightScheme = lightColorScheme(
    primary = Color(0xFF0B84E0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EEFF),
    onPrimaryContainer = Color(0xFF063A5E),
    secondary = Color(0xFFF2A93B),
    onSecondary = Color(0xFF3A2703),
    secondaryContainer = Color(0xFFFFE3B3),
    onSecondaryContainer = Color(0xFF5A3D05),
    tertiary = Color(0xFF4059A8),
    background = Color(0xFFF2F5F9),
    onBackground = Color(0xFF0D1B2E),
    surface = Color.White,
    onSurface = Color(0xFF0D1B2E),
    surfaceVariant = Color(0xFFE3EAF3),
    onSurfaceVariant = Color(0xFF4A5A70),
    outline = Color(0xFFC3CEDD),
    error = Color(0xFFD64545),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF3FA9F5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF15476B),
    onPrimaryContainer = Color(0xFFD6EEFF),
    secondary = Color(0xFFF2A93B),
    onSecondary = Color(0xFF3A2703),
    secondaryContainer = Color(0xFF6B4A0E),
    onSecondaryContainer = Color(0xFFFFE3B3),
    tertiary = Color(0xFF9DB4FF),
    background = Color(0xFF0A0F1A),
    onBackground = Color(0xFFF2F5FA),
    surface = Color(0xFF161E2E),
    onSurface = Color(0xFFF2F5FA),
    surfaceVariant = Color(0xFF232D42),
    onSurfaceVariant = Color(0xFF9AA7BD),
    outline = Color(0xFF33415C),
    error = Color(0xFFFF8A80),
)

private val MidoNavTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
)

private val MidoNavShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
private fun AppRoot(vm: AppViewModel) {
    val nightMode by vm.preferences.nightMode.collectAsState(initial = "auto")
    val uiLanguage by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val dark = when (nightMode) {
        "night" -> true
        "day" -> false
        else -> isSystemInDarkTheme()
    }
    var tab by remember { mutableIntStateOf(0) }
    var morePage by remember { mutableStateOf<String?>(null) }
    var searchCategory by remember { mutableStateOf<String?>(null) }
    var searchNonce by remember { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsState()
    val navState by vm.navState.collectAsState()
    val isImmersiveNav = tab == 0 && navState != null

    LaunchedEffect(message) {
        val msg = message ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        vm.consumeMessage()
    }

    val direction = if (uiLanguage.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides direction) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = MidoNavTypography,
            shapes = MidoNavShapes,
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = {
                    SnackbarHost(snackbar) { data ->
                        Snackbar(
                            snackbarData = data,
                            shape = RoundedCornerShape(18.dp),
                            containerColor = MaterialTheme.colorScheme.inverseSurface,
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        )
                    }
                },
                bottomBar = {
                    AnimatedVisibility(
                        visible = !isImmersiveNav,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                    ) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 4.dp,
                        ) {
                        val tabs = listOf(
                            Triple(0, Icons.Outlined.Map, tabLabel(uiLanguage, "map")),
                            Triple(1, Icons.Outlined.Search, tabLabel(uiLanguage, "search")),
                            Triple(2, Icons.Outlined.Directions, tabLabel(uiLanguage, "route")),
                            Triple(3, Icons.Outlined.Download, tabLabel(uiLanguage, "offline")),
                            Triple(4, Icons.Outlined.MoreHoriz, tabLabel(uiLanguage, "more")),
                        )
                        val selectedIcons = listOf(
                            Icons.Filled.Map, Icons.Filled.Search, Icons.Filled.Directions,
                            Icons.Filled.Download, Icons.Filled.MoreHoriz,
                        )
                        for ((index, icon, label) in tabs) {
                            val selected = tab == index && (index != 4 || morePage != null)
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    tab = index
                                    if (index != 4) morePage = null
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) selectedIcons[index] else icon,
                                        contentDescription = label,
                                    )
                                },
                                label = { Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                    }
                },
            ) { padding ->
                androidx.compose.foundation.layout.Box(
                    if (isImmersiveNav) Modifier else Modifier.padding(padding),
                ) {
                    AnimatedContent(
                        targetState = tab to morePage,
                        transitionSpec = {
                            (fadeIn() + slideInHorizontally { it / 3 }) togetherWith
                                (fadeOut() + slideOutHorizontally { -it / 3 })
                        },
                        label = "tab",
                    ) { (currentTab, currentPage) ->
                        when (currentTab) {
                            0 -> MapScreen(
                                vm,
                                onOpenSearch = { cat ->
                                    searchCategory = cat
                                    searchNonce++
                                    tab = 1
                                },
                                onOpenRoute = { tab = 2 },
                                onOpenOffline = { tab = 3 },
                                onOpenMenu = { tab = 4 },
                            )
                            1 -> SearchScreen(
                                vm,
                                initialCategory = searchCategory,
                                nonce = searchNonce,
                                onOpenRoute = { tab = 2 },
                                onBack = { tab = 0 },
                                onOpenFavorites = { tab = 4; morePage = "favorites" },
                            )
                            2 -> RouteScreen(vm, onNavigate = { tab = 0 })
                            3 -> OfflineScreen(vm)
                            else -> when (currentPage) {
                                null -> SygicMenuScreen(vm, onOpen = { morePage = it }, onClose = { tab = 0 })
                                "favorites" -> FavoritesScreen(vm)
                                "saved" -> SavedRoutesScreen(vm)
                                "updates" -> UpdatesScreen(vm)
                                "stats" -> StatsScreen(vm)
                                "settings" -> SygicSettingsScreen(vm, onBack = { morePage = null }, onOpen = { morePage = it })
                                "report" -> ReportScreen(vm)
                                "offline" -> OfflineScreen(vm, onBack = { morePage = null })
                                "vehicles" -> VehicleProfilesScreen(vm, onBack = { morePage = null })
                                "news" -> NewsScreen(vm, onBack = { morePage = null })
                                "help" -> HelpScreen(vm, onBack = { morePage = null }, onOpen = { morePage = it })
                                "store" -> StoreScreen(vm, onBack = { morePage = null })
                                "nearby" -> NearbyHelpScreen(vm, onBack = { morePage = null }, onOpenRoute = { tab = 2; morePage = null })
                                "fuel" -> FuelLogScreen(vm, onBack = { morePage = null })
                                "smartcam" -> SmartCamScreen(vm, onBack = { morePage = null })
                                "hud" -> HudScreen(vm, onBack = { morePage = null })
                                "cockpit" -> CockpitScreen(vm, onBack = { morePage = null })
                                "photonav" -> PhotoNavScreen(vm, onBack = { morePage = null }, onOpenRoute = { tab = 2; morePage = null })
                                "traffic" -> TrafficInfoScreen(vm, onBack = { morePage = null }, onOpen = { morePage = it })
                                "speedcams" -> SpeedcamInfoScreen(vm, onBack = { morePage = null }, onOpen = { morePage = it })
                                else -> SygicMenuScreen(vm, onOpen = { morePage = it }, onClose = { tab = 0 })
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Main tab labels in all 13 bundled UI languages (Arabic is RTL). */
fun tabLabel(lang: AppLanguage, key: String): String {
    val table: Map<String, Map<String, String>> = mapOf(
        "map" to mapOf("de" to "Karte", "en" to "Map", "ar" to "خريطة", "fr" to "Carte", "es" to "Mapa", "it" to "Mappa", "tr" to "Harita", "nl" to "Kaart", "pl" to "Mapa", "pt" to "Mapa", "ru" to "Карта", "zh" to "地图", "ja" to "地図"),
        "search" to mapOf("de" to "Suche", "en" to "Search", "ar" to "بحث", "fr" to "Recherche", "es" to "Buscar", "it" to "Cerca", "tr" to "Ara", "nl" to "Zoeken", "pl" to "Szukaj", "pt" to "Buscar", "ru" to "Поиск", "zh" to "搜索", "ja" to "検索"),
        "route" to mapOf("de" to "Route", "en" to "Route", "ar" to "مسار", "fr" to "Itinéraire", "es" to "Ruta", "it" to "Percorso", "tr" to "Rota", "nl" to "Route", "pl" to "Trasa", "pt" to "Rota", "ru" to "Маршрут", "zh" to "路线", "ja" to "ルート"),
        "offline" to mapOf("de" to "Offline", "en" to "Offline", "ar" to "دون اتصال", "fr" to "Hors ligne", "es" to "Sin conexión", "it" to "Offline", "tr" to "Çevrimdışı", "nl" to "Offline", "pl" to "Offline", "pt" to "Offline", "ru" to "Офлайн", "zh" to "离线", "ja" to "オフライン"),
        "more" to mapOf("de" to "Mehr", "en" to "More", "ar" to "المزيد", "fr" to "Plus", "es" to "Más", "it" to "Altro", "tr" to "Daha", "nl" to "Meer", "pl" to "Więcej", "pt" to "Mais", "ru" to "Ещё", "zh" to "更多", "ja" to "その他"),
    )
    return table[key]?.get(lang.code) ?: table[key]?.get("en") ?: key
}
