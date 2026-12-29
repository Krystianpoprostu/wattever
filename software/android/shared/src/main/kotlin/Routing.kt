package pl.licznik.core

import kotlinx.coroutines.async
import java.io.IOException
import java.util.PriorityQueue
import kotlin.math.*

class BrakDrogi(t: String) : IOException(t)

/** Drogi jednej komórki mapy jako graf: skrzyżowania i punkty OSM połączone odcinkami. */
class Graf(d: OsmData) {
    class E(val a: Long, val b: Long, val pa: P, val pb: P, val koszt: Double, val przod: Boolean, val tyl: Boolean, val surf: Int = 0)
    val z = HashMap<Long, ArrayList<E>>(); private val siatka = HashMap<Long, ArrayList<E>>(); private val c = .004
    private fun k(y: Int, x: Int) = y.toLong() shl 32 or (x.toLong() and 0xffffffffL)
    private fun kom(v: Double) = floor(v / c).toInt()
    init {
        for (w in d.przejezdne) for (i in 1 until w.pts.size) {
            val a = w.pts[i - 1]; val b = w.pts[i]; val e = E(w.ids[i - 1], w.ids[i], a, b, dist(a, b) * w.cost, w.dir >= 0, w.dir <= 0, w.surf); z.getOrPut(e.a) { ArrayList(3) } += e; z.getOrPut(e.b) { ArrayList(3) } += e
            for (y in kom(min(a.lat, b.lat))..kom(max(a.lat, b.lat))) for (x in kom(min(a.lon, b.lon))..kom(max(a.lon, b.lon))) siatka.getOrPut(k(y, x)) { ArrayList() } += e
        }
    }
    class Styk(val e: E, val u: Double, val p: P, val d: Double)
    fun najblizszy(p: P): Styk? {
        val kx = mLon(p.lat); var o: Styk? = null
        for (y in -1..1) for (x in -1..1) for (e in siatka[k(kom(p.lat) + y, kom(p.lon) + x)] ?: continue) {
            val ax = (e.pa.lon - p.lon) * kx; val ay = (e.pa.lat - p.lat) * M_LAT; val dx = (e.pb.lon - e.pa.lon) * kx; val dy = (e.pb.lat - e.pa.lat) * M_LAT; val l = dx * dx + dy * dy
            val u = if (l > 0) (-(ax * dx + ay * dy) / l).coerceIn(0.0, 1.0) else 0.0; val r = hypot(ax + u * dx, ay + u * dy); if (o == null || r < o.d) o = Styk(e, u, P(e.pa.lat + (e.pb.lat - e.pa.lat) * u, e.pa.lon + (e.pb.lon - e.pa.lon) * u), r)
        }
        return o
    }
}

