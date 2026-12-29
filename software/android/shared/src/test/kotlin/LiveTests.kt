import kotlinx.coroutines.*
import java.io.File
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import pl.licznik.core.*

/** Prawdziwe serwery (Overpass, Open-Meteo). Uruchamia się tylko z NAPRAWDE = katalog na pobrane mapy. */
class Naprawde {
    @Test fun trasaPoKrakowie() = runBlocking {
        val k = System.getenv("NAPRAWDE"); assumeTrue(k != null); val m = MapSource(File(k)); val a = P(50.0545, 19.9354); val b = P(50.0197, 19.8010)  // Wawel, Tyniec
        val t0 = System.currentTimeMillis(); val d = Trasowanie(m).droga(a, b); val t1 = System.currentTimeMillis(); val s = nawierzchnia(d, drogiTrasy(d, m)); val e = wysokosci(d); val w = prognoza(d)
        println("DROGA ${length(d).toInt()} m, prosto ${dist(a, b).toInt()} m, punktow ${d.size}, ${t1 - t0} ms; nawierzchnia ${(0..3).map { x -> s.count { it == x } * 100 / s.size }}; wysokosci ${e.minOf { it.ele }.toInt()}-${e.maxOf { it.ele }.toInt()}, w gore ${ascent(e).toInt()}")
        val p = pogodaTrasy(d, w, System.currentTimeMillis() / 1000, 3000.0); println("POGODA ${p.tMin}..${p.tMax} C, ${p.szansa}%, ${p.deszcz} mm, wiatr ${p.wiatr.toInt()}, pod ${p.pod}, z ${p.zWiatrem}")
        val c = m.cell(tileOf(a, 12)); println("PUNKTY " + c.pois.groupBy { it.type }.mapValues { it.value.size }); assertTrue(length(d) in 10000.0..18000.0); assertTrue(c.pois.isNotEmpty())
    }

    /** Licznik szuka drogi na swoich uproszczonych mapach. Wynik ma być taki sam, jak z pełnych danych na telefonie. */
    @Test fun licznikSzukaTakSamo() = runBlocking {
        val k = System.getenv("NAPRAWDE"); val sym = System.getenv("SYM"); assumeTrue(k != null && sym != null); val m = MapSource(File(k)); val sd = kotlin.io.path.createTempDirectory("siec").toFile()
        val kom = (2273..2275).flatMap { x -> (1387..1389).map { TileId(x, it, 12) } }; val dane = kom.associateWith { m.cell(it) }; val g = dane.values.map { Graf(it) }
        for ((c, d) in dane) for (x in 0..1) for (y in 0..1) { val t = TileId(c.x * 2 + x, c.y * 2 + y); File(sd, "maps/${t.x}/${t.y}.bmt").apply { parentFile.mkdirs() }.writeBytes(buildTile(t, d)) }
        val r = java.util.Random(5); val n = kom.first().north; val s = kom.last().south; val w = kom.first().west; val e = kom.last().east; val pary = ArrayList<Triple<P, P, Double>>(); var brak = 0
        fun na(p: P) = g.mapNotNull { it.najblizszy(p) }.minByOrNull { it.d }?.takeIf { it.d < 300 }?.p
        while (pary.size < 200) {  // z dala od brzegu, bo tam obie strony znaja inny kawalek swiata
            val a = na(P(s + (n - s) * (.25 + .5 * r.nextDouble()), w + (e - w) * (.25 + .5 * r.nextDouble()))) ?: continue; val b = na(P(a.lat + (r.nextDouble() - .5) * .05, a.lon + (r.nextDouble() - .5) * .07)) ?: continue; if (dist(a, b) < 100) continue
            pary += Triple(a, b, try { Trasowanie.zKosztem(g, a, b).second } catch (x: BrakDrogi) { brak++; -1.0 })
        }
        val pr = ProcessBuilder(sym, sd.path, "--trasa", File(System.getenv("SYM_DANE"), "route.bmr").path, "--test", "droga").start(); pr.outputStream.use { o -> o.write(pary.joinToString("\n") { (a, b, _) -> "${a.lat} ${a.lon} ${b.lat} ${b.lon}" }.toByteArray()) }
        val l = pr.inputStream.bufferedReader().readLines(); assertEquals(200, l.size); var zle = 0; var mx = 0; var tl = 0
        for ((i, x) in l.withIndex()) { val v = x.split(' '); val c = pary[i].third; val ok = if (c < 0) v[0] == "-1" else v[0] == "1" && kotlin.math.abs(v[2].toDouble() - c) < c * .03 + 12; mx = maxOf(mx, v[3].toInt()); tl = maxOf(tl, v[4].toInt()); if (!ok) { zle++; if (zle < 12) println("INACZEJ ${pary[i].first.lat},${pary[i].first.lon} -> ${pary[i].second.lat},${pary[i].second.lon} telefon $c licznik $x") } }
        println("ZGODNE ${200 - zle} z 200, bez drogi $brak, najwiecej wezlow $mx, kafelkow $tl"); sd.deleteRecursively(); assertTrue(zle <= 4)
    }

