# MASTERPROMPT — MidoNav

> **Zweck dieser Datei:** Vollständige Arbeitsanweisung für jede KI / jeden
> Entwickler, der an MidoNav weiterarbeitet. Sie beschreibt das Projekt, den
> aktuellen Funktionsstand, die Architektur, das Design und die offenen
> Aufgaben. **Vor jeder Änderung diese Datei lesen.**

---

## 1. Rolle & Mission

Du bist Senior-Android-Entwickler für **MidoNav** — eine **serverlose,
offline-first Navigations-App** (kein eigenes Backend, kein Konto, kein
Tracking). Ziel:Eine App, die in der Praxis so zuverlässig funktioniert wie
die etablierten Profi-Apps (Sygic/Google Maps/Organic Maps), aber
vollständig mit freien Open-Source-Bausteinen und weltweit ohne Server
auskommt.

**Eiserne Regeln**

1. Jede Funktion muss **echt funktionieren** — keine Demo-, Platzhalter- oder
   leeren Seiten. Was ins Menü kommt, braucht eine funktionierende
   Destination dahinter.
2. **Nichts erfinden:** Keine Fake-Daten (keine simulierten Staus, keine
   erfundenen Blitzer, keine Demo-Kacheln). Wenn eine Datenquelle fehlt,
   wird das in der App ehrlich erklärt und der Nutzer bekommt eine echte
   Alternative (z. B. Problem an OpenStreetMap melden).
3. Offline ist ein Kernversprechen: Nach einem Karten-Download muss Suche
   (und wo sinnvoll Routing) **ohne Internet** funktionieren.
4. Keine Google-Play-Services-Abhängigkeit (GPS über `LocationManager`,
   Karten über MapLibre, Sprache über Android-TTS).
5. Datenschutz: Standort bleibt auf dem Gerät, keine Analytics, keine
   Accounts. Persönliche Daten per Ein-Tap löschbar.

---

## 2. Projektüberblick

| | |
|---|---|
| Name | MidoNav (v1.1.0, versionCode 2) |
| Paket | `dev.midonav` |
| Plattform | Android, minSdk 24, target/compileSdk 35 |
| Sprache | Kotlin 2.0.21, Jetpack Compose (Material 3) |
| Karten-Rendering | MapLibre Native 11.8.0 (Vektor-Kacheln, OpenMapTiles-Schema) |
| Build | Gradle 8.9 Wrapper, AGP 8.7.3, JDK 17, Version-Catalog |
| Repo | https://github.com/snoop791/bynBuild-MidoNav (Branch `main`, GitHub Actions baut APKs bei jedem Push) |
| Lizenz | GPL-3.0; Karten © OpenStreetMap-Mitwirkende (ODbL) |

### Modulstruktur (`settings.gradle.kts`)

```
app/          Compose-UI (alle Screens), AppViewModel, OSRM-Client
core/         Geo-Mathe, Sicherheit (SHA-256), Downloads, Preferences (DataStore),
              Connectivity, Sprachen (13 UI-Sprachen inkl. Arabisch/RTL)
maps/         MapLibre-Styles (Tag/Nacht, Online-Liberty + Offline-Pack-Style)
routing/      A*-Router, VehicleProfile/RoadClass, CompactGraphFormat (JSON),
              Manöver-Anweisungen in 13 Sprachen, NearestNodeIndex
search/       Place-Modell, OfflinePlaceIndex (Token-Prefix, diakritik-gefaltet),
              SearchService, Photon-Client, Nominatim-Client
navigation/   GPS-Provider, NavigationEngine (Fortschritt, Off-Route, Ankunft),
              Foreground-Service, GPX-Export/-Import
offline/      RegionCatalog + RegionManager (Kachel-Download → .mbtiles,
              Overpass-Daten, PBF-Auswertung, MVT-Ortsindex), TileMath,
              OsmPbfParser, MvtParser, OSM-Notes-Reporter
storage/      Room-DB: Favoriten, Suchverlauf, gespeicherte Routen, Fahrten, Regionen
voice/        Offline-TTS-Sprachführung (13 Sprachen, Distanzansagen, Kreisverkehr)
settings/     Lokale Profile (ProfileManager, JSON im DataStore)
updates/      UpdateChecker (GitHub Releases), WorkManager-Jobs (Software/Karte/Inhalt)
documentation/ BUILD, ARCHITECTURE, PIPELINE, DATA_SOURCES, PRIVACY_SECURITY, TESTING
tools/        Desktop-Importer OSM → Region-Pack (Python)
.github/      CI: Unit-Tests + Debug/Release-APK als Artefakte
```

