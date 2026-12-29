package dev.midonav.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import dev.midonav.BuildConfig
import dev.midonav.core.locale.AppLanguage
import dev.midonav.core.model.LatLng
import dev.midonav.maps.MapStyles
import dev.midonav.routing.instructions.InstructionLocalizer
import dev.midonav.search.PlaceCategory
import dev.midonav.settings.NavigationProfile
import dev.midonav.updates.UpdateScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------
// Shared Sygic-style building blocks
// ---------------------------------------------------------------------------

internal fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

internal fun formatDistance(meters: Double, unit: String): String =
    if (unit == "imperial") {
        String.format(Locale.getDefault(), "%.1f", meters / 1609.34)
    } else {
        formatKm(meters)
    }

internal fun distanceUnitSuffix(unit: String): String = if (unit == "imperial") "mi" else "km"

@Composable
internal fun SubPageTopBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.size(48.dp))
    }
}

@Composable
private fun SygicCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

private fun vehicleTypeLabel(lang: AppLanguage, mode: String): String = l(
    lang,
    when (mode) {
        "motorcycle" -> "Motorrad"
        "bike" -> "Fahrrad"
        "foot" -> "Zu Fuß"
        "hiking" -> "Wandern"
        "transit" -> "ÖPNV"
        else -> "PKW"
    },
    when (mode) {
        "motorcycle" -> "Motorcycle"
        "bike" -> "Bike"
        "foot" -> "Walking"
        "hiking" -> "Hiking"
        "transit" -> "Transit"
        else -> "Car"
    },
)

private fun vehicleIcon(mode: String): ImageVector = when (mode) {
    "motorcycle" -> Icons.Filled.TwoWheeler
    "bike" -> Icons.AutoMirrored.Filled.DirectionsBike
    "foot" -> Icons.AutoMirrored.Filled.DirectionsWalk
    "hiking" -> Icons.Filled.Hiking
    "transit" -> Icons.Filled.DirectionsBus
    else -> Icons.Filled.DirectionsCar
}

// ---------------------------------------------------------------------------
// Main menu (replaces the old "Mehr" list)
// ---------------------------------------------------------------------------

private data class GridItem(
    val icon: ImageVector,
    val de: String,
    val en: String,
    val page: String?,
    val url: String? = null,
)

@Composable
fun SygicMenuScreen(vm: AppViewModel, onOpen: (String) -> Unit, onClose: () -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val context = LocalContext.current
    val installed by vm.installedRegions.collectAsState()
    val profiles by vm.profiles.collectAsState()
    val activeProfileId by vm.profileManager.activeProfileId.collectAsState(initial = null)
    val activeProfile = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()

    val tiles = listOf(
        GridItem(Icons.Filled.History, "Fahrtenbuch", "Trip book", "stats"),
        GridItem(Icons.Filled.LocalHospital, "Hilfe in der Nähe", "Help nearby", "nearby"),
        GridItem(
            Icons.Filled.Star, "Auf GitHub bewerten", "Rate on GitHub", null,
            url = "https://github.com/snoop791/bynBuild-MidoNav",
        ),
        GridItem(Icons.Filled.LocalGasStation, "Tankprotokoll und Kosten", "Fuel log & costs", "fuel"),
        GridItem(Icons.Filled.PhotoCamera, "SmartCam", "SmartCam", "smartcam"),
        GridItem(Icons.Filled.Visibility, "Head-up-Display", "Head-up display", "hud"),
        GridItem(Icons.Filled.Speed, "Cockpit", "Cockpit", "cockpit"),
        GridItem(Icons.Filled.Image, "Foto-Navigation", "Photo navigation", "photonav"),
        GridItem(Icons.Filled.Luggage, "Reisen", "Trips", "saved"),
    )

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(l(lang, "Profil", "Profile"), style = MaterialTheme.typography.titleLarge)
                Text(
                    l(lang, "Lokales Profil · kein Konto nötig", "Local profile · no account needed"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.size(4.dp))
                Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondary) {
                    Text(
                        l(lang, "OFFLINE · KOSTENLOS", "OFFLINE · FREE"),
                        color = Color(0xFF3A2703),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Icon(Icons.Filled.Close, contentDescription = l(lang, "Schließen", "Close"))
            }
        }

        Spacer(Modifier.size(10.dp))

        SygicMenuRow(
            Icons.Filled.Map,
            l(lang, "Offline-Karten", "Offline maps"),
            if (installed.isEmpty()) {
                l(lang, "Noch keine Karten heruntergeladen", "No maps downloaded yet")
            } else {
                l(lang, "${installed.size} Karte(n) installiert", "${installed.size} map(s) installed")
            },
            badge = if (installed.isNotEmpty()) installed.size.toString() else null,
        ) { onOpen("offline") }

        SygicMenuRow(
            Icons.Filled.DirectionsCar,
            l(lang, "Fahrzeugprofile", "Vehicle profiles"),
            activeProfile?.let { "${it.name} · ${vehicleTypeLabel(lang, it.mode)}" }
                ?: l(lang, "Kein Profil gewählt", "No profile selected"),
            badge = if (profiles.size > 1) profiles.size.toString() else null,
        ) { onOpen("vehicles") }

        SygicMenuRow(Icons.Filled.Settings, l(lang, "Einstellungen", "Settings"), "") { onOpen("settings") }
        SygicMenuRow(Icons.Filled.Email, l(lang, "Neuigkeiten", "What's new"), "") { onOpen("news") }
        SygicMenuRow(
            Icons.Filled.Help,
            l(lang, "Hilfezentrum", "Help center"),
            l(lang, "Wie können wir helfen?", "How can we help?"),
        ) { onOpen("help") }
        SygicMenuRow(
            Icons.Filled.ShoppingCart,
            "MidoNav Store",
            l(lang, "Updates & Karten", "Updates & maps"),
        ) { onOpen("store") }

        Spacer(Modifier.size(22.dp))
        Text(
            l(lang, "Zusatzfunktionen", "More features"),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(10.dp))
        tiles.chunked(3).forEach { rowItems ->
            Row(Modifier.fillMaxWidth()) {
                rowItems.forEach { item ->
                    MenuGridTile(
                        icon = item.icon,
                        label = l(lang, item.de, item.en),
                        modifier = Modifier.weight(1f),
                    ) {
                        if (item.url != null) openUrl(context, item.url) else item.page?.let(onOpen)
                    }
                }
                repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        Spacer(Modifier.size(18.dp))
        SygicMenuRow(
            Icons.Filled.Favorite,
            l(lang, "Favoriten", "Favorites"),
            l(lang, "Gespeicherte Orte auf diesem Gerät", "Places saved on this device"),
        ) { onOpen("favorites") }
        SygicMenuRow(
            Icons.Filled.ReportProblem,
            l(lang, "Problem melden", "Report a problem"),
            l(lang, "Hinweis an OpenStreetMap senden", "Send a note to OpenStreetMap"),
        ) { onOpen("report") }
        Spacer(Modifier.size(24.dp))
    }
}

@Composable
private fun SygicMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badge: String? = null,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(34.dp))
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (badge != null) {
                Box(
                    Modifier.size(26.dp).clip(CircleShape).background(Color(0xFFE5484D)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(badge, color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.width(8.dp))
            }
            Icon(
                Icons.Filled.ChevronRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(28.dp),
            )
        }
    }
}

@Composable
private fun MenuGridTile(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clickable(onClick = onClick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.size(6.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, maxLines = 2)
    }
}

// ---------------------------------------------------------------------------
// Neuigkeiten / Hilfe / Store
// ---------------------------------------------------------------------------

