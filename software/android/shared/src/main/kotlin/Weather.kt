package pl.licznik.core

import com.google.gson.JsonParser
import java.io.IOException
import java.util.Locale
import kotlin.math.*

private const val METEO = "https://api.open-meteo.com/v1"
private fun wsp(p: List<P>) = "latitude=" + p.joinToString(",") { String.format(Locale.ROOT, "%.4f", it.lat) } + "&longitude=" + p.joinToString(",") { String.format(Locale.ROOT, "%.4f", it.lon) }

/** Punkt na każdym [co] metrze linii, razem z końcem. */
fun coIle(p: List<P>, co: Double): List<P> { val o = arrayListOf(p[0]); var d = 0.0; var n = co; for (i in 1 until p.size) { val l = dist(p[i - 1], p[i]); while (l > 0 && n <= d + l) { val u = (n - d) / l; o += P(p[i - 1].lat + (p[i].lat - p[i - 1].lat) * u, p[i - 1].lon + (p[i].lon - p[i - 1].lon) * u); n += co }; d += l }; if (dist(o.last(), p.last()) > 1) o += p.last(); return o }

/** Dodaje wysokości z modelu Copernicus (Open-Meteo). Punkty co ok. 90 m, bo dokładniejszy model nie jest. */
suspend fun wysokosci(p: List<P>, baza: String = METEO): List<P> {
    val q = coIle(p, max(90.0, length(p) / 480)); val o = ArrayList<P>()
    for (c in q.chunked(100)) { val r = http("$baza/elevation?" + wsp(c)); if (r.code != 200) throw HttpError(r.code, r.text); val e = JsonParser.parseString(r.text).asJsonObject["elevation"].asJsonArray; if (e.size() != c.size) throw IOException("Open-Meteo"); c.forEachIndexed { i, a -> o += P(a.lat, a.lon, if (e[i].isJsonNull) 0.0 else e[i].asDouble) } }
    val gl = o.indices.map { i -> (max(0, i - 1)..min(o.lastIndex, i + 1)).map { o[it].ele }.average() }
    // wysokosc przenoszona na oryginalne punkty, zeby nie sciac zakretow
    val dq = DoubleArray(o.size); for (i in 1 until o.size) dq[i] = min(length(p), i * max(90.0, length(p) / 480)); var d = 0.0; var j = 1
    return p.mapIndexed { i, a -> if (i > 0) d += dist(p[i - 1], a); while (j < o.lastIndex && dq[j] < d) j++; val l = dq[j] - dq[j - 1]; val u = if (l > 0) ((d - dq[j - 1]) / l).coerceIn(0.0, 1.0) else 0.0; P(a.lat, a.lon, gl[j - 1] + (gl[j] - gl[j - 1]) * u) }
}

class Prognoza(val miejsca: List<P>, val t0: Long, val temp: List<DoubleArray>, val szansa: List<DoubleArray>, val deszcz: List<DoubleArray>, val wiatr: List<DoubleArray>, val skad: List<DoubleArray>) { val godzin get() = temp[0].size }
suspend fun prognoza(p: List<P>, baza: String = METEO): Prognoza {
    val m = coIle(p, max(1000.0, length(p) / 4)).take(6)
    val r = http("$baza/forecast?${wsp(m)}&hourly=temperature_2m,precipitation_probability,precipitation,wind_speed_10m,wind_direction_10m&timeformat=unixtime&forecast_days=4"); if (r.code != 200) throw HttpError(r.code, r.text)
    val j = JsonParser.parseString(r.text).let { if (it.isJsonArray) it.asJsonArray.map { e -> e.asJsonObject["hourly"].asJsonObject } else listOf(it.asJsonObject["hourly"].asJsonObject) }; if (j.size != m.size) throw IOException("Open-Meteo")
    fun k(n: String) = j.map { h -> h[n].asJsonArray.map { if (it.isJsonNull) 0.0 else it.asDouble }.toDoubleArray() }
    return Prognoza(m, j[0]["time"].asJsonArray[0].asLong, k("temperature_2m"), k("precipitation_probability"), k("precipitation"), k("wind_speed_10m"), k("wind_direction_10m"))
}

/** Pogoda widziana z siodełka: [pod], [boczny], [zWiatrem] to części trasy; [deszcz] w mm; [szansa] w %. */
class PogodaTrasy(val tMin: Double, val tMax: Double, val szansa: Int, val deszcz: Double, val wiatr: Double, val pod: Double, val boczny: Double, val zWiatrem: Double)
fun pogodaTrasy(p: List<P>, w: Prognoza, start: Long, sekund: Double): PogodaTrasy {
    val q = coIle(p, max(200.0, length(p) / 200)); var a = Double.MAX_VALUE; var b = -a; var sz = 0.0; var wi = 0.0; var pod = 0; var zw = 0; val mm = HashMap<Long, Double>(); val n = q.size - 1
    for (i in 0 until n) {
        val g = (start + sekund * i / n - w.t0) / 3600; val h = g.toInt().coerceIn(0, w.godzin - 1); val m = w.miejsca.indices.minByOrNull { dist(w.miejsca[it], q[i]) }!!
        a = min(a, w.temp[m][h]); b = max(b, w.temp[m][h]); sz = max(sz, w.szansa[m][h]); mm[h.toLong()] = max(mm[h.toLong()] ?: 0.0, w.deszcz[m][h]); wi += w.wiatr[m][h]
        val kurs = atan2((q[i + 1].lon - q[i].lon) * mLon(q[i].lat), (q[i + 1].lat - q[i].lat) * M_LAT); val s = w.wiatr[m][h] * cos(Math.toRadians(w.skad[m][h]) - kurs); if (s > 5) pod++ else if (s < -5) zw++
    }
    return PogodaTrasy(a, b, sz.roundToInt(), mm.values.sum() * min(1.0, sekund / 3600 / mm.size), wi / n, pod.toDouble() / n, (n - pod - zw).toDouble() / n, zw.toDouble() / n)
}