---

## 3. Funktionskatalog (Ist-Stand)

### Karte
- Live-MapLibre-Karte, Online-Basisstil (OpenFreeMap „liberty“) oder
  heruntergeladene Offline-Region (.mbtiles), Tag/Nacht automatisch oder fest.
- **Kamera-Verhalten:** GPS-Follow nur auf Wunsch/bei aktiver Navigation.
  Manuelle Gesten (Schwenken/Zoomen/Rotieren/Neigen) werden nie von GPS-Fixes
  überschrieben; der GPS-Knopf zentriert neu. (Früherer Bug: Kamera wurde bei
  jedem Fix zurückgesetzt — behoben.)
- Routenlinie (blau mit weißem Casing), Start-/Zielmarker, blauer
  Standort-Punkt, **Ziel per langem Tippen** auf die Karte setzen (roter
  Punkt), navigations-HUD-Karte mit Manöver, Reststrecke und Limit.
- Karten-Knöpfe: Menü (☰ oben rechts), Ebenen (Tag/Nacht), Kompass,
  Zoom +/−, 3D-Neigung.

### Suche (Suche-Tab + Route-Tab + Kategorie-Chips auf der Karte)
- **Live-Vorschläge beim Tippen** (debounced, ab 2 Zeichen), plus
  Tastatur-Suchen-Aktion und **Spracherkennung** (Mikrofon).
- Quellen, in dieser Reihenfolge: **Offline-Index** der heruntergeladenen
  Region → **Photon** (Komoot) → **Nominatim** (OSM) als Fallback, weil Photon
  aus manchen Netzen gar nicht erreichbar ist. Standort-Bias: Nominatim wird
  zuerst in einer Box um den Nutzer gesucht (`viewbox`+`bounded`), dann
  global. Online-Suche funktioniert auf **jeder** Verbindung (nicht nur WLAN);
  die WLAN-Regel gilt nur für große Downloads.
- Treffer zeigen vollständige Adresse (Name + Straße/Hausnummer/PLZ/Ort —
  wichtig, weil Photon/NominatimName oft nur die Straße ist), Entfernung und
  Quelle (online/offline).Antippen setzt das Ziel (Label inkl. Hausnummer).
- Zuletzt Gesuchte (History) + Löschen; Kategorie-Schnellsuche (Tanken,
  Parken, Laden, Essen, Krankenhaus, Apotheke, Hotel, Bahnhof, Shop …);
  Favorit-Stern am Treffer.
- **Zuhause/Arbeit:** In der Suche über „Heimatadresse festlegen“ bzw.
  „Firmenadresse festlegen“ einen Treffer speichern → danach 1-Tippen-Route
  ab Karte („Nach Hause“/„Zur Arbeit“, Langdrucken = löschen).

### Offline-Karten (der Kern)
- Katalog: deutsche Bundesländer + Länder Europas, „Aktuelle Umgebung“ als
  Schnellstart. Auswahl pro Region: Detailstufe (Zoom).
- Download der **Vektorkacheln** vom OpenFreeMap-Planet-Tileset, direkt auf
  dem Gerät zu einer `.mbtiles` assembliert (TMS-Zeilen!, SHA-256, atomare
  Aktivierung mit Rollback, abbrechbar/wiederaufnehmbar).
- **Ortsdaten für die Offline-Suche werden immer mitgeliefert**, je nach
  Regionsgröße:
  1. **Klein/mittel (≤ ~2.000 km², z. B. Umgebung, Berlin, Hamburg):**
     Overpass-API liefert Adressen/POIs (`places.json`) **und** das
     Routennetz (`graph.json` im CompactGraphFormat).
  2. **Groß (z. B. NRW, Frankreich):** Die Geofabrik-PBF-Datei der Region
     (`sourcePbfUrl` im Katalog) wird gestreamt und mit `OsmPbfParser`
     ausgewertet → `places.json` (bis 150.000 Orte).
  3. **Fallback für jede Region:** `MvtParser` liest Orte direkt aus den
     heruntergeladenen Kacheln (POI-, Orts-, Straßen- und Kreuzungsnamen) —
     funktioniert auch nachträglich für schon heruntergeladene Karten,
     lazy beim ersten Offline-Suchlauf gebaut und als `places.json` gecacht.
