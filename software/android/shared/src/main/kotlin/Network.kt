package pl.licznik.core

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.*

const val AGENT = "licznik-rowerowy/1.0"
class HttpError(val code: Int, val body: String) : IOException(tr("Serwer odpowiedział $code", "Server responded $code"))
class Resp(val code: Int, val body: ByteArray, val czekaj: Int = 0) { val text get() = String(body) }

fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
fun form(vararg p: Pair<String, String>) = p.joinToString("&") { enc(it.first) + "=" + enc(it.second) }.toByteArray()

suspend fun http(url: String, body: ByteArray? = null, type: String = "application/x-www-form-urlencoded", token: String? = null, timeout: Int = 30000): Resp = runInterruptible(Dispatchers.IO) {
    val c = URI(url).toURL().openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 15000; c.readTimeout = timeout; c.setRequestProperty("User-Agent", AGENT); c.instanceFollowRedirects = false; if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", type); c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
        val code = c.responseCode; Resp(code, (if (code >= 400) c.errorStream else c.inputStream)?.use { it.readBytes() } ?: ByteArray(0), c.getHeaderField("Retry-After")?.toIntOrNull() ?: 0)
    } finally { c.disconnect() }
}

/** Mapy OSM z pamięcią podręczną na dysku; jedno zapytanie na kafelek z12. */
class MapSource(private val cache: File, private val url: String = "https://overpass.private.coffee/api/interpreter") {  // ten serwer pozwala na użycie w aplikacjach
    private val maxAge = 120L * 86400_000
    private val mem = object : LinkedHashMap<TileId, OsmData>(8, .75f, true) { override fun removeEldestEntry(e: Map.Entry<TileId, OsmData>) = size > 6 }
    private val zamki = HashMap<TileId, kotlinx.coroutines.sync.Mutex>(); private val naraz = kotlinx.coroutines.sync.Semaphore(2); @Volatile private var przerwaDo = 0L
    // _2: dane z punktami (woda, sklepy); starsze pliki zostaja na wypadek braku internetu
    private fun plik(t: TileId) = File(cache, "${t.z}_${t.x}_${t.y}_2.json.gz"); private fun stary(t: TileId) = File(cache, "${t.z}_${t.x}_${t.y}.json.gz")
    fun has(t: TileId) = plik(t).exists() || stary(t).exists()
    suspend fun cell(t: TileId): OsmData { synchronized(mem) { mem[t] }?.let { return it }; val z = synchronized(zamki) { zamki.getOrPut(t) { kotlinx.coroutines.sync.Mutex() } }; z.lock(); try { naraz.acquire(); try { return wczytaj(t) } finally { naraz.release() } } finally { z.unlock() } }
    private suspend fun wczytaj(t: TileId): OsmData {
        synchronized(mem) { mem[t] }?.let { return it }
        var f = plik(t)
        if (!f.exists() || System.currentTimeMillis() - f.lastModified() > maxAge) try { download(t, f); stary(t).delete() } catch (e: IOException) { if (!f.exists()) f = stary(t).takeIf { it.exists() } ?: throw e }
        return withContext(Dispatchers.Default) { try { GZIPInputStream(f.inputStream().buffered()).reader().use { parseOverpass(it) } } catch (e: Exception) { f.delete(); throw IOException(tr("Uszkodzone dane mapy, spróbuj ponownie", "Map data is damaged, please try again"), e) } }.also { synchronized(mem) { mem[t] = it } }
    }
    /** Serwer prosi o przerwę: krótką przeczekaj, przy długiej od razu powiedz o niej. */
    private suspend fun przerwa() { val ms = przerwaDo - System.currentTimeMillis(); if (ms > 30000) { val m = (ms / 60000 + 1).toInt(); throw IOException(tr("Serwer map jest zajęty. Spróbuj ponownie za $m min.", "The map server is busy. Try again in $m min.")) }; if (ms > 0) delay(ms) }
    private suspend fun download(t: TileId, f: File) = download(overpassQuery(t), f)
    private suspend fun download(q: String, f: File) {
        cache.mkdirs(); var wait = 2000L
        repeat(5) { n ->
            przerwa()
            val r = try { http(url, form("data" to q), timeout = 120000) } catch (e: IOException) { if (n == 4) throw e; null }
            if (r != null && r.code == 200 && r.body.isNotEmpty() && r.body[0] == '{'.code.toByte()) { val tmp = File(f.path + ".tmp"); GZIPOutputStream(tmp.outputStream()).use { it.write(r.body) }; tmp.copyTo(f, true); tmp.delete(); return }
            if (r != null && r.code !in setOf(200, 429, 502, 503, 504)) throw HttpError(r.code, r.text)
            if (r != null && r.czekaj > 0) przerwaDo = maxOf(przerwaDo, System.currentTimeMillis() + r.czekaj.coerceAtMost(3600) * 1000L)
            if (n < 4) delay(wait); wait = minOf(wait * 2, 15000)
        }
        throw IOException(tr("Serwer map jest zajęty, spróbuj za kilka minut", "The map server is busy, try again in a few minutes"))
    }
}

