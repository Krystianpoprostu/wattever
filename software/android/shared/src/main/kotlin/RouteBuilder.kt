package pl.licznik.core

import java.util.PriorityQueue
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.*

enum class Teren { DOWOLNA, ASFALT, SZUTER, LAS }
/** [skad]: skąd wieje, w stopniach; [sila] w km/h. */
class Wiatr(val skad: Double, val sila: Double)
/** Średni wiatr w czasie jazdy, liczony jako wektor, bo kierunków nie da się uśredniać wprost. */
fun wiatrNa(w: Prognoza, start: Long, sekund: Double): Wiatr {
    val a = ((start - w.t0) / 3600).toInt().coerceIn(0, w.godzin - 1); val b = ((start + sekund - w.t0) / 3600).toInt().coerceIn(a, w.godzin - 1); var x = 0.0; var y = 0.0; var s = 0.0
    for (h in a..b) { val k = Math.toRadians(w.skad[0][h]); x += w.wiatr[0][h] * sin(k); y += w.wiatr[0][h] * cos(k); s += w.wiatr[0][h] }
    return Wiatr((Math.toDegrees(atan2(x, y)) + 360) % 360, s / (b - a + 1))
}

/** [pod]: czy ruszać pod wiatr. [przystanki] w kolejności jazdy; bez pętli ostatni jest celem. */
class Zamowienie(val start: P, val metry: Double, val petla: Boolean, val teren: Teren, val wiatr: Wiatr?, val wariant: Int = 0, val byly: List<List<P>> = emptyList(), val pod: Boolean = petla, val przystanki: List<P> = emptyList())
/** [udzial]: ile trasy (0..1) ma nawierzchnię 0 nieznaną, 1 twardą, 2 szuter, 3 ziemię. [powtorka]: ile metrów biegnie drogą przejechaną już wcześniej. [polowa1], [polowa2]: średni wiatr w plecy (od -1 do 1) w pierwszej i drugiej połowie. [znana]: jaka część (0..1) pokrywa się z trasami pokazanymi wcześniej. [naw]: nawierzchnia każdego odcinka [linia]. */
class Propozycja(val linia: List<P>, val metry: Double, val udzial: DoubleArray, val powtorka: Double, val glowne: Double, val polowa1: Double, val polowa2: Double, val znana: Double = 0.0, val naw: IntArray = IntArray(0))

private class Li { var a = IntArray(1024); var n = 0; operator fun get(i: Int) = a[i]; operator fun set(i: Int, v: Int) { a[i] = v }; fun add(v: Int) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v } }
private class Lf { var a = FloatArray(1024); var n = 0; operator fun get(i: Int) = a[i]; fun add(v: Float) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v } }

/** Sieć dróg zwinięta do skrzyżowań. Zajmuje mało pamięci nawet przy setkach kafelków. */
internal class Siec(srodek: P) {
    val kom = HashSet<TileId>(); private val la0 = srodek.lat; private val lo0 = srodek.lon; private val kx = mLon(la0)
    private val nr = HashMap<Long, Int>(); private val x = Lf(); private val y = Lf(); private val glowa = Li()
    private val ea = Li(); private val eb = Li(); private val nast = Li(); private val dl = Lf(); private val klasa = Lf(); private val rodz = Li(); private val naw = Li(); private val kier = Li(); private val hA = Lf(); private val hB = Lf(); private val geo = ArrayList<IntArray>()
    val wezlow get() = x.n; private val krawedzi get() = ea.n
    fun px(p: P) = (p.lon - lo0) * kx; fun py(p: P) = (p.lat - la0) * M_LAT; fun punkt(px: Double, py: Double) = P(la0 + py / M_LAT, lo0 + px / kx)
    /** Punkty bliżej niż ok. metra to to samo skrzyżowanie. */
    private fun wezel(t: TileId, kx: Int, ky: Int, p: P): Int { val gx = (t.x * 4096L + kx) / 4; val gy = (t.y * 4096L + ky) / 4; val qx = px(p); val qy = py(p); var naj = 1.5; var o = -1
        for (i in -1L..1L) for (j in -1L..1L) { val v = nr[(gx + i) shl 32 or (gy + j)] ?: continue; val d = hypot(x[v] - qx, y[v] - qy); if (d < naj) { naj = d; o = v } }
        if (o < 0) { o = nowy(p); nr[gx shl 32 or gy] = o }; return o }
    private fun nowy(p: P): Int { x.add(px(p).toFloat()); y.add(py(p).toFloat()); glowa.add(-1); return x.n - 1 }