@Composable
fun NewsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val context = LocalContext.current
    val installed by vm.installedRegions.collectAsState()
    val softwareUpdate by vm.softwareUpdate.collectAsState()
    val lastCheck by vm.preferences.lastUpdateCheck.collectAsState(initial = 0L)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        SubPageTopBar(l(lang, "Neuigkeiten", "What's new"), onBack)

        SygicCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(l(lang, "App-Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", "App version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.size(6.dp))
            Text(
                l(
                    lang,
                    "Live-Suche mit Vorschlägen, funktionierendes GPS, Offline-Umgebung mit Suche und Routennetz, Karte mit Beschriftungen — und jetzt das komplette Menü im neuen Design.",
                    "Live search suggestions, working GPS, offline surroundings with search and road network, labelled map — and now the full menu in the new design.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SygicCard {
            Text(l(lang, "Deine Karten", "Your maps"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.size(6.dp))
            if (installed.isEmpty()) {
                Text(
                    l(lang, "Noch keine Offline-Karte heruntergeladen.", "No offline map downloaded yet."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                installed.forEach { region ->
                    Text(
                        "${region.name} · v${region.version} · ${region.dataDate}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        SygicCard {
            Text(l(lang, "Update-Status", "Update status"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.size(6.dp))
            Text(
                if (lastCheck > 0) {
                    "${l(lang, "Letzte Prüfung", "Last check")}: ${DateFormat.getDateTimeInstance().format(Date(lastCheck))}"
                } else {
                    l(lang, "Noch keine Update-Prüfung durchgeführt.", "No update check performed yet.")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (softwareUpdate != null) {
                Spacer(Modifier.size(4.dp))
                Text(
                    l(lang, "Neue Version ${softwareUpdate!!.first} verfügbar!", "New version ${softwareUpdate!!.first} available!"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.size(10.dp))
            Button(
                onClick = {
                    vm.checkForSoftwareUpdateManually()
                    UpdateScheduler.checkNow(context)
                },
                shape = RoundedCornerShape(20.dp),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(l(lang, "Jetzt nach Updates suchen", "Check for updates now"))
            }
        }

        SygicCard {
            Text(l(lang, "Änderungen in 1.1.0", "Changes in 1.1.0"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.size(6.dp))
            Text(
                l(
                    lang,
                    "• Suche mit Live-Vorschlägen (online auch über mobile Daten)\n" +
                        "• GPS startet zuverlässig, Karte lässt sich frei blättern und zoomen\n" +
                        "• Offline-Umgebung inklusive Suche und Routennetz\n" +
                        "• Ziel per langem Tippen auf der Karte setzen\n" +
                        "• Fahrzeugprofile, Tankprotokoll, Cockpit, HUD und Foto-Navigation",
                    "• Search with live suggestions (also on mobile data)\n" +
                        "• GPS starts reliably, map pans and zooms freely\n" +
                        "• Offline surroundings including search and road network\n" +
                        "• Set destination by long-pressing the map\n" +
                        "• Vehicle profiles, fuel log, cockpit, HUD and photo navigation",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(24.dp))
    }
}

private data class Faq(val deQ: String, val enQ: String, val deA: String, val enA: String)

@Composable
fun HelpScreen(vm: AppViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    var expanded by remember { mutableStateOf<Int?>(0) }
    val faqs = listOf(
        Faq(
            "Wie suche ich ein Ziel?", "How do I search for a destination?",
            "Tippe oben auf der Karte auf die Suche oder unten auf „Suche“. Die Vorschläge erscheinen beim Tippen. Mit GPS-Standort wird in deiner Nähe gesucht — für eindeutige Treffer hilft die PLZ, z. B. „Hauptstr 48, 41352“. Alternativ lange auf die Karte drücken, um ein Ziel zu setzen.",
            "Tap the search bar on the map or „Search“ at the bottom. Suggestions appear while typing. With a GPS fix, results are biased near you — adding the postcode (e.g. „Hauptstr 48, 41352“) makes results unambiguous. Or long-press the map to set a destination.",
        ),
        Faq(
            "Wie lade ich eine Offline-Karte?", "How do I download an offline map?",
            "Öffne „Offline-Karten“, wähle eine Region und die Detailstufe (Zoom). Der Download lässt sich abbrechen und später fortsetzen. Für kleine Regionen werden zusätzlich Offline-Suche und Routennetz mitgeladen.",
            "Open „Offline maps“, pick a region and detail level (zoom). Downloads can be paused and resumed later. For smaller regions, offline search and the road network are downloaded as well.",
        ),
        Faq(
            "Die Karte zeigt beim Zoomen nichts mehr?", "The map shows nothing when zooming in?",
            "Das ist behoben: Die Karte nutzt jetzt genau die heruntergeladene Zoomstufe und vergrößert deren Kacheln. Falls du eine sehr alte heruntergeladene Karte hast, lade sie einmal neu herunter.",
            "This is fixed: the map now uses exactly the downloaded zoom level and stretches those tiles. If you have a very old downloaded map, download it once more.",
        ),
        Faq(
            "GPS findet meinen Standort nicht?", "GPS can't find my location?",
            "Erlaube der App den Standort (Einstellungen → Mitteilungen/Standort) und schalte GPS am Gerät ein. Die App registriert GPS bei jeder Rückkehr neu und zeigt im Route-Bildschirm genau, was fehlt — inklusive Knopf zum Erlauben.",
            "Allow location for the app (Settings → Notifications/Location) and turn device GPS on. The app re-registers GPS whenever you return to it and the route screen shows exactly what's missing, including an Allow button.",
        ),
        Faq(
            "Wie startet die Navigation?", "How does navigation start?",
            "Ziel wählen, im Route-Bildschirm „Route berechnen“ tippen, eine Route auswählen und „Navigation starten“ antippen. Die Sprachführung arbeitet offline mit der Android-Text-to-Speech-Stimme.",
            "Pick a destination, tap „Calculate route“ on the route screen, choose a route and tap „Start navigation“. Voice guidance works offline with the Android text-to-speech voice.",
        ),
        Faq(
            "Brauche ich ein Konto?", "Do I need an account?",
            "Nein. MidoNav läuft ohne Konto, ohne Tracking und ohne eigenen Server. Alle Daten bleiben auf diesem Gerät.",
            "No. MidoNav needs no account, no tracking and no server of our own. All data stays on this device.",
        ),
    )

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        SubPageTopBar(l(lang, "Hilfezentrum", "Help center"), onBack)
        Text(
            l(lang, "Wie können wir helfen?", "How can we help?"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(8.dp))
        faqs.forEachIndexed { index, faq ->
            val open = expanded == index
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clickable { expanded = if (open) null else index },
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(l(lang, faq.deQ, faq.enQ), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (open) {
                        Spacer(Modifier.size(8.dp))
                        Text(
                            l(lang, faq.deA, faq.enA),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.size(16.dp))
        SygicCard {
            Text(l(lang, "Problem auf der Karte gefunden?", "Found a problem on the map?"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.size(6.dp))
            Text(
                l(lang, "Sende einen Hinweis an die OpenStreetMap-Freiwilligen — ohne Konto.", "Send a note to the OpenStreetMap volunteers — no account needed."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(10.dp))
            Button(onClick = { onOpen("report") }, shape = RoundedCornerShape(20.dp)) {
                Text(l(lang, "Problem melden", "Report a problem"))
            }
        }
        Spacer(Modifier.size(24.dp))
    }
}

@Composable
fun StoreScreen(vm: AppViewModel, onBack: () -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val context = LocalContext.current
    val installed by vm.installedRegions.collectAsState()
    val softwareUpdate by vm.softwareUpdate.collectAsState()
    val pendingApk by vm.pendingApk.collectAsState()
    val autoSoftware by vm.preferences.autoUpdateSoftware.collectAsState(initial = true)
    val autoMaps by vm.preferences.autoUpdateMaps.collectAsState(initial = true)
    val autoContent by vm.preferences.autoUpdateContent.collectAsState(initial = true)
    val onMobile by vm.preferences.downloadOnMobile.collectAsState(initial = false)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        SubPageTopBar("MidoNav Store", onBack)

        SygicCard {
            Text(l(lang, "App-Updates", "App updates"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.size(6.dp))
            Text(
                l(
                    lang,
                    "Neue Versionen werden über GitHub Releases geprüft. Die Installation läuft immer über den Android-Bestätigungsdialog.",
                    "New versions are checked via GitHub releases. Installation always goes through the Android confirmation dialog.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (softwareUpdate != null) {
                Spacer(Modifier.size(8.dp))
                Text(
                    l(lang, "Neue Version ${softwareUpdate!!.first} verfügbar", "New version ${softwareUpdate!!.first} available"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.size(8.dp))
                Button(onClick = { vm.downloadSoftwareUpdate() }, shape = RoundedCornerShape(20.dp)) {
                    Text(l(lang, "Geprüftes Update laden", "Download verified update"))
                }
            }
            if (pendingApk != null) {
                Spacer(Modifier.size(8.dp))
                Text(
                    l(lang, "Update ${pendingApk!!.second} geladen & geprüft", "Update ${pendingApk!!.second} downloaded & verified"),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.size(8.dp))
                Button(onClick = { vm.installPendingApk() }, shape = RoundedCornerShape(20.dp)) {
                    Text(l(lang, "Update installieren", "Install update"))
                }
            }
            Spacer(Modifier.size(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        vm.checkForSoftwareUpdateManually()
                        UpdateScheduler.checkNow(context)
                    },
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(l(lang, "Jetzt prüfen", "Check now"))
                }
                OutlinedButton(
                    onClick = { openUrl(context, "https://github.com/snoop791/bynBuild-MidoNav/releases") },
                    shape = RoundedCornerShape(20.dp),
                ) { Text(l(lang, "GitHub Releases", "GitHub releases")) }
            }
        }

        SygicCard {
            Text(l(lang, "Deine Karten", "Your maps"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.size(6.dp))
            if (installed.isEmpty()) {
                Text(
                    l(lang, "Noch keine Offline-Karte installiert.", "No offline map installed yet."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                installed.forEach { region ->
                    Text(
                        "${region.name} · v${region.version} · ${formatBytes(region.sizeBytes)}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        SygicCard {
            Text(l(lang, "Automatische Updates", "Automatic updates"), style = MaterialTheme.typography.titleMedium)
            SettingSwitchRow(l(lang, "Software-Updates", "Software updates"), autoSoftware) { vm.preferences.setAutoUpdateSoftware(it) }
            SettingSwitchRow(l(lang, "Karten-Updates", "Map updates"), autoMaps) { vm.preferences.setAutoUpdateMaps(it) }
            SettingSwitchRow(l(lang, "Inhalts-Updates", "Content updates"), autoContent) { vm.preferences.setAutoUpdateContent(it) }
            SettingSwitchRow(l(lang, "Downloads über Mobilfunk erlauben", "Allow downloads on mobile data"), onMobile) { vm.preferences.setDownloadOnMobile(it) }
        }
        Spacer(Modifier.size(24.dp))
    }
}

// ---------------------------------------------------------------------------
// Hilfe in der Nähe
// ---------------------------------------------------------------------------

@Composable
fun NearbyHelpScreen(vm: AppViewModel, onBack: () -> Unit, onOpenRoute: () -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val results by vm.searchResults.collectAsState()
    val location by vm.location.collectAsState()
    val categories = listOf(
        Triple(PlaceCategory.HOSPITAL, Icons.Filled.LocalHospital, l(lang, "Krankenhaus", "Hospital")),
        Triple(PlaceCategory.PHARMACY, Icons.Filled.LocalPharmacy, l(lang, "Apotheke", "Pharmacy")),
        Triple(PlaceCategory.FUEL, Icons.Filled.LocalGasStation, l(lang, "Tankstelle", "Fuel")),
        Triple(PlaceCategory.PARKING, Icons.Filled.LocalParking, l(lang, "Parkplatz", "Parking")),
    )

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        SubPageTopBar(l(lang, "Hilfe in der Nähe", "Help nearby"), onBack)
        if (location == null) {
            Text(
                l(lang, "Warte auf GPS-Position … (GPS aktivieren)", "Waiting for GPS position … (enable GPS)"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(10.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            categories.forEach { (category, icon, label) ->
                Column(
                    Modifier.weight(1f).clickable { vm.searchNearbyCategory(category) }.padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(34.dp))
                    }
                    Spacer(Modifier.size(6.dp))
                    Text(label, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
            }
        }
        Spacer(Modifier.size(14.dp))
        if (results.isEmpty()) {
            Text(
                l(lang, "Wähle oben eine Kategorie — Treffer erscheinen hier.", "Pick a category above — results appear here."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        for (hit in results.take(15)) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clickable {
                    vm.setRouteDestination(hit.place.position, hit.place.fullLabel)
                    onOpenRoute()
                },
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(hit.place.fullLabel, style = MaterialTheme.typography.titleSmall)
                        val meta = listOfNotNull(
                            categoryLabel(lang, hit.place.category),
                            hit.distanceMeters?.let { "${formatKm(it)} km" },
                        ).joinToString(" · ")
                        Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Filled.Navigation, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Spacer(Modifier.size(24.dp))
    }
}

// ---------------------------------------------------------------------------
// Tankprotokoll
// ---------------------------------------------------------------------------

data class FuelEntry(
    val ts: Long,
    val liters: Double,
    val pricePerLiter: Double,
    val odometerKm: Int,
    val station: String,
)

object FuelLogStore {
    private fun prefs(context: Context) = context.getSharedPreferences("midonav_fuel", Context.MODE_PRIVATE)

    fun loadRaw(context: Context): JSONArray =
        runCatching { JSONArray(prefs(context).getString("entries", "[]") ?: "[]") }.getOrDefault(JSONArray())

    fun saveRaw(context: Context, arr: JSONArray) {
        prefs(context).edit().putString("entries", arr.toString()).apply()
    }

    fun load(context: Context): List<FuelEntry> {
        val arr = loadRaw(context)
        val out = mutableListOf<FuelEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                FuelEntry(
                    ts = o.optLong("ts"),
                    liters = o.optDouble("liters"),
                    pricePerLiter = o.optDouble("pricePerLiter"),
                    odometerKm = o.optInt("odometerKm"),
                    station = o.optString("station"),
                ),
            )
        }
        return out
    }

    fun save(context: Context, entries: List<FuelEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject()
                    .put("ts", e.ts).put("liters", e.liters)
                    .put("pricePerLiter", e.pricePerLiter)
                    .put("odometerKm", e.odometerKm).put("station", e.station),
            )
        }
        saveRaw(context, arr)
    }
}

@Composable
fun FuelLogScreen(vm: AppViewModel, onBack: () -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val context = LocalContext.current
    val entries = remember { mutableStateListOf<FuelEntry>().apply { addAll(FuelLogStore.load(context)) } }
    var liters by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var odometer by remember { mutableStateOf("") }
    var station by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    val totalLiters = entries.sumOf { it.liters }
    val totalCost = entries.sumOf { it.liters * it.pricePerLiter }
    val withOdo = entries.filter { it.odometerKm > 0 }.sortedBy { it.odometerKm }
    val consumption = if (withOdo.size >= 2) {
        val dist = (withOdo.last().odometerKm - withOdo.first().odometerKm).toDouble()
        val used = withOdo.drop(1).sumOf { it.liters }
        if (dist > 0) used / dist * 100.0 else 0.0
    } else 0.0

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        SubPageTopBar(l(lang, "Tankprotokoll und Kosten", "Fuel log & costs"), onBack)

        SygicCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(String.format(Locale.getDefault(), "%.1f", totalLiters), style = MaterialTheme.typography.titleLarge)
                    Text(l(lang, "Liter gesamt", "Total liters"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(String.format(Locale.getDefault(), "%.2f €", totalCost), style = MaterialTheme.typography.titleLarge)
                    Text(l(lang, "Kosten gesamt", "Total cost"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (consumption > 0) String.format(Locale.getDefault(), "%.1f", consumption) else "—", style = MaterialTheme.typography.titleLarge)
                    Text(l(lang, "Ø Verbrauch l/100km", "Avg. l/100km"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.size(14.dp))
        Text(l(lang, "Neuen Tankvorgang eintragen", "Add a fuel stop"), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = liters, onValueChange = { liters = it },
                label = { Text(l(lang, "Liter", "Liters")) }, singleLine = true,
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(18.dp),
            )
            OutlinedTextField(
                value = price, onValueChange = { price = it },
                label = { Text(l(lang, "Preis/Liter €", "Price/liter €")) }, singleLine = true,
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(18.dp),
            )
        }
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = odometer, onValueChange = { odometer = it },
                label = { Text(l(lang, "Tachostand km (optional)", "Odometer km (optional)")) }, singleLine = true,
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(18.dp),
            )
            OutlinedTextField(
                value = station, onValueChange = { station = it },
                label = { Text(l(lang, "Tankstelle (optional)", "Station (optional)")) }, singleLine = true,
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(18.dp),
            )
        }
        if (error.isNotBlank()) {
            Spacer(Modifier.size(6.dp))
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.size(10.dp))
        Button(
            onClick = {
                val lValue = liters.replace(',', '.').toDoubleOrNull()
                val pValue = price.replace(',', '.').toDoubleOrNull()
                if (lValue == null || lValue <= 0 || pValue == null || pValue <= 0) {
                    error = l(lang, "Bitte Liter und Preis/Liter korrekt eingeben.", "Please enter liters and price per liter correctly.")
                    return@Button
                }
                error = ""
                val entry = FuelEntry(
                    ts = System.currentTimeMillis(),
                    liters = lValue,
                    pricePerLiter = pValue,
                    odometerKm = odometer.filter { it.isDigit() }.toIntOrNull() ?: 0,
                    station = station.trim(),
                )
                entries.add(0, entry)
                FuelLogStore.save(context, entries)
                liters = ""
                price = ""
                odometer = ""
                station = ""
            },
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(l(lang, "Eintragen", "Add entry")) }

        Spacer(Modifier.size(16.dp))
        if (entries.isEmpty()) {
            Text(
                l(lang, "Noch keine Einträge. Trage deinen ersten Tankvorgang oben ein.", "No entries yet. Add your first fuel stop above."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        entries.forEach { entry ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${String.format(Locale.getDefault(), "%.2f", entry.liters)} l · ${String.format(Locale.getDefault(), "%.2f €", entry.liters * entry.pricePerLiter)}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        val meta = mutableListOf(DateFormat.getDateInstance().format(Date(entry.ts)))
                        if (entry.odometerKm > 0) meta.add("${entry.odometerKm} km")
                        if (entry.station.isNotBlank()) meta.add(entry.station)
                        meta.add(String.format(Locale.getDefault(), "%.3f €/l", entry.pricePerLiter))
                        Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = {
                        entries.remove(entry)
                        FuelLogStore.save(context, entries)
                    }) {
                        Icon(Icons.Filled.Delete, contentDescription = l(lang, "Löschen", "Delete"), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        Spacer(Modifier.size(24.dp))
    }
}

// ---------------------------------------------------------------------------
// HUD & Cockpit
// ---------------------------------------------------------------------------

@Composable
fun HudScreen(vm: AppViewModel, onBack: () -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val context = LocalContext.current
    val location by vm.location.collectAsState()
    val navState by vm.navState.collectAsState()
    val activeRoute by vm.activeRoute.collectAsState()
    val voiceLanguage by vm.preferences.voiceLanguage.collectAsState(initial = AppLanguage.EN)

    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    val speedKmh = ((navState?.currentSpeedMps ?: location?.speedMps ?: 0.0) * 3.6).toInt()
    val instruction = navState?.nextInstruction

    Column(
        Modifier.fillMaxSize().background(Color.Black).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = Color.White)
            }
            Text("HUD", color = Color.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            Spacer(Modifier.size(48.dp))
        }
        Spacer(Modifier.weight(1f))
        Text("$speedKmh", color = Color.White, fontSize = 170.sp, fontWeight = FontWeight.Bold)
        Text("km/h", color = Color(0xFF9AA7BD), style = MaterialTheme.typography.titleLarge)
        navState?.speedLimitKmh?.let { limit ->
            Spacer(Modifier.size(10.dp))
            Surface(shape = CircleShape, color = Color(0xFFE5484D)) {
                Text("$limit", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
            }
        }
        Spacer(Modifier.size(24.dp))
        Text(
            if (instruction != null) {
                InstructionLocalizer.localize(instruction, voiceLanguage, navState?.nextInstructionDistanceMeters)
            } else {
                l(lang, "Keine aktive Navigation", "No active navigation")
            },
            color = Color.White,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(8.dp))
        Text(
            buildString {
                append("${formatKm(navState?.remainingMeters ?: 0.0)} km")
                activeRoute?.let { append(" · ${formatDuration(it.durationSeconds)}") }
            },
            color = Color(0xFF9AA7BD),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.weight(1f))
    }
}

@Composable
fun CockpitScreen(vm: AppViewModel, onBack: () -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val location by vm.location.collectAsState()
    val navState by vm.navState.collectAsState()
    val activeRoute by vm.activeRoute.collectAsState()
    val unit by vm.distanceUnitState.collectAsState()
    val speedKmh = ((navState?.currentSpeedMps ?: location?.speedMps ?: 0.0) * 3.6).toInt()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SubPageTopBar(l(lang, "Cockpit", "Cockpit"), onBack)
        Spacer(Modifier.size(10.dp))
        Box(
            Modifier.size(240.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$speedKmh", fontSize = 84.sp, fontWeight = FontWeight.Bold)
                Text("km/h", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                navState?.speedLimitKmh?.let { limit ->
                    Spacer(Modifier.size(6.dp))
                    Surface(shape = CircleShape, color = Color(0xFFE5484D)) {
                        Text("$limit", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                    }
                }
            }
        }
        Spacer(Modifier.size(18.dp))
        SygicCard {
            SettingsInfoRow(
                l(lang, "Verbleibend", "Remaining"),
                "${formatDistance(navState?.remainingMeters ?: 0.0, unit)} $unit",
            )
            SettingsInfoRow(
                l(lang, "Ankunft", "Arrival"),
                activeRoute?.let { formatEta(it) } ?: "—",
            )
            SettingsInfoRow(
                l(lang, "Straße", "Road"),
                navState?.nextInstruction?.streetName ?: l(lang, "— (keine aktive Navigation)", "— (no active navigation)"),
            )
            SettingsInfoRow(
                l(lang, "Position", "Position"),
                location?.let { formatCoords(it.position) } ?: l(lang, "GPS wird gesucht …", "Waiting for GPS …"),
            )
        }
        Spacer(Modifier.size(24.dp))
    }
}

@Composable
private fun SettingsInfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

// ---------------------------------------------------------------------------
// Foto-Navigation (EXIF-GPS aus einem Foto als Ziel)
// ---------------------------------------------------------------------------

private fun decodeSampledBitmap(context: Context, uri: Uri, maxSize: Int = 1024): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    var sample = 1
    while (options.outWidth / (sample * 2) >= maxSize && options.outHeight / (sample * 2) >= maxSize) sample *= 2
    val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOptions) }
}

@Composable
fun PhotoNavScreen(vm: AppViewModel, onBack: () -> Unit, onOpenRoute: () -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val context = LocalContext.current
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var coords by remember { mutableStateOf<LatLng?>(null) }
    var message by remember { mutableStateOf("") }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val latLong = floatArrayOf(0f, 0f)
            val hasGps = context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getLatLong(latLong)
            } ?: false
            bitmap = decodeSampledBitmap(context, uri)
            if (hasGps) {
                coords = LatLng(latLong[0].toDouble(), latLong[1].toDouble())
                message = l(lang, "GPS-Standort im Foto gefunden.", "GPS location found in the photo.")
            } else {
                coords = null
                message = l(lang, "Dieses Foto enthält keine GPS-Daten. Wähle ein Foto mit Standort (z. B. von deiner Kamera-App aufgenommen).", "This photo contains no GPS data. Pick a photo with a location (e.g. taken with your camera app).")
            }
        }.onFailure {
            message = l(lang, "Foto konnte nicht gelesen werden.", "Could not read the photo.")
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        SubPageTopBar(l(lang, "Foto-Navigation", "Photo navigation"), onBack)
        Text(
            l(lang, "Wähle ein Foto — wenn es GPS-Daten enthält, wird sein Standort dein Ziel.", "Pick a photo — if it contains GPS data, its location becomes your destination."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(14.dp))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant).aspectRatio(1.4f),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Image(bmp.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize())
            } else {
                Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.size(14.dp))
        Button(
            onClick = { launcher.launch("image/*") },
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(l(lang, "Foto auswählen", "Pick a photo"))
        }
        if (message.isNotBlank()) {
            Spacer(Modifier.size(10.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
        coords?.let { point ->
            Spacer(Modifier.size(10.dp))
            Text(formatCoords(point), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.size(10.dp))
            Button(
                onClick = {
                    vm.setRouteDestination(point, l(lang, "Foto-Standort", "Photo location"))
                    onOpenRoute()
                },
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(l(lang, "Route zu diesem Ort", "Route to this place"))
            }
        }
        Spacer(Modifier.size(24.dp))
    }
}

// ---------------------------------------------------------------------------
// Verkehr / Blitzer (ehrliche Info-Seiten mit Live-Werten aus der Navigation)
// ---------------------------------------------------------------------------

@Composable
fun TrafficInfoScreen(vm: AppViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val navState by vm.navState.collectAsState()
    val voiceLanguage by vm.preferences.voiceLanguage.collectAsState(initial = AppLanguage.EN)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        SubPageTopBar(l(lang, "Verkehrsmeldungen", "Traffic"), onBack)
        SygicCard {
            Text(l(lang, "So arbeitet MidoNav im Verkehr", "How MidoNav handles traffic"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.size(6.dp))
            Text(
                l(
                    lang,
                    "MidoNav hat bewusst keinen eigenen Verkehrsserver und erfindet keine Stau-Daten. Stattdessen: Die Routenplanung bietet Alternativen an, und die Navigation berechnet bei Abweichung automatisch neu. Baustellen oder Sperrungen kannst du direkt an OpenStreetMap melden — die Freiwilligen prüfen und übernehmen sie in die Karte.",
                    "MidoNav deliberately runs no traffic server and invents no congestion data. Instead: route planning offers alternatives, and navigation reroutes automatically when you deviate. You can report roadworks or closures straight to OpenStreetMap — volunteers review and add them to the map.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(10.dp))
            Button(onClick = { onOpen("report") }, shape = RoundedCornerShape(20.dp)) {
                Text(l(lang, "Problem melden", "Report a problem"))
            }
        }
        SygicCard {
            Text(l(lang, "Während der Fahrt", "While driving"), style = MaterialTheme.typography.titleMedium)
            SettingsInfoRow(l(lang, "Nächste Anweisung", "Next instruction"), navState?.nextInstruction?.let { InstructionLocalizer.localize(it, voiceLanguage, navState?.nextInstructionDistanceMeters) } ?: "—")
            SettingsInfoRow(l(lang, "Verbleibend", "Remaining"), "${formatKm(navState?.remainingMeters ?: 0.0)} km")
            SettingsInfoRow(l(lang, "Höchstgeschwindigkeit (Straße)", "Speed limit (road)"), navState?.speedLimitKmh?.let { "$it km/h" } ?: "—")
        }
        Spacer(Modifier.size(24.dp))
    }
}

@Composable
fun SpeedcamInfoScreen(vm: AppViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val location by vm.location.collectAsState()
    val navState by vm.navState.collectAsState()
    val speedKmh = ((navState?.currentSpeedMps ?: location?.speedMps ?: 0.0) * 3.6).toInt()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        SubPageTopBar(l(lang, "Blitzer", "Speed cameras"), onBack)
        SygicCard {
            Text(l(lang, "Live aus deiner Fahrt", "Live from your drive"), style = MaterialTheme.typography.titleMedium)
            SettingsInfoRow(l(lang, "Deine Geschwindigkeit", "Your speed"), "$speedKmh km/h")
            SettingsInfoRow(l(lang, "Höchstgeschwindigkeit hier", "Speed limit here"), navState?.speedLimitKmh?.let { "$it km/h" } ?: l(lang, "— (keine Navigationsroute)", "— (no active route)"))
        }
        SygicCard {
            Text(l(lang, "Wichtig", "Important"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.size(6.dp))
            Text(
                l(
                    lang,
                    "MidoNav enthält keine Blitzer-Datenbank und keine Warnungen vor Messstellen — das bleibt bewusst so. Die Anzeige oben zeigt dir jederzeit deine Geschwindigkeit und das Limit der befahrenen Straße aus den Kartendaten.",
                    "MidoNav contains no speed-camera database and no camera warnings — deliberately. The display above always shows your speed and the limit of the road you're on, straight from the map data.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(10.dp))
            Button(onClick = { onOpen("report") }, shape = RoundedCornerShape(20.dp)) {
                Text(l(lang, "Gefahr auf der Karte melden", "Report a hazard on the map"))
            }
        }
        Spacer(Modifier.size(24.dp))
    }
}

// ---------------------------------------------------------------------------
// Fahrzeugprofile
// ---------------------------------------------------------------------------

@Composable
fun VehicleProfilesScreen(vm: AppViewModel, onBack: () -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val profiles by vm.profiles.collectAsState()
    val activeId by vm.profileManager.activeProfileId.collectAsState(initial = null)
    var editingId by remember { mutableStateOf<String?>(null) }

    val editing = editingId?.let { id -> profiles.firstOrNull { it.id == id } }
    if (editingId != null && (editing != null || editingId == "new")) {
        VehicleProfileDetailScreen(
            vm = vm,
            initial = editing ?: NavigationProfile(
                id = "vehicle-${System.currentTimeMillis()}",
                name = l(lang, "Fahrzeug ${profiles.size + 1}", "Vehicle ${profiles.size + 1}"),
                mode = "car",
            ),
            onBack = { editingId = null },
        )
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
            }
            Text(
                l(lang, "Fahrzeugprofile", "Vehicle profiles"),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { editingId = "new" }) {
                Icon(Icons.Filled.Add, contentDescription = l(lang, "Profil hinzufügen", "Add profile"))
            }
        }
        Text(
            l(
                lang,
                "Die Routenberechnung basiert auf den Parametern des gewählten Fahrzeugprofils. Tippen wählt ein Profil aus.",
                "Route calculation uses the parameters of the selected vehicle profile. Tap to select a profile.",
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(10.dp))
        for (profile in profiles) {
            val active = profile.id == activeId || (activeId == null && profile == profiles.firstOrNull())
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clickable { vm.applyProfile(profile) },
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(26.dp).clip(CircleShape)
                            .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (active) Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
                    }
                    Spacer(Modifier.width(14.dp))
                    Icon(vehicleIcon(profile.mode), contentDescription = null, modifier = Modifier.size(38.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(profile.name, style = MaterialTheme.typography.titleMedium)
                        Text(vehicleTypeLabel(lang, profile.mode), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { editingId = profile.id }) {
                        Icon(Icons.Filled.Edit, contentDescription = l(lang, "Bearbeiten", "Edit"))
                    }
                }
            }
        }
        Spacer(Modifier.size(24.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VehicleProfileDetailScreen(vm: AppViewModel, initial: NavigationProfile, onBack: () -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val scope = rememberCoroutineScope()
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var mode by remember(initial.id) { mutableStateOf(initial.mode) }
    var fuel by remember(initial.id) { mutableStateOf(initial.fuelType) }
    var rangeKm by remember(initial.id) { mutableStateOf(initial.rangeKm.takeIf { it > 0 }?.toString() ?: "") }
    var emission by remember(initial.id) { mutableStateOf(initial.emissionClass) }
    var firstReg by remember(initial.id) { mutableStateOf(initial.firstRegistration.takeIf { it > 0 }?.toString() ?: "") }
    var maxSpeed by remember(initial.id) { mutableStateOf(initial.maxSpeedKmh.takeIf { it > 0 }?.toString() ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }

    val modes = listOf("car", "motorcycle", "bike", "foot", "hiking", "transit")
    val fuels = listOf("Benzin", "Diesel", "Elektro", "Hybrid", "Gas")

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
            }
            Text(
                name.ifBlank { l(lang, "Fahrzeugprofil", "Vehicle profile") },
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.size(48.dp))
        }

        Box(
            Modifier.size(150.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(vehicleIcon(mode), contentDescription = null, modifier = Modifier.size(88.dp))
        }
        Spacer(Modifier.size(10.dp))
        Text(vehicleTypeLabel(lang, mode), style = MaterialTheme.typography.titleLarge)
        Text(
            l(lang, "Lege deine Fahrzeugparameter für eine genaue Routenplanung fest.", "Set your vehicle parameters for precise route planning."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
            Spacer(Modifier.size(18.dp))
            Text(l(lang, "Fahrzeugdetails", "Vehicle details"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.size(8.dp))
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text(l(lang, "Profilname", "Profile name")) },
                singleLine = true, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.size(10.dp))
            Text(l(lang, "Fahrzeugart", "Vehicle type"), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.size(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                modes.forEach { m ->
                    FilterChip(
                        selected = mode == m,
                        onClick = { mode = m },
                        label = { Text(vehicleTypeLabel(lang, m)) },
                        leadingIcon = { Icon(vehicleIcon(m), contentDescription = null, modifier = Modifier.size(16.dp)) },
                        shape = RoundedCornerShape(18.dp),
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer),
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
            Text(l(lang, "Kraftstoffart", "Fuel type"), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.size(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                fuels.forEach { f ->
                    FilterChip(
                        selected = fuel == f,
                        onClick = { fuel = f },
                        label = { Text(f) },
                        shape = RoundedCornerShape(18.dp),
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer),
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
            OutlinedTextField(
                value = rangeKm, onValueChange = { rangeKm = it.filter { c -> c.isDigit() } },
                label = { Text(l(lang, "Reichweite bei vollem Tank (km)", "Range on a full tank (km)")) },
                singleLine = true, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.size(18.dp))
            Text(l(lang, "Umweltzonen", "Emission zones"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.size(4.dp))
            Text(
                l(lang, "Schadstoffklasse und Erstzulassung werden mit deinem Profil gespeichert.", "Emission class and first registration are stored with your profile."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(8.dp))
            Text(l(lang, "Schadstoffklasse", "Emission class"), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.size(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf("", "Euro6", "Euro5", "Euro4", "Euro3").forEach { e ->
                    FilterChip(
                        selected = emission == e,
                        onClick = { emission = e },
                        label = { Text(e.ifBlank { l(lang, "Keine Angabe", "Not specified") }) },
                        shape = RoundedCornerShape(18.dp),
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer),
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
            OutlinedTextField(
                value = firstReg, onValueChange = { firstReg = it.filter { c -> c.isDigit() } },
                label = { Text(l(lang, "Erstzulassung (Jahr)", "First registration (year)")) },
                singleLine = true, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.size(18.dp))
            Text(l(lang, "Routenberechnung", "Route calculation"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.size(8.dp))
            OutlinedTextField(
                value = maxSpeed, onValueChange = { maxSpeed = it.filter { c -> c.isDigit() } },
                label = { Text(l(lang, "Höchstgeschwindigkeit (km/h)", "Maximum speed (km/h)")) },
                singleLine = true, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.size(20.dp))
            Button(
                onClick = {
                    val profile = initial.copy(
                        name = name.ifBlank { l(lang, "Fahrzeug", "Vehicle") },
                        mode = mode,
                        fuelType = fuel,
                        rangeKm = rangeKm.toIntOrNull() ?: 0,
                        emissionClass = emission,
                        firstRegistration = firstReg.toIntOrNull() ?: 0,
                        maxSpeedKmh = maxSpeed.toIntOrNull() ?: 0,
                    )
                    scope.launch {
                        vm.profileManager.save(profile)
                        vm.applyProfile(profile)
                    }
                    onBack()
                },
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(l(lang, "Profil speichern und anwenden", "Save & apply profile"), fontWeight = FontWeight.SemiBold) }

            Spacer(Modifier.size(12.dp))
            TextButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(l(lang, "Fahrzeugprofil löschen", "Delete vehicle profile"), color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.size(24.dp))
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(l(lang, "Fahrzeugprofil löschen?", "Delete vehicle profile?")) },
            text = { Text(l(lang, "\"${initial.name}\" wird endgültig entfernt.", "\"${initial.name}\" will be permanently removed.")) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteProfile(initial)
                    confirmDelete = false
                    onBack()
                }) { Text(l(lang, "Löschen", "Delete"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(l(lang, "Abbrechen", "Cancel")) }
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Einstellungen (Sygic-Liste mit Untersseiten)
// ---------------------------------------------------------------------------

private data class SettingsLink(
    val icon: ImageVector,
    val deTitle: String,
    val enTitle: String,
    val deSub: String = "",
    val enSub: String = "",
    val page: String? = null,
    val openPage: String? = null,
)

@Composable
private fun SettingsRowLink(lang: AppLanguage, link: SettingsLink, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(link.icon, contentDescription = null, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(l(lang, link.deTitle, link.enTitle), style = MaterialTheme.typography.titleMedium)
            val sub = l(lang, link.deSub, link.enSub)
            if (sub.isNotBlank()) {
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(26.dp))
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SygicSettingsScreen(vm: AppViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var backupStatus by remember { mutableStateOf("") }

    val voiceLanguage by vm.preferences.voiceLanguage.collectAsState(initial = AppLanguage.EN)
    val nightMode by vm.preferences.nightMode.collectAsState(initial = "auto")
    val distanceUnit by vm.preferences.distanceUnit.collectAsState(initial = "metric")
    val avoidTolls by vm.preferences.avoidTolls.collectAsState(initial = false)
    val avoidHighways by vm.preferences.avoidHighways.collectAsState(initial = false)
    val avoidFerries by vm.preferences.avoidFerries.collectAsState(initial = false)
    val preferredMode by vm.preferences.preferredMode.collectAsState(initial = "car")
    val voiceEnabled by vm.preferences.voiceEnabled.collectAsState(initial = true)
    val voiceVolume by vm.preferences.voiceVolume.collectAsState(initial = 80)
    val onlineSearch by vm.preferences.onlineSearch.collectAsState(initial = true)
    val wrongWay by vm.preferences.wrongWayWarning.collectAsState(initial = false)
    val autoSoftware by vm.preferences.autoUpdateSoftware.collectAsState(initial = true)
    val autoMaps by vm.preferences.autoUpdateMaps.collectAsState(initial = true)
    val autoContent by vm.preferences.autoUpdateContent.collectAsState(initial = true)
    val onMobile by vm.preferences.downloadOnMobile.collectAsState(initial = false)

    val uiPrefs = remember { context.getSharedPreferences("midonav_ui", Context.MODE_PRIVATE) }
    var favBar by remember { mutableStateOf(uiPrefs.getBoolean("fav_bar", true)) }

    var notifTick by remember { mutableStateOf(0) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifTick++ }
    val notifGranted = remember(notifTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val json = vm.buildBackupJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                }
                backupStatus = l(lang, "Sicherung exportiert.", "Backup exported.")
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: ""
                }
                backupStatus = if (text.isNotBlank()) vm.importBackupJson(text) else l(lang, "Datei leer.", "File empty.")
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        when (page) {
            "routing" -> {
                SubPageTopBar(l(lang, "Routenplanung und Navigation", "Routing & navigation"), onBack = { page = null })
                SygicCard {
                    SettingSwitchRow(l(lang, "Mautstraßen vermeiden", "Avoid tolls"), avoidTolls) { vm.preferences.setAvoidTolls(it) }
                    SettingSwitchRow(l(lang, "Autobahnen vermeiden", "Avoid highways"), avoidHighways) { vm.preferences.setAvoidHighways(it) }
                    SettingSwitchRow(l(lang, "Fähren vermeiden", "Avoid ferries"), avoidFerries) { vm.preferences.setAvoidFerries(it) }
                }
                Spacer(Modifier.size(16.dp))
                Text(l(lang, "Standard-Fahrzeug", "Default vehicle"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("car", "motorcycle", "bike", "foot", "hiking", "transit").forEach { m ->
                        FilterChip(
                            selected = preferredMode == m,
                            onClick = { scope.launch { vm.preferences.setPreferredMode(m) } },
                            label = { Text(vehicleTypeLabel(lang, m)) },
                            leadingIcon = { Icon(vehicleIcon(m), contentDescription = null, modifier = Modifier.size(16.dp)) },
                            shape = RoundedCornerShape(18.dp),
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer),
                        )
                    }
                }
                Spacer(Modifier.size(12.dp))
                Text(
                    l(lang, "Fahrzeugprofile mit eigenen Parametern findest du unter „Fahrzeugprofile“ im Hauptmenü.", "Vehicle profiles with their own parameters live under „Vehicle profiles“ in the main menu."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            "voice" -> {
                SubPageTopBar(l(lang, "Sprache und Töne", "Language & voice"), onBack = { page = null })
                Text(l(lang, "App-Sprache", "App language"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    AppLanguage.entries.forEach { entry ->
                        FilterChip(
                            selected = lang == entry,
                            onClick = { scope.launch { vm.preferences.setUiLanguage(entry) } },
                            label = { Text(entry.displayName) },
                            shape = RoundedCornerShape(18.dp),
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer),
                        )
                    }
                }
                Spacer(Modifier.size(16.dp))
                Text(l(lang, "Sprachführung (Stimme)", "Voice guidance language"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    AppLanguage.entries.forEach { entry ->
                        FilterChip(
                            selected = voiceLanguage == entry,
                            onClick = { scope.launch { vm.preferences.setVoiceLanguage(entry) } },
                            label = { Text(entry.displayName) },
                            shape = RoundedCornerShape(18.dp),
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer),
                        )
                    }
                }
                Spacer(Modifier.size(10.dp))
                SygicCard {
                    SettingSwitchRow(l(lang, "Sprachführung aktiv", "Voice guidance on"), voiceEnabled) { vm.preferences.setVoiceEnabled(it) }
                }
                Spacer(Modifier.size(12.dp))
                Text("${l(lang, "Stimm-Lautstärke", "Voice volume")}: $voiceVolume%", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = voiceVolume.toFloat(),
                    onValueChange = { scope.launch { vm.preferences.setVoiceVolume(it.toInt()) } },
                    valueRange = 0f..100f,
                )
            }
            "notifications" -> {
                SubPageTopBar(l(lang, "Mitteilungen", "Notifications"), onBack = { page = null })
                SygicCard {
                    Text(
                        if (notifGranted) {
                            l(lang, "Mitteilungen sind erlaubt — die Navigations-Benachrichtigung läuft darüber.", "Notifications are allowed — navigation uses them for its status notification.")
                        } else {
                            l(lang, "Mitteilungen sind nicht erlaubt. Erlaube sie, damit die Navigations-Benachrichtigung angezeigt wird.", "Notifications are not allowed. Allow them so the navigation status notification can be shown.")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        Spacer(Modifier.size(10.dp))
                        Button(onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }, shape = RoundedCornerShape(20.dp)) {
                            Icon(Icons.Filled.Notifications, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(l(lang, "Mitteilungen erlauben", "Allow notifications"))
                        }
                    }
                }
                Spacer(Modifier.size(14.dp))
                Text(l(lang, "Automatische Updates", "Automatic updates"), style = MaterialTheme.typography.titleMedium)
                SygicCard {
                    SettingSwitchRow(l(lang, "Software-Updates", "Software updates"), autoSoftware) { vm.preferences.setAutoUpdateSoftware(it) }
                    SettingSwitchRow(l(lang, "Karten-Updates", "Map updates"), autoMaps) { vm.preferences.setAutoUpdateMaps(it) }
                    SettingSwitchRow(l(lang, "Inhalts-Updates", "Content updates"), autoContent) { vm.preferences.setAutoUpdateContent(it) }
                    SettingSwitchRow(l(lang, "Downloads über Mobilfunk erlauben", "Allow downloads on mobile data"), onMobile) { vm.preferences.setDownloadOnMobile(it) }
                }
            }
            "display" -> {
                SubPageTopBar(l(lang, "Anzeigen und Einheiten", "Display & units"), onBack = { page = null })
                Text(l(lang, "Tag / Nacht", "Day / night"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "auto" to l(lang, "Automatisch", "Automatic"),
                        "day" to l(lang, "Tag", "Day"),
                        "night" to l(lang, "Nacht", "Night"),
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = nightMode == value,
                            onClick = { scope.launch { vm.preferences.setNightMode(value) } },
                            label = { Text(label) },
                            shape = RoundedCornerShape(18.dp),
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer),
                        )
                    }
                }
                Spacer(Modifier.size(16.dp))
                Text(l(lang, "Einheit", "Unit"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("metric" to l(lang, "Kilometer (km)", "Kilometers (km)"), "imperial" to l(lang, "Meilen (mi)", "Miles (mi)")).forEach { (value, label) ->
                        FilterChip(
                            selected = distanceUnit == value,
                            onClick = { scope.launch { vm.preferences.setDistanceUnit(value) } },
                            label = { Text(label) },
                            shape = RoundedCornerShape(18.dp),
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer),
                        )
                    }
                }
                Spacer(Modifier.size(16.dp))
                SygicCard {
                    SettingSwitchRow(
                        l(lang, "Vor Geisterfahrer warnen", "Warn about wrong-way driving"),
                        wrongWay,
                    ) { vm.preferences.setWrongWayWarning(it) }
                    Spacer(Modifier.size(4.dp))
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(l(lang, "Favoritenleiste auf der Karte zeigen", "Show favorites bar on the map"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = favBar, onCheckedChange = { v ->
                            favBar = v
                            uiPrefs.edit().putBoolean("fav_bar", v).apply()
                        })
                    }
                }
            }
            "backup" -> {
                SubPageTopBar(l(lang, "Sichern und Wiederherstellen", "Backup & restore"), onBack = { page = null })
                Text(
                    l(lang, "Sichere Favoriten, gespeicherte Routen, Fahrzeugprofile und dein Tankprotokoll in einer Datei — oder stelle sie auf einem anderen Gerät wieder her.", "Back up favorites, saved routes, vehicle profiles and your fuel log into one file — or restore them on another device."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(14.dp))
                Button(
                    onClick = { exportLauncher.launch("midonav-sicherung.json") },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(l(lang, "Sicherung exportieren", "Export backup")) }
                Spacer(Modifier.size(10.dp))
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(l(lang, "Sicherung wiederherstellen", "Restore backup")) }
                if (backupStatus.isNotBlank()) {
                    Spacer(Modifier.size(10.dp))
                    Text(backupStatus, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            "advanced" -> {
                SubPageTopBar(l(lang, "Erweiterte Einstellungen", "Advanced settings"), onBack = { page = null })
                SygicCard {
                    SettingSwitchRow(
                        l(lang, "Online-Suche (Vorschläge über Internet)", "Online search (internet suggestions)"),
                        onlineSearch,
                    ) { vm.preferences.setOnlineSearch(it) }
                }
                Spacer(Modifier.size(14.dp))
                Button(
                    onClick = {
                        vm.checkForSoftwareUpdateManually()
                        UpdateScheduler.checkNow(context)
                    },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(l(lang, "Jetzt nach Updates suchen", "Check for updates now"))
                }
                Spacer(Modifier.size(20.dp))
                Text(l(lang, "Datenschutz", "Privacy"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(6.dp))
                Text(
                    l(
                        lang,
                        "Kein Konto, kein Tracking, kein eigener Server. Der Standort wird auf dem Gerät verarbeitet. Meldungen gehen nur raus, wenn du sie absendest.",
                        "No account, no tracking, no server of our own. Location is processed on-device. Reports are only sent when you submit them.",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(10.dp))
                OutlinedButton(onClick = { confirmDelete = true }, shape = RoundedCornerShape(20.dp)) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(8.dp))
                    Text(l(lang, "Alle persönlichen Daten löschen", "Delete all personal data"), color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.size(6.dp))
                Text(
                    l(lang, "Entfernt Favoriten, Suchverlauf, gespeicherte Routen und Statistik. Heruntergeladene Regionen bleiben.", "Removes favorites, search history, saved routes and statistics. Downloaded regions stay."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            "info" -> {
                SubPageTopBar(l(lang, "Informationen", "About"), onBack = { page = null })
                SygicCard {
                    SettingsInfoRow(l(lang, "App", "App"), "MidoNav")
                    SettingsInfoRow(l(lang, "Version", "Version"), "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    SettingsInfoRow(l(lang, "Paket", "Package"), context.packageName)
                }
                SygicCard {
                    Text(l(lang, "Lizenzen & Daten", "Licenses & data"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "Open Source (GPL-3.0).\n" +
                            "MapLibre Native (BSD-2-Clause).\n" +
                            MapStyles.ATTRIBUTION + " (ODbL).\n" +
                            "Tiles: OpenFreeMap · Suche: Photon/Nominatim · Routing: OSRM (OpenStreetMap).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(10.dp))
                    OutlinedButton(
                        onClick = { openUrl(context, "https://github.com/snoop791/bynBuild-MidoNav") },
                        shape = RoundedCornerShape(20.dp),
                    ) { Text(l(lang, "Projekt auf GitHub öffnen", "Open project on GitHub")) }
                }
            }
            else -> {
                SubPageTopBar(l(lang, "Einstellungen", "Settings"), onBack)

                Text(l(lang, "Allgemein", "General"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SettingsRowLink(
                    lang,
                    SettingsLink(Icons.Filled.Navigation, "Routenplanung und Navigation", "Routing & navigation"),
                ) { page = "routing" }
                SettingsRowLink(
                    lang,
                    SettingsLink(Icons.Filled.VolumeUp, "Sprache und Töne", "Language & voice", voiceLanguage.displayName, voiceLanguage.displayName),
                ) { page = "voice" }
                SettingsRowLink(
                    lang,
                    SettingsLink(Icons.Filled.Notifications, "Mitteilungen", "Notifications"),
                ) { page = "notifications" }
                SettingsRowLink(
                    lang,
                    SettingsLink(
                        Icons.Filled.Public, "Anzeigen und Einheiten", "Display & units",
                        "${if (nightMode == "night") l(lang, "Nacht", "Night") else if (nightMode == "day") l(lang, "Tag", "Day") else l(lang, "Automatisch", "Automatic")} · ${if (distanceUnit == "imperial") "mi" else "km"}",
                        "${if (nightMode == "night") "Night" else if (nightMode == "day") "Day" else "Automatic"} · ${if (distanceUnit == "imperial") "mi" else "km"}",
                    ),
                ) { page = "display" }

                Spacer(Modifier.size(18.dp))
                Text(l(lang, "Funktionen", "Features"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SettingsRowLink(lang, SettingsLink(Icons.Filled.Visibility, "SmartCam", "SmartCam")) { onOpen("smartcam") }
                SettingsRowLink(lang, SettingsLink(Icons.Filled.Traffic, "Verkehrsmeldungen", "Traffic")) { onOpen("traffic") }
                SettingsRowLink(lang, SettingsLink(Icons.Filled.Speed, "Cockpit", "Cockpit")) { onOpen("cockpit") }
                SettingsRowLink(
                    lang,
                    SettingsLink(
                        Icons.Filled.PhotoCamera, "Blitzer", "Speed cameras",
                        "Geschwindigkeit & Limit live", "Live speed & limit",
                    ),
                ) { onOpen("speedcams") }
                SettingsRowLink(
                    lang,
                    SettingsLink(
                        Icons.Filled.ReportProblem, "Vor Geisterfahrer warnen", "Wrong-way warning",
                        "Bei aktivierter Warnung", "When warning is enabled",
                    ),
                ) { page = "display" }
                SettingsRowLink(
                    lang,
                    SettingsLink(
                        Icons.Filled.Favorite, "Favoritenleiste", "Favorites bar",
                        "Favoriten auf der Karte anzeigen", "Show favorites on the map",
                    ),
                ) { page = "display" }

                Spacer(Modifier.size(18.dp))
                Text(l(lang, "Weitere", "More"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SettingsRowLink(
                    lang,
                    SettingsLink(Icons.Filled.Upload, "Sichern und Wiederherstellen", "Backup & restore"),
                ) { page = "backup" }
                SettingsRowLink(
                    lang,
                    SettingsLink(Icons.Filled.Tune, "Erweiterte Einstellungen", "Advanced settings"),
                ) { page = "advanced" }
                SettingsRowLink(
                    lang,
                    SettingsLink(Icons.Filled.Info, "Informationen", "About"),
                ) { page = "info" }

                Spacer(Modifier.size(20.dp))
                Button(
                    onClick = { confirmReset = true },
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(l(lang, "Standardwerte wiederherstellen", "Restore defaults"), fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.size(24.dp))
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(l(lang, "Standardwerte wiederherstellen?", "Restore defaults?")) },
            text = { Text(l(lang, "Alle Einstellungen werden auf ihre Standardwerte zurückgesetzt. Deine Karten, Favoriten und Routen bleiben erhalten.", "All settings return to their defaults. Your maps, favorites and routes stay untouched.")) },
            confirmButton = {
                TextButton(onClick = {
                    vm.resetDefaults()
                    confirmReset = false
                    page = null
                }) { Text(l(lang, "Zurücksetzen", "Reset")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text(l(lang, "Abbrechen", "Cancel")) }
            },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(l(lang, "Persönliche Daten löschen?", "Delete personal data?")) },
            text = {
                Text(l(
                    lang,
                    "Favoriten, Suchverlauf, gespeicherte Routen und Statistik werden endgültig gelöscht.",
                    "Favorites, history, saved routes and statistics will be permanently deleted.",
                ))
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deletePersonalData()
                    confirmDelete = false
                }) { Text(l(lang, "Löschen", "Delete"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(l(lang, "Abbrechen", "Cancel")) }
            },
        )
    }
}