class StravaRoute(val id: String, val name: String, val distance: Double, val ascent: Double, val line: List<P>)
class StravaTokens(val access: String, val refresh: String, val expires: Long, val athlete: String)

/** Strava API v3. Klucze aplikacji należą do użytkownika (strava.com/settings/api). */
class Strava(private val id: String, private val secret: String, var tokens: StravaTokens?, private val bases: List<String> = listOf(OLD, NEW), private val save: (StravaTokens?) -> Unit) {
    companion object {
        const val OLD = "https://www.strava.com/api/v3"; const val NEW = "https://api-v3.strava.com"  // nowy adres dziala od 4.01.2027
        const val REDIRECT = "bikemonitor://localhost/strava"; const val SCOPE = "read,read_all,activity:write"
        fun authUrl(id: String, state: String) = "https://www.strava.com/oauth/mobile/authorize?client_id=${enc(id)}&redirect_uri=${enc(REDIRECT)}&response_type=code&approval_prompt=auto&scope=${enc(SCOPE)}&state=${enc(state)}"
    }
    private var base = 0
    private suspend fun token(vararg p: Pair<String, String>): JsonObject {
        val b = form("client_id" to id, "client_secret" to secret, *p); val r = call("/oauth/token", b, auth = false)
        if (r.code != 200) throw HttpError(r.code, r.text); return JsonParser.parseString(r.text).asJsonObject
    }
    suspend fun exchange(code: String) { val j = token("code" to code, "grant_type" to "authorization_code"); set(j, j["athlete"].asJsonObject["id"].asString) }
    private fun set(j: JsonObject, a: String) { tokens = StravaTokens(j["access_token"].asString, j["refresh_token"].asString, j["expires_at"].asLong, a); save(tokens) }
    private suspend fun fresh(): String {
        val t = tokens ?: throw IOException(tr("Połącz najpierw konto Strava", "Connect your Strava account first"))
        if (t.expires - System.currentTimeMillis() / 1000 > 300) return t.access
        try { set(token("refresh_token" to t.refresh, "grant_type" to "refresh_token"), t.athlete) } catch (e: HttpError) { if (e.code == 400 || e.code == 401) { tokens = null; save(null); throw IOException(tr("Strava wymaga ponownego połączenia konta", "Please reconnect your Strava account")) }; throw e }
        return tokens!!.access
    }
    /** Gdy stary adres API zniknie, przechodzi na nowy. 404/410 bez treści JSON oznacza brak adresu, a nie brak obiektu. */
    private suspend fun call(path: String, body: ByteArray? = null, type: String = "application/x-www-form-urlencoded", auth: Boolean = true): Resp {
        val tk = if (auth) fresh() else null
        var r = http(bases[base] + path, body, type, tk, 60000)
        if ((r.code == 410 || r.code in 301..308 || (r.code == 404 && !r.text.trimStart().startsWith("{"))) && bases.size > 1) { base = 1 - base; r = http(bases[base] + path, body, type, tk, 60000) }
        return r
    }
    private suspend fun json(path: String, body: ByteArray? = null, type: String = "application/x-www-form-urlencoded"): JsonElement {
        val r = call(path, body, type)
        when (r.code) { in 200..299 -> return JsonParser.parseString(r.text); 429 -> throw IOException(tr("Limit Stravy wyczerpany, spróbuj za 15 minut", "Strava limit reached, try again in 15 minutes")); 401, 402, 403 -> throw IOException(tr("Strava odmówiła dostępu. Sprawdź subskrypcję i połącz konto ponownie.", "Strava denied access. Check your subscription and reconnect the account.")); else -> throw HttpError(r.code, r.text) }
    }
    suspend fun routes(): List<StravaRoute> {
        val o = ArrayList<StravaRoute>(); var page = 1
        while (page <= 10) {
            val a = json("/athletes/${tokens?.athlete ?: throw IOException("Połącz najpierw konto Strava")}/routes?per_page=50&page=$page") as JsonArray
            for (e in a) { val j = e.asJsonObject; o += StravaRoute(j["id_str"]?.takeIf { !it.isJsonNull }?.asString ?: j["id"].asString, j["name"].asString, j["distance"].asDouble, j["elevation_gain"]?.takeIf { !it.isJsonNull }?.asDouble ?: 0.0, j["map"]?.takeIf { it.isJsonObject }?.asJsonObject?.get("summary_polyline")?.takeIf { !it.isJsonNull }?.asString?.let(::polyline) ?: emptyList()) }
            if (a.size() < 50) break; page++
        }
        return o
    }
    suspend fun gpx(id: String): Gpx { val r = call("/routes/$id/export_gpx"); if (r.code != 200) throw HttpError(r.code, r.text); return parseGpx(r.body.inputStream()) }
    suspend fun gpxPlik(id: String): ByteArray { val r = call("/routes/$id/export_gpx"); if (r.code != 200) throw HttpError(r.code, r.text); return r.body }
    /** Zwraca id aktywności. Powtórka tej samej jazdy zwraca id istniejącej. */
    suspend fun upload(fit: ByteArray, name: String): String {
        val b = "licznik" + java.util.UUID.randomUUID().toString().replace("-", ""); val o = Out()
        for ((k, v) in listOf("data_type" to "fit", "external_id" to name)) o.raw("--$b\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n".toByteArray())
        o.raw("--$b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray()); o.raw(fit); o.raw("\r\n--$b--\r\n".toByteArray())
        var j = json("/uploads", o.bytes(), "multipart/form-data; boundary=$b").asJsonObject; val up = (j["id_str"] ?: j["id"]).asString; var wait = 1500L
        repeat(12) {
            j["activity_id"]?.takeIf { !it.isJsonNull }?.let { return it.asString }
            j["error"]?.takeIf { !it.isJsonNull }?.asString?.let { e -> Regex("duplicate of.*?(\\d{5,})").find(e)?.let { return it.groupValues[1] }; if ("duplicate" in e) return "duplikat"; throw IOException("Strava: $e") }
            delay(wait); wait = minOf(wait * 3 / 2, 10000); j = json("/uploads/$up").asJsonObject
        }
        throw IOException(tr("Strava jeszcze przetwarza jazdę, sprawdzę później", "Strava is still processing the ride, I'll check later"))
    }
}

fun polyline(s: String): List<P> {
    val o = ArrayList<P>(); var i = 0; var a = 0; var b = 0
    fun n(): Int { var r = 0; var k = 0; while (i < s.length) { val c = s[i++].code - 63; r = r or ((c and 31) shl k); k += 5; if (c < 32) break }; return if (r and 1 != 0) (r shr 1).inv() else r shr 1 }
    while (i < s.length) { a += n(); b += n(); o += P(a / 1e5, b / 1e5) }
    return o
}

class Package(val route: ByteArray, val tiles: Map<TileId, ByteArray>, val cueCount: Int)

/** Trasa + mapa korytarza. Bez internetu trasa i tak powstaje, tylko bez mapy i nazw ulic. */
suspend fun prepare(name: String, pts: List<P>, maps: MapSource, widthM: Double = 1500.0, progress: (Float) -> Unit = {}): Package {
    val want = corridor(tidy(pts), widthM); val cells = want.groupBy { it.parent }; val tiles = LinkedHashMap<TileId, ByteArray>(); val roads = ArrayList<OsmData>(); val gotowe = java.util.concurrent.atomic.AtomicInteger()
    val box = corridor(tidy(pts), 60.0)
    val cz = coroutineScope { cells.map { (c, ts) -> async {
        val d = maps.cell(c)
        withContext(Dispatchers.Default) { ts.map { it to buildTile(it, d) } to if (ts.any { it in box }) OsmData(d.ways.filter { w -> w.kind < 4 && w.pts.any { tileOf(it) in box } }, emptyList(), emptyList()) else null }.also { progress(gotowe.incrementAndGet() / cells.size.toFloat()) }
    } }.awaitAll() }
    for ((t, r) in cz) { tiles += t; if (r != null) roads += r }
    return withContext(Dispatchers.Default) { val r = Roads(roads); Package(buildRoute(name, pts, r), tiles, cues(tidy(pts), r).size) }
}
