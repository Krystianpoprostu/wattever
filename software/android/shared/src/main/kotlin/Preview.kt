package pl.licznik.core

import com.google.gson.JsonParser
import java.io.IOException
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.*
import kotlin.math.*

/** Mapa do oglądania w aplikacji: gotowe kafelki OpenFreeMap (schemat OpenMapTiles). Do licznika i trasowania służy [MapSource], bo tu nie ma zakazów ani punktów OSM. */
class Podglad(private val opis: String = "https://tiles.openfreemap.org/planet") {
    private val zamek = Mutex(); private var wzor: String? = null; private val naraz = Semaphore(4)  // regulamin: najwyżej 4 naraz
    private suspend fun wzor() = zamek.withLock { wzor ?: pobierz(opis).let { JsonParser.parseString(String(it)).asJsonObject["tiles"].asJsonArray[0].asString }.also { wzor = it } }
    private suspend fun pobierz(u: String): ByteArray { repeat(3) { n -> try { val r = http(u, timeout = 20000); if (r.code == 200) return r.body; if (r.code == 404 || r.code == 204) return ByteArray(0); if (n == 2) throw HttpError(r.code, r.text) } catch (e: IOException) { if (n == 2) throw e }; delay(700L * (n + 1)) }; throw IOException() }
    /** Drogi wzdłuż trasy, tylko do nawierzchni. */
    suspend fun drogi(p: List<P>, z: Int = 14, postep: (Float) -> Unit = {}): Roads {
        val t = LinkedHashSet<TileId>(); for (i in p.indices) { val n = if (i == 0) 0 else (dist(p[i - 1], p[i]) / 200).toInt(); for (k in 0..n) { val a = p[maxOf(0, i - 1)]; val u = (k + 1.0) / (n + 1); t += tileOf(P(a.lat + (p[i].lat - a.lat) * u, a.lon + (p[i].lon - a.lon) * u), z) } }
        val ile = java.util.concurrent.atomic.AtomicInteger(); val d = coroutineScope { t.map { async { OsmData(kafelek(it).ways.filter { w -> w.kind < 4 }, emptyList(), emptyList()).also { postep(ile.incrementAndGet() / t.size.toFloat()) } } }.awaitAll() }
        return withContext(Dispatchers.Default) { Roads(d) }
    }
    private suspend fun <T> kafelek(t: TileId, czytaj: (ByteArray) -> T): T { val u = wzor().replace("{z}", "${t.z}").replace("{x}", "${t.x}").replace("{y}", "${t.y}"); return naraz.withPermit { val b = pobierz(u); withContext(Dispatchers.Default) { val d = rozpakuj(b); if (t.z == 14) { val j = jedzenieKafelka(t, d); synchronized(jedz) { jedz[t] = j } }; czytaj(d) } } }
    suspend fun kafelek(t: TileId): OsmData = kafelek(t) { czytajKafelek(t, it) }
    /** Drogi dla roweru z jednego kafelka z14, do układania tras. */
    suspend fun drogi(t: TileId): List<Linia> = kafelek(t, ::drogiKafelka)

    /** Jedzenie zostaje w pamięci przy każdym pobraniu kafelka z14, więc przy ułożonej trasie zwykle nie trzeba nic dociągać. */
    private val jedz = object : LinkedHashMap<TileId, List<Jedzenie>>(64, .75f, true) { override fun removeEldestEntry(e: Map.Entry<TileId, List<Jedzenie>>) = size > 1500 }
    suspend fun jedzenie(t: TileId): List<Jedzenie> = synchronized(jedz) { jedz[t] } ?: kafelek(t) { synchronized(jedz) { jedz[t] } ?: emptyList() }
    suspend fun jedzenie(l: List<P>): List<JedzenieNaTrasie> { val d = coroutineScope { kafelkiZ14(l, JEDZENIE_OBOK).map { async { jedzenie(it) } }.awaitAll() }; return withContext(Dispatchers.Default) { przyTrasie(l, d.flatten()) } }
}

/** Powiększenie i kafelki pokrywające wycinek (x, y, bok w jednostkach z13): najwyżej 6 na bok, od środka. */
fun kafelkiPodgladu(x: Double, y: Double, bok: Double): List<TileId> {
    val z = (13 + floor(log2(5 / bok)).toInt()).coerceIn(4, 13); val k = 2.0.pow(z - 13); val o = ArrayList<TileId>()
    for (a in floor(x * k).toInt()..floor((x + bok) * k).toInt()) for (b in floor(y * k).toInt()..floor((y + bok) * k).toInt()) if (b in 0 until (1 shl z)) o += TileId(a, b, z)
    val cx = (x + bok / 2) * k - .5; val cy = (y + bok / 2) * k - .5; return o.sortedBy { hypot(it.x - cx, it.y - cy) }
}

