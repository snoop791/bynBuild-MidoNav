#!/usr/bin/env python3
"""Convert an OpenStreetMap PBF extract into a MidoNav region pack.

Produces, in the output directory:
  graph.json  - compact routing graph (see routing/CompactGraphFormat.kt)
  places.json - offline search index (see search/PlaceIndex.kt)
  meta.json   - region metadata / bounding box

Usage:
    pip install osmium
    python3 import_osm.py --pbf nordrhein-westfalen-latest.osm.pbf \
        --region nordrhein-westfalen --out nordrhein-westfalen/

Vector tiles (tiles.mbtiles/.pmtiles) are produced separately with
OpenMapTiles or Planetiler — see documentation/PIPELINE.md.

Data: OpenStreetMap, ODbL. Keep attribution when republishing packs.
"""

import argparse
import json
import math
import os
import sys

try:
    import osmium
except ImportError:
    sys.exit("Missing dependency: pip install osmium")

EARTH_R = 6_371_000.0

HIGHWAY_CLASS = {
    "motorway": "MOTORWAY", "motorway_link": "MOTORWAY",
    "trunk": "TRUNK", "trunk_link": "TRUNK",
    "primary": "PRIMARY", "primary_link": "PRIMARY",
    "secondary": "SECONDARY", "secondary_link": "SECONDARY",
    "tertiary": "TERTIARY", "tertiary_link": "TERTIARY",
    "residential": "RESIDENTIAL", "living_street": "LIVING_STREET",
    "service": "SERVICE", "track": "TRACK", "path": "PATH",
    "footway": "PATH", "cycleway": "PATH", "bridleway": "PATH",
    "steps": "PATH", "crossing": "PATH", "pedestrian": "PEDESTRIAN",
    "corridor": "PEDESTRIAN", "unclassified": "UNCLASSIFIED",
    "road": "UNCLASSIFIED", "construction": "UNCLASSIFIED",
}

# amenity/shop/... value -> MidoNav search category
PLACE_CATEGORY = {
    ("amenity", "fuel"): "fuel",
    ("amenity", "charging_station"): "charging_station",
    ("amenity", "parking"): "parking",
    ("amenity", "restaurant"): "restaurant",
    ("amenity", "fast_food"): "restaurant",
    ("amenity", "cafe"): "cafe",
    ("amenity", "hospital"): "hospital",
    ("amenity", "pharmacy"): "pharmacy",
    ("healthcare", "hospital"): "hospital",
    ("healthcare", "pharmacy"): "pharmacy",
    ("tourism", "hotel"): "hotel",
    ("tourism", "attraction"): "attraction",
    ("tourism", "museum"): "attraction",
    ("railway", "station"): "station",
    ("aeroway", "aerodrome"): "airport",
    ("shop", None): "shop",
    ("leisure", None): "attraction",
}

RESTRICTION_TYPE = {
    "no_left_turn": "NO_LEFT",
    "no_right_turn": "NO_RIGHT",
    "no_straight_on": "NO_STRAIGHT",
    "no_u_turn": "NO_U_TURN",
    "only_straight_on": "ONLY_STRAIGHT",
    "only_left_turn": "ONLY_STRAIGHT",  # approximated; see README of routing restrictions
    "only_right_turn": "ONLY_STRAIGHT",
}


def haversine(lat1, lon1, lat2, lon2):
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp = math.radians(lat2 - lat1)
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * EARTH_R * math.asin(min(1.0, math.sqrt(a)))


def parse_maxspeed(raw):
    if not raw:
        return 0.0
    digits = "".join(ch for ch in raw.split(";")[0] if ch.isdigit())
    try:
        return float(int(digits)) if digits else 0.0
    except ValueError:
        return 0.0


def vehicle_access(tags, highway):
    """Return MidoNav access aliases: car, motorcycle, bike, foot, hiking, transit."""
    def tag(*keys, default=None):
        for k in keys:
            if k in tags:
                return tags[k]
        return default

    def allowed(*keys, default=True):
        v = tag(*keys, default=None)
        if v is None:
            return default
        return v not in ("no", "private", "destination")

    cls = HIGHWAY_CLASS.get(highway, "UNCLASSIFIED")
    motor = allowed("motor_vehicle", "motorcar", default=cls not in ("PATH", "PEDESTRIAN", "TRACK"))
    bike = allowed("bicycle", default=cls not in ("MOTORWAY", "TRUNK"))
    foot = allowed("foot", "access", default=True)
    if cls == "MOTORWAY":
        foot = False
        bike = False
    acc = []
    if motor:
        acc += ["car", "motorcycle", "transit"]
    if bike:
        acc.append("bike")
    if foot:
        acc += ["foot", "hiking"]
    return acc or ["foot"]


