package pl.licznik.core

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.Reader
import kotlin.math.*

val OSM_CREDIT get() = tr("© autorzy OpenStreetMap (ODbL)", "© OpenStreetMap contributors (ODbL)")

/** [surf]: 0 nieznana, 1 asfalt i kostka, 2 szuter, 3 ziemia. [dir]: 1 tylko do przodu, -1 tylko do tyłu. [cost]: ile razy „dłuższa” jest dla roweru, 0 = zakaz. */
class Way(val kind: Int, val name: String?, val ids: LongArray, val pts: List<P>, val surf: Int = 0, val dir: Int = 0, val cost: Double = 1.0)
class Poi(val type: Int, val name: String?, val p: P)
class Area(val water: Boolean, val ring: List<P>)
class Place(val big: Boolean, val name: String, val p: P, val ranga: Int = if (big) 1 else 0)
class OsmData(val ways: List<Way>, val areas: List<Area>, val places: List<Place>, val pois: List<Poi> = emptyList()) {
    /** Drogi, którymi rower gdzieś dojedzie: bez zakazów i bez odciętych kawałków (np. ścieżka w parku niepołączona z resztą). Kawałek wychodzący poza komórkę [c] zostaje. */
    val przejezdne: List<Way> by lazy {
        val w = ways.filter { it.kind < 4 && it.cost > 0 && it.ids.size == it.pts.size && it.ids.size > 1 }; if (w.isEmpty()) return@lazy w
        val oj = HashMap<Long, Long>(); fun kor(i: Long): Long { var x = i; while (true) { val o = oj[x] ?: return x; val d = oj[o]; if (d != null) oj[x] = d; x = o } }
        for (x in w) { val a = kor(x.ids[0]); for (i in x.ids) { val b = kor(i); if (a != b && kor(a) != b) oj[b] = kor(a) } }
        val dl = HashMap<Long, Double>(); for (x in w) dl.merge(kor(x.ids[0]), length(x.pts), Double::plus)
        val c = tileOf(w.flatMap { listOf(it.pts[it.pts.size / 2]) }.let { m -> P(m.map { it.lat }.sorted()[m.size / 2], m.map { it.lon }.sorted()[m.size / 2]) }, 12)
        val poza = HashSet<Long>(); for (x in w) if (x.pts.any { tileOf(it, 12) != c }) poza += kor(x.ids[0])
        w.filter { val k = kor(it.ids[0]); k in poza || dl[k]!! > 4000 }
    }
    /** Punkty OSM, w których droga się kończy albo łączy z inną, z dróg dostępnych dla roweru. */
    val skrzyzowania: Set<Long> by lazy { val raz = HashSet<Long>(); val o = HashSet<Long>(); for (w in przejezdne) { for (i in w.ids) if (!raz.add(i)) o += i; o += w.ids.first(); o += w.ids.last() }; o }
}

private val ROADS = mapOf("motorway" to 0, "trunk" to 0, "primary" to 0, "secondary" to 1, "tertiary" to 1, "unclassified" to 2, "residential" to 2, "living_street" to 2, "pedestrian" to 3, "cycleway" to 3, "track" to 3, "path" to 3)

private val TWARDE = setOf("asphalt", "concrete", "paved", "paving_stones", "sett", "cobblestone", "metal", "wood", "chipseal", "bricks"); private val SZUTER = setOf("compacted", "fine_gravel", "gravel", "pebblestone", "unpaved"); private val ZIEMIA = setOf("ground", "dirt", "earth", "grass", "sand", "mud", "woodchips", "rock", "grass_paver")
private fun surfaceOf(h: String?, t: Map<String, String>): Int { val s = t["surface"]?.substringBefore(':')?.substringBefore(';'); return when { s in TWARDE -> 1; s in SZUTER -> 2; s in ZIEMIA -> 3; t["tracktype"] == "grade1" -> 1; t["tracktype"] in setOf("grade2", "grade3") -> 2; t["tracktype"] != null -> 3; h == "track" -> 2; h == "path" -> 3; else -> 1 } }
private fun costOf(h: String?, t: Map<String, String>, surf: Int): Double {
    if (h == "motorway" || t["motorroad"] == "yes" || t["bicycle"] in setOf("no", "use_sidepath") || (t["access"] in setOf("private", "no") && t["bicycle"] !in setOf("yes", "designated", "permissive"))) return 0.0
    val b = when (h) { "trunk" -> 4.0; "primary" -> 1.9; "secondary" -> 1.4; "tertiary" -> 1.12; "cycleway" -> .85; "pedestrian", "footway" -> 1.25; else -> 1.0 }
    return b * when (surf) { 2 -> 1.2; 3 -> 1.6; else -> 1.0 } * (if (t["highway"] == "steps") 5.0 else 1.0)
}
private fun poiOf(t: Map<String, String>) = when { t["amenity"] == "drinking_water" -> 11; t["shop"] == "bicycle" -> 13; t["shop"] in setOf("supermarket", "convenience") -> 12; else -> 0 }