/** Wyznacza drogę dla roweru między punktami, na samych danych OpenStreetMap: bez autostrad, chętniej po drogach rowerowych i spokojnych. */
class Trasowanie(private val mapy: MapSource) {
    private val grafy = object : LinkedHashMap<TileId, Graf>(8, .75f, true) { override fun removeEldestEntry(e: Map.Entry<TileId, Graf>) = size > 9 }
    private suspend fun graf(t: TileId): Graf = synchronized(grafy) { grafy[t] } ?: mapy.cell(t).let { d -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Graf(d) } }.also { synchronized(grafy) { grafy[t] = it } }
    suspend fun przyciagnij(p: P): P? = graf(tileOf(p, 12)).najblizszy(p)?.takeIf { it.d < 400 }?.p
    suspend fun droga(a: P, b: P): List<P> {
        if (dist(a, b) > 25000) throw BrakDrogi(tr("Ten punkt jest za daleko. Dodaj inny, bliżej poprzedniego.", "This point is too far away. Add one closer to the last point."))
        // Najpierw tylko mapa wzdluz linii prostej: kazda nowa komorka to kilka sekund pobierania. Szerzej, gdy tam nie ma przejazdu.
        val waski = corridor(listOf(a, b), 700.0).map { it.parent }.toSet()
        try { return licz(waski, a, b) } catch (e: BrakDrogi) { val szeroki = corridor(listOf(a, b), 4000.0).map { it.parent }.toSet(); if (szeroki.size == waski.size) throw e; return licz(szeroki, a, b) }
    }
    /** Nawierzchnia każdego odcinka wyznaczonej drogi. */
    suspend fun nawierzchnie(l: List<P>): IntArray { val s = l.zipWithNext { a, b -> P((a.lat + b.lat) / 2, (a.lon + b.lon) / 2) }; val g = s.map { tileOf(it, 12) }.toSet().associateWith { graf(it) }; return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { IntArray(s.size) { g.getValue(tileOf(s[it], 12)).najblizszy(s[it])?.takeIf { x -> x.d < 15 }?.e?.surf ?: 0 } } }
    private suspend fun licz(t: Set<TileId>, a: P, b: P): List<P> { val g = t.map { graf(it) }; return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { szukaj(g, a, b) } }
    companion object {
        fun szukaj(g: List<Graf>, a: P, b: P): List<P> = zKosztem(g, a, b).first
        internal fun zKosztem(g: List<Graf>, a: P, b: P): Pair<List<P>, Double> {
            val brak = tr("Nie ma tu drogi dla roweru", "There is no bikeable road here")
            val sa = g.mapNotNull { it.najblizszy(a) }.minByOrNull { it.d }?.takeIf { it.d < 400 } ?: throw BrakDrogi(brak); val sb = g.mapNotNull { it.najblizszy(b) }.minByOrNull { it.d }?.takeIf { it.d < 400 } ?: throw BrakDrogi(brak)
            if (sa.e.a == sb.e.a && sa.e.b == sb.e.b && (if (sb.u >= sa.u) sa.e.przod else sa.e.tyl)) return listOf(sa.p, sb.p) to sa.e.koszt * abs(sb.u - sa.u)
            val koszt = HashMap<Long, Double>(); val skad = HashMap<Long, Long>(); val gdzie = HashMap<Long, P>(); val gotowe = HashSet<Long>(); class N(val id: Long, val f: Double)
            val q = PriorityQueue<N>(compareBy { it.f }); fun h(p: P) = dist(p, sb.p) * MIN
            fun dodaj(id: Long, p: P, c: Double, z: Long?) { if (c < (koszt[id] ?: Double.MAX_VALUE)) { koszt[id] = c; gdzie[id] = p; if (z != null) skad[id] = z else skad.remove(id); q += N(id, c + h(p)) } }
            if (sa.e.przod) dodaj(sa.e.b, sa.e.pb, sa.e.koszt * (1 - sa.u), null); if (sa.e.tyl) dodaj(sa.e.a, sa.e.pa, sa.e.koszt * sa.u, null)
            // koniec: ktorys z koncow odcinka docelowego
            val meta = HashMap<Long, Double>(); if (sb.e.przod) meta[sb.e.a] = sb.e.koszt * sb.u; if (sb.e.tyl) meta[sb.e.b] = sb.e.koszt * (1 - sb.u); var naj = Double.MAX_VALUE; var kon = 0L
            while (q.isNotEmpty()) {
                val n = q.poll(); if (n.f >= naj) break; if (!gotowe.add(n.id)) continue; val c = koszt[n.id]!!
                meta[n.id]?.let { if (c + it < naj) { naj = c + it; kon = n.id } }
                for (gr in g) for (e in gr.z[n.id] ?: continue) { if (e.a == n.id && e.przod) dodaj(e.b, e.pb, c + e.koszt, n.id); if (e.b == n.id && e.tyl) dodaj(e.a, e.pa, c + e.koszt, n.id) }
            }
            if (naj == Double.MAX_VALUE) throw BrakDrogi(tr("Nie ma tam dojazdu rowerem. Wybierz inną drogę.", "There is no bike route there. Pick another road."))
            val o = ArrayList<P>(); o += sb.p; var i: Long? = kon; while (i != null) { o += gdzie[i]!!; i = skad[i] }; o += sa.p; o.reverse(); return o to naj
        }
        private const val MIN = .85  // najtanszy metr, zeby A* nie przeoczyl lepszej drogi
    }
}

/** Nawierzchnia trasy: 1 asfalt i kostka, 2 szuter, 3 ziemia, 0 nieznana; po jednej wartości na równy odcinek. */
fun nawierzchnia(p: List<P>, drogi: Roads, n: Int = 220): IntArray {
    val dl = length(p); val o = IntArray(n); var i = 1; var d = 0.0
    fun w(x: Double): P { while (i < p.size - 1 && d + dist(p[i - 1], p[i]) < x) { d += dist(p[i - 1], p[i]); i++ }; val l = dist(p[i - 1], p[i]); val u = if (l > 0) ((x - d) / l).coerceIn(0.0, 1.0) else 0.0; return P(p[i - 1].lat + (p[i].lat - p[i - 1].lat) * u, p[i - 1].lon + (p[i].lon - p[i - 1].lon) * u) }
    for (k in 0 until n) { val x = dl * (k + .5) / n; val a = w(x); val b = w(min(dl, x + 8)); o[k] = drogi.surface(a, b) }
    // pojedyncze dziury przejmuja wartosc sasiada
    for (k in 1 until n - 1) if (o[k] == 0 && o[k - 1] == o[k + 1]) o[k] = o[k - 1]
    return o
}

/** Przenosi nawierzchnię z równych odcinków trasy ([pas]) na odcinki między punktami linii. */
fun naOdcinki(l: List<P>, pas: IntArray): IntArray { val dl = length(l); var d = 0.0; return IntArray(max(0, l.size - 1)) { val e = dist(l[it], l[it + 1]); val x = d + e / 2; d += e; if (pas.isEmpty() || dl <= 0) 0 else pas[(x / dl * pas.size).toInt().coerceIn(pas.indices)] } }
/** Drogi wzdłuż trasy, wycięte z komórek mapy. */
suspend fun drogiTrasy(p: List<P>, mapy: MapSource): Roads {
    val pas = corridor(tidy(p), 60.0); val o = kotlinx.coroutines.coroutineScope { pas.map { it.parent }.toSet().map { c -> async(kotlinx.coroutines.Dispatchers.Default) { OsmData(mapy.cell(c).ways.filter { w -> w.kind < 4 && w.pts.any { tileOf(it) in pas } }, emptyList(), emptyList()) } }.map { it.await() } }
    return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Roads(o) }
}
