# Architecture

MidoNav is a **100 % serverless** Android app (Kotlin, Jetpack Compose,
MapLibre Native). Every feature runs on the device; the network is used
only to *download* data (region packs, software updates, optional Photon
geocoding) and to submit voluntary OSM notes. Navigation works fully
offline.

## Modules

| Module | Responsibility |
| --- | --- |
| `:core` | Geo math, versions, hashing/signatures, resumable OkHttp downloads, DataStore preferences, connectivity (Wi-Fi vs. metered), languages |
| `:routing` | Road graph model, A* router with turn restrictions, vehicle profiles & strategies, maneuver instructions in 13 languages, compact graph JSON format |
| `:storage` | Room database: favorites, search history, saved routes, trip statistics, installed regions |
| `:maps` | MapLibre style generation (day/night, offline pack styles), attribution |
| `:offline` | Region catalog, pack download/verify/atomic install with rollback, free-space checks, OSM Notes reporter |
| `:search` | Offline place index (diacritic-folded token search) + optional Photon online fallback |
| `:voice` | Android TextToSpeech guidance with localized distance prefixes and alerts |
| `:navigation` | GPS provider (platform LocationManager — no Play Services), progress/off-route engine, multi-stop & EV-aware planning helpers, GPX import/export, foreground navigation service |
| `:updates` | WorkManager jobs: periodic software/map/content checks, background pack downloads with progress, Wi-Fi-first scheduling |
| `:settings` | Local navigation profiles (no account) applied onto core preferences |
| `:app` | Compose UI: map (MapLibre `MapView`), search, route planner, offline manager, favorites, updates, statistics, settings, report |

## Key flows

**Offline navigation:** a region pack provides `graph.json` (routing),
`places.json` (search) and vector tiles. The router snaps start/destination
to the nearest graph node, runs A* fully in memory, and the navigation
engine projects GPS fixes onto the route to drive instructions, remaining
distance/ETA and off-route detection. The foreground service keeps GPS and
voice alive with the screen off; the ViewModel replans automatically after
sustained off-route driving.

**Automatic updates:** a daily WorkManager job (unmetered network preferred,
battery-safe) checks the GitHub release channel and the remote region
catalog. APKs are downloaded and SHA-256-verified, then handed to Android's
own installer — the confirmation dialog is never bypassed. Region packs
verify checksum (and RSA signature when published) and install atomically:
the previous version remains usable until the new one is verified.

**Privacy:** location never leaves the device except when the user
explicitly submits an OSM note. No accounts, no analytics, no tracking.
All personal data can be wiped in Settings.
