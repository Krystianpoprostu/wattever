package pl.licznik.app

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import pl.licznik.core.*

/** Krótki stan połączenia obok tytułu. Bez sparowanego licznika nic tu nie ma. */
@Composable fun StanLicznika(s: Silnik) { val l by s.lacze.collectAsState(); val sp by s.sparowany.collectAsState(); if (sp) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (l == Lacze.POLACZONY) Box(Modifier.size(10.dp).clip(CircleShape).background(B.ok)) else Znak(18.dp, B.cichy, l == Lacze.SZUKAM, 8f); Drobne(if (l == Lacze.POLACZONY) tr("Licznik połączony", "Connected") else tr("Szukam licznika", "Searching")) } }
@Composable fun Gora(t: String, m: Modifier = Modifier, prawo: @Composable RowScope.() -> Unit) = Row(m.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, top = 14.dp, end = 12.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Naglowek(t, Modifier.weight(1f)); prawo() }

@OptIn(ExperimentalMaterial3Api::class) @Composable fun Trasy(s: Silnik, idz: (String) -> Unit) {
    val t by s.trasy.collectAsState(); val st by s.status.collectAsState(); val na by s.naLiczniku.collectAsState(); val czeka by s.czeka.collectAsState(); val post by s.postep.collectAsState(); val on by s.strava.collectAsState(); val y by s.synch.collectAsState()
    val plik = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> u?.let { s.dodajGpx(it) } }; var dodaj by remember { mutableStateOf(false) }
    fun gpx() = plik.launch(arrayOf("*/*"))
    if (t.isEmpty()) { PusteTrasy(on, y, { if (on) s.zeStravy() else idz("strava") }, ::gpx, { idz("uloz") }) { idz("rysuj") }; return }
    val pierwsza = t.find { it.plik == st?.route } ?: t.find { it.id == czeka } ?: t.first(); val reszta = t.filter { it.id != pierwsza.id }
    fun stan(r: TrasaPoz) = when { post?.id == r.id -> tr("Wysyłam", "Sending"); st?.route == r.plik -> tr("Wybrana na liczniku", "Selected on computer"); r.id == czeka -> tr("Czeka na licznik", "Waiting for computer"); r.plik in na -> tr("Zapisana na liczniku", "Saved on computer"); else -> null }
    Odswiezanie(on, y, { s.zeStravy() }) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { Gora(tr("Trasy", "Routes")) { StanLicznika(s); IkonaGuzik(R.drawable.ic_plus, tr("Dodaj trasę", "Add route")) { dodaj = true } } }
            item(pierwsza.id) { Column(Modifier.clickable(role = Role.Button) { idz("t:" + pierwsza.id) }) {
                if (pierwsza.linia.size > 1) { val w = remember(pierwsza.id) { Widok(pierwsza.linia) }; Box(Modifier.fillMaxWidth().aspectRatio(1.18f).clipToTop()) { MapaZTrasa(w, miniatura(s, pierwsza.id, w, 1), Modifier.fillMaxWidth().aspectRatio(1f).align(Alignment.Center), tr("Mapa trasy", "Route map"), 5f) } }
                Row(Modifier.padding(20.dp, 14.dp, 20.dp, 18.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(pierwsza.nazwa, fontSize = 25.sp, lineHeight = 29.sp, fontWeight = FontWeight(800), maxLines = 2, overflow = TextOverflow.Ellipsis); Spacer(Modifier.height(3.dp)); Miary(pierwsza.dystans, pierwsza.podjazd); stan(pierwsza)?.let { Drobne(it, kolor = B.ok) } } }
            } }
            items(reszta, { it.id }) { r -> Rzad(s, r.id, r.linia, { idz("t:" + r.id) }) { Text(r.nazwa, fontSize = 19.sp, lineHeight = 23.sp, fontWeight = FontWeight(600), maxLines = 2, overflow = TextOverflow.Ellipsis); Miary(r.dystans, r.podjazd); stan(r)?.let { Drobne(it, kolor = B.ok) } } }
        }
    }
    if (dodaj) ModalBottomSheet({ dodaj = false }, containerColor = B.tlo) { Srodtytul(tr("Dodaj trasę", "Add route"), Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp))
        Pozycja(tr("Ułóż trasę za mnie", "Build a route for me"), opis = tr("Podaj długość i przystanki, a dobiorę drogi", "Pick a distance and stops, and I'll find the roads"), f = { dodaj = false; idz("uloz") })
        Pozycja(tr("Narysuj na mapie", "Draw on the map"), opis = tr("Zaznacz punkty, a poprowadzę trasę drogami", "Mark points and the route will follow the roads"), f = { dodaj = false; idz("rysuj") })
        Pozycja(tr("Plik GPX", "GPX file"), opis = tr("Z Komoota, Garmina, mapy.com i innych", "From Komoot, Garmin, mapy.com and others"), f = { dodaj = false; gpx() })
        Pozycja(if (on) tr("Odśwież trasy ze Stravy", "Refresh Strava routes") else tr("Trasy ze Stravy", "Strava routes"), opis = if (on) null else tr("Najpierw połącz konto", "Connect your account first"), f = { dodaj = false; if (on) s.zeStravy() else idz("strava") }); Spacer(Modifier.height(20.dp)) }
}
/** Bez konta nie ma czego odświeżać, więc pociągnięcie listy nic nie robi. */
@OptIn(ExperimentalMaterial3Api::class) @Composable private fun Odswiezanie(wl: Boolean, trwa: Boolean, f: () -> Unit, c: @Composable () -> Unit) = if (wl) PullToRefreshBox(trwa, f) { c() } else Box { c() }
private fun Modifier.clipToTop() = clip(androidx.compose.ui.graphics.RectangleShape)
@Composable private fun Miary(d: Double, a: Double) = Text("${km(d)} km" + if (a > 0) tr(", ${a.toInt()} m podjazdów", ", ${a.toInt()} m of climbing") else "", color = B.cichy)
@Composable private fun Rzad(s: Silnik, id: String, linia: List<DoubleArray>, f: () -> Unit, c: @Composable ColumnScope.() -> Unit) = Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = f).heightIn(min = 104.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(116.dp, 104.dp).background(B.grunt).clipToTop(), Alignment.Center) { if (linia.size > 1) { val w = remember(id) { Widok(linia) }; MapaZTrasa(w, miniatura(s, id, w, 4), Modifier.requiredSize(116.dp), tr("Mapa trasy", "Route map"), 2.6f, konce = false) } }
    Column(Modifier.weight(1f).padding(16.dp, 8.dp, 20.dp, 8.dp), Arrangement.spacedBy(2.dp), content = c)
}