fun overpassQuery(t: TileId): String {
    val b = String.format(java.util.Locale.ROOT, "%.5f,%.5f,%.5f,%.5f", t.south, t.west, t.north, t.east)
    return "[out:json][timeout:90];(way[highway~\"^(${ROADS.keys.joinToString("|")})(_link)?$\"]($b);way[waterway~\"^(river|canal|stream)$\"]($b);way[natural~\"^(water|wood)$\"]($b);way[landuse=forest]($b);" +
        "way[highway=footway][bicycle~\"^(yes|designated)$\"]($b);node[amenity=drinking_water][access!=private]($b);node[shop~\"^(supermarket|convenience|bicycle)$\"]($b);way[shop~\"^(supermarket|convenience|bicycle)$\"]($b);" +
        "relation[natural~\"^(water|wood)$\"]($b);relation[landuse=forest]($b);way[railway=rail][!service]($b);node[place~\"^(city|town|village|suburb|quarter|neighbourhood|hamlet)$\"]($b););out geom qt;"
}

fun parseOverpass(r: Reader): OsmData {
    val ways = ArrayList<Way>(); val areas = ArrayList<Area>(); val places = ArrayList<Place>(); val pois = ArrayList<Poi>()
    val j = JsonReader(r)
    fun geom(): List<P> { val o = ArrayList<P>(); j.beginArray(); while (j.hasNext()) { if (j.peek() == JsonToken.NULL) { j.nextNull(); continue }; var a = 0.0; var b = 0.0; j.beginObject(); while (j.hasNext()) when (j.nextName()) { "lat" -> a = j.nextDouble(); "lon" -> b = j.nextDouble(); else -> j.skipValue() }; j.endObject(); o += P(a, b) }; j.endArray(); return o }
    fun element() {
        var type = ""; var tags = HashMap<String, String>(); var ids = LongArray(0); var g: List<P> = emptyList(); var lat = 0.0; var lon = 0.0; val outer = ArrayList<List<P>>()
        j.beginObject()
        while (j.hasNext()) when (j.nextName()) {
            "type" -> type = j.nextString(); "lat" -> lat = j.nextDouble(); "lon" -> lon = j.nextDouble()
            "tags" -> { j.beginObject(); while (j.hasNext()) { val k = j.nextName(); tags[k] = j.nextString() }; j.endObject() }
            "nodes" -> { val l = ArrayList<Long>(); j.beginArray(); while (j.hasNext()) l += j.nextLong(); j.endArray(); ids = l.toLongArray() }
            "geometry" -> g = geom()
            "members" -> { j.beginArray(); while (j.hasNext()) { var role = ""; var m: List<P> = emptyList(); j.beginObject(); while (j.hasNext()) when (j.nextName()) { "role" -> role = j.nextString(); "geometry" -> m = geom(); else -> j.skipValue() }; j.endObject(); if (role != "inner" && m.size > 1) outer += m }; j.endArray() }
            else -> j.skipValue()
        }
        j.endObject()
        val name = tags["name"]
        when (type) {
            "node" -> if (poiOf(tags) > 0) pois += Poi(poiOf(tags), tags["name"], P(lat, lon)) else if (name != null) places += Place(tags["place"] in setOf("city", "town", "village", "suburb"), name, P(lat, lon))
            "way" -> {
                if (g.size < 2) return
                val h = tags["highway"]?.removeSuffix("_link"); val k = ROADS[h]; val ref = tags["ref"]
                when {
                    poiOf(tags) > 0 && h == null -> pois += Poi(poiOf(tags), name, P(g.map { it.lat }.average(), g.map { it.lon }.average()))
                    h == "footway" -> ways += Way(3, name, ids, g, surfaceOf(h, tags), 0, costOf(h, tags, surfaceOf(h, tags)))
                    k != null -> if (!(h == "path" && tags["bicycle"] == "no") && tags["footway"] == null && tags["area"] != "yes") { val s = surfaceOf(h, tags); val ow = tags["oneway"]; ways += Way(k, name ?: if (k < 2) ref else null, ids, g, s, if (tags["oneway:bicycle"] == "no" || tags["cycleway"]?.startsWith("opposite") == true) 0 else if (ow == "yes" || (ow == null && tags["junction"] == "roundabout")) 1 else if (ow == "-1") -1 else 0, costOf(h, tags, s)) }
                    tags["railway"] == "rail" -> if (tags["tunnel"] != "yes") ways += Way(4, null, ids, g)
                    tags["waterway"] != null -> if (tags["tunnel"] == null) ways += Way(if (tags["waterway"] == "stream") 5 else 6, null, ids, g)
                    dist(g.first(), g.last()) < 1 && g.size > 3 -> areas += Area(tags["natural"] == "water", g)
                }
            }
            "relation" -> rings(outer).forEach { areas += Area(tags["natural"] == "water", it) }
        }
    }
    j.beginObject()
    while (j.hasNext()) when (j.nextName()) {
        "elements" -> { j.beginArray(); while (j.hasNext()) element(); j.endArray() }
        "remark" -> { val s = j.nextString(); if ("error" in s) throw java.io.IOException("Overpass: $s") }
        else -> j.skipValue()
    }
    j.endObject()
    return OsmData(ways, areas, places, pois)
}