    /** Dokłada kafelek z14. */
    fun dodaj(t: TileId, l: List<Linia>) {
        if (!kom.add(t)) return; val m = 2.0.pow(t.z)
        for (o in pociete(l)) {
            val n = o.xy.size / 2; val g = IntArray(n * 2) { val i = it / 2; if (it % 2 == 0) (Math.toDegrees(atan(sinh(PI * (1 - 2 * (t.y + o.xy[2 * i + 1] / 4096.0) / m)))) * 1e7).roundToInt() else (((t.x + o.xy[2 * i] / 4096.0) / m * 360 - 180) * 1e7).roundToInt() }
            krawedz(wezel(t, o.xy[0], o.xy[1], pkt(g, 0)), wezel(t, o.xy[2 * n - 2], o.xy[2 * n - 1], pkt(g, n - 1)), g, o.l.cost.toFloat(), o.l.kind, o.l.surf, o.l.dir)
        }
    }
    private fun pkt(g: IntArray, i: Int) = P(g[2 * i] / 1e7, g[2 * i + 1] / 1e7)
    private fun krawedz(a: Int, b: Int, g: IntArray, kl: Float, kind: Int, surf: Int, dir: Int) {
        if (a == b) return; val n = g.size / 2; var l = 0.0; for (i in 1 until n) l += dist(pkt(g, i - 1), pkt(g, i)); fun kurs(p: P, q: P) = atan2(px(q) - px(p), py(q) - py(p)).toFloat()
        val e = ea.n; ea.add(a); eb.add(b); dl.add(l.toFloat()); klasa.add(kl); rodz.add(kind); naw.add(surf); kier.add(dir); hA.add(kurs(pkt(g, 0), pkt(g, 1))); hB.add(kurs(pkt(g, n - 2), pkt(g, n - 1))); geo += g
        nast.add(glowa[a]); glowa[a] = 2 * e; nast.add(glowa[b]); glowa[b] = 2 * e + 1
    }
    /** Węzły w kawałkach sieci dłuższych niż 4 km. Reszta to odcięte alejki, z których nie ma dokąd jechać. */
    private fun spojne(): BooleanArray { val nrK = IntArray(wezlow) { -1 }; val m = ArrayList<Double>(); val st = Li(); for (v0 in 0 until wezlow) { if (nrK[v0] >= 0) continue; val c = m.size; m += 0.0; nrK[v0] = c; st.add(v0); while (st.n > 0) { val v = st[--st.n]; var k = glowa[v]; while (k >= 0) { val e = k / 2; if (kier[e] != WYL) { m[c] += dl[e] / 2.0; val w = if (k % 2 == 0) eb[e] else ea[e]; if (nrK[w] < 0) { nrK[w] = c; st.add(w) } }; k = nast[k] } } }; return BooleanArray(wezlow) { m[nrK[it]] > 4000 } }
    /** Wstawia punkt w najbliższą drogę. Skrzyżowanie bywa kilometr dalej. [ok]: tylko drogi między tymi węzłami, żeby przystanek nie trafił na odciętą jezdnię. */
    fun wstaw(p: P, ok: BooleanArray? = null): Int? {
        val qx = px(p); val qy = py(p); var naj = 400.0; var ne = -1; var ni = 0; var nu = 0.0
        val sp = ok ?: spojne(); for (e in 0 until krawedzi) { if (kier[e] == WYL || !sp[ea[e]] || !sp[eb[e]]) continue; val g = geo[e]; for (i in 1 until g.size / 2) { val a = pkt(g, i - 1); val b = pkt(g, i); val ax = px(a) - qx; val ay = py(a) - qy; val dx = px(b) - px(a); val dy = py(b) - py(a); val l = dx * dx + dy * dy; val u = if (l > 0) (-(ax * dx + ay * dy) / l).coerceIn(0.0, 1.0) else 0.0; val r = hypot(ax + u * dx, ay + u * dy); if (r < naj) { naj = r; ne = e; ni = i; nu = u } } }
        if (ne < 0) return null; val g = geo[ne]; val a = pkt(g, ni - 1); val b = pkt(g, ni); val s = P(a.lat + (b.lat - a.lat) * nu, a.lon + (b.lon - a.lon) * nu)
        if (dist(s, pkt(g, 0)) < 5) return ea[ne]; if (dist(s, pkt(g, g.size / 2 - 1)) < 5) return eb[ne]
        val n = nowy(s); val si = intArrayOf((s.lat * 1e7).roundToInt(), (s.lon * 1e7).roundToInt()); val k = kier[ne]; kier[ne] = WYL
        krawedz(ea[ne], n, g.copyOf(2 * ni) + si, klasa[ne], rodz[ne], naw[ne], k); krawedz(n, eb[ne], si + g.copyOfRange(2 * ni, g.size), klasa[ne], rodz[ne], naw[ne], k); return n
    }
    fun gdzie(n: Int) = punkt(x[n].toDouble(), y[n].toDouble())