@Composable private fun PusteTrasy(on: Boolean, y: Boolean, strava: () -> Unit, gpx: () -> Unit, uloz: () -> Unit, rysuj: () -> Unit) = Column(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxWidth().weight(1f).background(B.marka).statusBarsPadding().padding(24.dp), Arrangement.SpaceBetween) {
        Naglowek(tr("Dodaj pierwszą trasę", "Add your first route"), kolor = Color.Black); Box(Modifier.fillMaxWidth(), Alignment.Center) { Znak(230.dp, Color.Black, y) }; Text(tr("Zobaczysz ją na mapie razem z podjazdami i wyślesz na licznik.", "See it on the map with its climbs, then send it to your bike computer."), color = Color.Black, fontSize = 19.sp, lineHeight = 25.sp) }
    Column(Modifier.padding(20.dp), Arrangement.spacedBy(10.dp)) { Button(uloz, Modifier.fillMaxWidth().height(58.dp), shape = CircleShape) { Text(tr("Ułóż trasę za mnie", "Build a route for me"), fontSize = 19.sp) }; Drugi(tr("Narysuj na mapie", "Draw on the map"), Modifier.fillMaxWidth().height(58.dp), f = rysuj); Drugi(tr("Wybierz plik GPX", "Choose a GPX file"), Modifier.fillMaxWidth().height(58.dp), f = gpx); Drugi(if (on) tr("Pobierz ze Stravy", "Get from Strava") else tr("Połącz ze Stravą", "Connect Strava"), Modifier.fillMaxWidth().height(58.dp), f = strava) }
}

