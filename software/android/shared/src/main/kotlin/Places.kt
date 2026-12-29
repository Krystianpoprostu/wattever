package pl.licznik.core

import com.google.gson.JsonParser
import java.io.IOException
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.math.*
import kotlinx.coroutines.delay

// ---------- wyszukiwarka miejscowości ----------
class Miejsce(val nazwa: String, val opis: String, val p: P, val ranga: Int)

/** Nazwa bez wielkich liter i ogonków, żeby „lodz” pasowało do „Łódź”. */
internal fun prosto(s: String) = java.text.Normalizer.normalize(s.trim().lowercase(Locale.ROOT).replace('ł', 'l'), java.text.Normalizer.Form.NFD).filter { it.category != CharCategory.NON_SPACING_MARK }
private val RANGI = mapOf("city" to 4, "town" to 3, "village" to 2, "suburb" to 2, "municipality" to 1, "quarter" to 1, "hamlet" to 1)

/** Photon (dane OpenStreetMap), a gdy nie działa, Open-Meteo, które zna mniej wsi. Photon odrzuca częste zapytania, więc pytamy dopiero po naciśnięciu „Szukaj”, a nie przy każdej literze. */
class Wyszukiwarka(private val url: String = "https://photon.komoot.io/api/", private val zapas: String = "https://geocoding-api.open-meteo.com/v1/search", private val przerwa: Long = 1200) {
    /** Najpierw szuka wszędzie. Gdy tak samo nazywa się wiele miejsc, dopytuje o te w pobliżu [blisko]. */
    suspend fun szukaj(q: String, blisko: P): List<Miejsce> {
        val a = try { pytaj(q, "") } catch (e: IOException) { try { zapasowo(q) } catch (_: IOException) { throw e } }; val c = prosto(q); fun ten(m: Miejsce) = prosto(m.nazwa) == c
        val b = if (a.count(::ten) < 3) emptyList() else { delay(przerwa); try { pytaj(q, String.format(Locale.ROOT, "&lat=%.1f&lon=%.1f", blisko.lat, blisko.lon)) } catch (e: IOException) { emptyList() } }
        val o = ArrayList<Miejsce>(); for (m in a + b) if (o.none { it.nazwa == m.nazwa && dist(it.p, m.p) < 3000 }) o += m
        val (tak, inne) = o.partition(::ten); return (tak.sortedWith(compareBy({ -max(2, it.ranga) }, { dist(blisko, it.p) })) + inne).take(12)
    }
    private suspend fun zapasowo(q: String): List<Miejsce> { val r = http("$zapas?name=${enc(q.trim())}&count=20&language=${if (Jezyk.en) "en" else "pl"}&format=json", timeout = 15000); if (r.code != 200) throw HttpError(r.code, r.text)
        return JsonParser.parseString(r.text).asJsonObject["results"]?.asJsonArray?.mapNotNull { e -> val t = e.asJsonObject
            fun s(k: String) = t[k]?.takeIf { it.isJsonPrimitive }?.asString
            if (s("feature_code")?.startsWith("PPL") != true) return@mapNotNull null; val n = s("name") ?: return@mapNotNull null; val l = s("population")?.toIntOrNull() ?: 0
            Miejsce(n, listOfNotNull(s("admin2")?.lowercase()?.takeIf { it.startsWith("powiat") }, s("admin1")?.replaceFirst(Regex("^województwo ", RegexOption.IGNORE_CASE), ""), if (s("country_code") == "PL") null else s("country")).filter { it != n }.distinct().joinToString(", "), P(t["latitude"].asDouble, t["longitude"].asDouble), if (l > 100000) 4 else if (l > 10000) 3 else 2) } ?: emptyList() }
    private suspend fun pytaj(q: String, gdzie: String): List<Miejsce> {
        for (n in 0..2) { val r = http("$url?q=${enc(q.trim())}&limit=10&osm_tag=place$gdzie", timeout = 15000); if (r.code == 200) return czytajMiejsca(r.text); if (r.code !in setOf(429, 502, 503, 504)) throw HttpError(r.code, r.text); delay(przerwa * (n + 1)) }
        throw IOException(tr("Wyszukiwarka jest teraz zajęta. Spróbuj za chwilę.", "Search is busy right now. Try again in a moment."))
    }
}
internal fun czytajMiejsca(json: String): List<Miejsce> = JsonParser.parseString(json).asJsonObject["features"].asJsonArray.mapNotNull { e ->
    val f = e.asJsonObject; val t = f["properties"].asJsonObject; fun s(k: String) = t[k]?.takeIf { it.isJsonPrimitive }?.asString
    val n = s("name") ?: return@mapNotNull null; val g = f["geometry"].asJsonObject["coordinates"].asJsonArray
    val pl = s("countrycode") == "PL"; val opis = listOfNotNull(s("city"), s("county"), s("state")?.removePrefix("województwo "), if (pl) null else s("country")).filter { it != n }.distinct().joinToString(", ")
    Miejsce(n, opis, P(g[1].asDouble, g[0].asDouble), RANGI[s("osm_value")] ?: 0)
}