def place_category(tags):
    for key in ("amenity", "healthcare", "tourism", "railway", "aeroway", "shop", "leisure"):
        if key in tags:
            cat = PLACE_CATEGORY.get((key, tags[key])) or PLACE_CATEGORY.get((key, None))
            if cat:
                return cat
    return None


class ImportHandler(osmium.SimpleHandler):
    def __init__(self, bbox):
        super().__init__()
        self.bbox = bbox  # (min_lon, min_lat, max_lon, max_lat) or None
        self.nodes = {}          # osm node id -> (lat, lon, roundabout)
        self.edges = []          # compact graph edges
        self.way_edges = {}      # osm way id -> [edge ids]
        self.way_nodes = {}      # osm way id -> [node ids]
        self.places = []
        self.relations = []      # restriction relations (processed after ways)
        self.next_edge_id = 1

    def in_bbox(self, lat, lon):
        if not self.bbox:
            return True
        min_lon, min_lat, max_lon, max_lat = self.bbox
        return min_lat <= lat <= max_lat and min_lon <= lon <= max_lon

    def node(self, n):
        if n.location.invalid:
            return
        lat, lon = n.location.lat, n.location.lon
        if not self.in_bbox(lat, lon):
            return
        roundabout = n.tags.get("junction") == "roundabout"
        self.nodes[n.id] = (lat, lon, roundabout)
        cat = place_category(n.tags)
        if cat:
            self.add_place(n.tags, lat, lon, f"node/{n.id}", cat)

    def way(self, w):
        tags = w.tags
        highway = tags.get("highway")
        node_ids = [ref.ref for ref in w.nodes if ref.ref in self.nodes]
        self.way_nodes[w.id] = node_ids

        if highway in HIGHWAY_CLASS and len(node_ids) >= 2:
            self.add_edges(w.id, node_ids, tags, highway)

        cat = place_category(tags)
        if cat and node_ids:
            lats = [self.nodes[i][0] for i in node_ids]
            lons = [self.nodes[i][1] for i in node_ids]
            self.add_place(tags, sum(lats) / len(lats), sum(lons) / len(lons), f"way/{w.id}", cat)

    def relation(self, r):
        if r.tags.get("type") == "restriction":
            self.relations.append(r)

    def add_place(self, tags, lat, lon, place_id, category):
        name = tags.get("name") or tags.get("operator") or category
        extra = {}
        for src, dst in (("socket", "plug"), ("capacity", "capacity")):
            pass
        for key in ("socket:type2", "socket:type1", "socket:ccs", "socket:chademo", "maxpower"):
            if key in tags:
                extra[key] = tags[key]
        self.places.append({
            "id": place_id,
            "name": name,
            "category": category,
            "lat": lat,
            "lon": lon,
            "street": tags.get("addr:street"),
            "houseNumber": tags.get("addr:housenumber"),
            "city": tags.get("addr:city"),
            "postcode": tags.get("addr:postcode"),
            "operator": tags.get("operator") or tags.get("brand"),
            "phone": tags.get("phone") or tags.get("contact:phone"),
            "website": tags.get("website") or tags.get("contact:website"),
            "openingHours": tags.get("opening_hours"),
            "tags": extra,
        })

    def add_edges(self, way_id, node_ids, tags, highway):
        names = {}
        for key, value in tags.items():
            if key == "name" or key.startswith("name:"):
                lang = "en" if key == "name" else key.split(":", 1)[1]
                names[lang] = value
        oneway = tags.get("oneway") in ("yes", "true", "1") or tags.get("junction") == "roundabout"
        edge_ids = []
        for a, b in zip(node_ids, node_ids[1:]):
            lat1, lon1, _ = self.nodes[a]
            lat2, lon2, _ = self.nodes[b]
            dist = haversine(lat1, lon1, lat2, lon2)
            if dist <= 0:
                continue
            eid = self.next_edge_id
            self.next_edge_id += 1
            self.edges.append({
                "id": eid, "from": a, "to": b, "dist": round(dist, 1),
                "cls": HIGHWAY_CLASS[highway],
                "max": parse_maxspeed(tags.get("maxspeed")),
                "oneway": oneway,
                "acc": vehicle_access(tags, highway),
                "toll": tags.get("toll") == "yes",
                "ferry": tags.get("route") == "ferry",
                "name": names,
            })
            edge_ids.append(eid)
        self.way_edges[way_id] = edge_ids

    def build_restrictions(self):
        edge_by_id = {e["id"]: e for e in self.edges}
        restrictions = []
        for r in self.relations:
            rtype = RESTRICTION_TYPE.get(r.tags.get("restriction", ""), "")
            if not rtype:
                continue
            members = {}
            for m in r.members:
                members.setdefault(m.role, []).append(m.ref)
            from_ways = members.get("from", [])
            via_ways = members.get("via", [])
            to_ways = members.get("to", [])
            if not (from_ways and via_ways and to_ways):
                continue
            via_nodes = set()
            for wid in via_ways:
                nodes = self.way_nodes.get(wid, [])
                if nodes:
                    via_nodes.add(nodes[0])
                    via_nodes.add(nodes[-1])
            for from_wid in from_ways:
                for to_wid in to_ways:
                    for node_id in via_nodes:
                        from_edge = self._edge_touching(from_wid, node_id, edge_by_id, end=True)
                        to_edge = self._edge_touching(to_wid, node_id, edge_by_id, end=False)
                        if from_edge and to_edge:
                            restrictions.append({
                                "at": node_id, "from": from_edge, "to": to_edge, "type": rtype,
                            })
        return restrictions

    def _edge_touching(self, way_id, node_id, edge_by_id, end):
        ids = self.way_edges.get(way_id, [])
        candidates = ids[-1:] if end else ids[:1]
        # fall back to any segment of the way touching the node
        if not candidates:
            candidates = ids
        for eid in candidates:
            e = edge_by_id.get(eid)
            if e and node_id in (e["from"], e["to"]):
                return eid
        for eid in ids:
            e = edge_by_id.get(eid)
            if e and node_id in (e["from"], e["to"]):
                return eid
        return None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pbf", required=True, help="input .osm.pbf extract")
    parser.add_argument("--region", required=True, help="region id, e.g. nordrhein-westfalen")
    parser.add_argument("--out", required=True, help="output directory")
    parser.add_argument("--bbox", help="optional min_lon,min_lat,max_lon,max_lat filter")
    args = parser.parse_args()

    bbox = None
    if args.bbox:
        parts = [float(x) for x in args.bbox.split(",")]
        if len(parts) != 4:
            parser.error("--bbox expects min_lon,min_lat,max_lon,max_lat")
        bbox = tuple(parts)

    handler = ImportHandler(bbox)
    handler.apply(args.pbf, locations=True)

    restrictions = handler.build_restrictions()
    nodes = [
        {"id": nid, "lat": lat, "lon": lon, "r": roundabout}
        for nid, (lat, lon, roundabout) in handler.nodes.items()
    ]
    graph = {
        "region": args.region,
        "generator": "midonav-import/1.0",
        "nodes": nodes,
        "edges": handler.edges,
        "restrictions": restrictions,
    }

    os.makedirs(args.out, exist_ok=True)
    with open(os.path.join(args.out, "graph.json"), "w", encoding="utf-8") as f:
        json.dump(graph, f, ensure_ascii=False)
    with open(os.path.join(args.out, "places.json"), "w", encoding="utf-8") as f:
        json.dump(handler.places, f, ensure_ascii=False)
    meta = {"region": args.region, "generator": "midonav-import/1.0"}
    if bbox:
        min_lon, min_lat, max_lon, max_lat = bbox
        meta.update({"minLat": min_lat, "minLon": min_lon, "maxLat": max_lat, "maxLon": max_lon})
    with open(os.path.join(args.out, "meta.json"), "w", encoding="utf-8") as f:
        json.dump(meta, f, ensure_ascii=False, indent=2)

    print(f"region={args.region} nodes={len(nodes)} edges={len(handler.edges)} "
          f"restrictions={len(restrictions)} places={len(handler.places)} -> {args.out}")


if __name__ == "__main__":
    main()