/** Mapa u góry, pod nią liczby i profil. Wspólne dla trasy i jazdy. */
@Composable private fun Szczegoly(s: Silnik, id: String, linia: List<DoubleArray>, pkt: List<P>?, blad: String?, opis: String, wroc: () -> Unit, menu: @Composable () -> Unit, dol: @Composable ColumnScope.() -> Unit, pas: IntArray? = null, pasek: @Composable () -> Unit = {}, dalej: @Composable ColumnScope.() -> Unit = {}, jedzenie: StanJedzenia? = null, tresc: @Composable ColumnScope.(Profil?) -> Unit) {
    val lin = if (linia.size > 1) linia else pkt?.let { mini(it) } ?: emptyList(); val w = remember(id, lin.size) { if (lin.size > 1) Widok(lin) else null }; var proba by remember { mutableIntStateOf(0) }; val (obraz, st) = mapaTrasy(s, id, w, proba)
    val prz = rememberScrollState(); val prof by produceState<Profil?>(null, pkt) { value = pkt?.takeIf { it.size > 1 }?.let { l -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Profil(l) } } }; var g by remember { mutableStateOf<Int?>(null) }
    val panel = remember(id) { StanPanelu() }; val sr = remember(id) { mutableStateOf(Offset.Zero) }; val skala = remember(id) { mutableFloatStateOf(300f) }; var mapaLeci by remember { mutableStateOf(false) }; val dl = remember(pkt, lin) { pkt?.takeIf { it.size > 1 } ?: lin.map { P(it[0], it[1]) } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {  // mapa pod paskiem z godziną, nie za nim
        MapaZPanelem(panel, prz, LocalConfiguration.current.screenWidthDp.dp, if (jedzenie?.wybrane != null) 84.dp else 60.dp, Modifier.weight(1f), {
            if (w != null) MapaRuchoma(s, sr, skala, dl, dl.first(), Modifier.fillMaxSize(), { mapaLeci = it }, calosc = w, podklad = obraz, jedzeniePrzy = jedzenie ?: remember { StanJedzenia() }, punkt = g?.let { i -> prof?.pkt?.get(i) }, opis = opis, widac = { panel.mapa }, okno = { panel.okno }, naw = remember(dl, pas) { if (pas != null && pkt != null) naOdcinki(dl, pas) else null }) else Box(Modifier.fillMaxSize().background(B.grunt))
            Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.SpaceBetween) { Kolko { IkonaGuzik(R.drawable.ic_back, tr("Wróć", "Back"), f = wroc) }; menu() }
            StopkaMapy(panel, w != null && (st == StanMapy.LADUJE || mapaLeci))
        }) {
            jedzenie?.let { WybraneJedzenie(it, prz, panel) }
            if (st == StanMapy.BLAD) Pozycja(tr("Nie udało się pobrać mapy", "Couldn't download the map"), Modifier.background(B.pole), tr("Sprawdź połączenie z internetem i dotknij, żeby spróbować ponownie", "Check your connection and tap to try again"), { proba++ })
            tresc(prof)
            val p = prof; if (p != null && p.sa) { val i = g; Row(Modifier.fillMaxWidth().padding(20.dp, 6.dp, 20.dp, 8.dp), Arrangement.SpaceBetween, Alignment.Bottom) { Text(if (i == null) tr("Profil", "Profile") else "${km(p.dl * i / (p.wys.size - 1))} km", fontWeight = FontWeight(600)); Drobne(if (i == null) tr("Maks. nachylenie ${p.najw.toInt()}%", "Max grade ${p.najw.toInt()}%") else "${p.wys[i].toInt()} m, ${p.nach[i].toInt()}%") }; ProfilTrasy(p, g) { g = it } ; if (pas != null) Spacer(Modifier.height(4.dp)) } else if (blad != null) Drobne(blad, Modifier.padding(20.dp, 8.dp), B.blad)
            if (pas != null) PasNawierzchni(pas) else pasek()
            dalej()
            Spacer(Modifier.height(16.dp))
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp, 10.dp, 20.dp, 12.dp), Arrangement.spacedBy(6.dp), content = dol)
    }
}
@Composable fun Kolko(c: @Composable () -> Unit) = Box(Modifier.clip(CircleShape).background(B.tlo)) { c() }
@Composable fun Duza(v: String, j: String, m: Modifier = Modifier) = Column(m) { Text(v, fontSize = 32.sp, lineHeight = 34.sp, fontWeight = FontWeight(800), maxLines = 1); Drobne(j) }

