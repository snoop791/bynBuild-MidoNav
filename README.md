# MidoNav

**Serverless, offline-first Android navigation — no servers, no accounts, no tracking.**

MidoNav is a complete Kotlin/Android navigation app built on OpenStreetMap data
and MapLibre Native vector maps. Everything runs on the device: download a
region once, then search, route and navigate turn-by-turn with voice guidance
completely offline. When a connection is available, the app automatically
checks for software, map and content updates in the background.

> **No servers of our own:** data downloads come from public static hosting
> (region packs built by the open pipeline in `documentation/PIPELINE.md`,
> GitHub Releases for APKs). Nothing in MidoNav requires a backend, VPS,
> cloud account or self-hosted tile server.

## Features

- **Automatic map system** — browse continents/countries/regions, see size,
  version and data date, download resumably with SHA-256 (and signature)
  verification and atomic install with rollback to the last working version.
- **Full offline navigation** — MapLibre vector map, GPS live navigation
  (foreground service, works with screen off), congestion-free A* routing in
  memory, alternatives, automatic rerouting, remaining distance/ETA/speed limit.
- **Routing profiles** — car, motorcycle, bicycle, walking, hiking, transit;
  fastest/shortest/eco, avoid highways/tolls/ferries; one-way streets, turn
  restrictions and vehicle access respected.
- **Voice guidance** — Android TTS, fully offline, in 13 languages including
  Arabic (RTL), with distance announcements and roundabout handling.
- **Intelligent search** — offline index from the downloaded region
  (addresses, fuel, parking, EV charging, restaurants, hospitals, …),
  diacritic-folded matching, optional Photon online fallback.
- **Extras** — multi-stop routes, EV charging-stop insertion, favorites,
  saved routes, GPX import/export, local trip statistics, OSM problem reports,
  local profiles (no account).
- **Automatic updates** — daily WorkManager check (Wi-Fi preferred, battery
  friendly): new signed APKs are downloaded and verified, then installed via
  Android's own installer confirmation; newer map/content packs are queued
  automatically.
- **Privacy** — no accounts, no analytics, no tracking; location never leaves
  the device. One tap deletes all personal data.

## Project structure

```
MidoNav/
├── app/            Compose UI (MapLibre map, search, routing, offline, settings…)
├── core/           geo math, security, downloads, preferences, languages
├── routing/        A* engine, vehicle profiles, maneuver instructions (13 languages)
├── storage/        Room database (favorites, history, routes, stats, regions)
├── maps/           MapLibre styles (day/night, offline packs)
├── offline/        region catalog + manager, OSM notes reporter
├── search/         offline place index + Photon fallback
├── navigation/     GPS provider, navigation engine, foreground service, GPX
├── voice/          offline TTS guidance
├── updates/        WorkManager update jobs (software/maps/content/config)
├── settings/       local profiles
├── documentation/  build, architecture, data pipeline, privacy, testing
├── tools/          desktop OSM → region-pack importer
├── tests/          pointers to the per-module test suites
└── .github/workflows/build.yml   automatic APK build
```

## Build

Requirements: JDK 17 and Android SDK 35. The Gradle wrapper is included.

```bash
./gradlew test assembleDebug assembleRelease
```

GitHub Actions builds debug + release APKs on every push (and manually via
`workflow_dispatch`) and uploads them as artifacts — see
[documentation/BUILD.md](documentation/BUILD.md) including release signing.

## Data & licenses

Map and routing data: **OpenStreetMap contributors**, ODbL; attribution is
shown in the app. Map rendering uses MapLibre Native (BSD-2-Clause).
Region packs are produced from public Geofabrik/OpenStreetMap extracts with
the open pipeline documented in
[documentation/PIPELINE.md](documentation/PIPELINE.md). No demo tile server
is used as a production data source, and no traffic or map data is invented:
if a feature needs a data source that does not exist, that is documented
openly (see `documentation/TESTING.md` and the in-app Traffic note).

## Documentation

- [Build](documentation/BUILD.md) · [Architecture](documentation/ARCHITECTURE.md) ·
  [Data pipeline](documentation/PIPELINE.md) · [Data sources](documentation/DATA_SOURCES.md) ·
  [Privacy & security](documentation/PRIVACY_SECURITY.md) · [Testing](documentation/TESTING.md)

## License

GPL-3.0 (see downstream project licenses in DATA_SOURCES.md).