    /** Ile razy „dłuższa” jest każda droga przy tej nawierzchni. Ruchliwe drogi są droższe niż przy zwykłym wyznaczaniu trasy, bo tu nikt się nigdzie nie spieszy. */
    fun wagi(t: Teren) = FloatArray(krawedzi) { e -> val s = naw[e]; klasa[e] * (when (rodz[e]) { 0 -> 1.7f; 1 -> 1.15f; else -> 1f }) * when (t) { Teren.DOWOLNA -> when (s) { 2 -> 1.1f; 3 -> 1.4f; else -> 1f }; Teren.ASFALT -> when (s) { 2 -> 5f; 3 -> 8f; else -> 1f }; Teren.SZUTER -> when (s) { 2 -> 1f; 3 -> 1.5f; else -> 2.2f }; Teren.LAS -> when (s) { 3 -> 1f; 2 -> 1.15f; else -> 2.5f } } }
    /** Zniechęca do dróg z tras pokazanych wcześniej. */
    fun omin(w: FloatArray, stare: Set<Long>, pole: (Double, Double) -> Long) { for (e in w.indices) { val g = geo[e]; val m = pkt(g, g.size / 4); if (pole(px(m), py(m)) in stare) w[e] *= 1.8f } }
    /** Węzły, do których da się dojechać ze startu i z których da się wrócić. */
    fun osiagalne(s: Int): BooleanArray { fun bieg(tyl: Boolean): BooleanArray { val o = BooleanArray(wezlow); val st = Li(); o[s] = true; st.add(s); while (st.n > 0) { val v = st[--st.n]; var k = glowa[v]; while (k >= 0) { val e = k / 2; val wprzod = k % 2 == 0; if (wolno(e, wprzod != tyl)) { val w = if (wprzod) eb[e] else ea[e]; if (!o[w]) { o[w] = true; st.add(w) } }; k = nast[k] } }; return o }; val a = bieg(false); val b = bieg(true); return BooleanArray(wezlow) { a[it] && b[it] } }
    private fun wolno(e: Int, przod: Boolean) = kier[e] != WYL && (if (przod) kier[e] >= 0 else kier[e] <= 0)

    /** Skrzyżowanie blisko [cx],[cy], najlepiej przy drodze o pasującej nawierzchni. */
    fun przelotowy(cx: Double, cy: Double, r: Double, wagi: FloatArray, ok: BooleanArray): Int? {
        var naj = Double.MAX_VALUE; var o: Int? = null
        for (v in 0 until wezlow) { if (!ok[v]) continue; val d = hypot(x[v] - cx, y[v] - cy); if (d > r || naj <= d) continue; var st = 0; var w = 99f; var k = glowa[v]; while (k >= 0) { if (kier[k / 2] != WYL) { st++; w = min(w, wagi[k / 2]) }; k = nast[k] }; if (st < 2) continue; val c = d + (w - 1) * r * .25; if (c < naj) { naj = c; o = v } }
        return o
    }
    /** Ślad już ułożonej części: tych dróg i ich najbliższego sąsiedztwa następne odcinki unikają. */
    inner class Slad { val uzyte = HashSet<Int>(); private val pole = HashSet<Long>(); private fun k(a: Double, b: Double): Long = floor(a / 90).toLong() * 1000003 + floor(b / 90).toLong()
        fun dodaj(d: IntArray, s: Int) { for (q in d) { uzyte += q / 2; val g = geo[q / 2]; for (p in coIle(List(g.size / 2) { pkt(g, it) }, 60.0)) { val a = px(p); val b = py(p); if (hypot(a - x[s], b - y[s]) > 500) for (i in -1..1) for (j in -1..1) pole += k(a + i * 45, b + j * 45) } } }
        fun kara(e: Int): Float { if (e in uzyte) return 14f; if (pole.isEmpty()) return 1f; val g = geo[e]; val m = pkt(g, g.size / 4); return if (k(px(m), py(m)) in pole) 2.5f else 1f } }