@Composable fun SzczegolyTrasy(s: Silnik, id: String, wroc: () -> Unit) {
    val t by s.trasy.collectAsState(); val r = t.find { it.id == id }; if (r == null) { LaunchedEffect(Unit) { wroc() }; return }
    val st by s.status.collectAsState(); val na by s.naLiczniku.collectAsState(); val czeka by s.czeka.collectAsState(); val post by s.postep.collectAsState(); val l by s.lacze.collectAsState(); var blad by remember { mutableStateOf<String?>(null) }; var usun by remember { mutableStateOf(false) }
    val pkt by produceState<List<P>?>(null, id) { try { value = s.punkty(r) } catch (e: CancellationException) { throw e } catch (e: Exception) { blad = tr("Nie mogę wczytać profilu: ${e.message}", "Can't load the profile: ${e.message}") } }
    var nawProba by remember { mutableIntStateOf(0) }; var nawBlad by remember { mutableStateOf(false) }; var nawIle by remember { mutableFloatStateOf(0f) }
    val pas by produceState<IntArray?>(null, pkt, nawProba) { val l = pkt ?: return@produceState; nawBlad = false; nawIle = 0f; try { value = s.nawierzchniaTrasy(id, l) { nawIle = maxOf(nawIle, it) } } catch (e: CancellationException) { throw e } catch (_: Exception) { nawBlad = true } }; val jedz = jedzenieTrasy(s, pkt, pas != null || nawBlad); val tempo = remember { s.tempo() }; val ile = tempo.sekund(r.dystans, r.podjazd)
    Szczegoly(s, id, r.linia, pkt, blad, tr("Mapa trasy ${r.nazwa}", "Map of ${r.nazwa}"), wroc, { if (r.gpx != null) Kolko { IkonaGuzik(R.drawable.ic_delete, tr("Usuń trasę", "Delete route")) { usun = true } } }, {
        val p = post
        when {
            p?.id == id -> Pasek(p.ile, p.opis)
            st?.route == r.plik -> { Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), Arrangement.Center, Alignment.CenterVertically) { Ikona(R.drawable.ic_ok, null, kolor = B.ok); Spacer(Modifier.width(10.dp)); Text(tr("Wybrana na liczniku", "Selected on computer"), fontSize = 19.sp, fontWeight = FontWeight(600)) } }
            czeka == id -> { Drobne(tr("Wyślę trasę, gdy licznik będzie w pobliżu.", "The route will be sent when your bike computer is nearby.")); Drugi(tr("Anuluj wysyłanie", "Cancel sending"), Modifier.fillMaxWidth().height(58.dp)) { s.anulujCzekanie() } }
            r.plik in na -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Glowny(tr("Jedź tą trasą", "Ride this route"), Modifier.weight(1f)) { s.wybierz(r) }; Drugi(tr("Wyślij ponownie", "Resend"), Modifier.height(58.dp)) { s.wyslijTrase(r) } }
            else -> Glowny(if (l == Lacze.POLACZONY) tr("Wyślij na licznik", "Send to computer") else tr("Wyślij, gdy licznik będzie w pobliżu", "Send when computer is nearby")) { s.wyslijTrase(r) }
        }
    }, pas, { if (pkt != null) LadowanieNawierzchni(nawIle, nawBlad) { nawProba++ } }, { pkt?.let { JedzenieNaLiscie(jedz); PogodaNaTrasie(s, id, it, ile) } }, jedz) { _ -> Column(Modifier.padding(20.dp, 16.dp, 20.dp, 12.dp)) { Text(r.nazwa, fontSize = 28.sp, lineHeight = 31.sp, fontWeight = FontWeight(800)); Spacer(Modifier.height(12.dp)); Row { Duza(km(r.dystans), "km", Modifier.weight(1f)); Duza("${r.podjazd.toInt()}", tr("m podjazdów", "m climbed"), Modifier.weight(1f)); Duza((ile / 60).toInt().let { m -> val z = if (m > 60) (m + 2) / 5 * 5 else m; "${z / 60}:${"%02d".format(z % 60)}" }, tr("szacowany czas", "estimated time"), Modifier.weight(1.1f)) }; Spacer(Modifier.height(8.dp)); Drobne(if (tempo.jazd >= 3) tr("Czas na podstawie Twoich ostatnich jazd (${tempo.jazd})", "Time based on your recent rides (${tempo.jazd})") else tr("Po kilku jazdach dopasuję czas do Twojego tempa", "After a few rides, the time will match your pace")) } }
    if (usun) AlertDialog({ usun = false }, { TextButton({ usun = false; s.usun(r) }) { Text(tr("Usuń", "Delete"), color = B.blad) } }, dismissButton = { TextButton({ usun = false }) { Text(tr("Zostaw", "Keep")) } }, title = { Text(tr("Usunąć trasę z telefonu?", "Delete this route from the phone?")) }, text = { Text(if (r.plik in na) tr("Trasa zostanie na liczniku.", "It will stay on the bike computer.") else r.nazwa) }, containerColor = if (B.noc) B.pole else B.tlo)
}

