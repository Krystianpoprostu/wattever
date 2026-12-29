package pl.licznik.core

import java.time.*
import java.time.temporal.TemporalAdjusters

class Przejazd(val start: Long, val dystans: Double, val czas: Double, val podjazd: Double)

/** Tempo z własnych jazd: sekundy na kilometr po płaskim i na każdy metr w górę. Przy małej liczbie jazd trzyma się typowych wartości. */
class Tempo(val naKm: Double, val naMetr: Double, val jazd: Int) {
    fun sekund(dystans: Double, podjazd: Double) = dystans / 1000 * naKm + podjazd * naMetr
    companion object {
        const val KM = 165.0; const val METR = 2.4
        fun z(l: List<Przejazd>): Tempo {
            val r = l.filter { it.dystans > 3000 && it.czas > 300 && it.dystans / it.czas in 2.0..14.0 }.sortedByDescending { it.start }.take(60)
            // tempo = a + b * (metry w gore na km), z dwiema umownymi jazdami jako punktem wyjscia
            var n = 2.0; var sx = 20.0; var sy = 2 * KM + 20 * METR; var sxx = 400.0; var sxy = 20 * (KM + 20 * METR)
            for (j in r) { val x = j.podjazd / (j.dystans / 1000); val y = j.czas / (j.dystans / 1000); n++; sx += x; sy += y; sxx += x * x; sxy += x * y }
            val b = ((n * sxy - sx * sy) / (n * sxx - sx * sx)).coerceIn(.8, 7.0); return Tempo(((sy - b * sx) / n).coerceIn(85.0, 420.0), b, r.size)
        }
    }
}

class Tydzien(val od: LocalDate, val dystans: Double, val jazd: Int)
class Statystyki(val tygodnie: List<Tydzien>, val rok: Double, val rokCzas: Double, val rokPodjazd: Double, val rokJazd: Int, val najdluzsza: Przejazd?, val najwyzsza: Przejazd?, val najszybsza: Przejazd?, val najTydzien: Tydzien?)
fun statystyki(l: List<Przejazd>, dzis: LocalDate = LocalDate.now(), strefa: ZoneId = ZoneId.systemDefault()): Statystyki {
    fun d(p: Przejazd) = Instant.ofEpochSecond(p.start).atZone(strefa).toLocalDate()
    fun pon(x: LocalDate) = x.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val r = l.filter { it.start > 0 }; val t = r.groupBy { pon(d(it)) }.mapValues { (k, v) -> Tydzien(k, v.sumOf { it.dystans }, v.size) }; val ten = pon(dzis); val rok = r.filter { d(it).year == dzis.year }
    return Statystyki((11 downTo 0).map { ten.minusWeeks(it.toLong()) }.map { t[it] ?: Tydzien(it, 0.0, 0) }, rok.sumOf { it.dystans }, rok.sumOf { it.czas }, rok.sumOf { it.podjazd }, rok.size,
        r.maxByOrNull { it.dystans }, r.filter { it.podjazd > 0 }.maxByOrNull { it.podjazd }, r.filter { it.dystans >= 20000 && it.czas > 0 }.maxByOrNull { it.dystans / it.czas }, t.values.maxByOrNull { it.dystans })
}

/** Sekundy w strefach tętna (jeden zapis = sekunda), granice jak w liczniku: 60, 70, 80 i 90% maksimum. */
fun strefy(hr: List<Int>, max: Int): IntArray { val o = IntArray(5); for (h in hr) if (h > 0) { val p = h * 100 / max; o[if (p < 60) 0 else if (p < 70) 1 else if (p < 80) 2 else if (p < 90) 3 else 4]++ }; return o }

/** Wersja programu licznika zapisana w jego pliku. */
fun wersjaProgramu(b: ByteArray): String? { val m = "WATTEVER-FW:".toByteArray(); var i = 0; while (i < b.size - 24) { if (b[i] == m[0] && m.indices.all { b[i + it] == m[it] } && b[i + 12] in 48..57) return String(b, i + 12, 12, Charsets.ISO_8859_1).takeWhile { it.isDigit() || it == '.' }; i++ }; return null }
fun nowsza(a: String, b: String): Boolean { val x = a.split('.').map { it.toIntOrNull() ?: 0 }; val y = b.split('.').map { it.toIntOrNull() ?: 0 }; for (i in 0 until maxOf(x.size, y.size)) { val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 }); if (c != 0) return c > 0 }; return false }
