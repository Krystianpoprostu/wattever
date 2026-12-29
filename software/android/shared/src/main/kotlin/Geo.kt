package pl.licznik.core

import kotlin.math.*

data class P(val lat: Double, val lon: Double, val ele: Double = Double.NaN)

const val M_LAT = 111194.9
fun mLon(lat: Double) = M_LAT * cos(Math.toRadians(lat))
fun dist(a: P, b: P): Double = hypot((b.lat - a.lat) * M_LAT, (b.lon - a.lon) * mLon((a.lat + b.lat) / 2))

data class TileId(val x: Int, val y: Int, val z: Int = 13) {
    val parent get() = TileId(x shr 1, y shr 1, z - 1)
    val west get() = x / 2.0.pow(z) * 360 - 180
    val east get() = TileId(x + 1, y, z).west
    val north get() = Math.toDegrees(atan(sinh(PI * (1 - 2 * y / 2.0.pow(z)))))
    val south get() = TileId(x, y + 1, z).north
}

fun tileXY(p: P, z: Int = 13): Pair<Double, Double> {
    val n = 2.0.pow(z); val s = Math.toRadians(p.lat)
    return (p.lon + 180) / 360 * n to (1 - ln(tan(s) + 1 / cos(s)) / PI) / 2 * n
}

fun tileOf(p: P, z: Int = 13) = tileXY(p, z).let { TileId(floor(it.first).toInt(), floor(it.second).toInt(), z) }

/** Kafelki w promieniu [m] metrów od linii. */
fun corridor(pts: List<P>, m: Double): Set<TileId> {
    val out = LinkedHashSet<TileId>()
    fun add(p: P) { val dy = m / M_LAT; val dx = m / mLon(p.lat); val a = tileOf(P(p.lat + dy, p.lon - dx)); val b = tileOf(P(p.lat - dy, p.lon + dx)); for (x in a.x..b.x) for (y in a.y..b.y) out += TileId(x, y) }
    for (i in pts.indices) {
        if (i > 0) { val a = pts[i - 1]; val b = pts[i]; val n = (dist(a, b) / 500).toInt(); for (k in 1..n) add(P(a.lat + (b.lat - a.lat) * k / (n + 1), a.lon + (b.lon - a.lon) * k / (n + 1))) }
        add(pts[i])
    }
    return out
}

/** Douglas-Peucker na tablicy x,y,x,y; zwraca indeksy zachowanych punktów. */
fun simplify(xy: DoubleArray, tol: Double): IntArray {
    val n = xy.size / 2
    if (n < 3) return IntArray(n) { it }
    val keep = BooleanArray(n); keep[0] = true; keep[n - 1] = true
    val st = ArrayDeque<Int>(); st.add(0); st.add(n - 1)
    while (st.isNotEmpty()) {
        val b = st.removeLast(); val a = st.removeLast(); val ax = xy[2 * a]; val ay = xy[2 * a + 1]; val dx = xy[2 * b] - ax; val dy = xy[2 * b + 1] - ay; val l = dx * dx + dy * dy
        var m = tol; var k = -1
        for (i in a + 1 until b) { val x = xy[2 * i] - ax; val y = xy[2 * i + 1] - ay; val u = if (l > 0) ((x * dx + y * dy) / l).coerceIn(0.0, 1.0) else 0.0; val d = hypot(x - u * dx, y - u * dy); if (d > m) { m = d; k = i } }
        if (k > 0) { keep[k] = true; st.add(a); st.add(k); st.add(k); st.add(b) }
    }
    return (0 until n).filter { keep[it] }.toIntArray()
}

class Out {
    private val b = java.io.ByteArrayOutputStream()
    fun u8(v: Int) = b.write(v and 255)
    fun u16(v: Int) { u8(v); u8(v shr 8) }
    fun i32(v: Int) { u16(v); u16(v shr 16) }
    fun f32(v: Float) = i32(v.toRawBits())
    fun raw(v: ByteArray) = b.write(v, 0, v.size)
    fun str(s: String) { var t = s; while (t.toByteArray().size > 120) t = t.dropLast(1); val e = t.toByteArray(); u8(e.size); raw(e) }
    fun zig(v: Int) { var r = (v shl 1) xor (v shr 31); while (r and 127.inv() != 0) { u8((r and 127) or 128); r = r ushr 7 }; u8(r) }
    fun bytes(): ByteArray = b.toByteArray()
}