internal class Pb(val b: ByteArray, var i: Int = 0, val n: Int = b.size) {
    fun v(): Long { var r = 0L; var s = 0; while (true) { if (i >= n || s > 63) throw IOException("pbf"); val c = b[i++].toInt(); r = r or ((c and 127).toLong() shl s); if (c >= 0) return r; s += 7 } }
    fun sub(): Pb { val l = v().toInt(); if (l < 0 || l > n - i) throw IOException("pbf"); return Pb(b, i, i + l).also { i += l } }
    fun text(): String { val p = sub(); return String(b, p.i, p.n - p.i, Charsets.UTF_8) }
    fun skip(w: Int) { when (w) { 0 -> v(); 1 -> i += 8; 2 -> sub(); 5 -> i += 4; else -> throw IOException("pbf") } }
}
private val DROGI = mapOf("motorway" to 0, "trunk" to 0, "primary" to 0, "secondary" to 1, "tertiary" to 1, "minor" to 2, "path" to 3, "track" to 3, "rail" to 4)
private val LAS = setOf("wood", "forest")

fun czytajKafelek(t: TileId, dane: ByteArray): OsmData {
    val ways = ArrayList<Way>(); val areas = ArrayList<Area>(); val places = ArrayList<Place>(); val b = if (dane.size > 2 && dane[0] == 0x1f.toByte() && dane[1] == 0x8b.toByte()) GZIPInputStream(dane.inputStream()).use { it.readBytes() } else dane
    val m = 2.0.pow(t.z)
    val g = Pb(b); while (g.i < g.n) { val k = g.v().toInt(); if (k ushr 3 != 3 || k and 7 != 2) { g.skip(k and 7); continue }
        val l = g.sub(); var nazwa = ""; val klucze = ArrayList<String>(); val wart = ArrayList<String>(); val ob = ArrayList<Pb>(); var roz = 4096
        while (l.i < l.n) { val q = l.v().toInt(); when (q ushr 3) { 1 -> nazwa = l.text(); 2 -> ob += l.sub(); 3 -> klucze += l.text(); 4 -> { val e = l.sub(); var s = ""; while (e.i < e.n) { val h = e.v().toInt(); if (h ushr 3 == 1) s = e.text() else if (h and 7 == 0) s = e.v().toString() else e.skip(h and 7) }; wart += s }; 5 -> roz = l.v().toInt(); else -> l.skip(q and 7) } }
        if (nazwa !in setOf("transportation", "water", "waterway", "landcover", "place")) continue
        for (o in ob) {
            val tag = HashMap<String, String>(); var typ = 0; var geo: Pb? = null
            while (o.i < o.n) { val q = o.v().toInt(); when (q ushr 3) { 2 -> { val e = o.sub(); while (e.i < e.n) { val a = e.v().toInt(); val c = e.v().toInt(); if (a in klucze.indices && c in wart.indices) tag[klucze[a]] = wart[c] } }; 3 -> typ = o.v().toInt(); 4 -> geo = o.sub(); else -> o.skip(q and 7) } }
            val kl = tag["class"]; val tunel = tag["brunnel"] == "tunnel"
            val rodzaj = when (nazwa) { "transportation" -> if (kl == "rail" && tunel) null else DROGI[kl]; "waterway" -> if (tunel) null else if (kl == "stream") 5 else if (kl == "river" || kl == "canal") 6 else null; "landcover" -> if (kl in LAS) 7 else null; "water" -> if (tunel) null else 8; else -> 9 } ?: continue
            val e = geo ?: continue; val cz = ArrayList<ArrayList<P>>(); var x = 0; var y = 0; fun zz() = e.v().toInt().let { (it ushr 1) xor -(it and 1) }
            while (e.i < e.n) { val q = e.v().toInt(); val ile = q ushr 3; when (q and 7) { 1, 2 -> repeat(ile) { x += zz(); y += zz(); if (q and 7 == 1) cz += ArrayList<P>(); val fy = (t.y + y.toDouble() / roz) / m; (cz.lastOrNull() ?: throw IOException("pbf")) += P(Math.toDegrees(atan(sinh(PI * (1 - 2 * fy)))), (t.x + x.toDouble() / roz) / m * 360 - 180) }; 7 -> {}; else -> throw IOException("pbf") } }
            when (rodzaj) {
                7, 8 -> for (p in cz) if (p.size > 2) areas += Area(rodzaj == 8, p)
                9 -> { val n = tag["name"]; if (typ == 1 && n != null && x in 0 until roz && y in 0 until roz && kl in setOf("city", "town", "village", "suburb", "hamlet", "quarter", "neighbourhood")) cz.firstOrNull()?.firstOrNull()?.let { places += Place(kl in setOf("city", "town", "village", "suburb"), n, it, when (kl) { "city" -> 3; "town" -> 2; "village", "suburb" -> 1; else -> 0 }) } }
                else -> { val s = if (rodzaj > 3) 0 else when (tag["surface"]) { "paved" -> 1; "unpaved" -> if (kl == "path") 3 else 2; else -> if (kl == "track") 2 else if (kl == "path" && tag["subclass"] !in setOf("cycleway", "footway", "pedestrian")) 3 else 1 }; for (p in cz) if (p.size > 1) ways += Way(rodzaj, null, LongArray(0), p, s) }
            }
        }
    }
    return OsmData(ways, areas, places)
}