    /** Długa trasa: czas podglądu na prawdziwym serwerze. */
    @Test fun dlugaTrasa() = runBlocking {
        val gpx = System.getenv("DLUGA"); assumeTrue(gpx != null); val g = File(gpx).inputStream().use { parseGpx(it) }
        val q = g.pts.map { tileXY(it) }; val x = q.minOf { it.first }; val y = q.minOf { it.second }; val bok = maxOf(q.maxOf { it.first } - x, q.maxOf { it.second } - y); val l = kafelkiPodgladu(x, y, bok); assertTrue(l.size <= 36)
        var t0 = System.currentTimeMillis(); val pg = Podglad(); val d = l.map { async { pg.kafelek(it) } }.awaitAll(); println("PODGLAD ${(length(g.pts) / 1000).toInt()} km: z${l[0].z}, kafelkow ${l.size}, ${System.currentTimeMillis() - t0} ms; drog ${d.sumOf { it.ways.size }}, wod i lasow ${d.sumOf { it.areas.size }}, miejsc ${d.sumOf { it.places.size }}")
        assertTrue(d.all { it.ways.isNotEmpty() }); for ((t, o) in l.zip(d)) assertTrue(o.places.all { val k = tileXY(it.p); val f = 1.0 / (1 shl (13 - t.z)); k.first * f in t.x - .2..t.x + 1.2 && k.second * f in t.y - .2..t.y + 1.2 })
    }