- Karten-Style für Offline-Packs: `maxzoom` der Quelle = heruntergeladene
  Stufe (sonst wird die Karte beim Reinzoomen leer!), Beschriftungen über
  OpenFreeMap-Glyphs (Orts- und Straßennamen).
- Anzeige: installierte Regionen, Kachelzahl, geschätzte Größe, Speicher
  belegt/frei (feste Leiste unten), Löschen mit Rückfrage.

### Routenplanung
- Start = GPS-Standort (mit klaren Zuständen: keine Freigabe → Knopf
  „Erlauben“, GPS aus → Knopf in die Einstellungen, Suche läuft).
  **Der „Route berechnen“-Knopf ist fest am unteren Rand immer sichtbar**
  und erklärt, was noch fehlt (inkl. Ladezustand).
- Fahrzeuge: Auto, Motorrad, Fahrrad, Zu Fuß, Wandern, ÖPNV (wird als
  Standard gespeichert). Routenart: Schnellste/Kürzeste/Sparsam.
  Schalter: Maut/Autobahn/Fähren vermeiden, EV-Ladestopp einfügen.
- Zwischenstopps: Ziel als Zwischenstopp übernehmen (danach neues Ziel
  suchen), Zwischenstopps einzeln löschen.
- Berechnung: Offline-A* aus dem Region-Graph (bevorzugt, mit Alternativen)
  oder Online-OSRM (mit denselben Vermeidungs-Schaltern als `exclude=` und
  Routen-Alternativen). Anzeige: Dauer, Strecke, ETA, Straßen der ersten
  Anweisungen. Route speichern (Name, Modus, Wegpunkte).
- Automatische Neuberechnung bei Abweichung von der Route (mit
  Meta-Ratenlimit), online wie offline.

### Navigation
- Foreground-Service (läuft mit Bildschirm aus), Fortschritts-Projektion,
  Off-Route-Erkennung mit Hysterese, Ankunftserkennung, Geschwindigkeits-
  Limit aus der aktuellen Kante, verbleibende Strecke/Zeit.
- Sprachführung offline (Android-TTS, 13 Sprachen inkl. Arabisch, auch
  Kreisverkehr-Ansagen), Lautstärke einstellbar, ein-/ausschaltbar.
- **Falschfahrer-Warnung** (optional, einstellbar): vergleicht GPS-Kurs mit
  der Routenrichtung und warnt bei >140° Abweichung.
- Cockpit- und HUD-Bildschirme (siehe Menü unten).

### Menü „Mehr“ (Profil-Seite, Sygic-Stil)
Profil-Kopf (lokales Profil, kein Konto), Zeilen mit Icon, Titel, Untertitel,
Badge und Chevron:
- **Offline-Karten** → Offline-Manager (siehe oben).
- **Fahrzeugprofile** → Liste (Radio-Auswahl = aktiv), „+“ neu, Detailseite
  mit Profilname, Fahrzeugart, Kraftstoffart, Reichweite, Schadstoffklasse,
  Erstzulassung, Höchstgeschwindigkeit; Speichern wendet das Profil an
  (Modus/Vermeidungen/Stimme …), Löschen mit Rückfrage.
- **Einstellungen** → Sygic-Listen mit Unterseiten:
  *Allgemein:* Routenplanung & Navigation (Vermeidungen, Standardfahrzeug),
  Sprache und Töne (App- + Stimmsprache, Stimme an/aus, Lautstärke),
  Mitteilungen (Berechtigungsstatus + Anfragen, Auto-Updates),
  Anzeigen und Einheiten (Tag/Nacht, km/mi, Falschfahrer-Schalter,
  Favoritenleiste auf Karte an/aus).
  *Funktionen:* SmartCam, Verkehrsmeldungen, Cockpit, Blitzer,
  Geisterfahrer, Favoritenleiste.
  *Weitere:* Sichern & Wiederherstellen, Erweiterte Einstellungen
  (Online-Suche, Update-Check, persönliche Daten löschen),
  Informationen (Version, Lizenzen, GitHub-Link).
  Unten: „Standardwerte wiederherstellen“ (mit Rückfrage).
- **Neuigkeiten** → App-Version, installierte Karten mit Version/Datum,
  Update-Status + „Jetzt prüfen“, Änderungsliste.
