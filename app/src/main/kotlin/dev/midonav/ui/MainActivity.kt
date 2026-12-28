package dev.midonav.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import dev.midonav.core.locale.AppLanguage
import kotlinx.coroutines.flow.collectLatest

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { /* result only affects whether fixes arrive; UI degrades gracefully */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestRuntimePermissions()
        setContent {
            AppRoot(viewModel)
        }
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

/** Premium palette: deep navy + violet accent (spec section 21). */
private val LightScheme = lightColorScheme(
    primary = Color(0xFF6D5DF6),
    onPrimary = Color.White,
    secondary = Color(0xFF3E63C8),
    background = Color(0xFFF4F6FB),
    onBackground = Color(0xFF0B1D3A),
    surface = Color.White,
    onSurface = Color(0xFF0B1D3A),
    surfaceVariant = Color(0xFFE7EBF4),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF9D8CFF),
    onPrimary = Color(0xFF17102E),
    secondary = Color(0xFF8FB4FF),
    background = Color(0xFF0B1220),
    onBackground = Color(0xFFEAF0FF),
    surface = Color(0xFF141E33),
    onSurface = Color(0xFFEAF0FF),
    surfaceVariant = Color(0xFF1F2C47),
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
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsState()

    LaunchedEffect(message) {
        val msg = message ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        vm.consumeMessage()
    }

    val direction = if (uiLanguage.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides direction) {
        MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    NavigationBar {
                        val tabs = listOf(
                            Triple(0, { Icons.Filled.Map }, tabLabel(uiLanguage, "map")),
                            Triple(1, { Icons.Filled.Search }, tabLabel(uiLanguage, "search")),
                            Triple(2, { Icons.Filled.Directions }, tabLabel(uiLanguage, "route")),
                            Triple(3, { Icons.Filled.Download }, tabLabel(uiLanguage, "offline")),
                            Triple(4, { Icons.Filled.MoreHoriz }, tabLabel(uiLanguage, "more")),
                        )
                        for ((index, icon, label) in tabs) {
                            NavigationBarItem(
                                selected = tab == index && (index != 4 || morePage != null),
                                onClick = {
                                    tab = index
                                    if (index != 4) morePage = null
                                },
                                icon = { Icon(icon(), contentDescription = label) },
                                label = { Text(label) },
                            )
                        }
                    }
                },
            ) { padding ->
                androidx.compose.foundation.layout.Box(Modifier.padding(padding)) {
                    when (tab) {
                        0 -> MapScreen(vm)
                        1 -> SearchScreen(vm)
                        2 -> RouteScreen(vm, onNavigate = { tab = 0 })
                        3 -> OfflineScreen(vm)
                        else -> when (morePage) {
                            null -> MoreScreen(
                                uiLanguage,
                                onOpen = { morePage = it },
                            )
                            "favorites" -> FavoritesScreen(vm)
                            "saved" -> SavedRoutesScreen(vm)
                            "updates" -> UpdatesScreen(vm)
                            "stats" -> StatsScreen(vm)
                            "settings" -> SettingsScreen(vm)
                            "report" -> ReportScreen(vm)
                            else -> MoreScreen(uiLanguage, onOpen = { morePage = it })
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        vm.navState.collectLatest { /* presence drives the map HUD via its own collection */ }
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
