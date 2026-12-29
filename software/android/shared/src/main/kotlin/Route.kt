package pl.licznik.core

import java.io.InputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import kotlin.math.*

class Gpx(val name: String, val pts: List<P>)
class Cue(val index: Int, val turn: Int, val name: String)

fun parseGpx(s: InputStream): Gpx {
    val trk = ArrayList<P>(); val rte = ArrayList<P>(); var name = ""; val stack = ArrayList<String>(); val txt = StringBuilder(); var lat = 0.0; var lon = 0.0; var ele = Double.NaN
    SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().parse(s, object : DefaultHandler() {
        fun tag(l: String?, q: String?) = (if (l.isNullOrEmpty()) q ?: "" else l).substringAfter(':')
        override fun resolveEntity(p: String?, sys: String?) = InputSource(java.io.StringReader(""))
        override fun startElement(u: String?, l: String?, q: String?, a: Attributes) { val t = tag(l, q); stack += t; txt.setLength(0); if (t == "trkpt" || t == "rtept") { lat = a.getValue("lat").toDouble(); lon = a.getValue("lon").toDouble(); ele = Double.NaN } }
        override fun characters(c: CharArray, st: Int, n: Int) { txt.append(c, st, n) }
        override fun endElement(u: String?, l: String?, q: String?) {
            val t = tag(l, q); stack.removeAt(stack.size - 1); val up = stack.lastOrNull()
            when (t) { "ele" -> ele = txt.toString().trim().toDoubleOrNull() ?: Double.NaN; "name" -> if (up == "trk" || up == "rte" || (up == "metadata" && name.isEmpty())) name = txt.toString().trim(); "trkpt" -> trk += P(lat, lon, ele); "rtept" -> rte += P(lat, lon, ele) }
            txt.setLength(0)
        }
    })
    val p = (if (trk.size > 1) trk else rte).filter { abs(it.lat) < 85 && abs(it.lon) <= 180 }
    require(p.size > 1) { tr("Plik GPX nie zawiera trasy", "The GPX file contains no route") }
    return Gpx(name.ifBlank { tr("Trasa", "Route") }, p)
}

fun length(p: List<P>) = (1 until p.size).sumOf { dist(p[it - 1], p[it]) }

fun ascent(p: List<P>): Double {
    if (p.any { it.ele.isNaN() }) return Double.NaN
    // jak w liczniku: probki co 20 m, srednia z 180 m, histereza 2 m
    val raw = ArrayList<Double>(); var d = 0.0; var next = 0.0
    for (i in 1 until p.size) { val l = dist(p[i - 1], p[i]); while (next <= d + l) { raw += p[i - 1].ele + (p[i].ele - p[i - 1].ele) * (if (l > 0) (next - d) / l else 0.0); next += 20 }; d += l }
    if (raw.isEmpty()) return 0.0
    var a = 0.0; var lo = Double.NaN; var hi = 0.0
    for (i in raw.indices) { val v = raw.subList(maxOf(0, i - 4), minOf(raw.size, i + 5)).average(); if (lo.isNaN()) { lo = v; hi = v }; if (v > hi) { if (v - lo > 2) { a += v - max(hi, lo); hi = v } } else if (hi - v > 2) { lo = v; hi = v } }
    return a
}

/** Zagęszcza długie odcinki (profil wysokości) i usuwa zbędne punkty. */
fun tidy(p: List<P>): List<P> {
    val u = ArrayList<P>(); for (q in p) if (u.isEmpty() || dist(u.last(), q) > .5) u += q
    require(u.size > 1) { tr("Trasa ma zerową długość", "The route has zero length") }
    val kx = mLon(u[0].lat); val xy = DoubleArray(u.size * 2) { val q = u[it / 2]; if (it % 2 == 0) (q.lon - u[0].lon) * kx else (q.lat - u[0].lat) * M_LAT }
    var tol = 1.5; var keep: IntArray
    do { keep = simplify(xy, tol); tol *= 1.5 } while (keep.size > 25000)
    val set = keep.toHashSet(); val out = ArrayList<P>(); var last = 0.0; var d = 0.0; val gap = max(40.0, length(u) / 25000)
    for (i in u.indices) { if (i > 0) d += dist(u[i - 1], u[i]); if (i in set || d - last >= gap) { out += u[i]; last = d } }
    return out
}