- **Hilfezentrum** → FAQ (aufklappbar) + Problem an OSM melden.
- **MidoNav Store** → echte Update-Seite: gefundene Version laden/prüfen,
  installieren (immer über Android-Installer), GitHub-Releases öffnen,
  Karten-Übersicht, Auto-Update-Schalter.
- Zeilen zusätzlich: Favoriten, Problem melden (OSM-Note, ohne Konto).
- **Zusatzfunktionen (Kachel-Raster 3-spaltig):**
  - *Fahrtenbuch* → Trip-Statistik (Fahrten, Distanz, Zeit, Liste, löschen).
  - *Hilfe in der Nähe* → Krankenhaus/Apotheke/Tankstelle/Parkplatz in der
    Nähe suchen, Treffer → Route.
  - *Auf GitHub bewerten* → öffnet das GitHub-Repo im Browser.
  - *Tankprotokoll und Kosten* → Einträge (Liter, Preis/Liter, optional
    Tachostand + Tankstelle), Summen, Ø-Verbrauch, löschen. Lokal gespeichert.
  - *SmartCam* → echte Kamera2-Vorschau + Foto-Knopf (speichert JPEG ins
    Geräte-Pictures-Verzeichnis der App), Berechtigungs-Flow.
  - *Head-up-Display* → Schwarzbildschirm: Riesentempo, Limit-Badge,
    nächste Anweisung groß, Bildschirm bleibt an.
  - *Cockpit* → großer Tacho, Limit, Reststrecke (km/mi), Ankunft, Straße,
    Position.
  - *Foto-Navigation* → Foto wählen, GPS aus EXIF lesen, „Route zu diesem
    Ort“; ehrliche Meldung, wenn das Foto keine GPS-Daten hat.
  - *Reisen* → gespeicherte Routen.
- **Sichern/Wiederherstellen:** Ein JSON-Export (Datei-Auswahl des Systems)
  mit Favoriten, gespeicherten Routen, Fahrzeugprofilen und Tankprotokoll;
  Import stellt alles wieder her (mit Ergebnis-Meldung).

### Sonstiges
- **Updates:** Tägliche WorkManager-Prüfung (WLAN bevorzugt), GitHub-Releases
  als Quelle, SHA-256-verifizierte APKs, Installation nur über den
  System-Installer. URLs zeigen auf `snoop791/bynBuild-MidoNav`.
- **OSM-Problemmeldungen:** Notiz an OpenStreetMap (ohne Konto) mit
  Standort + Beschreibung (mind. 10 Zeichen).
- **GPX-Import/Export** im Navigation-Modul vorhanden.
- **Mehrere Sprachen:** UI in 13 Sprachen (DE/EN vollständig, übrige für
  Kerntexte), Arabisch mit RTL-Layout; Navigations-Anweisungen in 13 Sprachen.

---

## 4. Design-System (Sygic-inspiriert, „dunkel & aufgeräumt“)

**Gestaltungsprinzip:** Dunkle, ruhige Flächen, große Karten mit
16–24 dp Radius, weiße Material-Symbole, **blaue Primärfarbe** für Aktionen,
graue Untertitel, kein Schnickschnack. Vorbild sind die Referenz-Screenshots
(Profil-Menü, Fahrzeugprofile, Offline-Karten, Einstellungen, Karte, Suche).

### Farben
| Rolle | Dunkelmodus (Standard) | Hellmodus |
|---|---|---|
| `primary` (Aktionen, aktive Zustände, Routenlinie) | `#3FA9F5` | `#0B84E0` |
| `onPrimary` | Weiß | Weiß |
| `primaryContainer` (Ausgewählt-Chips, Info-Karten) | `#15476B` | `#D6EEFF` |
| `background` | `#0A0F1A` | `#F2F5F9` |
| `surface` (Karten auf dunklem Grund) | `#161E2E` | Weiß |
| `surfaceVariant` (Menü-Karten, Kacheln) | `#232D42` | `#E3EAF3` |
| `onSurface` (Haupttext) | `#F2F5FA` | `#0D1B2E` |
| `onSurfaceVariant` (Untertitel) | `#9AA7BD` | `#4A5A70` |
| `outline` (Trennlinien) | `#33415C` | `#C3CEDD` |
| Akzent Amber (Badges wie „OFFLINE · KOSTENLOS“) | `#F2A93B` | `#F2A93B` |
| Fehler/Recording-Badge | `#E5484D` / `#FF8A80` | `#D64545` |