private fun dzien(r: Jazda) = if (r.start > 0) SimpleDateFormat("EEEE, d MMMM", PL).format(Date(r.start * 1000)).replaceFirstChar { it.uppercase() } else r.plik
@OptIn(ExperimentalMaterial3Api::class) @Composable fun Jazdy(s: Silnik, idz: (String) -> Unit) {
    val j by s.jazdy.collectAsState(); val y by s.synch.collectAsState()
    val st = remember(j) { statystyki(s.przejazdy()) }; val sp by s.sparowany.collectAsState(); val grupy = remember(j) { j.groupBy { if (it.start > 0) SimpleDateFormat("LLLL yyyy", PL).format(Date(it.start * 1000)).replaceFirstChar { c -> c.uppercase() } else tr("Bez daty", "No date") } }
    Odswiezanie(sp, y, { s.synchronizujTeraz() }) { LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Gora(tr("Jazdy", "Rides")) { StanLicznika(s); Spacer(Modifier.width(8.dp)) } }
        if (j.isNotEmpty()) item("rok") { Rok(s, st) { idz("stat") } }
        if (j.isEmpty()) item { Column(Modifier.fillMaxWidth().padding(20.dp, 28.dp), Arrangement.spacedBy(10.dp)) { Znak(120.dp, B.linia); Srodtytul(tr("Tu znajdziesz swoje jazdy", "Your rides will appear here")); Text(tr("Zakończ jazdę na liczniku. Pobiorę ją, gdy telefon będzie w pobliżu.", "Finish a ride on the bike computer. It will download when your phone is nearby."), color = B.cichy) } }
        grupy.forEach { (m, l) ->
            item("m$m") { Row(Modifier.fillMaxWidth().padding(20.dp, 20.dp, 20.dp, 10.dp), Arrangement.SpaceBetween, Alignment.Bottom) { Srodtytul(m); Text("${km(l.sumOf { it.dystans })} km", fontWeight = FontWeight(600)) } }
            items(l, { it.plik }) { r -> Rzad(s, r.plik, r.slad, { idz("j:" + r.plik) }) { Text(dzien(r), fontSize = 19.sp, lineHeight = 23.sp, fontWeight = FontWeight(600)); Text("${km(r.dystans)} km, ${czas(r.czas.toLong())}", color = B.cichy); if (r.blad != null) Drobne(r.blad!!, kolor = B.blad) else if (r.strava != null) Drobne(tr("Na Stravie", "On Strava")) } }
        }
    } }
}

