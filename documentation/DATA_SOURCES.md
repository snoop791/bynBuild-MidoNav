# Data sources and licenses

| Data | Source | License / terms |
| --- | --- | --- |
| Street network, POIs, addresses | OpenStreetMap via Geofabrik extracts (`download.geofabrik.de`) | ODbL 1.0 — attribution "© OpenStreetMap contributors" is shown in-app |
| Vector tiles (online base style) | OpenFreeMap (`tiles.openfreemap.org/styles/liberty`) | OSM data, ODbL; keyless public style |
| Region tile packs | Built with OpenMapTiles/Planetiler from OSM (see PIPELINE.md) | ODbL produced work, attribution required |
| Online geocoding fallback | Photon public instance (`photon.komoot.io`) | OSM data, ODbL; optional, offline search is primary |
| User problem reports | OpenStreetMap Notes API (`api.openstreetmap.org`) | Notes are public OSM data |
| Software updates | GitHub Releases of this project | MIT/GPL project terms; APKs SHA-256 verified |

No proprietary map API is required, no API keys are baked into the app, and
no demo tile server is assumed for production maps: downloaded region packs
are the offline source of truth, the online style is only a convenience
before the first download.

MapLibre Native is BSD-2-Clause. See the LICENSE sections in the upstream
projects for full terms.
