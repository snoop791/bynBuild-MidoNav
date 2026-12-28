# Region pack pipeline (OpenStreetMap → MidoNav)

MidoNav never parses multi-gigabyte PBF files on the phone. Region packs are
built on a desktop/CI machine from OpenStreetMap extracts and published as
static files (GitHub Releases of the companion data repo, or any HTTPS
mirror configured as `RegionCatalog.DEFAULT_PACK_BASE_URL`).

## Pack layout (ZIP)

```
<region>.zip
├── tiles.mbtiles (or tiles.pmtiles)   vector tiles (MapLibre)
├── graph.json                         compact routing graph (see routing module)
├── places.json                        offline search index (see search module)
├── meta.json                          optional: bbox of the extract
└── installed-meta.json                written by the app at install time (not shipped)
```

## 1. Vector tiles

With the [OpenMapTiles](https://openmaptiles.org) pipeline, from a Geofabrik
extract such as `nordrhein-westfalen-latest.osm.pbf`:

```bash
# openmaptiles quickstart (Docker): generate mbtiles for the extract
# (schema: water, landcover, transportation, building, … — matches maps module)
make generate-tiles.mbtiles REGION=...   # see OpenMapTiles docs for your setup
mv tiles.mbtiles nordrhein-westfalen/
```

Planetiler is an alternative generator; if you use it, adapt the layer names
in `maps/MapStyles.kt` to its schema.

## 2. Routing graph + search index

`tools/osm-import/import_osm.py` (Python + `osmium`) converts the same PBF
into `graph.json` and `places.json`:

```bash
pip install osmium
python3 tools/osm-import/import_osm.py \
  --pbf nordrhein-westfalen-latest.osm.pbf \
  --region nordrhein-westfalen \
  --out nordrhein-westfalen/
```

It extracts highway ways (one-way, maxspeed, access per vehicle, toll,
ferry, multilingual names), restriction relations (no_left, no_right,
no_straight, no_u_turn, only_*), and POIs/addresses (fuel, parking, EV
charging with operator/plugs/power tags, restaurants, hospitals, …).

## 3. Publish and catalog

```bash
cd nordrhein-westfalen && zip -r ../nordrhein-westfalen.zip .
sha256sum ../nordrhein-westfalen.zip   # → put into the remote catalog.json
# (optional) sign the zip/hash with the release key; the app verifies with
# the public key bundled in assets/update_public_key.pem
```

The publisher-filled `catalog.json` (see `updates/RemoteCatalog`) overrides
the bundled catalog and carries per-pack `sha256` + `signatureBase64`.
Attribution: © OpenStreetMap contributors, ODbL — keep the attribution
screen/footer in the app.
