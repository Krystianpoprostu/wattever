package pl.licznik.core

fun zapiszGpx(nazwa: String, p: List<P>): ByteArray = buildString {
    val n = nazwa.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"Wattever\" xmlns=\"http://www.topografix.com/GPX/1/1\"><trk><name>$n</name><trkseg>\n")
    for (q in p) { append(String.format(java.util.Locale.ROOT, "<trkpt lat=\"%.6f\" lon=\"%.6f\">", q.lat, q.lon)); if (!q.ele.isNaN()) append(String.format(java.util.Locale.ROOT, "<ele>%.1f</ele>", q.ele)); append("</trkpt>\n") }
    append("</trkseg></trk></gpx>\n")
}.toByteArray()