/** Skleja kawałki granic w zamknięte pierścienie. */
fun rings(parts: List<List<P>>): List<List<P>> {
    val left = parts.toMutableList(); val out = ArrayList<List<P>>()
    fun same(a: P, b: P) = abs(a.lat - b.lat) < 1e-6 && abs(a.lon - b.lon) < 1e-6
    while (left.isNotEmpty()) {
        val c = left.removeAt(left.size - 1).toMutableList()
        while (!same(c.first(), c.last())) {
            val i = left.indexOfFirst { same(it.first(), c.last()) || same(it.last(), c.last()) }; if (i < 0) break
            val n = left.removeAt(i); c += (if (same(n.first(), c.last())) n else n.reversed()).drop(1)
        }
        if (same(c.first(), c.last()) && c.size > 3) out += c
    }
    return out
}

private const val LO = -64.0
private const val HI = 4160.0

private fun clipLine(q: DoubleArray): List<DoubleArray> {
    val out = ArrayList<DoubleArray>(); var cur = ArrayList<Double>()
    fun end() { if (cur.size >= 4) out += cur.toDoubleArray(); cur = ArrayList() }
    for (i in 0 until q.size / 2 - 1) {
        val x0 = q[2 * i]; val y0 = q[2 * i + 1]; val dx = q[2 * i + 2] - x0; val dy = q[2 * i + 3] - y0; var t0 = 0.0; var t1 = 1.0; var ok = true
        val ps = doubleArrayOf(-dx, dx, -dy, dy); val qs = doubleArrayOf(x0 - LO, HI - x0, y0 - LO, HI - y0)
        for (k in 0..3) if (ps[k] == 0.0) { if (qs[k] < 0) ok = false } else { val r = qs[k] / ps[k]; if (ps[k] < 0) t0 = max(t0, r) else t1 = min(t1, r) }
        if (!ok || t0 > t1) { end(); continue }
        if (t0 > 0) end()
        if (cur.isEmpty()) { cur += x0 + dx * t0; cur += y0 + dy * t0 }
        cur += x0 + dx * t1; cur += y0 + dy * t1
        if (t1 < 1) end()
    }
    end(); return out
}

