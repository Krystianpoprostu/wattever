package pl.licznik.core

import kotlin.math.*

/**
 * Sieć dróg jednego kafelka, z której licznik sam liczy objazd (sekcja GRF1, opis w PROTOCOL.md).
 * Węzły to skrzyżowania, końce dróg i przecięcia z brzegiem kafelka. Punkt na brzegu wychodzi w obu sąsiadach identyczny, bo liczy się we współrzędnych całego świata.
 */
internal fun siecDrog(t: TileId, d: OsmData, nazwa: (String) -> Int): ByteArray? {
    class Kr(val a: Int, val b: Int, val n: Int, val koszt: Int, val fl: Int, val sr: List<Long>)
    fun kl(x: Long, y: Long) = (x shl 32) or y
    val wez = LinkedHashMap<Long, Int>(); val kr = ArrayList<Kr>(); val x0 = t.x * 4096L; val y0 = t.y * 4096L
    fun krawedz(w: Way, p: List<Long>) {
        if (p.size < 2) return
        if (p.first() == p.last()) { if (p.size >= 4) { krawedz(w, p.subList(0, p.size / 2 + 1)); krawedz(w, p.subList(p.size / 2, p.size)) }; return }
        val xy = DoubleArray(p.size * 2) { val q = p[it / 2]; (if (it % 2 == 0) q shr 32 else q and 0xffffffffL).toDouble() }
        val k = simplify(xy, 3.0); val sr = k.drop(1).dropLast(1).map { p[it] }; val a = wez.getOrPut(p.first()) { wez.size }; val b = wez.getOrPut(p.last()) { wez.size }
        kr += Kr(a, b, w.name?.let(nazwa) ?: 0xffff, (w.cost * 16).roundToInt().coerceIn(1, 255), (if (w.dir >= 0) 1 else 0) or (if (w.dir <= 0) 2 else 0), sr)
    }
    for (w in d.przejezdne) {
        if (w.pts.maxOf { it.lon } < t.west || w.pts.minOf { it.lon } > t.east || w.pts.maxOf { it.lat } < t.south || w.pts.minOf { it.lat } > t.north) continue
        val g = w.pts.map { val (x, y) = tileXY(it); x * 4096 to y * 4096 }; var cur = ArrayList<Long>()
        fun pt(q: Pair<Double, Double>) = kl(q.first.roundToLong(), q.second.roundToLong())
        for (i in 1 until g.size) {
            val (ax, ay) = g[i - 1]; val (bx, by) = g[i]; val c = ArrayList<Pair<Double, Long>>()  // przecięcia z siatką kafelków
            fun tn(a: Double, b: Double, f: (Double, Double) -> Long) { if (a == b) return; for (k in (floor(min(a, b) / 4096).toLong() + 1)..(ceil(max(a, b) / 4096).toLong() - 1)) { val u = (k * 4096.0 - a) / (b - a); c += u to f(u, k * 4096.0) } }
            tn(ax, bx) { u, k -> kl(k.toLong(), (ay + (by - ay) * u).roundToLong()) }; tn(ay, by) { u, k -> kl((ax + (bx - ax) * u).roundToLong(), k.toLong()) }
            c.sortBy { it.first }; var u0 = 0.0; var od = pt(g[i - 1]); val kon = pt(g[i])
            for (j in 0..c.size) {
                val u1 = if (j < c.size) c[j].first else 1.0; val dok = if (j < c.size) c[j].second else kon; val m = (u0 + u1) / 2
                val tu = floor((ax + (bx - ax) * m) / 4096).toInt() == t.x && floor((ay + (by - ay) * m) / 4096).toInt() == t.y
                if (tu) { if (cur.isEmpty()) cur += od; if (cur.last() != dok) cur += dok }
                if (!tu || j < c.size || i == g.lastIndex || w.ids[i] in d.skrzyzowania) { krawedz(w, cur); cur = ArrayList() }
                u0 = u1; od = dok
            }
        }
    }
    if (kr.isEmpty() || wez.size > 65000) return null
    return Out().apply {
        raw("GRF1".toByteArray()); i32(wez.size); var x = x0; var y = y0
        for (q in wez.keys) { val a = q shr 32; val b = q and 0xffffffffL; zig((a - x).toInt()); zig((b - y).toInt()); x = a; y = b }
        i32(kr.size); val w = wez.keys.toLongArray(); var pop = 0
        for (e in kr) {
            zig(e.a - pop); zig(e.b - e.a); pop = e.a; u16(e.n); u8(e.koszt); u8(e.fl); zig(e.sr.size); x = w[e.a] shr 32; y = w[e.a] and 0xffffffffL
            for (q in e.sr) { val a = q shr 32; val b = q and 0xffffffffL; zig((a - x).toInt()); zig((b - y).toInt()); x = a; y = b }
        }
    }.bytes()
}
