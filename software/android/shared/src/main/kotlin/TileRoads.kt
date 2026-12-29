package pl.licznik.core

import java.io.IOException
import java.util.zip.GZIPInputStream
import kotlin.math.*

/** Droga z kafelka z14, dostępna dla roweru. [xy] to pary współrzędnych w kafelku (0..4096), [poziom] 0 oznacza ziemię, inny most albo tunel. */
class Linia(val xy: IntArray, val kind: Int, val surf: Int, val dir: Int, val cost: Double, val poziom: Int = 0)

private val KLASY = mapOf("trunk" to (0 to 4.0), "primary" to (0 to 1.9), "secondary" to (1 to 1.4), "tertiary" to (1 to 1.12), "minor" to (2 to 1.0), "service" to (2 to 1.5), "track" to (3 to 1.0), "path" to (3 to 1.0))
private val WOLNO = setOf("yes", "designated", "permissive")
/** Te same zasady, co przy danych OSM ([costOf]); null, gdy rowerem nie wolno albo to nie droga. */
private fun linia(t: Map<String, String>, xy: IntArray): Linia? {
    val kl = t["class"]; val sub = t["subclass"]; val rower = t["bicycle"]; var (kind, c) = KLASY[kl] ?: return null
    if (rower == "no" || rower == "use_sidepath" || rower == "dismount" || (t["access"] == "no" && rower !in WOLNO) || t["expressway"] == "1" || t["indoor"] == "1") return null
    if (kl == "service" && t["service"] != null && t["service"] != "alley") return null
    if (kl == "path") c = when (sub) { "cycleway" -> .85; "path", null -> 1.0; "pedestrian" -> 1.25; "footway" -> if (rower in WOLNO) 1.25 else return null; else -> return null }
    val s = when (t["surface"]) { "paved" -> 1; "unpaved" -> if (kl == "path") 3 else 2; else -> if (kl == "track") 2 else if (kl == "path" && sub != "cycleway" && sub != "pedestrian" && sub != "footway") 3 else 1 }
    val p = when (t["brunnel"]) { "bridge" -> 10 + (t["layer"]?.toIntOrNull() ?: 1); "tunnel" -> -10 + (t["layer"]?.toIntOrNull() ?: -1); else -> 0 }
    return Linia(xy, kind, s, t["oneway"]?.toIntOrNull()?.coerceIn(-1, 1) ?: 0, c, p)
}
fun drogiKafelka(dane: ByteArray): List<Linia> {
    val o = ArrayList<Linia>(); val b = if (dane.size > 2 && dane[0] == 0x1f.toByte() && dane[1] == 0x8b.toByte()) GZIPInputStream(dane.inputStream()).use { it.readBytes() } else dane; val g = Pb(b)
    while (g.i < g.n) { val k = g.v().toInt(); if (k ushr 3 != 3 || k and 7 != 2) { g.skip(k and 7); continue }
        val l = g.sub(); var nazwa = ""; val klucze = ArrayList<String>(); val wart = ArrayList<String>(); val ob = ArrayList<Pb>(); var roz = 4096
        while (l.i < l.n) { val q = l.v().toInt(); when (q ushr 3) { 1 -> { nazwa = l.text(); if (nazwa != "transportation") break }; 2 -> ob += l.sub(); 3 -> klucze += l.text(); 4 -> { val e = l.sub(); var s = ""; while (e.i < e.n) { val h = e.v().toInt(); if (h ushr 3 == 1) s = e.text() else if (h and 7 == 0) { val v = e.v(); s = (if (h ushr 3 == 6) (v ushr 1) xor -(v and 1) else v).toString() } else e.skip(h and 7) }; wart += s }; 5 -> roz = l.v().toInt(); else -> l.skip(q and 7) } }
        if (nazwa != "transportation") continue; val sk = 4096.0 / roz
        for (f in ob) {
            val tag = HashMap<String, String>(); var typ = 0; var geo: Pb? = null
            while (f.i < f.n) { val q = f.v().toInt(); when (q ushr 3) { 2 -> { val e = f.sub(); while (e.i < e.n) { val a = e.v().toInt(); val c = e.v().toInt(); if (a in klucze.indices && c in wart.indices) tag[klucze[a]] = wart[c] } }; 3 -> typ = f.v().toInt(); 4 -> geo = f.sub(); else -> f.skip(q and 7) } }
            if (typ != 2) continue; val e = geo ?: continue; var x = 0; var y = 0; var cz = ArrayList<Int>(); fun zz() = e.v().toInt().let { (it ushr 1) xor -(it and 1) }
            fun daj() { if (cz.size >= 4) linia(tag, cz.toIntArray())?.let { o += it }; cz = ArrayList() }
            while (e.i < e.n) { val q = e.v().toInt(); if (q and 7 !in 1..2) throw IOException("pbf"); repeat(q ushr 3) { x += zz(); y += zz(); if (q and 7 == 1) daj(); cz += (x * sk).roundToInt(); cz += (y * sk).roundToInt() } }; daj()
        }
    }
    return o
}

/** Odcinek drogi między skrzyżowaniami, w tych samych współrzędnych co [Linia]. */
internal class Odcinek(val xy: IntArray, val l: Linia)
/**
 * Kafelek nie mówi, które drogi się łączą, a wspólne punkty bywają z niego usunięte. Skrzyżowanie jest więc tam, gdzie linie na tym samym poziomie przecinają się albo gdzie koniec jednej dotyka drugiej.
 * Wszystko poza kafelkiem jest obcinane dokładnie na brzegu, więc sąsiednie kafelki schodzą się w tych samych punktach.
 */