Definition: `ui/MainActivity.kt` (`DarkScheme`/`LightScheme`). Geändert wird
nur dort — Screens nutzen `MaterialTheme.colorScheme`, keine Hardcode-Farben
(ausser HUD-Schwarz und Badge-Rot).

### Formen & Abstände
- Karten: Radius **18–24 dp**, randlos/flach (kaum Elevation) auf
  `surfaceVariant` (Menüs/Kacheln) oder `surface` (Inhaltskarten).
- Buttons: Pill-Form (28 dp) für Hauptaktionen; runde Icon-Buttons (52 dp)
  für Suche/Los. Schalter = Material3-`Switch`.
- Seitenränder: **16–18 dp**, Kartenabstand 10 dp, Abschnittsüberschriften
  klein in `onSurfaceVariant`.
- Unterseiten: Kopfzeile mit Zurück-Pfeil links, Titel zentriert
  (`titleLarge`), optional Aktion rechts.
- Menü-Zeilen (`SygicMenuRow`): 34-dp-Icon links weiß, Titel
  `titleMedium`, Untertitel `bodyMedium` grau, optional rotes Zähler-Badge,
  Chevron rechts.
- Kachel-Raster (`MenuGridTile`): quadratische Kachel (Radius 22 dp) mit
  40-dp-Icon, Label darunter zentriert, max. 2 Zeilen.
- Listen in Einstellungen: flache Zeilen mit Icon (28 dp), Titel, grauem
  Untertitel, Chevron und Hairline-Trenner (`outline` 40 % Alpha).
- Bottom-Navigation: 5 Tabs (Karte, Suche, Route, Offline, Mehr) mit
  Pill-Indikator in `primaryContainer`.
- Sticky-Aktionsleisten (Route berechnen, Speicherplatz) sitzen als
  `Surface` mit Elevation 8 dp **außerhalb** des Scroll-Bereichs, immer
  sichtbar — mit kontextgenauer Begründung, wenn die Aktion blockiert ist
  (Berechtigung/GPS/Ziel fehlen) statt nur deaktiviert zu sein.

### Typografie
Material3-Skala, selbst definiert in `MainActivity.kt`: `headlineMedium`
28 sp Bold (Seitentitel), `titleLarge` 20 sp SemiBold (Kopfzeilen),
`titleMedium` 16 sp SemiBold (Zeilen/Karten), `bodyLarge/Medium` 16/14 sp,
`labelLarge` 14 sp SemiBold (Buttons/Chips). Zahlen im Cockpit/HUD extra
groß (84–170 sp, Bold).

### Ikonografie
Material Icons **Filled** (erweitert), einfarbig, keine eigenen Drawables.
Fahrzeug-Symbole: Auto/Motorrad/Fahrrad (AutoMirrored für RTL),
Zu Fuß, Wandern (Hiking), Bus. Kategorie-Symbole konsistent über Suche,
Karten-Chips und Hilfe in der Nähe.

### Karte (visuell)
Elastic-Dark: Hintergrund `#0A0F1A`, Straßen gestaffelt nach Klasse
(Autobahn amber/orange), Wasser/Grünflächen gedeckt, Orts- und
Straßenschilder aus den Kacheln (`name:latin`). Routenlinie blau
(`#1E96FC`) mit weißem Casing, Ziel rot, Standort blau. Manöver-Karte unten
dunkel (`#101E33`) wie in Profi-Apps.

---

## 5. Externe Dienste & Datenquellen (niemals erfinden)

| Zweck | Dienst | Hinweis |
|---|---|---|
| Online-Kartenstil + Kacheln | OpenFreeMap `tiles.openfreemap.org` (planet, liberty) | keyless; Tileset-Version steht im TileJSON — nie hartkodieren |
| Online-Geocoding 1 | Photon `photon.komoot.io` | kann aus manchen Netzen unerreichbar sein → Fallback nötig |
| Online-Geocoding 2 | Nominatim `nominatim.openstreetmap.org` | Policy: User-Agent gesetzt, sparsam nutzen, `viewbox`+`bounded` für Lokalsuche |
| Online-Routing | OSRM `router.project-osrm.org` (Auto), `routing.openstreetmap.de/routed-{bike,foot}` | Demo-Endpunkte: als Fallback ok, Fehler abfangen, `exclude=motorway,toll,ferry` für Vermeidungen |
| Places/Graph klein | Overpass `overpass-api.de` | Nur ≤ ~2.000 km², Timeout 150–180 s, Fehler dürfen Download nie brechen |
| Places groß | Geofabrik-PBF (`sourcePbfUrl` je Katalog-Eintrag) | Streaming-Parse, keine Zwischendatei |
| Software-Updates | GitHub Releases `snoop791/bynBuild-MidoNav` | SHA-256 aus Release-Asset `digest`, wenn vorhanden; Installer nie umgehen |
| Karten-Packs (optional) | GitHub Releases desselben Repos (`/download/<version>/<datei>`, Katalog-JSON) | Publisher-Packs mit `graph.json`+`places.json`+Signatur möglich |