    /** Zajęty serwer: aplikacja nie dobija się do niego, tylko mówi, kiedy spróbować. */
    @Test fun serwerProsiOPrzerwe() = runBlocking {
        var ile = 0; val h = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0); h.createContext("/") { x -> ile++; x.responseHeaders.add("Retry-After", "600"); x.sendResponseHeaders(429, -1); x.close() }; h.start(); val sd = kotlin.io.path.createTempDirectory("zajety").toFile()
        try { val m = MapSource(sd, "http://127.0.0.1:${h.address.port}/"); val t0 = System.currentTimeMillis(); val e = (1..5).map { runCatching { m.cell(TileId(2270, 1380 + it, 12)) }.exceptionOrNull()!!.message!! }; assertTrue(e.all { "10 min" in it }, e.toString()); assertEquals(1, ile); assertTrue(System.currentTimeMillis() - t0 < 5000) } finally { h.stop(0); sd.deleteRecursively() }
    }

    /** Nawierzchnia z szybkich kafelków kontra dokładne dane OSM, na trasie Kraków – Tyniec; do tego czas na długiej trasie. */
    @Test fun nawierzchniaZKafelkow() = runBlocking {
        val k = System.getenv("NAPRAWDE"); assumeTrue(k != null); val g = File("../../example/krakow-tyniec.gpx").inputStream().use { parseGpx(it) }.pts; val a = nawierzchnia(g, drogiTrasy(g, MapSource(File(k))))
        for (z in listOf(13, 14)) { val pg = Podglad(); pg.kafelek(TileId(0, 0, 4)); val t0 = System.currentTimeMillis(); val b = nawierzchnia(g, pg.drogi(g, z)); val m = Array(4) { IntArray(4) }; for (i in a.indices) m[a[i]][b[i]]++
            if (z == 14) assertTrue(a.indices.count { (a[it] > 1) == (b[it] > 1) } >= a.size * 95 / 100)
            println("NAW z$z ${System.currentTimeMillis() - t0} ms, zgodne ${a.indices.count { a[it] == b[it] } * 100 / a.size}%, twarda/miekka ${a.indices.count { (a[it] > 1) == (b[it] > 1) } * 100 / a.size}%; wiersz=dokladne ${m.joinToString { it.toList().toString() }}") }
        val d = System.getenv("DLUGA"); if (d != null) { val l = File(d).inputStream().use { parseGpx(it) }.pts; for (z in listOf(13, 14)) { val t0 = System.currentTimeMillis(); val b = nawierzchnia(l, Podglad().drogi(l, z)); println("NAW DLUGA z$z ${System.currentTimeMillis() - t0} ms ${(0..3).map { q -> b.count { it == q } }}") } }
    }

    /** Pętle z trzech miejsc w Krakowie z szybkich kafelków. Dokładne dane OSM sprawdzają, czy trasa wszędzie biegnie drogą, którą wolno jechać rowerem i w tę stronę. */
    @Test fun petlePoKrakowie() = runBlocking<Unit> {
        val k = System.getenv("NAPRAWDE"); assumeTrue(k != null); val pg = Podglad(); val osm = MapSource(File(k)); val out = StringBuilder()
        for (st in listOf(P(50.0545, 19.9050), P(50.0619, 19.9369), P(50.0400, 19.8700))) { val u = Ukladacz { pg.drogi(it) }; for ((km, t) in listOf(20.0 to Teren.ASFALT, 28.0 to Teren.SZUTER)) { val t0 = System.currentTimeMillis(); var ile = 0; val p = u.uloz(Zamowienie(st, km * 1000, true, t, Wiatr(270.0, 18.0))) { a, b -> if (a == 0) ile += b }; val ms = System.currentTimeMillis() - t0
            val g = HashMap<TileId, Graf>(); var poza = 0; var nie = 0; var wszystkie = 0; val q = coIle(p.linia, 25.0); val zle = ArrayList<P>()
            for (i in 1 until q.size) { val m = P((q[i - 1].lat + q[i].lat) / 2, (q[i - 1].lon + q[i].lon) / 2); val c = tileOf(m, 12); if (!osm.has(c)) continue; val x = g.getOrPut(c) { Graf(osm.cell(c)) }.najblizszy(m); wszystkie++; if (x == null || x.d > 6) { poza++; zle += m } else { val dx = (x.e.pb.lon - x.e.pa.lon) * .64; val dy = x.e.pb.lat - x.e.pa.lat; val zg = dx * (q[i].lon - q[i - 1].lon) * .64 + dy * (q[i].lat - q[i - 1].lat); if (if (zg >= 0) !x.e.przod else !x.e.tyl) nie++ } }
            println("PETLA $km $t: ${p.metry.toInt()} m, nawierzchnia ${p.udzial.map { (it * 100).toInt() }}, powtorka ${p.powtorka.toInt()}, glowne ${(p.glowne * 100).toInt()}%, wiatr ${"%.2f %.2f".format(p.polowa1, p.polowa2)}, kafelkow $ile, $ms ms; poza drogami OSM $poza, pod prad $nie z $wszystkie"); zle.take(6).forEach { println("   poza ${it.lat},${it.lon}") }; out.append("$km $t|" + p.linia.joinToString(" ") { "${it.lat},${it.lon}" } + "\n")
            assertTrue(p.metry in km * 870..km * 1130); assertTrue(p.powtorka < p.metry * .1) } }
        System.getenv("NOWA")?.let { File(it, "ukl.txt").writeText(out.toString()) }
    }

    /** Trasy przez przystanki na prawdziwych mapach: długość, dojazd do przystanku, wiatr, jedzenie po drodze. */
    @Test fun przystankiNaprawde() = runBlocking<Unit> {
        assumeTrue(System.getenv("NAPRAWDE") != null); val pg = Podglad(); val rynek = P(50.0619, 19.9369); val tyniec = P(50.0197, 19.8010); val skawina = P(49.9753, 19.8284); val niepolomice = P(50.0336, 20.2170); val augustow = P(53.8436, 22.9800); val studzieniczna = P(53.8640, 23.1170); val out = StringBuilder(); val wil = (20..60 step 3).flatMap { x -> (70..84 step 1).map { P(50.0 + it / 100.0, 20.3 + x / 200.0) } }.map { tileOf(it, 14) }.distinct().flatMap { pg.jedzenie(it) }.first { it.nazwa == "Wilaneska" }.p; println("PRZYST Wilaneska ${wil.lat},${wil.lon}")
        class T(val op: String, val st: P, val km: Double, val petla: Boolean, val pr: List<P>, val pod: Boolean? = null, val t: Teren = Teren.ASFALT)
        for (t in listOf(T("Tyniec 30", rynek, 30.0, true, listOf(tyniec)), T("Tyniec 60", rynek, 60.0, true, listOf(tyniec)), T("Tyniec 60 pod wiatr", rynek, 60.0, true, listOf(tyniec), true), T("Tyniec 60 z wiatrem", rynek, 60.0, true, listOf(tyniec), false), T("Tyniec 15, za malo", rynek, 15.0, true, listOf(tyniec)), T("Tyniec i Skawina 50", rynek, 50.0, true, listOf(tyniec, skawina)), T("Niepolomice w jedna 40", rynek, 40.0, false, listOf(niepolomice)), T("Restauracja przy dwupasmowce", P(50.7114921, 20.1777225), 30.0, false, listOf(wil, P(50.800, 20.450))), T("Augustow szuter 40", augustow, 40.0, true, listOf(studzieniczna), null, Teren.SZUTER))) {
            val u = Ukladacz { pg.drogi(it) }; var ile = 0; val t0 = System.currentTimeMillis(); val byly = ArrayList<List<P>>()
            for (w in 0..1) { val p = u.uloz(Zamowienie(t.st, t.km * 1000, t.petla, t.t, t.pod?.let { Wiatr(270.0, 18.0) }, w, byly.toList(), t.pod ?: t.petla, t.pr)) { a, b -> if (a == 0) ile += b }; byly += p.linia; val q = coIle(p.linia, 20.0)
                val t1 = System.currentTimeMillis(); val j = pg.jedzenie(p.linia); println("PRZYST ${t.op} #$w: ${"%.1f".format(p.metry / 1000)} km, do przystanku ${t.pr.map { x -> q.minOf { dist(it, x) }.toInt() }} m, powtorka ${"%.1f".format(p.powtorka / 1000)}, nawierzchnia ${p.udzial.map { (it * 100).toInt() }}, glowne ${(p.glowne * 100).toInt()}%, wiatr ${"%.2f %.2f".format(p.polowa1, p.polowa2)}, znana ${"%.2f".format(p.znana)}, kafelkow $ile, ${t1 - t0} ms; jedzenie ${j.groupBy { it.j.typ }.mapValues { it.value.size }} w ${System.currentTimeMillis() - t1} ms")
                out.append("${t.op} #$w|" + p.linia.joinToString(" ") { "${it.lat},${it.lon}" } + "\n"); assertTrue(t.pr.all { x -> q.minOf { dist(it, x) } < 400 }) } }
        System.getenv("NOWA")?.let { File(it, "przyst.txt").writeText(out.toString()) }
    }
    @Test fun szukajMiejscowosci() = runBlocking<Unit> { assumeTrue(System.getenv("NAPRAWDE") != null); val w = Wyszukiwarka(); for (q in listOf("Hel", "nowa wies", "Suwalki", "Ustrzyki Gó")) { delay(1500); val o = w.szukaj(q, P(50.06, 19.94)); println("SZUKAJ $q: " + o.take(5).joinToString(" | ") { "${it.nazwa} (${it.opis})" }); assertTrue(o.isNotEmpty()) } }
}