    /** A* po skrzyżowaniach; wynik to krawędzie, parzyste zgodnie z kierunkiem drogi. Skręty trochę kosztują, żeby trasa nie wiła się po osiedlach. */
    fun szukaj(a: Int, b: Int, wagi: FloatArray, slad: Slad, poprz: Int): IntArray? {
        val koszt = FloatArray(wezlow) { Float.MAX_VALUE }; val skad = IntArray(wezlow) { -1 }; val got = BooleanArray(wezlow); class N(val v: Int, val f: Float); val q = PriorityQueue<N>(1024) { p, r -> p.f.compareTo(r.f) }
        fun h(v: Int): Float = hypot(x[v] - x[b], y[v] - y[b]) * 0.84f
        koszt[a] = 0f; skad[a] = poprz; q += N(a, h(a))
        while (q.isNotEmpty()) {
            val v = q.poll()!!.v; if (v == b) break; if (got[v]) continue; got[v] = true; val p = skad[v]; val hw = if (p < 0) Float.NaN else if (p % 2 == 0) hB[p / 2] else hA[p / 2] + PI.toFloat()
            var k = glowa[v]; while (k >= 0) { val e = k / 2; val wp = k % 2 == 0; if (wolno(e, wp)) { val w = if (wp) eb[e] else ea[e]
                if (!got[w]) { val hz = if (wp) hA[e] else hB[e] + PI.toFloat(); val s = if (hw.isNaN()) 1f else cos(hz - hw); val c = koszt[v] + dl[e] * wagi[e] * slad.kara(e) + (if (s < -.85f) 400f else if (s < .6f) 40f else 0f); if (c < koszt[w]) { koszt[w] = c; skad[w] = k; q += N(w, c + h(w)) } } }; k = nast[k] }
        }
        if (koszt[b] == Float.MAX_VALUE) return null; val o = ArrayList<Int>(); var v = b; while (v != a) { val k = skad[v]; o += k; v = if (k % 2 == 0) ea[k / 2] else eb[k / 2] }; o.reverse(); return o.toIntArray()
    }
    private fun koniec(k: Int) = if (k % 2 == 0) eb[k / 2] else ea[k / 2]
    /** Usuwa ślepe wypady (tam i z powrotem) i małe kółka, które powstają przy punktach pośrednich. */
    fun czysc(s: Int, d: List<Int>, limit: Double): IntArray {
        val o = ArrayList<Int>(); val gdzie = HashMap<Int, Int>(); val dr = ArrayList<Double>(); gdzie[s] = 0
        fun zdejmij(do_: Int) { while (o.size > do_) { val v = koniec(o.last()); if (gdzie[v] == o.size) gdzie.remove(v); o.removeAt(o.lastIndex); dr.removeAt(dr.lastIndex) } }
        for (k in d) { if (o.isNotEmpty() && o.last() == (k xor 1)) { zdejmij(o.size - 1); continue }
            o += k; dr += (dr.lastOrNull() ?: 0.0) + dl[k / 2]; val v = koniec(k); val by = gdzie[v]; if (by != null && by < o.size && dr.last() - (if (by > 0) dr[by - 1] else 0.0) < limit) zdejmij(by) else if (by == null) gdzie[v] = o.size }
        return o.toIntArray()
    }
    fun linia(d: IntArray): List<P> { val o = ArrayList<P>(); for (k in d) { val g = geo[k / 2]; val n = g.size / 2; for (i in 0 until n) { val p = pkt(g, if (k % 2 == 0) i else n - 1 - i); if (o.isEmpty() || dist(o.last(), p) > .5) o += p } }; return o }
    /** Nawierzchnia odcinków między kolejnymi punktami [linia]. */
    fun nawierzchnie(d: IntArray): IntArray { val o = ArrayList<Int>(); var ost: P? = null; for (k in d) { val g = geo[k / 2]; val n = g.size / 2; for (i in 0 until n) { val p = pkt(g, if (k % 2 == 0) i else n - 1 - i); if (ost == null) ost = p else if (dist(ost, p) > .5) { ost = p; o += naw[k / 2] } } }; return o.toIntArray() }
    fun udzial(d: IntArray): DoubleArray { val o = DoubleArray(4); for (k in d) o[naw[k / 2]] += dl[k / 2].toDouble(); val s = o.sum(); return DoubleArray(4) { o[it] / s } }
    fun glowne(d: IntArray) = d.sumOf { if (rodz[it / 2] == 0) dl[it / 2].toDouble() else 0.0 }
    private companion object { const val WYL = 9 }
}

/** Metry trasy, które biegną do 40 m od miejsca przejechanego co najmniej 400 m wcześniej. */
fun powtorka(l: List<P>): Double {
    val q = coIle(l, 40.0); val s = HashMap<Long, ArrayList<Int>>(); val kx = mLon(l[0].lat); var n = 0; fun k(a: Long, b: Long) = a * 1000003 + b
    for (i in q.indices) { val a = floor(q[i].lat * M_LAT / 40).toLong(); val b = floor(q[i].lon * kx / 40).toLong(); if ((-1L..1L).any { u -> (-1L..1L).any { v -> s[k(a + u, b + v)]?.any { i - it > 10 && dist(q[i], q[it]) < 40 } == true } }) n++; s.getOrPut(k(a, b)) { ArrayList() } += i }
    return max(0, n - 1) * 40.0  // sam powrot na start to nie powtorka
}

/** Ile razy trasa przecina własny ślad. Przejazd tą samą drogą i spotkanie na starcie się nie liczą. */
fun przeciecia(l: List<P>): Int {
    val q = coIle(l, 60.0); val kx = mLon(l[0].lat); val x = DoubleArray(q.size) { (q[it].lon - l[0].lon) * kx }; val y = DoubleArray(q.size) { (q[it].lat - l[0].lat) * M_LAT }; val kom = HashMap<Long, ArrayList<Int>>(); val m = ArrayList<IntArray>()
    fun k(a: Int, b: Int) = a * 1000003L + b
    fun st(a: Int, b: Int, c: Int) = (x[b] - x[a]) * (y[c] - y[a]) - (y[b] - y[a]) * (x[c] - x[a])
    for (i in 0 until q.size - 1) { val a = floor(x[i] / 120).toInt(); val b = floor(y[i] / 120).toInt()
        for (u in -1..1) for (v in -1..1) kom[k(a + u, b + v)]?.forEach { j -> if (i - j > 8 && !(j < 8 && i > q.size - 10) && st(i, i + 1, j) * st(i, i + 1, j + 1) < 0 && st(j, j + 1, i) * st(j, j + 1, i + 1) < 0 && m.none { abs(it[0] - i) < 8 && abs(it[1] - j) < 8 }) m += intArrayOf(i, j) }
        kom.getOrPut(k(a, b)) { ArrayList() } += i }
    return m.size
}