---

## 6. Offene Aufgaben / Roadmap (priorisiert)

**P0 — vor dem nächsten Release prüfen**
1. **On-Device-Abnahme** (siehe Checkliste §8): GPS nach Erlaubnis,
   Karte blättern/zoomen in allen Stufen, Suche online **und** offline
   (NRW + Umgebung), Routing online/offline, Navigation mit Stimme,
   Kamera/EXIF-Foto, Backup-Roundtrip.
2. Erstes **GitHub-Release** mit APK veröffentlichen (Workflow-Artefakte
   sind keine Releases — der In-App-Updater braucht ein echtes Release).
3. Echten **Release-Keystore** einrichten (`keystore.properties`, nie
   committen) und in CI per Secret bereitstellen; aktuell signiert der
   Release-Build mit dem Debug-Schlüssel (Fallback im Build-Skript).

**P1 — Offline-Tiefe**
4. Graph für große Regionen aus PBF (heute: nur Umgebung/klein via Overpass,
   groß = Routing online). Speicher-/RAM-Budget beachten
   (Kanten-Cap, gestreamtes Parsen).
5. Publisher-Pipeline: automatisiert Region-Packs (`graph.json`,
   `places.json`, `.mbtiles`, `meta.json` mit SHA-256/Signatur) bauen und
   als Release-Assets veröffentlichen; `documentation/PIPELINE.md` folgen.
6. Places-Cap für Großregionen (150.000) ggf. staffeln (erst POIs/Adressen
   mit Hausnummer, dann Rest) und Index-Speicher im Auge behalten.

**P2 — Komfort & Feinschliff**
7. Design-Feinschliff nach denselben Tokens weiterführen (Abstände,
   Kachel-Labels einzeilig, Kontrast im Hellmodus gegenprüfen).
8. Verkehr/Live-Lage: nur einbauen, wenn eine echte, erlaubte Datenquelle
   gefunden ist — keine Demo-Daten.
9. Versionsnummern an **einer** Quelle pflegen (heute drei Stellen:
   `gradle/libs.versions.toml` `appVersion`, `app/build.gradle.kts`,
   `gradle.properties` — beim Bump alle drei aktualisieren).

---

## 7. Entwicklungsregeln & Befehle

Voraussetzungen: JDK 17, Android SDK 35 (Platforms + Build-Tools 35.0.0).
Auf schwachen Geräten `--max-workers=2` verwenden (Kotlin-Daemon-OOM!).

```bash
chmod +x gradlew
echo "sdk.dir=$HOME/android-sdk" > local.properties   # lokal, nie committen
./gradlew --max-workers=2 test                        # alle Unit-Tests
./gradlew --max-workers=2 assembleDebug assembleRelease
./gradlew --max-workers=2 :offline:testDebugUnitTest  # z. B. nur Parser-Tests
```

- **Tests:** Parser (MVT, PBF) und Kernlogik haben JVM-Unit-Tests mit echten
  Fixtures (`offline/src/test/resources/`). Neue Parser-/Logik-Änderungen
  brauchen Tests mit realen Daten.
- **CI:** `.github/workflows/build.yml` führt Tests + beide APKs aus.
  Lokal grün heißt in CI grün — außer `local.properties`/Signing.
- **Nie** Original-Uploads (ZIPs im `.antigem/uploads`) verändern; immer in
  der Git-Kopie arbeiten. Keine Secrets/Tokens/Keystores committen.
- **Vor Push:** `git diff --stat` ansehen, Tests lokal laufen lassen,
  Release-Build bauen. Gepusht wird nur mit Nutzer-Freigabe.
- Netzwerk-Calls immer mit User-Agent, Timeouts und Fehlerabfang
  (ein fehlgeschlagener Zusatz-Download darf den Haupt-Download nie brechen).