internal fun pociete(linie: List<Linia>): List<Odcinek> {
    class L(val x: DoubleArray, val y: DoubleArray, val l: Linia) { val ciecia = ArrayList<Double>() }  // ciecie: numer odcinka + ulamek
    val w = ArrayList<L>()
    for (l in linie) { var cx = ArrayList<Double>(); var cy = ArrayList<Double>(); fun daj() { if (cx.size > 1) w += L(cx.toDoubleArray(), cy.toDoubleArray(), l); cx = ArrayList(); cy = ArrayList() }
        for (i in 1 until l.xy.size / 2) { val ax = l.xy[2 * i - 2].toDouble(); val ay = l.xy[2 * i - 1].toDouble(); val dx = l.xy[2 * i] - ax; val dy = l.xy[2 * i + 1] - ay; var u0 = 0.0; var u1 = 1.0
            fun tnij(p: Double, q: Double) { if (p == 0.0) { if (q < 0) u1 = -1.0 } else { val r = q / p; if (p < 0) u0 = max(u0, r) else u1 = min(u1, r) } }
            tnij(-dx, ax); tnij(dx, 4096 - ax); tnij(-dy, ay); tnij(dy, 4096 - ay); if (u0 >= u1) { daj(); continue }
            if (u0 > 0 || cx.isEmpty()) { daj(); cx += ax + dx * u0; cy += ay + dy * u0 }; cx += ax + dx * u1; cy += ay + dy * u1; if (u1 < 1) daj() }
        daj() }
    val B = 64; val n = 4096 / B + 1; val siatka = arrayOfNulls<ArrayList<Long>>(n * n); fun kl(v: Double) = (v / B).toInt().coerceIn(0, n - 1)
    for ((k, a) in w.withIndex()) for (i in 1 until a.x.size) for (gx in kl(min(a.x[i - 1], a.x[i]) - TOL)..kl(max(a.x[i - 1], a.x[i]) + TOL)) for (gy in kl(min(a.y[i - 1], a.y[i]) - TOL)..kl(max(a.y[i - 1], a.y[i]) + TOL)) (siatka[gy * n + gx] ?: ArrayList<Long>(8).also { siatka[gy * n + gx] = it }) += (k.toLong() shl 32) or i.toLong()
    // koniec linii dotyka innej drogi, takze gdy jest to koniec mostu
    for ((k, a) in w.withIndex()) for (kon in intArrayOf(0, a.x.size - 1)) { val px = a.x[kon]; val py = a.y[kon]
        for (q in siatka[kl(py) * n + kl(px)] ?: continue) { val m = (q shr 32).toInt(); val i = q.toInt(); if (m == k) continue; val b = w[m]; val dx = b.x[i] - b.x[i - 1]; val dy = b.y[i] - b.y[i - 1]; val l = dx * dx + dy * dy; if (l == 0.0) continue; val u = (((px - b.x[i - 1]) * dx + (py - b.y[i - 1]) * dy) / l).coerceIn(0.0, 1.0); if (hypot(b.x[i - 1] + u * dx - px, b.y[i - 1] + u * dy - py) < TOL) b.ciecia += i - 1 + u } }
    for (c in siatka) { val s = c ?: continue; for (f in s.indices) { val k = (s[f] shr 32).toInt(); val i = s[f].toInt(); val a = w[k]; for (h in f + 1 until s.size) { val m = (s[h] shr 32).toInt(); if (m == k) continue; val b = w[m]; if (b.l.poziom != a.l.poziom) continue; val j = s[h].toInt()
        val ax = a.x[i] - a.x[i - 1]; val ay = a.y[i] - a.y[i - 1]; val bx = b.x[j] - b.x[j - 1]; val by = b.y[j] - b.y[j - 1]; val d = ax * by - ay * bx; if (abs(d) < 1e-9) continue; val ex = b.x[j - 1] - a.x[i - 1]; val ey = b.y[j - 1] - a.y[i - 1]; val u = (ex * by - ey * bx) / d; val v = (ex * ay - ey * ax) / d
        if (u in 0.0..1.0 && v in 0.0..1.0) { a.ciecia += i - 1 + u; b.ciecia += j - 1 + v } } } }
    val o = ArrayList<Odcinek>()
    for (a in w) { val kon = a.x.size - 1.0; val c = (a.ciecia + listOf(0.0, kon)).sorted()
        fun px(t: Double) = t.toInt().coerceAtMost(a.x.size - 2).let { a.x[it] + (a.x[it + 1] - a.x[it]) * (t - it) }
        fun py(t: Double) = t.toInt().coerceAtMost(a.x.size - 2).let { a.y[it] + (a.y[it + 1] - a.y[it]) * (t - it) }
        var t0 = 0.0
        for (t in c) { if (t - t0 < 1e-9) continue; if (hypot(px(t) - px(t0), py(t) - py(t0)) < 1.0 && t - t0 < 1 && t < kon) continue; val z = ArrayList<Int>(); z += px(t0).roundToInt(); z += py(t0).roundToInt(); for (i in floor(t0).toInt() + 1 until ceil(t).toInt()) { z += a.x[i].roundToInt(); z += a.y[i].roundToInt() }; z += px(t).roundToInt(); z += py(t).roundToInt(); o += Odcinek(z.toIntArray(), a.l); t0 = t } }
    return o
}
private const val TOL = 3.0  // ok. metra