class Roads(data: Collection<OsmData>) {
    private class S(val a: P, val b: P, val name: String?, val surf: Int)
    private val seg = HashMap<Long, ArrayList<S>>(); private val jun = HashMap<Long, ArrayList<P>>(); private val c = .003
    private fun k(la: Int, lo: Int) = la.toLong() shl 32 or (lo.toLong() and 0xffffffffL)
    private fun cell(v: Double) = floor(v / c).toInt()
    init {
        val deg = HashMap<Long, Int>(); val pos = HashMap<Long, P>(); val seen = HashSet<String>()
        for (d in data) for (w in d.ways) {
            if (w.kind > 3 || w.ids.isNotEmpty() && !seen.add("${w.ids.firstOrNull()}/${w.ids.getOrNull(1)}/${w.ids.lastOrNull()}/${w.ids.size}")) continue
            if (w.ids.size == w.pts.size) for (i in w.ids.indices) { deg.merge(w.ids[i], if (i == 0 || i == w.ids.lastIndex) 1 else 2, Int::plus); pos[w.ids[i]] = w.pts[i] }
            for (i in 1 until w.pts.size) { val a = w.pts[i - 1]; val b = w.pts[i]; val s = S(a, b, w.name, w.surf); for (y in cell(min(a.lat, b.lat))..cell(max(a.lat, b.lat))) for (x in cell(min(a.lon, b.lon))..cell(max(a.lon, b.lon))) seg.getOrPut(k(y, x)) { ArrayList() } += s }
        }
        for ((id, n) in deg) if (n >= 3) pos[id]!!.let { jun.getOrPut(k(cell(it.lat), cell(it.lon))) { ArrayList() } += it }
    }
    private fun <T> around(m: Map<Long, List<T>>, p: P) = (-1..1).flatMap { y -> (-1..1).flatMap { x -> m[k(cell(p.lat) + y, cell(p.lon) + x)] ?: emptyList() } }
    fun junction(p: P, r: Double) = around(jun, p).any { dist(it, p) < r }
    fun name(p: P, to: P) = seg(p, to)?.name
    fun surface(p: P, to: P) = seg(p, to)?.surf ?: 0
    private fun seg(p: P, to: P): S? {
        val kx = mLon(p.lat); val hx = (to.lon - p.lon) * kx; val hy = (to.lat - p.lat) * M_LAT; val h = hypot(hx, hy).coerceAtLeast(.01); var best = 14.0; var n: S? = null
        for (s in around(seg, p)) { val x = (s.a.lon - p.lon) * kx; val y = (s.a.lat - p.lat) * M_LAT; val dx = (s.b.lon - s.a.lon) * kx; val dy = (s.b.lat - s.a.lat) * M_LAT; val l = dx * dx + dy * dy; if (l == 0.0) continue; val u = (-(x * dx + y * dy) / l).coerceIn(0.0, 1.0); val d = hypot(x + u * dx, y + u * dy) + 20 * (1 - abs(dx * hx + dy * hy) / sqrt(l) / h); if (d < best) { best = d; n = s } }
        return n
    }
    val empty get() = seg.isEmpty()
}

fun cues(p: List<P>, roads: Roads?): List<Cue> {
    val d = DoubleArray(p.size); for (i in 1 until p.size) d[i] = d[i - 1] + dist(p[i - 1], p[i])
    fun at(x: Double): P { var i = java.util.Arrays.binarySearch(d, x); if (i < 0) i = -i - 1; i = i.coerceIn(1, p.lastIndex); val q = d[i] - d[i - 1]; val u = if (q > 0) ((x - d[i - 1]) / q).coerceIn(0.0, 1.0) else 0.0; return P(p[i - 1].lat + (p[i].lat - p[i - 1].lat) * u, p[i - 1].lon + (p[i].lon - p[i - 1].lon) * u) }
    fun brg(a: P, b: P) = Math.toDegrees(atan2((b.lon - a.lon) * mLon(a.lat), (b.lat - a.lat) * M_LAT))
    val out = ArrayList<Pair<Int, Double>>(); val hasRoads = roads != null && !roads.empty
    for (i in 1 until p.lastIndex) {
        if (d[i] < 15 || d.last() - d[i] < 15) continue
        val t = ((brg(at(d[i] + 4), at(d[i] + 22)) - brg(at(d[i] - 22), at(d[i] - 4)) + 540) % 360 + 360) % 360 - 180
        if (abs(t) < (if (hasRoads) 32 else 45) || (hasRoads && !roads!!.junction(p[i], 9.0))) continue
        val l = out.lastOrNull()
        if (l != null && d[i] - d[l.first] < 45) { if (abs(t) > abs(l.second)) out[out.lastIndex] = i to t } else out += i to t
    }
    return out.map { (i, t) -> Cue(i, (t / 2).roundToInt().coerceIn(-90, 90), roads?.name(at(d[i] + 30), at(d[i] + 36)) ?: "") }
}

/** Trasa dla licznika, format BMR1. */
fun buildRoute(name: String, raw: List<P>, roads: Roads?): ByteArray {
    val p = tidy(raw); val c = cues(p, roads).take(4000)
    return Out().apply {
        raw("BMR1".toByteArray()); i32(p.size); u16(c.size); str(name); f32(length(p).toFloat())
        for (q in p) { i32((q.lat * 1e7).roundToInt()); i32((q.lon * 1e7).roundToInt()); u16(if (q.ele.isNaN()) 0x7fff else (q.ele * 5).roundToInt().coerceIn(-32000, 32000)) }
        for (q in c) { i32(q.index); u8(q.turn); str(q.name) }
    }.bytes()
}