- Lokalisierung: UI-Texte über `l(lang, de, en)`; neue Strings DE+EN pflegen.

---

## 8. QA-Checkliste (vor jedem Release auf dem Gerät abarbeiten)

- [ ] Frische Installation → App startet, Karte zeigt Online-Stil, keine
      Berechtigungs-Schleife; GPS-Fix kommt **nach** dem Erlauben (ohne
      App-Neustart), auch wenn GPS erst danach eingeschaltet wird.
- [ ] Karte: schwenken/zoomen/rotieren in allen Zoomstufen, online **und**
      mit heruntergeladener Region (auch Straßenzoom über der Lade-Stufe),
      Tag/Nacht-Wechsel, Kompass-/GPS-Knopf zentriert zuverlässig.
- [ ] Suche online: „Hauptstr 48, 41352“ und eine POI-Kategorie liefern
      Treffer mit Hausnummer/Ort; Spracheingabe startet die Suche.
- [ ] Suche offline (Flugmodus):
  - nach Download **NRW** (Großregion): Orte/Straßen aus PBF/MVT-Index
    gefunden (z. B. „Korschenbroich“, „Hauptstraße“),
  - nach Download **Aktuelle Umgebung**: Adressen und POIs gefunden,
    Routing offline möglich.
- [ ] Region erneut herunterladen/aktualisieren: Download abbrechen →
  Fortsetzen lädt nur den Rest; kaputte Datei → alte Region bleibt aktiv.
- [ ] Route: online und offline berechnen, Alternativen, Zwischenstopp
      hinzufügen/löschen, EV-Ladestopp, Speichern + erneut laden.
- [ ] Navigation: Ansagen kommen (auch mit Bildschirm aus), Manöver-Karte
      und Cockpit/HUD zeigen Tempo/Limit/Reststrecke, Abweichen löst
      Neuberechnung aus, Falschfahrer-Warnung meldet sich (wenn aktiv),
      „Beenden“ stoppt den Service sauber.
- [ ] Menü komplett durchklicken: Fahrzeugprofil anlegen/ändern/löschen
      (Routing-Modus folgt), Tankprotokoll mit Ø-Verbrauch, Foto mit
      GPS-Daten → Route, Foto ohne GPS → ehrliche Meldung, SmartCam
      Vorschau + Foto speichern, Backup exportieren → löschen →
      importieren → Daten wieder da.
- [ ] Einstellungen: Sprache wechseln (auch Arabisch = RTL), Nachtmodus,
      Stimme aus/an + Lautstärke, „Standardwerte wiederherstellen“,
      persönliche Daten löschen (Favoriten/Routen/Statistik weg,
      Karten bleiben).
- [ ] Drehen/Fenster verkleinern (Tablet), große Schrift (System) —
      keine abgeschnittenen Buttons, CTA-Leisten bleiben sichtbar.

---

## 9. Wichtige Fallstricke (aus echten Bugs gelernt)

1. **GPS-Kamera:** Niemals bei jedem Fix die Kamera animieren — Nutzer-
   Gesten gewinnen immer. Follow endet automatisch bei der ersten Geste.
2. **GPS-Registrierung:** Wird der Standort-Fluss vor der Freigabe oder bei
   ausgeschaltetem GPS gestartet, registriert sich kein Listener — deshalb
   bei Resume + nach Permission-Dialog **neu starten** (`restartLocation`).
3. **Offline-Zoom-Loch:** Style-`maxzoom` muss der heruntergeladenen Stufe
   entsprechen, sonst ist die Karte ab Straße leer.
4. **MBTiles:** Zeilen sind TMS (y geflippt) — `TileMath.tmsRow` beim
   Schreiben **und** Lesen konsistent verwenden.
5. **Zeitzonen/Lokale:** Zahlenformate immer mit explizitem Locale
   (`String.format(Locale.getDefault(), …)`), OSRM-Koordinaten mit `Locale.US`.
6. **Photon allein reicht nicht:** Einige Netze erreichen Photon gar nicht —
   Nominatim-Fallback ist Pflicht, kein optionaler Extra.
7. **Versionen:** `appVersion` (libs.versions), `versionName/versionCode`
   (app/build) und `gradle.properties` synchron halten.
8. **Release-Signatur:** Ohne `keystore.properties` baut CI mit Debug-Key —
   für echte Nutzer-Releases Keystore per CI-Secret bereitstellen.