// ---------- jedzenie ----------
enum class Posilek { JEDZENIE, KAWA, SKLEP }
/** [rodzaj] to znacznik OSM, np. „restaurant”. */
class Jedzenie(val typ: Posilek, val rodzaj: String, val nazwa: String?, val p: P)
/** [metr]: w którym miejscu trasy; [obok]: ile metrów od niej. */
class JedzenieNaTrasie(val j: Jedzenie, val metr: Double, val obok: Double)

private val POSILKI = mapOf("restaurant" to Posilek.JEDZENIE, "fast_food" to Posilek.JEDZENIE, "food_court" to Posilek.JEDZENIE, "pub" to Posilek.JEDZENIE, "bar" to Posilek.JEDZENIE, "biergarten" to Posilek.JEDZENIE,
    "cafe" to Posilek.KAWA, "ice_cream" to Posilek.KAWA, "bakery" to Posilek.KAWA, "confectionery" to Posilek.KAWA, "supermarket" to Posilek.SKLEP, "convenience" to Posilek.SKLEP, "greengrocer" to Posilek.SKLEP, "deli" to Posilek.SKLEP)

internal fun rozpakuj(d: ByteArray) = if (d.size > 2 && d[0] == 0x1f.toByte() && d[1] == 0x8b.toByte()) GZIPInputStream(d.inputStream()).use { it.readBytes() } else d
/** Miejsca z jedzeniem z kafelka z14; w mniejszych powiększeniach ich nie ma. */
fun jedzenieKafelka(t: TileId, dane: ByteArray): List<Jedzenie> {
    val o = ArrayList<Jedzenie>(); val g = Pb(rozpakuj(dane)); val m = 2.0.pow(t.z)
    while (g.i < g.n) { val k = g.v().toInt(); if (k ushr 3 != 3 || k and 7 != 2) { g.skip(k and 7); continue }
        val l = g.sub(); var nazwa = ""; val klucze = ArrayList<String>(); val wart = ArrayList<String>(); val ob = ArrayList<Pb>(); var roz = 4096
        while (l.i < l.n) { val q = l.v().toInt(); when (q ushr 3) { 1 -> { nazwa = l.text(); if (nazwa != "poi") break }; 2 -> ob += l.sub(); 3 -> klucze += l.text(); 4 -> { val e = l.sub(); var s = ""; while (e.i < e.n) { val h = e.v().toInt(); if (h ushr 3 == 1) s = e.text() else e.skip(h and 7) }; wart += s }; 5 -> roz = l.v().toInt(); else -> l.skip(q and 7) } }
        if (nazwa != "poi") continue; val kSub = klucze.indexOf("subclass"); val kNaz = klucze.indexOf("name")
        for (f in ob) { var sub = ""; var n = ""; var geo: Pb? = null
            while (f.i < f.n) { val q = f.v().toInt(); when (q ushr 3) { 2 -> { val e = f.sub(); while (e.i < e.n) { val a = e.v().toInt(); val c = e.v().toInt(); if (a == kSub) sub = wart.getOrElse(c) { "" } else if (a == kNaz) n = wart.getOrElse(c) { "" } } }; 4 -> geo = f.sub(); else -> f.skip(q and 7) } }
            val typ = POSILKI[sub] ?: continue; val e = geo ?: continue; e.v(); fun zz() = e.v().toInt().let { (it ushr 1) xor -(it and 1) }
            val x = zz(); val y = zz(); if (x !in 0 until roz || y !in 0 until roz) continue  // reszta nalezy do sasiada
            o += Jedzenie(typ, sub, n.ifBlank { null }, P(Math.toDegrees(atan(sinh(PI * (1 - 2 * (t.y + y.toDouble() / roz) / m)))), (t.x + x.toDouble() / roz) / m * 360 - 180)) }
    }
    return o
}

/** Miejsca do [max] metrów od trasy, w kolejności jazdy. */
fun przyTrasie(l: List<P>, j: List<Jedzenie>, max: Double = JEDZENIE_OBOK): List<JedzenieNaTrasie> {
    val krok = 25.0; val q = coIle(l, krok); val kx = mLon(l[0].lat); val pola = HashMap<Long, ArrayList<Int>>(); fun k(a: Int, b: Int) = a * 1000003L + b
    fun gx(p: P) = floor(p.lon * kx / max).toInt()
    fun gy(p: P) = floor(p.lat * M_LAT / max).toInt()
    for (i in q.indices) pola.getOrPut(k(gx(q[i]), gy(q[i]))) { ArrayList() } += i
    return j.mapNotNull { m -> var naj = max; var gdzie = -1; for (a in -1..1) for (b in -1..1) for (i in pola[k(gx(m.p) + a, gy(m.p) + b)] ?: continue) { val d = dist(q[i], m.p); if (d < naj) { naj = d; gdzie = i } }; if (gdzie < 0) null else JedzenieNaTrasie(m, gdzie * krok, naj) }.sortedBy { it.metr }
}
const val JEDZENIE_OBOK = 300.0