/** Jaka część trasy (0..1) kluczy: po półtora kilometra jazdy jest się wciąż prawie w tym samym miejscu. */
fun kluczenie(l: List<P>): Double { val q = coIle(l, 50.0); val n = q.size - 30; return if (n < 1) 0.0 else (0 until n).count { dist(q[it], q[it + 30]) < 550 } / n.toDouble() }

internal fun kafelkiZ14(l: List<P>, m: Double): Set<TileId> { val o = LinkedHashSet<TileId>(); for (p in coIle(l, 500.0)) { val a = tileOf(P(p.lat + m / M_LAT, p.lon - m / mLon(p.lat)), 14); val b = tileOf(P(p.lat - m / M_LAT, p.lon + m / mLon(p.lat)), 14); for (x in a.x..b.x) for (y in a.y..b.y) o += TileId(x, y, 14) }; return o }

/** Najdłuższa droga przez przystanki, w linii prostej. */
const val PRZYSTANKI_MAX = 120000.0
/** Układa trasę o podanej długości. Mapy pobiera tylko tam, gdzie trasa ma przebiegać. */
class Ukladacz(private val drogi: suspend (TileId) -> List<Linia>) {
    private var siec: Siec? = null; private val zamek = Mutex()
    private class Kand(val p: Propozycja, val ocena: Double)
    fun zapomnij() { siec = null }

