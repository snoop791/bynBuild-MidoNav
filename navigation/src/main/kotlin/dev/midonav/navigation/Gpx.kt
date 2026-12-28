package dev.midonav.navigation

import dev.midonav.core.model.LatLng

/**
 * Minimal, dependency-free GPX 1.1 import/export for track points and route
 * points. Export writes a single track; import reads <wpt>, <rtept> and
 * <trkpt> elements in document order.
 */
object Gpx {

    fun export(points: List<LatLng>, name: String = "MidoNav route"): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"MidoNav\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        sb.append("  <trk><name>").append(escapeXml(name)).append("</name><trkseg>\n")
        for (p in points) {
            sb.append("    <trkpt lat=\"").append(p.latitude).append("\" lon=\"").append(p.longitude).append("\"/>\n")
        }
        sb.append("  </trkseg></trk>\n</gpx>\n")
        return sb.toString()
    }

    fun import(xml: String): List<LatLng> {
        val pointRegex = Regex("""<(?:trkpt|rtept|wpt)\b[^>]*\blat="([^"]+)"[^>]*\blon="([^"]+)\"""")
        val points = mutableListOf<LatLng>()
        for (match in pointRegex.findAll(xml)) {
            val lat = match.groupValues[1].toDoubleOrNull()
            val lon = match.groupValues[2].toDoubleOrNull()
            if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) {
                points.add(LatLng(lat, lon))
            }
        }
        return points
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
