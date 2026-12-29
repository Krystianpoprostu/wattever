import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.io.DataInputStream
import java.io.IOException
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.junit.jupiter.api.Assumptions.assumeTrue
import pl.licznik.core.*

class Testy {
    @Test fun gpx() {
        val g = parseGpx("""<?xml version="1.0"?><!DOCTYPE gpx SYSTEM "http://127.0.0.1:1/x.dtd"><gpx xmlns="http://www.topografix.com/GPX/1/1"><metadata><name>M</name></metadata><trk><name>Żółta &amp; pętla</name><trkseg><trkpt lat="50" lon="20"><ele>200</ele></trkpt><trkpt lat="50.01" lon="20"/></trkseg></trk></gpx>""".byteInputStream())
        assertEquals("Żółta & pętla", g.name); assertEquals(1111.9, length(g.pts), 1.0); assertTrue(ascent(g.pts).isNaN())
        assertFails { parseGpx("<gpx/>".byteInputStream()) }
    }
    @Test fun kafelekTnieDrogiIWielokaty() {
        val t = tileOf(P(50.05, 19.9)); val mid = P((t.north + t.south) / 2, (t.west + t.east) / 2); val w = t.east - t.west
        val road = Way(1, "Długa", longArrayOf(1, 2), listOf(P(mid.lat, t.west - w), P(mid.lat, t.east + w)))
        val lake = Area(true, listOf(P(t.south - 1, t.west - 1), P(t.south - 1, t.east + 1), P(t.north + 1, t.east + 1), P(t.north + 1, t.west - 1), P(t.south - 1, t.west - 1)))
        val b = buildTile(t, OsmData(listOf(road), listOf(lake), listOf(Place(true, "Kraków", mid)))); assertEquals("BMT1", String(b, 0, 4)); assertEquals(3, b[14].toInt()); assertTrue(b.size < 120, "${b.size}")
    }
    @Test fun skretyTylkoNaSkrzyzowaniach() {
        val a = P(50.0, 20.0); val x = P(50.005, 20.0); val e = P(50.005, 20.01); val n = P(50.01, 20.0)
        val r = Roads(listOf(OsmData(listOf(Way(2, "Prosta", longArrayOf(1, 2, 3), listOf(a, x, n)), Way(2, "Boczna", longArrayOf(2, 4), listOf(x, e))), emptyList(), emptyList())))
        val c = cues(tidy(listOf(a, x, e)), r); assertEquals(1, c.size); assertEquals("Boczna", c[0].name); assertEquals(45, c[0].turn)
        val winding = Roads(listOf(OsmData(listOf(Way(2, "Kręta", longArrayOf(1, 2, 4), listOf(a, x, e))), emptyList(), emptyList()))); assertEquals(0, cues(tidy(listOf(a, x, e)), winding).size)
    }
    private val siatka = run { // kwadrat 1-2-3-4 z jednokierunkowym skrotem 1->3 i osobna autostrada
        val a = P(50.0, 20.0); val b = P(50.01, 20.0); val c = P(50.01, 20.01); val d = P(50.0, 20.01)
        OsmData(listOf(Way(2, "A", longArrayOf(1, 2, 3), listOf(a, b, c), 1), Way(3, "Las", longArrayOf(3, 4, 1), listOf(c, d, a), 3, 0, 1.6), Way(2, "Skrót", longArrayOf(1, 3), listOf(a, c), 1, 1)), emptyList(), emptyList()) }
    @Test fun trasowanie() {
        val g = listOf(Graf(siatka)); val a = P(50.0001, 20.0); val c = P(50.0099, 20.01); val tam = Trasowanie.szukaj(g, a, c); val wracam = Trasowanie.szukaj(g, c, a)
        assertTrue(length(tam) < 1450, "skrotem ${length(tam)}"); assertTrue(length(wracam) > 1700, "pod prad nie wolno: ${length(wracam)}"); assertTrue(wracam.any { dist(it, P(50.01, 20.0)) < 1 }, "asfaltem, nie lasem")
        assertFailsWith<BrakDrogi> { Trasowanie.szukaj(g, a, P(50.2, 20.2)) }; val krotko = Trasowanie.szukaj(g, P(50.002, 20.0), P(50.004, 20.0)); assertEquals(2, krotko.size); assertEquals(222.4, length(krotko), 2.0)
    }
    @Test fun nawierzchnie() { val s = nawierzchnia(listOf(P(50.0, 20.0), P(50.01, 20.0), P(50.01, 20.01), P(50.0, 20.01)), Roads(listOf(siatka)), 60); assertEquals(1, s[5]); assertEquals(3, s[55]); assertEquals(0, s.count { it == 0 }) }
    @Test fun osmTagi() {
        val j = """{"elements":[{"type":"way","id":1,"nodes":[1,2],"tags":{"highway":"residential","oneway":"yes","surface":"asphalt"},"geometry":[{"lat":50,"lon":20},{"lat":50.01,"lon":20}]},{"type":"way","id":2,"nodes":[1,2],"tags":{"highway":"motorway"},"geometry":[{"lat":50,"lon":20},{"lat":50.01,"lon":20}]},
            {"type":"way","id":3,"nodes":[5,6,7,5],"tags":{"shop":"supermarket","name":"Sklep","building":"yes"},"geometry":[{"lat":50,"lon":20},{"lat":50,"lon":20.001},{"lat":50.001,"lon":20},{"lat":50,"lon":20}]},{"type":"node","id":9,"lat":50.002,"lon":20.002,"tags":{"amenity":"drinking_water"}}]}"""
        val d = parseOverpass(j.reader()); assertEquals(2, d.ways.size); assertEquals(1, d.ways[0].dir); assertEquals(1, d.ways[0].surf); assertEquals(0.0, d.ways[1].cost); assertEquals(0, d.areas.size); assertEquals(listOf(12, 11), d.pois.map { it.type }); assertEquals("Sklep", d.pois[0].name)
        val t = tileOf(P(50.002, 20.002)); assertTrue(buildTile(t, d).size > buildTile(t, OsmData(d.ways, d.areas, d.places)).size)
    }
    @Test fun tempoIStatystyki() {
        val puste = Tempo.z(emptyList()); assertEquals(Tempo.KM, puste.naKm, .5); assertEquals(Tempo.METR, puste.naMetr, .05)
        val dzis = java.time.LocalDate.of(2026, 12, 30); val z = java.time.ZoneId.of("Europe/Warsaw")
        fun kiedy(d: Long) = dzis.minusDays(d).atTime(12, 0).atZone(z).toEpochSecond()
        val l = (0 until 30).map { val km = 20.0 + it; val up = 100.0 + 37 * (it % 9); Przejazd(kiedy(it * 3L), km * 1000, km * 130 + up * 3, up) }; val t = Tempo.z(l); assertEquals(130 * 40 + 300 * 3.0, t.sekund(40000.0, 300.0), 150.0); assertEquals(30, t.jazd)
        val s = statystyki(l, dzis, z); assertEquals(12, s.tygodnie.size); assertEquals(java.time.LocalDate.of(2026, 12, 28), s.tygodnie.last().od); assertEquals(20000.0, s.tygodnie.last().dystans, .1); assertEquals(49000.0, s.najdluzsza!!.dystans, .1); assertEquals(30, s.rokJazd)
        assertNull(statystyki(emptyList(), dzis, z).najdluzsza)
    }
    @Test fun pogoda() = runBlocking {
        val h = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0); var pyt = ""
        h.createContext("/") { x -> val u = x.requestURI.toString(); pyt = u; val n = Regex("latitude=([^&]*)").find(u)!!.groupValues[1].split(",").size
            val o = if ("elevation" in u) """{"elevation":[${(0 until n).joinToString(",") { "${200 + it}" }}]}""" else (0 until n).joinToString(",", "[", "]") { """{"hourly":{"time":[1000,4600,8200],"temperature_2m":[1,2,3],"precipitation_probability":[0,40,90],"precipitation":[0,0.5,null],"wind_speed_10m":[20,20,20],"wind_direction_10m":[0,0,0]}}""" }
            val b = o.toByteArray(); x.sendResponseHeaders(200, b.size.toLong()); x.responseBody.use { it.write(b) } }
        h.start(); val u = "http://127.0.0.1:${h.address.port}"; val a = P(50.0, 20.0); val b = P(50.1, 20.0)  // na polnoc, wiatr z polnocy
        val w = prognoza(listOf(a, b), u); val p = pogodaTrasy(listOf(a, b), w, 1000, 3600.0); assertEquals(1.0, p.pod); assertEquals(1.0, p.tMin); assertEquals(0, p.szansa); val q = pogodaTrasy(listOf(a, b, a), w, 1000, 7200.0); assertEquals(.5, q.zWiatrem, .02); assertEquals(40, q.szansa); assertEquals(2.0, q.tMax)
        val e = wysokosci(listOf(a, P(50.02, 20.0)), u); assertEquals(2, e.size); assertEquals(200.0, e[0].ele, 1.0); assertTrue(e[1].ele > 220, "${e[1].ele}"); h.stop(0)
        val g = parseGpx(zapiszGpx("Pętla & <las>", e).inputStream()); assertEquals("Pętla & <las>", g.name); assertEquals(200.0, g.pts[0].ele, 1.0)
    }
    @Test fun wersjaWPliku() { val b = ByteArray(9000); "WATTEVER-FW:".toByteArray().copyInto(b, 50); "WATTEVER-FW:1.12.0".toByteArray().copyInto(b, 5000); assertEquals("1.12.0", wersjaProgramu(b)); assertTrue(nowsza("1.12.0", "1.9.3")); assertFalse(nowsza("1.1.0", "1.1.0")) }
    @Test fun strava() = runBlocking {
        val log = ArrayList<String>(); var stary = true; val h = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0); var polls = 0; var dup = false
        h.createContext("/") { x ->
            val body = x.requestBody.readBytes(); val p = x.requestURI.toString(); val a = x.requestHeaders.getFirst("Authorization"); log += "${x.requestMethod} $p $a"
            fun out(c: Int, s: String) { val b = s.toByteArray(); x.sendResponseHeaders(c, b.size.toLong()); x.responseBody.use { it.write(b) } }
            val q = p.removePrefix("/stary").removePrefix("/nowy")
            when {
                p.startsWith("/stary") && !stary -> out(404, "<html>nie ma</html>")
                q == "/oauth/token" -> { val f = String(body); assertTrue("client_secret=tajne" in f && "client_id=7" in f); assertNull(a); out(200, if ("authorization_code" in f) """{"access_token":"A1","refresh_token":"R1","expires_at":1,"athlete":{"id":42}}""" else { assertTrue("refresh_token=R1" in f); """{"access_token":"A2","refresh_token":"R2","expires_at":99999999999}""" }) }
                q.startsWith("/athletes/42/routes") -> { assertEquals("Bearer A2", a); out(200, """[{"id":3000000000000000001,"id_str":"3000000000000000001","name":"Tyniec","distance":27900.5,"elevation_gain":290,"map":{"summary_polyline":"_p~iF~ps|U_ulLnnqC"}}]""") }
                q == "/uploads" -> { val s = String(body, Charsets.ISO_8859_1); assertTrue("name=\"data_type\"\r\n\r\nfit\r\n" in s && "filename=\"j.fit\"" in s && "\u0000\u0001\u00ff" in s); out(201, """{"id":5,"id_str":"5","error":null,"activity_id":null}""") }
                q == "/uploads/5" -> { polls++; out(200, if (dup) """{"id":5,"error":"j.fit duplicate of <a href='/activities/987654321'>x</a>","activity_id":null}""" else """{"id":5,"error":null,"activity_id":${if (polls > 1) "123456789012" else "null"}}""") }
                else -> out(404, "{}")
            }
        }
        h.start(); val u = "http://127.0.0.1:${h.address.port}"; var saved: StravaTokens? = null
        val s = Strava("7", "tajne", null, listOf("$u/stary", "$u/nowy")) { saved = it }
        assertFailsWith<IOException> { s.routes() }
        s.exchange("kod"); assertEquals("42", saved!!.athlete); val r = s.routes(); assertEquals("3000000000000000001", r[0].id); assertEquals(38.5, r[0].line[0].lat, 1e-6); assertEquals("R2", saved!!.refresh)
        stary = false; assertEquals("123456789012", s.upload(byteArrayOf(0, 1, -1), "j.fit")); assertTrue(log.any { it.startsWith("POST /nowy/uploads") })
        dup = true; assertEquals("987654321", s.upload(byteArrayOf(0, 1, -1), "j.fit")); h.stop(0)
    }
    class Tcp(val s: Socket, scope: CoroutineScope) : Link {
        override val maxPayload = 244; override val incoming = Channel<ByteArray>(Channel.UNLIMITED)
        init { scope.launch(Dispatchers.IO) { try { val i = DataInputStream(s.getInputStream().buffered()); while (true) { val n = i.readUnsignedByte() or (i.readUnsignedByte() shl 8); incoming.send(ByteArray(n).also { i.readFully(it) }) } } catch (_: IOException) {} finally { incoming.close() } } }
        override suspend fun send(b: ByteArray) = withContext(Dispatchers.IO) { s.getOutputStream().write(byteArrayOf(b.size.toByte(), (b.size shr 8).toByte()) + b) }
        override fun close() = s.close()
    }
    /** Prawdziwy program licznika (symulator) po drugiej stronie. SYM = plik wattever-sim, SYM_DANE = katalog z route.bmr i maps/ */
    @Test fun zPrawdziwymLicznikiem() = runBlocking {
        val sym = System.getenv("SYM"); assumeTrue(sym != null); val dane = File(System.getenv("SYM_DANE")); val sd = kotlin.io.path.createTempDirectory("sd").toFile()
        val p = ProcessBuilder(sym, sd.path, "--trasa", "$dane/route.bmr", "--http", "18080", "--tcp", "18765").redirectErrorStream(true).redirectOutput(File(sd, "log")).start()
        fun key(i: Int, l: Int = 0) = java.net.URI("http://127.0.0.1:18080/key?i=$i&l=$l").toURL().openConnection().let { it as java.net.HttpURLConnection; it.requestMethod = "POST"; it.responseCode }
        fun ctl(q: String) = java.net.URI("http://127.0.0.1:18080/ctl?$q").toURL().openConnection().let { it as java.net.HttpURLConnection; it.requestMethod = "POST"; it.responseCode }
        val sc = CoroutineScope(Dispatchers.Default)
        try {
            delay(500); val k = DeviceClient(Tcp(Socket("127.0.0.1", 18765), sc), sc); assertTrue(k.hello(System.currentTimeMillis() / 1000, 60, P(50.0, 20.0))); assertEquals("1.5.4", k.version); withTimeout(4000) { while (k.status.value == null) delay(50) }; assertEquals("", k.status.value!!.route)
            val rnd = java.util.Random(1); val duze = ByteArray(900_000).also { rnd.nextBytes(it) }; k.put("/maps/4550/2776.bmt", duze); assertEquals(duze.size.toLong(), k.list("/maps").single().size); assertContentEquals(duze, File(sd, "maps/4550/2776.bmt").readBytes())
            k.put("/routes/t.bmr", File(dane, "route.bmr").readBytes()); k.select("t.bmr"); assertFailsWith<DeviceError> { k.select("nie-ma.bmr") }; k.select("t.bmr"); assertEquals("t.bmr", k.list("/routes").single().name)
            k.put("/config.txt", "kg=91\np0=speed,bzdura,dist\nlap=1\n".toByteArray()); val c = String(k.get("/config.txt")); assertTrue("kg=91" in c)
            assertFailsWith<DeviceError> { k.get("/rides/../config.txt") }; assertFailsWith<DeviceError> { k.put("/rides/x.fit", ByteArray(3)) }
            ctl("rate=50"); key(1); key(1); withTimeout(15000) { while ((k.status.value?.dist ?: 0) < 1500) delay(100) }; assertEquals(1, k.status.value!!.state); key(1); key(0); key(2)
            withTimeout(5000) { while (k.status.value?.state != 4) delay(50) }; val f = k.list("/rides").single(); val r = readFit(k.get("/rides/" + f.name)); assertTrue(r.distance > 1400 && r.track.size > 100, "${r.distance} ${r.track.size}"); assertTrue(dist(r.track[0], P(50.0596, 19.9108)) < 300)
            assertTrue(r.hr.size > 100); assertEquals(r.hr.size, strefy(r.hr, 190).sum())
            k.put("/firmware.bin", ByteArray(5000)); assertFailsWith<IOException> { k.install() }
            k.note("Jest już na Stravie"); assertTrue(k.delete("/routes/t.bmr")); println("Jazda z symulatora: ${r.distance} m, ${r.track.size} punktów"); k.close()
        } finally { p.destroy(); sc.cancel(); sd.deleteRecursively() }
    }

    /** Wymyślone miasto: ulice co 700 jednostek kafelka (ok. 270 m), na wschód od środka szutrowe. Układanie tras bez internetu. */
    @Test fun ukladanieTras() = kotlinx.coroutines.runBlocking {
        val sr = P(50.05, 19.9); val c0 = tileOf(sr, 14)
        fun miasto(t: TileId): List<Linia> { val o = ArrayList<Linia>(); val s = if (t.x >= c0.x) 2 else 1; for (v in 0 until 6) { val k = 300 + v * 700; o += Linia(intArrayOf(-64, k, 4160, k), 2, s, 0, 1.0); o += Linia(intArrayOf(k, -64, k, 4160), 2, s, 0, 1.0) }; return o }
        val u = Ukladacz { miasto(it) }
        try {
            for ((km, skad, teren) in listOf(Triple(20.0, 270.0, Teren.ASFALT), Triple(20.0, 90.0, Teren.SZUTER), Triple(12.0, 0.0, Teren.DOWOLNA))) { val p = u.uloz(Zamowienie(sr, km * 1000, true, teren, Wiatr(skad, 20.0))); val op = "$km km, wiatr $skad: ${p.metry.toInt()} m, ${p.udzial.toList()}, powt ${p.powtorka}, ${p.polowa1} ${p.polowa2}"
                assertTrue(p.metry in km * 880..km * 1120, op); assertTrue(dist(p.linia.first(), p.linia.last()) < 1, op); assertTrue(p.powtorka < p.metry * .06, op); assertTrue(p.polowa1 < -.1 && p.polowa2 > .1, op); if (teren == Teren.ASFALT) assertTrue(p.udzial[1] > .8, op); if (teren == Teren.SZUTER) assertTrue(p.udzial[2] > .8, op);
                assertEquals(p.linia.size - 1, p.naw.size, op); val szutr = p.linia.zipWithNext { a, b -> dist(a, b) }.withIndex().sumOf { (i, d) -> if (p.naw[i] == 2) d else 0.0 } / p.metry; assertTrue(kotlin.math.abs(szutr - p.udzial[2]) < .02, "$op, szuter z linii $szutr") }
            naOdcinki(listOf(P(50.0, 20.0), P(50.0, 20.01), P(50.0, 20.04)), intArrayOf(1, 2, 2, 2)).let { assertEquals(listOf(1, 2), it.toList()) }
            val a = u.uloz(Zamowienie(sr, 15000.0, true, Teren.DOWOLNA, null)); val b = u.uloz(Zamowienie(sr, 15000.0, true, Teren.DOWOLNA, null, 1, listOf(a.linia))); assertTrue(b.znana < .4, "${b.znana}")
            val j = u.uloz(Zamowienie(sr, 9000.0, false, Teren.DOWOLNA, Wiatr(270.0, 20.0))); assertTrue(j.metry in 7900.0..10100.0 && j.polowa1 + j.polowa2 > .7 && j.linia.last().lon > sr.lon, "${j.metry} ${j.polowa1} ${j.polowa2}")
            // odwrotnie do wiatru
            val zw = u.uloz(Zamowienie(sr, 20000.0, true, Teren.DOWOLNA, Wiatr(270.0, 20.0), pod = false)); assertTrue(zw.polowa1 > .1 && zw.polowa2 < -.1, "${zw.polowa1} ${zw.polowa2}")
            val pw = u.uloz(Zamowienie(sr, 9000.0, false, Teren.DOWOLNA, Wiatr(270.0, 20.0), pod = true)); assertTrue(pw.polowa1 + pw.polowa2 < -.7 && pw.linia.last().lon < sr.lon, "${pw.polowa1} ${pw.polowa2}")
            // przystanki
            val x1 = P(50.08, 19.94); val x2 = P(50.03, 19.97); fun blisko(p: Propozycja, x: P) = coIle(p.linia, 20.0).minOf { dist(it, x) }
            for ((pr, km, pe) in listOf(Triple(listOf(x1), 20.0, true), Triple(listOf(x1, x2), 30.0, true), Triple(listOf(x1), 14.0, false), Triple(listOf(x1, x2), 25.0, false))) { val p = u.uloz(Zamowienie(sr, km * 1000, pe, Teren.DOWOLNA, null, przystanki = pr)); val op = "przystanki ${pr.size}, $km km, petla $pe: ${p.metry.toInt()} m, powt ${p.powtorka.toInt()}"; println(op)
                assertTrue(p.metry in km * 900..km * 1100, op); assertTrue(pr.all { blisko(p, it) < 200 }, op); assertTrue(p.powtorka < p.metry * .1, op); assertTrue(dist(p.linia.last(), if (pe) sr else pr.last()) < 200, op) }
            // dwa przystanki obok siebie, daleko od startu i tuz przy nim: zadnego kolka miedzy nimi, trasa ma byc jedna petla
            for ((y1, y2) in listOf(x1 to P(50.0805, 19.9445), P(50.0525, 19.9035) to P(50.0535, 19.9075))) for (pe in listOf(true, false)) { val byly = ArrayList<List<P>>(); for (w in 0..2) { val p = u.uloz(Zamowienie(sr, 30000.0, pe, Teren.DOWOLNA, Wiatr(270.0, 20.0), w, byly.toList(), przystanki = listOf(y1, y2))); byly += p.linia; val q = coIle(p.linia, 20.0)
                val i2 = q.indices.filter { dist(q[it], y2) < 200 }; val miedzy = q.indices.filter { dist(q[it], y1) < 200 }.minOf { a -> i2.filter { it >= a }.minOfOrNull { (it - a) * 20 } ?: Int.MAX_VALUE }; val op = "obok siebie, petla $pe #$w: ${p.metry.toInt()} m, miedzy $miedzy m, przeciecia ${przeciecia(p.linia)}"; println(op)
                assertTrue(miedzy < 1500, op); assertTrue(p.metry in 26500.0..33500.0, op); assertTrue(przeciecia(p.linia) <= 2, op) } }
            val kr = u.uloz(Zamowienie(sr, 5000.0, true, Teren.DOWOLNA, null, przystanki = listOf(x1))); assertTrue(blisko(kr, x1) < 200 && kr.metry < 15000, "${kr.metry}")  // za malo kilometrow: przystanek wazniejszy
            assertTrue("daleko" in assertFailsWith<BrakDrogi> { u.uloz(Zamowienie(sr, 50000.0, true, Teren.DOWOLNA, null, przystanki = listOf(P(54.1, 22.9)))) }.message!!)
        } finally { u.zapomnij() }
        val w = Prognoza(listOf(sr), 0, listOf(DoubleArray(3)), listOf(DoubleArray(3)), listOf(DoubleArray(3)), listOf(doubleArrayOf(10.0, 10.0, 40.0)), listOf(doubleArrayOf(350.0, 10.0, 90.0))); val x = wiatrNa(w, 0, 3600.0); assertTrue(x.skad < 1 || x.skad > 359, "${x.skad}"); assertEquals(10.0, x.sila, .01)
    }
    /** Skrzyżowania z samej geometrii: zwykłe się łączą, most nad drogą nie, ale na swoich końcach tak. */
    @Test fun skrzyzowaniaZKafelka() {
        fun l(vararg xy: Int, poz: Int = 0) = Linia(xy, 2, 1, 0, 1.0, poz)
        fun kon(o: List<Odcinek>) = o.map { listOf(it.xy[0], it.xy[1]) to listOf(it.xy[it.xy.size - 2], it.xy.last()) }
        assertEquals(4, pociete(listOf(l(100, 500, 900, 500), l(500, 100, 500, 900))).size); assertEquals(2, pociete(listOf(l(100, 500, 900, 500), l(500, 100, 500, 900, poz = 11))).size)
        val t = kon(pociete(listOf(l(100, 500, 900, 500), l(500, 502, 500, 900)))); assertEquals(3, t.size); assertTrue(t.any { it.second == listOf(500, 500) })
        val m = pociete(listOf(l(100, 500, 400, 500), l(400, 500, 700, 500, poz = 11), l(700, 500, 900, 500), l(550, 100, 550, 900), l(700, 100, 700, 900))); assertEquals(6, m.size)  // droga pod mostem bez skrzyzowania, przy koncu mostu ze skrzyzowaniem
        val b = pociete(listOf(l(4000, 1000, 4160, 1100))); assertEquals(listOf(4096, 1060), kon(b)[0].second)
    }
    @Test fun jedzeniePrzyTrasie() {
        val l = listOf(P(50.0, 20.0), P(50.0, 20.1)); fun j(la: Double, lo: Double, n: String) = Jedzenie(Posilek.JEDZENIE, "restaurant", n, P(la, lo))
        val o = przyTrasie(l, listOf(j(50.001, 20.08, "dalej"), j(50.0005, 20.02, "blizej"), j(50.01, 20.05, "za daleko"))); assertEquals(listOf("blizej", "dalej"), o.map { it.j.nazwa }); assertEquals(56.0, o[0].obok, 4.0); assertEquals(1430.0, o[0].metr, 30.0)
    }
    /** Najpierw wyszukiwanie wszędzie; o okolicę pyta drugi raz tylko wtedy, gdy nazwa się powtarza. Zajęty serwer dostaje chwilę przerwy. */
    @Test fun wyszukiwarka() = kotlinx.coroutines.runBlocking {
        fun m(n: String, la: Double, lo: Double, r: String = "village") = """{"properties":{"name":"$n","osm_value":"$r","county":"powiat x","state":"województwo y","countrycode":"PL","country":"Polska"},"geometry":{"coordinates":[$lo,$la]}}"""
        val pyt = ArrayList<String>(); var zajety = true; val h = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        h.createContext("/") { x -> val q = x.requestURI.query; pyt += q; val o = when { zajety -> null; "Hel" in q -> listOf(m("Hel", 54.6, 18.8, "town"), m("Helenów", 52.0, 20.0)); "lat=" in q -> listOf(m("Nowa Wieś", 50.1, 19.9)); else -> listOf(m("Nowa Wieś", 53.0, 22.0), m("Nowa Wieś Ełcka", 53.8, 22.3), m("Nowa Wieś", 52.0, 17.0), m("Nowa Wieś", 51.0, 16.0)) }; zajety = false
            val b = o?.joinToString(",", "{\"features\":[", "]}")?.toByteArray(); x.sendResponseHeaders(if (b == null) 503 else 200, b?.size?.toLong() ?: -1); b?.let { x.responseBody.write(it) }; x.close() }; h.start()
        try { val w = Wyszukiwarka("http://127.0.0.1:${h.address.port}/", "http://127.0.0.1:${h.address.port}/zapas", 10); val b = w.szukaj("Hel", P(50.0, 20.0)); assertEquals(2, pyt.size); assertEquals("Hel", b[0].nazwa); assertEquals("powiat x, y", b[0].opis)
            pyt.clear(); val n = w.szukaj("nowa wies", P(50.0, 20.0)); assertEquals(2, pyt.size); assertEquals(5, n.size); assertEquals(50.1, n[0].p.lat); assertEquals("Nowa Wieś Ełcka", n.last().nazwa)
            h.createContext("/zapas") { x -> val b = """{"results":[{"name":"Łeba","feature_code":"PPL","latitude":54.76,"longitude":17.55,"country_code":"PL","admin1":"Województwo pomorskie","admin2":"Powiat lęborski"},{"name":"Lotnisko","feature_code":"AIRF","latitude":1,"longitude":1}]}""".toByteArray(); x.sendResponseHeaders(200, b.size.toLong()); x.responseBody.write(b); x.close() }
            val z = Wyszukiwarka("http://127.0.0.1:1/", "http://127.0.0.1:${h.address.port}/zapas", 10).szukaj("Łeba", P(50.0, 20.0)); assertEquals("Łeba: powiat lęborski, pomorskie", z.single().let { it.nazwa + ": " + it.opis }) } finally { h.stop(0) }
    }
}