@Composable fun SzczegolyJazdy(s: Silnik, plik: String, wroc: () -> Unit) {
    val j by s.jazdy.collectAsState(); val r = j.find { it.plik == plik }; if (r == null) { LaunchedEffect(Unit) { wroc() }; return }
    val c = LocalContext.current; val on by s.strava.collectAsState(); val y by s.synch.collectAsState(); var blad by remember { mutableStateOf(r.blad) }
    val f by produceState<FitRide?>(null, plik) { try { value = s.przejazd(r) } catch (e: CancellationException) { throw e } catch (e: Exception) { blad = e.message } }
    fun udostepnij() { val u = FileProvider.getUriForFile(c, c.packageName + ".pliki", File(s.mag.jazdyDir, r.plik)); c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), tr("Udostępnij jazdę", "Share ride"))) }
    Szczegoly(s, plik, r.slad, f?.track, blad, tr("Mapa jazdy", "Ride map"), wroc, { Kolko { IkonaGuzik(R.drawable.ic_share, tr("Udostępnij plik FIT", "Share FIT file")) { udostepnij() } } }, {
        when { r.strava != null && r.strava != "duplikat" -> Drugi(tr("Otwórz na Stravie", "Open on Strava"), Modifier.fillMaxWidth().height(58.dp)) { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.strava.com/activities/${r.strava}"))) }
            r.strava != null -> Drobne(tr("Ta jazda już jest na Stravie", "This ride is already on Strava"))
            on -> Glowny(if (y) tr("Wysyłam na Stravę", "Uploading to Strava") else tr("Wyślij na Stravę", "Upload to Strava"), wl = !y) { s.naStrave(r) }
            else -> Drugi(tr("Udostępnij plik FIT", "Share FIT file"), Modifier.fillMaxWidth().height(58.dp), R.drawable.ic_share) { udostepnij() } }
    }) { Column(Modifier.padding(20.dp, 16.dp, 20.dp, 12.dp), Arrangement.spacedBy(12.dp)) { Text(dzien(r), fontSize = 28.sp, lineHeight = 31.sp, fontWeight = FontWeight(800))
        Row { Duza(km(r.dystans), "km", Modifier.weight(1f)); Duza(czas(r.czas.toLong()), tr("czas jazdy", "ride time"), Modifier.weight(1f)) }
        Row { Duza(if (r.czas > 0) String.format(PL, "%.1f", r.dystans / r.czas * 3.6) else "–", tr("km/h średnio", "km/h average"), Modifier.weight(1f)); Duza("${r.podjazd}", tr("m podjazdów", "m climbed"), Modifier.weight(1f)) }
        f?.avgHr?.takeIf { it > 0 }?.let { Text(tr("Średnie tętno $it", "Average heart rate $it")) } }
        f?.hr?.takeIf { it.size > 60 }?.let { Strefy(it, s.cfg.value["hrmax"]?.toIntOrNull() ?: 190) } }
}