    suspend fun uloz(z: Zamowienie, postep: (Int, Int) -> Unit = { _, _ -> }): Propozycja = zamek.withLock {
        val s = siec?.takeIf { it.kom.size < 600 && hypot(it.px(z.start), it.py(z.start)) < 30000 } ?: Siec(z.start).also { siec = it }
        suspend fun mapa(t: Set<TileId>) { val brak = t - s.kom; if (brak.isEmpty()) return; val m = Mutex(); var n = 0; postep(0, brak.size); coroutineScope { for (c in brak) launch { val d = drogi(c); m.withLock { withContext(Dispatchers.Default) { s.dodaj(c, d) }; postep(++n, brak.size) } } } }
        fun komorki(l: List<P>, m: Double) = kafelkiZ14(l, m)
        mapa(komorki(listOf(z.start), 1500.0)); val st = withContext(Dispatchers.Default) { s.wstaw(z.start) } ?: throw BrakDrogi(tr("Przy starcie nie ma drogi. Wybierz punkt bliżej drogi.", "There is no road at the start. Pick a point closer to one."))
        val sp = s.gdzie(st); val sx = s.px(sp); val sy = s.py(sp); val wieje = z.wiatr?.takeIf { it.sila >= 5 }
        val baza = if (wieje != null) wieje.skad + (if (z.pod) 0 else 180) + ODCHYL[z.wariant.mod(ODCHYL.size)] else abs((z.start.lat * 7919 + z.start.lon * 104729) * 100) % 360 + z.wariant * 137.5
        val stare = HashSet<Long>(); fun pole(a: Double, b: Double): Long = floor(a / 100).toLong() * 1000003 + floor(b / 100).toLong()
        for (l in z.byly) for (p in coIle(l, 50.0)) for (i in -1..1) for (j in -1..1) stare += pole(s.px(p) + i * 60, s.py(p) + j * 60)
        val granice = z.metry; var naj: Kand? = null

        /** [luzno]: przy przystankach powrot ta sama droga i dziwny ksztalt sa mniej wazne niz to, zeby zgadzaly sie kilometry. */
        fun ocen(c: IntArray, luzno: Boolean, granice: Double = z.metry): Kand? {
            if (c.isEmpty()) return null; val l = s.linia(c); val m = length(l); if (m < 500) return null
            val pow = powtorka(l); val u = s.udzial(c); val gl = s.glowne(c) / m; var p1 = 0.0; var p2 = 0.0
            if (wieje != null) { var x = 0.0; val w = Math.toRadians(wieje.skad + 180); for (i in 1 until l.size) { val e = dist(l[i - 1], l[i]); val t = cos(atan2(s.px(l[i]) - s.px(l[i - 1]), s.py(l[i]) - s.py(l[i - 1])) - w) * e; if (x < m / 2) p1 += t else p2 += t; x += e }; p1 /= m / 2; p2 /= m / 2 }
            val pas = when (z.teren) { Teren.DOWOLNA -> 1.0; Teren.ASFALT -> u[1]; Teren.SZUTER -> u[2] + u[3] * .5; Teren.LAS -> u[3] + u[2] * .7 }; val zle = max(0.0, abs(m / granice - 1) - .04)
            // petla ma byc petla, a nie osemka ani dwa palce: pole porownane z kolem o tym samym obwodzie
            var pole = 0.0; for (i in l.indices) { val a = l[i]; val b = l[(i + 1) % l.size]; pole += s.px(a) * s.py(b) - s.px(b) * s.py(a) }; val okragla = 2 * PI * abs(pole) / (m * m); val zwarta = if (!z.petla) 0.0 else if (luzno) (0.45 - okragla).coerceAtLeast(0.0) else (0.45 - okragla).coerceAtLeast(0.0) * 2
            val kombinuje = if (luzno) min(6, przeciecia(l)) * .3 + kluczenie(l) * 4 else 0.0
            val zysk = if (wieje == null) 0.0 else (if (z.petla) (p2 - p1) / 2 else -(p1 + p2) / 2) * (if (z.pod) 1 else -1) * min(1.0, wieje.sila / 15)
            val znana = if (stare.isEmpty()) 0.0 else coIle(l, 50.0).let { q -> q.count { pole(s.px(it), s.py(it)) in stare } / q.size.toDouble() }
            return Kand(Propozycja(l, m, u, pow, gl, p1, p2, znana, s.nawierzchnie(c)), znana * 2 + zle * (if (luzno) 8 else 5) + (if (luzno) max(0.0, zle - .08) * 20 else 0.0) + pow / m * (if (luzno) 3 else 9) + zwarta + kombinuje + (1 - pas) * 1.5 + gl * 1.5 - zysk * 1.3)
        }
        if (z.przystanki.isNotEmpty()) return@withLock przezPrzystanki(z, s, st, baza, stare, ::pole, ::mapa) { c, m -> ocen(c, true, m) }.p

        fun ksztalt(th: Double, asp: Double, str: Int, r: Double, fi: Double): Pair<Double, Double> { val k = Math.toRadians(th); val wz = if (z.petla) r * asp * (1 - cos(fi)) else r * fi; val bok = if (z.petla) str * r / asp * sin(fi) else 0.0; return sx + wz * sin(k) + bok * cos(k) to sy + wz * cos(k) - bok * sin(k) }
        fun obrys(th: Double, r: Double) = (0..24).map { val (a, b) = ksztalt(th, 1.0, 1, r, if (z.petla) 2 * PI * it / 24 else it / 24.0); s.punkt(a, b) }
        fun licz(th: Double, asp: Double, str: Int, r: Double, wagi: FloatArray, ok: BooleanArray): Kand? {
            val n = if (!z.petla) 1 else if (z.metry < 40000) 4 else if (z.metry < 80000) 5 else 6; val tol = if (z.petla) max(500.0, r * .3) else r * .15; val via = ArrayList<Int>()
            for (i in 1..n) { val (a, b) = ksztalt(th, asp, str, r, if (z.petla) 2 * PI * i / (n + 1) else 1.0); val v = listOf(1.0, .7).firstNotNullOfOrNull { f -> s.przelotowy(sx + (a - sx) * f, sy + (b - sy) * f, tol, wagi, ok) } ?: continue; if (v != st && v !in via) via += v }
            if (via.size < (if (z.petla) 2 else 1)) return null; if (z.petla) via += st
            val slad = s.Slad(); val d = ArrayList<Int>(); var od = st; for (v in via) { val o = s.szukaj(od, v, wagi, slad, d.lastOrNull() ?: -1) ?: return null; d += o.toList(); slad.dodaj(o, st); od = v }
            return ocen(s.czysc(st, d, min(1500.0, z.metry * .06)), false)
        }
        /** Dopasowuje rozmiar, aż długość się zgodzi. */
        suspend fun dopasuj(th: Double, asp: Double, str: Int, r0: Double, pobieraj: Boolean, prob: Int): Double {
            var r = r0; var dobre = r0; var bl = Double.MAX_VALUE
            for (i in 0 until prob) {
                if (pobieraj) mapa(komorki(obrys(th, r), 1200.0)); currentCoroutineContext().ensureActive()
                val k = withContext(Dispatchers.Default) { licz(th, asp, str, r, s.wagi(z.teren), s.osiagalne(st)) }; if (k == null) { r *= .75; continue }
                if (naj == null || k.ocena < naj!!.ocena) naj = k; val e = abs(k.p.metry / granice - 1); if (e < bl) { bl = e; dobre = r }; if (e < .05) break
                r = (r * (granice / k.p.metry).coerceIn(.6, 1.5)).coerceAtMost(if (z.petla) granice / 5.5 else granice)
            }
            return dobre
        }
        for (proba in 0..4) {  // kolejne kierunki tylko wtedy, gdy w pierwszym jest morze, jezioro albo brak drog
            val th = baza + (if (wieje != null) listOf(0, 70, -70, 130, -130) else listOf(0, 120, 240, 60, 180))[proba]; val r0 = if (z.petla) granice / 1.35 / (2 * PI) else granice / 1.3
            val r = dopasuj(th, 1.0, 1, r0, true, 4)
            if (naj != null) for ((o, a, str) in (if (z.petla) PETLE else PROSTE)) dopasuj(th + o, a, str, if (z.petla) r0 else r, true, 3)
            val n = naj; if (n != null && abs(n.p.metry / granice - 1) < .15 && n.p.powtorka / n.p.metry < .15) break
        }
        naj?.p ?: throw BrakDrogi(tr("Nie udało się tu ułożyć trasy. Zmień start, długość albo nawierzchnię.", "Couldn't build a route here. Change the start, distance or surface."))
    }

