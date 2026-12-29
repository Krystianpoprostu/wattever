package pl.licznik.app

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import java.io.File
import java.io.IOException
import java.util.TimeZone
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.licznik.core.*

class Aplikacja : Application() { lateinit var silnik: Silnik; override fun onCreate() { super.onCreate(); silnik = Silnik(this) } }

enum class Lacze { BRAK, SZUKAM, POLACZONY }
class Postep(val id: String, val ile: Float, val opis: String)

/** Cała praca aplikacji: połączenie, synchronizacja, Strava. Ekrany tylko to pokazują. */
class Silnik(private val app: Application) {
    val mag = Magazyn(app); val jezyk = MutableStateFlow(mag.jezyk ?: if (java.util.Locale.getDefault().language == "pl") "pl" else "en").also { Jezyk.en = it.value == "en" }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate); val maps = MapSource(mag.mapy); val podglad = Podglad()
    val lacze = MutableStateFlow(Lacze.BRAK); /** Dlaczego ostatnie laczenie sie nie udalo. */ val problem = MutableStateFlow<String?>(null); val status = MutableStateFlow<Status?>(null); val jazdy = MutableStateFlow(mag.jazdy()); val trasy = MutableStateFlow(mag.trasy()); val naLiczniku = MutableStateFlow<Set<String>>(emptySet())
    val cfg = MutableStateFlow<Map<String, String>>(DOMYSLNE + mag.zmiany); val postep = MutableStateFlow<Postep?>(null); val info = MutableStateFlow<String?>(null); val synch = MutableStateFlow(false); val strava = MutableStateFlow(mag.tokeny != null); val auto = MutableStateFlow(mag.auto); val sparowany = MutableStateFlow(mag.adres != null || mag.tcp != null)
    /** Trasa, która pójdzie na licznik przy najbliższym połączeniu. */
    val czeka = MutableStateFlow(mag.czeka); val otworz = MutableStateFlow<String?>(null)
    private var klient: DeviceClient? = null; private var petla: Job? = null; private var praca: Job? = null; private val sm = Mutex()
    private fun api() = Strava(mag.klientId, mag.klientSekret, mag.tokeny) { mag.tokeny = it; strava.value = it != null }
    private var lacze0: Link? = null
    // ---------- liczby z jazd ----------
    val cel = MutableStateFlow(mag.cel); val serwis = MutableStateFlow(mag.serwis())
    fun ustawCel(v: Int) { mag.cel = v; cel.value = v }
    fun przejazdy() = jazdy.value.map { Przejazd(it.start, it.dystans, it.czas, it.podjazd.toDouble()) }
    fun tempo() = Tempo.z(przejazdy())
    fun serwisZrobiony(c: Czesc) = serwis(Czesc(c.id, c.co, System.currentTimeMillis() / 1000)); fun serwisOdstep(c: Czesc, co: Int) = serwis(Czesc(c.id, co, c.od))
    private fun serwis(c: Czesc) { serwis.value = serwis.value.map { if (it.id == c.id) c else it }; mag.serwis(serwis.value) }

    // ---------- rysowanie trasy, nawierzchnia, pogoda ----------
    val rysunek = Rysunek(); private val trasowanie = Trasowanie(maps)
    fun gdzieJestem() = gdzie()
    fun srodekMapy(): P = gdzie() ?: trasy.value.firstOrNull { it.linia.isNotEmpty() }?.linia?.first()?.let { P(it[0], it[1]) } ?: jazdy.value.firstOrNull { it.slad.isNotEmpty() }?.slad?.first()?.let { P(it[0], it[1]) } ?: P(52.2297, 21.0122)
    fun dorysuj(p: P) { val r = rysunek; if (r.licze || r.zapisuje) return; r.licze = true
        scope.launch { try { val k = r.koniec; if (k == null) r.start = trasowanie.przyciagnij(p) ?: throw BrakDrogi(tr("W tym miejscu nie ma drogi. Wybierz punkt bliżej drogi.", "There is no road here. Pick a point closer to one.")) else { val d = trasowanie.droga(k, p); if (length(d) > 5) { r.nawierzchnie[d] = try { trasowanie.nawierzchnie(d) } catch (e: IOException) { IntArray(0) }; r.etapy += d } } } catch (e: CancellationException) { throw e } catch (e: Exception) { mow(blad(e)) } finally { r.licze = false } } }
    fun zapiszRysunek(nazwa: String) = zapiszLinie(nazwa, rysunek.linia()) { rysunek.czysc() }
    private fun zapiszLinie(nazwa: String, l: List<P>, potem: () -> Unit) { val r = rysunek; if (r.zapisuje) return; r.zapisuje = true
        scope.launch { try { val w = try { wysokosci(l) } catch (e: IOException) { mow(tr("Trasa zapisana bez profilu wysokości, bo serwer nie odpowiada", "Saved without an elevation profile because the server isn't responding")); l }; val b = withContext(Dispatchers.Default) { zapiszGpx(nazwa, w) }; dodaj(Gpx(nazwa, w), b); potem() } catch (e: CancellationException) { throw e } catch (e: Exception) { mow(blad(e)) } finally { r.zapisuje = false } } }
    private val wyszukiwarka = Wyszukiwarka(); suspend fun szukajMiejsca(q: String, blisko: P) = wyszukiwarka.szukaj(q, blisko)
    val uklad = Uklad(mag.uklad); private val ukladacz = Ukladacz { podglad.drogi(it) }
    /** [nieudane] cofa zmiany, gdy nowa trasa nie powstała. */
    fun uloz(nieudane: () -> Unit = {}) { val u = uklad; var jest = false; val st = u.start?.p ?: return; val m = u.metry ?: return; if (u.praca != null) return; mag.uklad = u.tekst();
        u.praca = scope.launch { try {
            val sek = tempo().sekund(m, 0.0); val teraz = System.currentTimeMillis() / 1000
            val w = if (u.jakiWiatr == Dmucha.OBOJETNIE) null else try { wiatrNa(prognoza(listOf(st)), if (u.kiedy == 0) teraz else teraz / 3600 * 3600 + u.kiedy * 3600L, sek) } catch (e: IOException) { mow(tr("Nie udało się sprawdzić wiatru, więc układam trasę bez niego", "Couldn't check the wind, so the route ignores it")); null }
            val p = ukladacz.uloz(Zamowienie(st, m, u.petla, u.teren, w, u.byly.size, u.byly.toList(), u.jakiWiatr == Dmucha.POD, u.przystanki.map { it.p }))
            u.wial = w; u.wynik = p; jest = true; u.byly += p.linia; if (p.znana > .7) mow(tr("Ta jest podobna do poprzedniej, bo nie ma tu zbyt wielu innych dróg", "This one is similar, because there aren't many other roads here"))
        } catch (e: CancellationException) { throw e } catch (e: Exception) { mow(blad(e)) } finally { if (!jest) nieudane(); if (u.praca == coroutineContext[Job]) u.praca = null } } }
    fun przerwijUklad() { uklad.praca?.cancel(); uklad.praca = null }
    fun zapiszUklad(nazwa: String) { val u = uklad; zapiszLinie(nazwa, (u.wynik ?: return).linia) { u.wynik = null; u.wyczysc(); ukladacz.zapomnij() } }
    private val nawierzchnie = HashMap<String, IntArray>(); private val prognozy = HashMap<String, Pair<Long, Prognoza>>()
    /** null, gdy trasa jest tak długa, że trzeba by pobierać pół kraju. */
    suspend fun nawierzchniaTrasy(id: String, p: List<P>, postep: (Float) -> Unit): IntArray { nawierzchnie[id]?.let { return it }; val d = podglad.drogi(p, postep = postep); return withContext(Dispatchers.Default) { nawierzchnia(p, d) }.also { nawierzchnie[id] = it } }
    suspend fun prognozaTrasy(id: String, p: List<P>): Prognoza { val t = System.currentTimeMillis(); prognozy[id]?.takeIf { t - it.first < 1800_000 }?.let { return it.second }; return prognoza(p).also { prognozy[id] = t to it } }

    // ---------- program licznika ----------
    val wersja = MutableStateFlow<String?>(null)
    /** Wersja programu dołączonego do aplikacji. */
    val nowyProgram: String? by lazy { runCatching { app.assets.open("firmware.bin").use { wersjaProgramu(it.readBytes()) } }.getOrNull() }
    fun aktualizuj() = zadanie("program") { k -> val opis = tr("Wysyłam aktualizację", "Sending update"); postep.value = Postep("program", 0f, opis); val b = withContext(Dispatchers.IO) { app.assets.open("firmware.bin").use { it.readBytes() } }; k.put("/firmware.bin", b) { postep.value = Postep("program", it, opis) }; k.install(); mow(tr("Licznik instaluje aktualizację i zaraz uruchomi się ponownie", "The bike computer is installing the update and will restart shortly")) }
    private fun mow(t: String?) { info.value = t }
    fun blad(e: Throwable) = if (e is java.net.UnknownHostException) tr("Brak połączenia z internetem", "No internet connection") else if (e is java.net.SocketTimeoutException) tr("Serwer nie odpowiada, spróbuj ponownie", "The server isn't responding, please try again") else e.message ?: tr("Coś poszło nie tak", "Something went wrong")
    fun wolnoBle() = uprawnieniaBle().all { ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED }

    // ---------- polaczenie ----------
    fun start() {
        if (petla?.isActive == true || (mag.adres == null && mag.tcp == null) || (mag.tcp == null && !wolnoBle())) return
        petla = scope.launch {
            var przerwa = 1000L
            while (isActive) {
                lacze.value = Lacze.SZUKAM; var l: Link? = null
                try {
                    l = mag.tcp?.let { TcpLink.connect(it, scope) } ?: (mag.adres ?: break).let { a -> try { BleLink.connect(app, a, false) } catch (e: NieWidac) { problem.value = null; BleLink.connect(app, a, true) } }  // najpierw szybko, a gdy licznika nie ma w poblizu, czekaj oszczednie
                    val k = DeviceClient(l, scope); klient = k; lacze0 = l; przerwa = 1000; obsluz(k, l)
                } catch (e: CancellationException) { throw e } catch (e: Exception) { problem.value = blad(e); if (e !is IOException) mow(blad(e)) }
                finally { klient?.close() ?: l?.close(); klient = null; lacze0 = null; wersja.value = null; status.value = null; naLiczniku.value = emptySet(); lacze.value = Lacze.SZUKAM }
                delay(przerwa); przerwa = minOf(przerwa * 2, 30000)
            }
        }
        if (mag.tcp == null) runCatching { ContextCompat.startForegroundService(app, Intent(app, Usluga::class.java)) }
    }
    fun stop() { petla?.cancel(); petla = null; lacze.value = Lacze.BRAK }
    fun sparuj() { if (praca?.isActive == true) return; petla?.cancel(); petla = null; praca = scope.launch { lacze.value = Lacze.SZUKAM; try { val a = BleLink.find(app); BleLink.connect(app, a, false).close(); mag.adres = a; sparowany.value = true; delay(500); start() } catch (e: CancellationException) { throw e } catch (e: Exception) { mow(blad(e)); if (mag.adres != null) start() else lacze.value = Lacze.BRAK } } }
    fun symulator(hp: String) { mag.tcp = hp.ifBlank { null }; sparowany.value = mag.adres != null || mag.tcp != null; stop(); start() }
    private suspend fun obsluz(k: DeviceClient, l: Link) = coroutineScope {
        val teraz = System.currentTimeMillis(); val karta = k.hello(teraz / 1000, TimeZone.getDefault().getOffset(teraz) / 60000, gdzie()); wersja.value = k.version; lacze.value = Lacze.POLACZONY; problem.value = null
        if (!karta) mow(tr("Licznik nie widzi karty SD", "The bike computer can't see its SD card"))
        val pierwszy = launch { if (karta) { ustawienia(k); odswiezTrasy(k); synchronizuj(); czeka.value?.let { id -> odlozTrase(null); trasy.value.find { it.id == id }?.let { wyslijTrase(it) } } }; BleLink.predkosc(l, false) }
        var byl = -1
        k.status.filterNotNull().onEach { s -> status.value = s; if (byl in 1..3 && (s.state == 4 || s.state == 0)) launch { delay(1500); synchronizuj() }; byl = s.state }.launchIn(this)
        while (true) { delay(5000); val s0 = k.status.value; if (pierwszy.isCompleted && praca?.isActive != true && !synch.value) { k.note0(); } ; if (s0 == null && pierwszy.isCompleted) throw IOException(tr("brak danych", "no data")) }
    }
    private suspend fun DeviceClient.note0() { withTimeoutOrNull(12000) { try { list("/routes") } catch (e: DeviceError) { emptyList() } }?.let { naLiczniku.value = it.map { f -> f.name }.toSet() } ?: throw IOException(tr("Licznik nie odpowiada", "The bike computer is not responding")) }
    private fun gdzie(): P? = if (ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) null else runCatching { val lm = app.getSystemService(LocationManager::class.java); lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }?.let { P(it.latitude, it.longitude) } }.getOrNull()
    private suspend fun odswiezTrasy(k: DeviceClient) { naLiczniku.value = k.list("/routes").map { it.name }.toSet() }

    // ---------- ustawienia ----------
    private suspend fun ustawienia(k: DeviceClient) = sm.withLock {
        val t = try { String(k.get("/config.txt")) } catch (e: DeviceError) { if (e.code != 2) throw e; "" }
        val m = DOMYSLNE + t.lines().filter { '=' in it && !it.startsWith("#") }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }; val z = mag.zmiany
        if (z.isNotEmpty()) { k.put("/config.txt", (m + z).entries.joinToString("\n", postfix = "\n") { "${it.key}=${it.value}" }.toByteArray()); mag.zmiany = mag.zmiany.filter { z[it.key] != it.value } }
        cfg.value = m + z
    }
    /** Zmienia język aplikacji i licznika. */
    fun ustawJezyk(v: String) { Jezyk.en = v == "en"; mag.jezyk = v; jezyk.value = v; ustaw("lang", v) }
    private var zapis: Job? = null
    fun ustaw(k: String, v: String) { cfg.value = cfg.value + (k to v); mag.zmiany = mag.zmiany + (k to v); zapis?.cancel(); zapis = scope.launch { delay(700); klient?.let { c -> withContext(NonCancellable) { try { ustawienia(c) } catch (e: IOException) { mow(blad(e)) } } } } }

    // ---------- jazdy ----------
    fun synchronizujTeraz() { scope.launch { if (klient == null) mow(tr("Licznik poza zasięgiem", "Bike computer out of range")) ; synchronizuj() } }
    private val syn = Mutex()
    private suspend fun synchronizuj() = syn.withLock {
        synch.value = true
        try {
            klient?.let { k ->
                for (f in k.list("/rides").sortedBy { it.name }) {
                    if (jazdy.value.any { it.plik == f.name } || !Regex("[\\w-]+\\.fit").matches(f.name)) continue
                    val b = k.get("/rides/" + f.name); File(mag.jazdyDir, f.name).writeBytes(b)
                    val r = withContext(Dispatchers.Default) { runCatching { readFit(b) }.getOrNull() }
                    zapisz(jazdy.value + Jazda(f.name, r?.start ?: 0, r?.distance ?: 0.0, r?.moving ?: 0.0, r?.ascent ?: 0, r?.let { mini(it.track) } ?: emptyList(), blad = if (r == null) tr("Nie mogę odczytać pliku", "Can't read the file") else null))
                }
            }
            if (auto.value && strava.value) for (j in jazdy.value) if (j.strava == null && j.dystans > 300) wyslij(j)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { mow(blad(e)) } finally { synch.value = false }
    }
    private fun zapisz(l: List<Jazda>) { jazdy.value = l.sortedByDescending { it.plik }; mag.jazdy(jazdy.value) }
    private suspend fun wyslij(j: Jazda) {
        try { val id = api().upload(withContext(Dispatchers.IO) { File(mag.jazdyDir, j.plik).readBytes() }, j.plik); j.strava = id; j.blad = null; if (status.value?.state == 4) runCatching { klient?.note(tr("Jest już na Stravie", "Already on Strava")) } }
        catch (e: CancellationException) { throw e } catch (e: Exception) { j.blad = blad(e) }
        zapisz(jazdy.value.map { if (it.plik == j.plik) Jazda(j.plik, j.start, j.dystans, j.czas, j.podjazd, j.slad, j.strava, j.blad) else it })
    }
    fun naStrave(j: Jazda) { scope.launch { syn.withLock { synch.value = true; wyslij(j); synch.value = false } } }
    fun autoStrava(v: Boolean) { mag.auto = v; auto.value = v }

    // ---------- trasy ----------
    fun zeStravy() { scope.launch { synch.value = true; try { val r = api().routes().map { TrasaPoz(it.id, it.name, it.distance, it.ascent, mini(it.line)) }; for (n in r) if (trasy.value.any { it.id == n.id && kotlin.math.abs(it.dystans - n.dystans) > 1 }) { File(mag.gpxDir, "${n.id}.gpx").delete(); mag.obrazy.listFiles()?.filter { it.name.startsWith(n.id + "-") }?.forEach { it.delete() } }; trasy.value = trasy.value.filter { it.gpx != null } + r; mag.trasy(trasy.value) } catch (e: CancellationException) { throw e } catch (e: Exception) { mow(blad(e)) } finally { synch.value = false } } }
    fun dodajGpx(u: Uri, potem: () -> Unit = {}) { scope.launch { try { val b = withContext(Dispatchers.IO) { app.contentResolver.openInputStream(u)?.use { it.readNBytesMax(30_000_000) } ?: throw IOException(tr("Nie mogę otworzyć pliku", "Can't open the file")) }; val g = withContext(Dispatchers.Default) { runCatching { parseGpx(b.inputStream()) }.getOrElse { throw IOException(tr("To nie jest poprawny plik GPX", "This is not a valid GPX file")) } }; dodaj(g, b); potem() } catch (e: IOException) { mow(blad(e)) } } }
    private fun dodaj(g: Gpx, b: ByteArray) { val id = "gpx" + java.util.zip.CRC32().apply { update(b) }.value; File(mag.gpxDir, "$id.gpx").writeBytes(b); trasy.value = listOf(TrasaPoz(id, g.name, length(g.pts), ascent(g.pts).let { if (it.isNaN()) 0.0 else it }, mini(g.pts), "$id.gpx")) + trasy.value.filter { it.id != id }; mag.trasy(trasy.value); otworz.value = "t:$id" }
    private fun odlozTrase(id: String?) { czeka.value = id; mag.czeka = id }
    fun anulujCzekanie() = odlozTrase(null)
    private suspend fun plikGpx(t: TrasaPoz): File { val f = File(mag.gpxDir, t.gpx ?: "${t.id}.gpx"); if (!f.exists()) { val b = api().gpxPlik(t.id); withContext(Dispatchers.IO) { val n = File(f.path + ".tmp"); n.writeBytes(b); n.renameTo(f) } }; return f }
    /** Pełny ślad trasy z wysokościami; trasę ze Stravy pobiera przy pierwszym otwarciu. */
    suspend fun punkty(t: TrasaPoz): List<P> { val f = plikGpx(t); return withContext(Dispatchers.IO) { f.inputStream().use { parseGpx(it) }.pts } }
    suspend fun przejazd(j: Jazda): FitRide = withContext(Dispatchers.IO) { readFit(File(mag.jazdyDir, j.plik).readBytes()) }
    fun usun(t: TrasaPoz) { nawierzchnie.remove(t.id); prognozy.remove(t.id); if (czeka.value == t.id) odlozTrase(null); zapomnijObraz(t.id); mag.obrazy.listFiles()?.filter { it.name.startsWith(t.id + "-") }?.forEach { it.delete() }; t.gpx?.let { File(mag.gpxDir, it).delete() }; trasy.value = trasy.value - t; mag.trasy(trasy.value) }
    fun udostepnionyTekst(s: String) { val id = Regex("strava\\.com/routes/(\\d+)").find(s)?.groupValues?.get(1); if (id == null) { mow(tr("Ten link nie prowadzi do trasy. Udostępnij plik GPX albo wybierz trasę z listy.", "This link is not a route. Share a GPX file or pick a route from the list.")); return }; if (trasy.value.none { it.id == id }) scope.launch { try { val g = api().gpx(id); trasy.value = listOf(TrasaPoz(id, g.name, length(g.pts), ascent(g.pts).let { if (it.isNaN()) 0.0 else it }, mini(g.pts))) + trasy.value; mag.trasy(trasy.value); otworz.value = "t:$id" } catch (e: Exception) { mow(blad(e)) } } }
    private suspend fun kafelki(k: DeviceClient, id: String, t: Map<TileId, ByteArray>, od: Float) {
        val sa = k.list("/maps").associate { it.name to it.size }; val n = t.filter { (i, b) -> sa["${i.x}/${i.y}.bmt"] != b.size.toLong() }; val suma = n.values.sumOf { it.size }.coerceAtLeast(1); var zr = 0
        for ((i, b) in n) { k.put("/maps/${i.x}/${i.y}.bmt", b) { postep.value = Postep(id, od + (1 - od) * (zr + it * b.size) / suma, tr("Wysyłam mapę", "Sending map")) }; zr += b.size }
    }
    private fun zadanie(id: String, f: suspend (DeviceClient) -> Unit) {
        if (praca?.isActive == true) { mow(tr("Poczekaj na koniec poprzedniego wysyłania", "Please wait for the current transfer to finish")); return }; val k = klient ?: return mow(tr("Licznik poza zasięgiem", "Bike computer out of range"))
        praca = scope.launch { postep.value = Postep(id, 0f, tr("Przygotowuję mapę", "Preparing map")); try { lacze0?.let { BleLink.predkosc(it, true) }; f(k) } catch (e: CancellationException) { throw e } catch (e: Exception) { mow(blad(e)) } finally { postep.value = null; lacze0?.let { BleLink.predkosc(it, false) } } }
    }
    fun wyslijTrase(t: TrasaPoz) { if (klient == null) { odlozTrase(t.id); start() } else naLicznik(t) }
    private fun naLicznik(t: TrasaPoz) = zadanie(t.id) { k ->
        val g = Gpx(t.nazwa, punkty(t))
        val p = try { prepare(t.nazwa, g.pts, maps) { postep.value = Postep(t.id, it * .5f, tr("Przygotowuję mapę", "Preparing map")) } } catch (e: IOException) { mow(tr("Nie udało się pobrać mapy i nazw ulic: ${blad(e)}", "Couldn't download the map and street names: ${blad(e)}")); Package(buildRoute(t.nazwa, g.pts, null), emptyMap(), 0) }
        kafelki(k, t.id, p.tiles, .5f); k.put("/routes/${t.plik}", p.route); k.select(t.plik); odswiezTrasy(k)
    }
    fun wybierz(t: TrasaPoz) { scope.launch { try { klient?.select(t.plik) } catch (e: IOException) { mow(blad(e)) } } }
    fun okolica() { val p = gdzie() ?: return mow(tr("Nie mogę ustalić Twojej pozycji. Włącz lokalizację i spróbuj ponownie.", "Can't find your position. Turn on location and try again.")); zadanie("okolica") { k ->
        val want = corridor(listOf(p), 10000.0); val c = want.groupBy { it.parent }; val o = LinkedHashMap<TileId, ByteArray>(); var i = 0
        coroutineScope { for ((cell, ts) in c) launch { val d = maps.cell(cell); val n = withContext(Dispatchers.Default) { ts.map { it to buildTile(it, d) } }; o += n; postep.value = Postep("okolica", ++i / c.size.toFloat() * .5f, tr("Pobieram mapę", "Downloading map")) } }
        kafelki(k, "okolica", o, .5f); mow(tr("Mapa okolicy jest na liczniku", "The local map is on the bike computer")) } }

    // ---------- konto Strava ----------
    fun polaczStrava(id: String, sekret: String): Uri { mag.klientId = id.trim(); mag.klientSekret = sekret.trim(); val s = java.util.UUID.randomUUID().toString(); mag.stan = s; return Uri.parse(Strava.authUrl(id.trim(), s)) }
    fun powrot(u: Uri) {
        val s = mag.stan; mag.stan = null; if (s == null || u.getQueryParameter("state") != s) return mow(tr("Nieprawidłowa odpowiedź Stravy, spróbuj ponownie", "Invalid response from Strava, please try again"))
        val c = u.getQueryParameter("code") ?: return mow(tr("Nie udzielono zgody w Stravie", "Strava access was not granted")); if ("activity:write" !in (u.getQueryParameter("scope") ?: "")) return mow(tr("Zaznacz zgodę na wysyłanie aktywności i spróbuj ponownie", "Allow activity uploads and try again"))
        scope.launch { try { api().exchange(c); mow(tr("Połączono ze Stravą", "Connected to Strava")); zeStravy(); synchronizuj() } catch (e: Exception) { mow(if (e is HttpError) tr("Strava odrzuciła klucze. Sprawdź Client ID i Client Secret.", "Strava rejected the keys. Check Client ID and Client Secret.") else blad(e)) } }
    }
    fun odlaczStrava() { mag.tokeny = null; strava.value = false }

    companion object {
        fun uprawnieniaBle() = if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val DOMYSLNE = mapOf("lap" to "5", "sleep" to "10", "north" to "0", "autopause" to "1", "first" to "2", "zoom" to "1", "turnmap" to "0", "climbauto" to "1", "drink" to "0", "eat" to "0", "hrmax" to "190", "refresh" to "1", "pages" to "climb,data,compass,laps", "kg" to "78", "bike" to "11", "p0" to "speed,dist,moving,avg,asc,hr,cad", "p1" to "speed,hr,remain", "p3" to "clock,elapsed,max,alt,desc,vam,power,kcal,grade,temp,batt,odo")
    }
}
private fun java.io.InputStream.readNBytesMax(n: Int): ByteArray { val o = java.io.ByteArrayOutputStream(); val b = ByteArray(65536); while (true) { val k = read(b); if (k < 0) break; o.write(b, 0, k); if (o.size() > n) throw IOException(tr("Plik jest za duży", "The file is too large")) }; return o.toByteArray() }