private fun clipRing(q: DoubleArray): DoubleArray {
    var a = q
    for (side in 0..3) {
        val ax = side and 1; val lim = if (side < 2) LO else HI; val o = ArrayList<Double>(); val n = a.size / 2
        fun inside(i: Int) = if (side < 2) a[2 * i + ax] >= lim else a[2 * i + ax] <= lim
        for (i in 0 until n) {
            val p = (i + n - 1) % n
            if (inside(i) != inside(p)) { val u = (lim - a[2 * p + ax]) / (a[2 * i + ax] - a[2 * p + ax]); o += a[2 * p] + (a[2 * i] - a[2 * p]) * u; o += a[2 * p + 1] + (a[2 * i + 1] - a[2 * p + 1]) * u }
            if (inside(i)) { o += a[2 * i]; o += a[2 * i + 1] }
        }
        a = o.toDoubleArray(); if (a.size < 6) return DoubleArray(0)
    }
    return a
}

/** Kafelek mapy dla licznika, format BMT1 (opis w PROTOCOL.md). */
fun buildTile(t: TileId, d: OsmData): ByteArray {
    val upm = 4096 / (40075016.7 * cos(Math.toRadians((t.north + t.south) / 2)) / 8192)
    fun loc(p: List<P>) = DoubleArray(p.size * 2).also { a -> p.forEachIndexed { i, q -> val (x, y) = tileXY(q); a[2 * i] = (x - t.x) * 4096; a[2 * i + 1] = (y - t.y) * 4096 } }
    val names = LinkedHashMap<String, Int>(); val body = Out(); var n = 0
    fun put(kind: Int, name: String?, q: DoubleArray, tol: Double) {
        val k = if (q.size == 2) intArrayOf(0) else simplify(q, tol * upm); if (k.size > 65000) return
        val ni = if (name == null || (name !in names && names.size >= 60000)) 0xffff else names.getOrPut(name) { names.size }
        body.u8(kind); body.u16(ni); body.u16(k.size); var x = 0; var y = 0
        for (i in k) { val a = q[2 * i].roundToInt(); val b = q[2 * i + 1].roundToInt(); body.zig(a - x); body.zig(b - y); x = a; y = b }
        n++
    }
    for (a in d.areas) { val q = loc(if (a.ring.size > 1) a.ring.dropLast(1) else a.ring); val c = clipRing(q); if (c.size >= 6) { val w = c.filterIndexed { i, _ -> i % 2 == 0 }; val h = c.filterIndexed { i, _ -> i % 2 == 1 }; if ((w.max() - w.min()) * (h.max() - h.min()) > 400 * upm * upm) put(if (a.water) 8 else 7, null, closeRing(c), 5.0) } }
    for (w in d.ways) for (c in clipLine(loc(w.pts))) put(w.kind, if (w.kind < 4) w.name else null, c, if (w.kind < 3) 2.0 else 4.0)
    for (p in d.places) { val q = loc(listOf(p.p)); if (q[0] in 0.0..4095.99 && q[1] in 0.0..4095.99) put(if (p.big) 9 else 10, p.name, q, 0.0) }
    for (p in d.pois) { val q = loc(listOf(p.p)); if (q[0] in 0.0..4095.99 && q[1] in 0.0..4095.99) put(p.type, p.name, q, 0.0) }
    val siec = siecDrog(t, d) { if (it !in names && names.size >= 60000) 0xffff else names.getOrPut(it) { names.size } }
    // siec dróg na końcu: starszy program licznika jej nie czyta, a mapę rysuje jak dotąd
    return Out().apply { raw("BMT1".toByteArray()); i32(t.x); i32(t.y); u16(names.size); i32(n); names.keys.forEach { str(it) }; raw(body.bytes()); if (siec != null) { val od = bytes().size; raw(siec); i32(od); raw("GRF1".toByteArray()) } }.bytes()
}

// DP potrzebuje dwoch roznych koncow; dzielimy pierscien w najdalszym punkcie
private fun closeRing(c: DoubleArray): DoubleArray { val n = c.size / 2; var b = 0; var m = -1.0; for (i in 0 until n) { val d = hypot(c[2 * i] - c[0], c[2 * i + 1] - c[1]); if (d > m) { m = d; b = i } }; val i = (b / 2).coerceAtLeast(0); return DoubleArray(c.size) { c[(it + 2 * i) % c.size] } }