    /** Trasa przez przystanki. Najpierw najkrótsza droga, a brakujące kilometry dokładają łuki między punktami: raz po równo, raz na jednym odcinku. */
    private suspend fun przezPrzystanki(z: Zamowienie, s: Siec, st: Int, baza: Double, stare: Set<Long>, pole: (Double, Double) -> Long, mapa: suspend (Set<TileId>) -> Unit, ocen: (IntArray, Double) -> Kand?): Kand {
        val cel = z.metry; var granice = cel; val pkt = listOf(z.start) + z.przystanki + (if (z.petla) listOf(z.start) else emptyList()); val prosto = pkt.zipWithNext { a, b -> dist(a, b) }
        if (prosto.sum() > PRZYSTANKI_MAX) throw BrakDrogi(tr("Przystanki są za daleko. Razem to ${(prosto.sum() / 1000).roundToInt()} km w linii prostej, a mogę ułożyć najwyżej ${PRZYSTANKI_MAX.toInt() / 1000} km.", "The stops are too far apart. That's ${(prosto.sum() / 1000).roundToInt()} km in a straight line, and the limit is ${PRZYSTANKI_MAX.toInt() / 1000} km."))
        val n = pkt.size - 1; val w = IntArray(n + 1) { st }
        fun wagi() = s.wagi(z.teren).also { if (stare.isNotEmpty()) s.omin(it, stare, pole) }

        // Mapa miedzy punktami. Most bywa daleko w bok, wiec pas poszerza sie, dopoki droga nie jest rozsadnie krotka.
        for (i in 0 until n) { var jest = false; val powrot = z.petla && i == n - 1; if (powrot && w[i] == st) continue
            for (szer in listOf(1500.0, 4000.0, 9000.0)) { val t = kafelkiZ14(listOf(pkt[i], pkt[i + 1]), szer); if (jest && (t - s.kom).size > 400) break; mapa(t); currentCoroutineContext().ensureActive()
                val d = withContext(Dispatchers.Default) { if (!powrot) w[i + 1] = s.wstaw(pkt[i + 1], s.osiagalne(st)) ?: return@withContext null; if (w[i] == w[i + 1]) 0.0 else s.szukaj(w[i], w[i + 1], wagi(), s.Slad(), -1)?.let { length(s.linia(it)) } } ?: continue; jest = true; if (d < prosto[i] * 1.5 + 1500) break }
            if (!jest) throw BrakDrogi(if (powrot) tr("Nie znalazłem drogi powrotnej na start.", "Couldn't find a way back to the start.") else if (withContext(Dispatchers.Default) { s.wstaw(pkt[i + 1]) } == null) tr("Przy przystanku ${i + 1} nie ma drogi. Wybierz punkt bliżej drogi.", "There is no road at stop ${i + 1}. Pick a point closer to one.") else tr("Nie znalazłem drogi do przystanku ${i + 1}.", "Couldn't find a way to stop ${i + 1}.")) }

        /** [dod]: o ile metrów w linii powietrznej wydłużyć każdy odcinek; [str]: w którą stronę wygiąć. */
        fun luk(i: Int, dod: Double, str: Int): List<Pair<Double, Double>> {
            val a = s.gdzie(w[i]); val b = s.gdzie(w[i + 1]); val ax = s.px(a); val ay = s.py(a); val dx = s.px(b) - ax; val dy = s.py(b) - ay; val d = hypot(dx, dy); if (dod < max(300.0, d * .04)) return emptyList()
            val k = Math.toRadians(baza); val ux = if (d > 1) dx / d else sin(k); val uy = if (d > 1) dy / d else cos(k); val dl = d + dod
            var lo = 1e-6; var hi = PI; repeat(50) { val t = (lo + hi) / 2; if (sin(t) / t > d / dl) lo = t else hi = t }; val r = dl / (2 * lo); val ile = if (dod > d) (dl / 6000).roundToInt().coerceIn(3, 5) else (dl / 9000).roundToInt().coerceIn(1, 3)
            return (1..ile).map { val f = -lo + 2 * lo * it / (ile + 1); val wz = d / 2 + r * sin(f); val bok = str * r * (cos(f) - cos(lo)); ax + wz * ux + bok * uy to ay + wz * uy - bok * ux }
        }
        // Krotki przejazd miedzy sasiednimi przystankami: moze wrocic kawalek ta sama ulica, zamiast objezdzac pol okolicy.
        val najdl = prosto.max(); val obok = BooleanArray(n) { prosto[it] < najdl * .3 || prosto[it] < 3000 && it > 0 && !(z.petla && it == n - 1) }
        fun licz(dod: DoubleArray, str: Int, osobno: Boolean, wg: FloatArray, ok: BooleanArray): Kand? {
            val slad = s.Slad(); val o = ArrayList<Int>()
            for (i in 0 until n) { if (w[i] == w[i + 1] && dod[i] < 300) continue; val tol = ((prosto[i] + dod[i]) * .07).coerceIn(500.0, 3000.0); val cz = ArrayList<Int>(); var od = w[i]
                for (v in luk(i, dod[i], str).mapNotNull { (a, b) -> s.przelotowy(a, b, tol, wg, ok) }.filter { it !in w }.distinct() + w[i + 1]) { val d = s.szukaj(od, v, wg, if (obok[i]) s.Slad() else slad, cz.lastOrNull() ?: -1) ?: return null; cz += d.toList(); if (osobno) slad.dodaj(d, w[i]); od = v }
                o += s.czysc(w[i], cz, max(1500.0, cel * .12)).toList() }  // kazdy odcinek osobno, zeby nie wyciac dojazdu do przystanku
            return ocen(o.toIntArray(), granice)
        }
        var naj: Kand? = null; val zero = DoubleArray(n)
        suspend fun sprobuj(dod: DoubleArray, str: Int, osobno: Boolean): Double? { currentCoroutineContext().ensureActive(); val k = withContext(Dispatchers.Default) { licz(dod, str, osobno, wagi(), s.osiagalne(st)) } ?: return null; if (naj == null || k.ocena < naj!!.ocena) naj = k; return k.p.metry }
        // Gdy podanych kilometrow nie starcza nawet na najkrotsza droge, to ona jest miara, inaczej zawsze wygrywalby powrot po wlasnych sladach.
        sprobuj(zero, 1, false)?.let { if (it > cel) { granice = it; naj = null; sprobuj(zero, 1, false) } }; val min = sprobuj(zero, 1, true) ?: naj?.p?.metry
        if (min != null && cel > min * 1.04) {
            // Kilometrow nie doklada sie miedzy przystankami lezacymi obok siebie, bo wychodzi z tego kolko w srodku trasy.
            val gdzie = prosto.indices.filter { !obok[it] }.ifEmpty { listOf(0) }
            val suma = gdzie.sumOf { prosto[it] }.coerceAtLeast(1.0); val rozklady = arrayListOf(DoubleArray(n) { if (it in gdzie) prosto[it] / suma else 0.0 }); if (gdzie.size > 1) for (i in gdzie.sortedByDescending { prosto[it] }.take(3)) rozklady += DoubleArray(n) { if (it == i) 1.0 else 0.0 }
            for (ro in rozklady) for (str in listOf(1, -1)) { var e = (cel - min) / 1.35
                for (proba in 0..3) { val dod = DoubleArray(n) { ro[it] * e }; val t = LinkedHashSet<TileId>()
                    for (i in 0 until n) { val l = luk(i, dod[i], str); if (l.isNotEmpty()) t += kafelkiZ14(listOf(s.gdzie(w[i])) + l.map { s.punkt(it.first, it.second) } + s.gdzie(w[i + 1]), 1200.0) }
                    if ((t - s.kom).size > 500) break; mapa(t); val m = sprobuj(dod, str, true); if (m != null && abs(m / cel - 1) < .04) break; e = if (m == null) e * .7 else (e + (cel - m) / 1.35).coerceIn(300.0, cel) } }
        }
        return naj ?: throw BrakDrogi(tr("Nie udało się ułożyć trasy przez te przystanki. Zmień któryś z nich albo nawierzchnię.", "Couldn't build a route through these stops. Change one of them or the surface."))
    }
    private companion object {
        val ODCHYL = listOf(0, 35, -35, 18, -18, 55, -55)
        val PETLE = listOf(Triple(0.0, 1.0, -1), Triple(0.0, 1.25, 1), Triple(0.0, .8, -1), Triple(20.0, 1.0, 1), Triple(-20.0, 1.0, -1), Triple(40.0, 1.0, -1), Triple(-40.0, 1.0, 1), Triple(65.0, 1.0, 1), Triple(-65.0, 1.0, -1), Triple(10.0, 1.12, -1), Triple(-10.0, .9, 1)); val PROSTE = listOf(Triple(7.0, 1.0, 1), Triple(-7.0, 1.0, 1))
    }
}
