package pl.licznik.app

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import pl.licznik.core.*

val KM_TRASY = 5..120

const val PRZYSTANKOW = 6

/** Miejsce na mapie: start, przystanek albo punkt, który ktoś właśnie wskazał. */
class Punkt(val p: P, val nazwa: String? = null, val opis: String? = null)
/** Jak ruszyć względem wiatru. */
enum class Dmucha { OBOJETNIE, POD, Z }

/** Trasa układana przez aplikację. Mieszka w Silniku, więc obrót telefonu nie przerywa pracy. */
class Uklad(z: String?) {
    private val w = z?.split('|') ?: emptyList()
    var start by mutableStateOf<Punkt?>(null); val przystanki = mutableStateListOf<Punkt>(); var wskazany by mutableStateOf<Punkt?>(null); var km by mutableStateOf(w.getOrNull(0) ?: "30"); var petla by mutableStateOf(w.getOrNull(1) != "0"); var teren by mutableStateOf(Teren.entries.find { it.name == w.getOrNull(2) } ?: Teren.ASFALT); var kiedy by mutableIntStateOf(0)
    // starsze wersje zapisywaly 1 albo 0: dopasuj do wiatru lub nie
    var wiatr by mutableStateOf(w.getOrNull(3).let { v -> Dmucha.entries.find { it.name == v } ?: if (v == "0") Dmucha.OBOJETNIE else if (petla) Dmucha.POD else Dmucha.Z })
    var wynik by mutableStateOf<Propozycja?>(null); var wial by mutableStateOf<Wiatr?>(null); val byly = ArrayList<List<P>>(); var praca by mutableStateOf<Job?>(null)
    val metry get() = km.toIntOrNull()?.takeIf { it in KM_TRASY }?.times(1000.0)
    /** Z punktu do punktu kierunek wyznacza cel, więc wiatru nie ma jak wybrać. */
    val celNarzucony get() = !petla && przystanki.isNotEmpty(); val jakiWiatr get() = if (celNarzucony) Dmucha.OBOJETNIE else wiatr
    /** Suma odległości w linii prostej; tyle trzeba przejechać co najmniej. */
    val prosto: Double get() { val s = start ?: return 0.0; if (przystanki.isEmpty()) return 0.0; val l = listOf(s.p) + przystanki.map { it.p } + (if (petla) listOf(s.p) else emptyList()); return l.zipWithNext { a, b -> dist(a, b) }.sum() }
    fun wyczysc() { start = null; przystanki.clear(); wskazany = null }
    fun tekst() = "$km|${if (petla) 1 else 0}|${teren.name}|${wiatr.name}"
}

@OptIn(ExperimentalLayoutApi::class) @Composable private fun <T> Wybor(l: List<Pair<T, String>>, teraz: T, f: (T) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for ((v, t) in l) Pigulka(t, v == teraz) { f(v) } }
@Composable fun Pigulka(t: String, on: Boolean, f: () -> Unit) = Box(Modifier.clip(CircleShape).background(if (on) B.marka else B.pole).clickable(role = Role.RadioButton, onClick = f).semantics { selected = on }.heightIn(min = 48.dp).padding(horizontal = 18.dp), Alignment.Center) { Text(t, color = if (on) Color.Black else B.tusz, fontWeight = FontWeight(600)) }

private fun skadWieje(s: Double) = when (((s + 22.5) / 45).toInt() % 8) { 0 -> tr("z północy", "from the north"); 1 -> tr("z północnego wschodu", "from the northeast"); 2 -> tr("ze wschodu", "from the east"); 3 -> tr("z południowego wschodu", "from the southeast"); 4 -> tr("z południa", "from the south"); 5 -> tr("z południowego zachodu", "from the southwest"); 6 -> tr("z zachodu", "from the west"); else -> tr("z północnego zachodu", "from the northwest") }
private fun oWietrze(w: Wiatr, p: Propozycja, petla: Boolean, przystanki: Boolean, chce: Dmucha): String { val s = tr("Wiatr ${w.sila.roundToInt()} km/h ${skadWieje(w.skad)}. ", "Wind ${w.sila.roundToInt()} km/h ${skadWieje(w.skad)}. "); val pod = p.polowa1 < -.12 && p.polowa2 > .12; val zw = p.polowa1 > .12 && p.polowa2 < -.12; val sr = (p.polowa1 + p.polowa2) / 2
    return when { w.sila < 5 -> tr("Prawie nie wieje, więc wiatr nie ma tu znaczenia.", "There's hardly any wind, so it makes no difference.")
        petla && pod && chce == Dmucha.POD -> s + tr("Najpierw pod wiatr, z powrotem z wiatrem.", "Headwind on the way out, tailwind on the way back.")
        petla && zw && chce == Dmucha.Z -> s + tr("Najpierw z wiatrem, z powrotem pod wiatr.", "Tailwind on the way out, headwind on the way back.")
        petla && pod && przystanki -> s + tr("Przystanki wymuszają odwrotną kolejność: najpierw pod wiatr, potem z wiatrem.", "The stops force it the other way round: headwind first, then tailwind.")
        petla && zw && przystanki -> s + tr("Przystanki wymuszają odwrotną kolejność: najpierw z wiatrem, potem pod wiatr.", "The stops force it the other way round: tailwind first, then headwind.")
        !petla && sr > .35 -> s + tr("Przez większość drogi masz go w plecy.", "You'll have it behind you most of the way.")
        !petla && sr < -.35 -> s + tr("Przez większość drogi jedziesz pod wiatr.", "You'll be riding into it most of the way.")
        else -> s + tr("Na tej trasie rozkłada się mniej więcej po równo.", "On this route it evens out more or less.") } }
private fun coZDlugoscia(u: Uklad, m: Double): String? { val c = u.metry ?: return null; return when { u.przystanki.isNotEmpty() && m > c * 1.1 -> tr("Przez te przystanki nie da się zmieścić w ${u.km} km.", "A route through these stops doesn't fit into ${u.km} km."); m < c * .88 -> tr("Nie udało się tu ułożyć pełnych ${u.km} km.", "Couldn't get the full ${u.km} km here."); else -> null } }

@Composable fun UlozTrase(s: Silnik, wroc: () -> Unit) { val u = s.uklad; val p = u.wynik; if (p == null) Zamawianie(s, u, wroc) else Wynik(s, u, p) }

/** Rząd z punktem trasy: start albo przystanek. */
@Composable private fun Wiersz(znak: String, kolor: Color, naZnaku: Color, t: String, opis: String?, guziki: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 20.dp, end = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Box(Modifier.size(28.dp).clip(CircleShape).background(kolor), Alignment.Center) { Text(znak, color = naZnaku, fontSize = 15.sp, fontWeight = FontWeight(800)) }; Column(Modifier.weight(1f)) { Text(t, fontWeight = FontWeight(600), maxLines = 1, overflow = TextOverflow.Ellipsis); if (opis != null) Drobne(opis) }; guziki() }

@Composable private fun Zamawianie(s: Silnik, u: Uklad, wroc: () -> Unit) {
    val fok = LocalFocusManager.current; val liczy = u.praca != null; var mapaLeci by remember { mutableStateOf(false) }; var szukam by remember { mutableStateOf(false) }
    val sr = remember { val (x, y) = tileXY(u.wskazany?.p ?: u.przystanki.lastOrNull()?.p ?: u.start?.p ?: s.srodekMapy()); mutableStateOf(Offset(x.toFloat(), y.toFloat())) }; val skala = remember { mutableFloatStateOf(900f) }
    fun pokaz(p: P) { val (x, y) = tileXY(p); sr.value = Offset(x.toFloat(), y.toFloat()) }
    fun doMnie(mow: Boolean) { s.gdzieJestem()?.let { u.start = Punkt(it, tr("Twoja pozycja", "Your position")); pokaz(it) } ?: run { if (mow) s.info.value = tr("Nie mogę ustalić Twojej pozycji. Włącz lokalizację.", "Can't find your position. Turn on location.") } }
    val lok = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { doMnie(true) }
    LaunchedEffect(Unit) { if (u.start == null) doMnie(false) }; fun wyjdz() { s.przerwijUklad(); u.wyczysc(); wroc() }; BackHandler { if (liczy) s.przerwijUklad() else if (u.wskazany != null) u.wskazany = null else wyjdz() }
    val panel = remember { StanPanelu() }; val prz = rememberScrollState(); val sc = rememberCoroutineScope()
    LaunchedEffect(u.wskazany) { if (u.wskazany != null) { launch { prz.animateScrollTo(0) }; if (panel.poziom == Poziom.OPCJE) panel.ustaw(Poziom.ZWYKLE) } }
    if (szukam) { Wyszukiwanie(s, zKafelka(sr.value.x.toDouble(), sr.value.y.toDouble()), { szukam = false }) { m -> pokaz(m.p); skala.floatValue = 900f; u.wskazany = Punkt(m.p, m.nazwa, m.opis.ifBlank { null }); szukam = false }; return }
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        MapaZPanelem(panel, prz, 360.dp, if (u.wskazany != null) 136.dp else 64.dp, Modifier.weight(1f), {
            MapaRuchoma(s, sr, skala, emptyList(), u.start?.p, Modifier.fillMaxSize(), { mapaLeci = it }, u.przystanki.map { it.p }, u.wskazany?.p, widac = { panel.mapa }, okno = { panel.okno }) { p, j -> if (!liczy) { val n = Punkt(p, j?.let(::nazwaJedzenia), j?.takeIf { it.nazwa != null }?.let { rodzajJedzenia(it.rodzaj) }); if (u.start == null) u.start = n else u.wskazany = n } }
            Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(8.dp)) { Kolko { IkonaGuzik(R.drawable.ic_back, tr("Wróć", "Back")) { wyjdz() } }; SzukajNaMapie(Modifier.weight(1f)) { if (!liczy) szukam = true }; Kolko { IkonaGuzik(R.drawable.ic_my_location, tr("Zacznij tam, gdzie jestem", "Start where I am")) { if (!liczy) { if (s.gdzieJestem() != null) doMnie(true) else lok.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) } } } }
            val daleko by remember { derivedStateOf { skala.floatValue < SKALA_JEDZENIA } }
            StopkaMapy(panel, mapaLeci, if (daleko) tr("Przybliż, żeby zobaczyć jedzenie", "Zoom in to see places to eat") else null)
        }) {
            val ws = u.wskazany
            if (ws != null) Column(Modifier.fillMaxWidth().background(B.pole).padding(bottom = 12.dp)) {
                Row(Modifier.padding(start = 20.dp, top = 6.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(ws.nazwa ?: tr("Wskazane miejsce", "Selected point"), fontSize = 19.sp, fontWeight = FontWeight(600), maxLines = 1, overflow = TextOverflow.Ellipsis); ws.opis?.let { Drobne(it) } }; IkonaGuzik(R.drawable.ic_close, tr("Odznacz", "Deselect")) { u.wskazany = null } }
                val pelno = u.przystanki.size >= PRZYSTANKOW
                Row(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) { if (u.start != null && !pelno) Button({ u.przystanki += ws; u.wskazany = null }, Modifier.weight(1f).heightIn(min = 50.dp), !liczy, CircleShape, ButtonDefaults.buttonColors(B.marka, Color.Black)) { Text(tr("Dodaj przystanek", "Add a stop"), fontWeight = FontWeight(600), maxLines = 1) }
                    Button({ u.start = ws; u.wskazany = null }, Modifier.weight(1f).heightIn(min = 50.dp), !liczy, CircleShape, ButtonDefaults.buttonColors(B.tlo, B.tusz)) { Text(tr("Zacznij tutaj", "Start here"), fontWeight = FontWeight(600), maxLines = 1) } }
                if (pelno) Drobne(tr("Więcej przystanków się nie zmieści, limit to $PRZYSTANKOW.", "That's the limit of $PRZYSTANKOW stops."), Modifier.padding(20.dp, 8.dp, 20.dp, 0.dp))
            }
            val st = u.start; Spacer(Modifier.height(8.dp))
            if (st == null) Text(tr("Dotknij mapy tam, gdzie chcesz zacząć, albo wyszukaj miejscowość.", "Tap the map where you want to start, or search for a town."), Modifier.padding(20.dp, 6.dp), color = B.cichy) else {
                Wiersz("S", B.trasa, B.tlo, st.nazwa ?: tr("Start na mapie", "Start on the map"), if (st.nazwa != null) "Start" else null) {}
                u.przystanki.forEachIndexed { i, p -> Wiersz("${i + 1}", Color.Black, Color.White, p.nazwa ?: tr("Przystanek na mapie", "Stop on the map"), if (u.celNarzucony && i == u.przystanki.lastIndex) tr("Meta", "Finish") else p.opis) {
                    if (i > 0) IkonaGuzik(R.drawable.ic_up, tr("Przesuń przystanek ${i + 1} wcześniej", "Move stop ${i + 1} earlier"), wl = !liczy) { u.przystanki.removeAt(i); u.przystanki.add(i - 1, p) }; IkonaGuzik(R.drawable.ic_close, tr("Usuń przystanek ${i + 1}", "Remove stop ${i + 1}"), wl = !liczy) { u.przystanki.removeAt(i) } } }
                if (ws == null && u.przystanki.isEmpty()) Drobne(tr("Dotknij mapy, żeby dodać przystanek albo przesunąć start.", "Tap the map to add a stop or move the start."), Modifier.padding(20.dp, 2.dp, 20.dp, 4.dp))
            }
            Column(Modifier.padding(20.dp, 14.dp, 20.dp, 8.dp), Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Srodtytul(tr("Ile kilometrów?", "How far?"), Modifier.weight(1f))
                    OutlinedTextField(u.km, { v -> u.km = v.filter(Char::isDigit).take(3) }, Modifier.width(140.dp).onFocusChanged { if (it.isFocused) sc.launch { panel.ustaw(Poziom.OPCJE) } }, enabled = !liczy, textStyle = TextStyle(fontSize = 24.sp, fontWeight = FontWeight(800)), suffix = { Text("km") }, isError = u.km.isNotEmpty() && u.metry == null, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { fok.clearFocus() }) }
                Drobne(if (u.metry == null) tr("Podaj od ${KM_TRASY.first} do ${KM_TRASY.last} km.", "Enter ${KM_TRASY.first} to ${KM_TRASY.last} km.") else if (u.prosto > (u.metry ?: 0.0) * .95) tr("Przystanki są dalej: w linii prostej to już ${(u.prosto / 1000).roundToInt()} km. Ułożę możliwie krótką trasę.", "The stops are further than that: ${(u.prosto / 1000).roundToInt()} km in a straight line. I'll keep the route as short as I can.") else tr("Wyjdzie mniej więcej tyle, zależnie od dróg.", "It'll be about that, depending on the roads."), kolor = if (u.metry == null) B.blad else B.cichy)
                Srodtytul(tr("Kształt", "Shape"), Modifier.padding(top = 8.dp)); Wybor(listOf(true to tr("Pętla", "Loop"), false to tr("W jedną stronę", "One way")), u.petla) { if (!liczy) u.petla = it }
                Drobne(if (u.petla) tr("Wrócisz na start inną drogą.", "You'll come back a different way.") else if (u.celNarzucony) tr("Skończysz na ostatnim przystanku.", "You'll finish at the last stop.") else tr("Skończysz w innym miejscu.", "You'll finish somewhere else."))
                Srodtytul(tr("Nawierzchnia", "Surface"), Modifier.padding(top = 8.dp)); Wybor(listOf(Teren.ASFALT to tr("Asfalt", "Paved"), Teren.SZUTER to tr("Szuter", "Gravel"), Teren.LAS to tr("Leśna i gruntowa", "Dirt and forest"), Teren.DOWOLNA to tr("Dowolna", "Any")), u.teren) { if (!liczy) u.teren = it }
            }
            if (!u.celNarzucony) {
                Column(Modifier.padding(20.dp, 8.dp, 20.dp, 8.dp), Arrangement.spacedBy(10.dp)) { Srodtytul(tr("Wiatr", "Wind"))
                    Wybor(listOf(Dmucha.OBOJETNIE to tr("Bez znaczenia", "Doesn't matter"), Dmucha.POD to if (u.petla) tr("Najpierw pod wiatr", "Headwind first") else tr("Pod wiatr", "Into the wind"), Dmucha.Z to if (u.petla) tr("Najpierw z wiatrem", "Tailwind first") else tr("Z wiatrem", "With the wind")), u.wiatr) { if (!liczy) u.wiatr = it }
                    if (u.petla && u.wiatr != Dmucha.OBOJETNIE) Drobne(if (u.wiatr == Dmucha.POD) tr("W drodze powrotnej wiatr będzie pomagał.", "The wind will help you on the way back.") else tr("W drodze powrotnej będziesz jechać pod wiatr.", "You'll ride into the wind on the way back.")) }
                if (u.wiatr != Dmucha.OBOJETNIE) { Text(tr("Kiedy ruszasz?", "When are you leaving?"), Modifier.padding(20.dp, 4.dp, 20.dp, 8.dp), fontWeight = FontWeight(600)); Godziny(u.kiedy) { if (!liczy) u.kiedy = it } }
            }
            Spacer(Modifier.height(16.dp))
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp, 10.dp, 20.dp, 12.dp), Arrangement.spacedBy(6.dp)) {
            if (liczy) Postepy(s) else Glowny(tr("Ułóż trasę", "Build a route"), wl = u.start != null && u.metry != null) { fok.clearFocus(); u.wskazany = null; u.byly.clear(); s.uloz() }
        }
    }
}
@Composable private fun Postepy(s: Silnik) { Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) { Znak(28.dp, B.trasa, true); Spacer(Modifier.width(12.dp)); Text(tr("Układam trasę…", "Building your route…"), Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight(600)); Drugi(tr("Anuluj", "Cancel"), Modifier.height(58.dp)) { s.przerwijUklad() } } }

/** Dodaje przystanek między te, między którymi leży na ułożonej trasie. */
private fun naTrase(u: Uklad, p: Propozycja, x: JedzenieNaTrasie) {
    if (!u.petla && u.przystanki.isEmpty()) u.przystanki += Punkt(p.linia.last(), tr("Koniec trasy", "End of the route"))  // inaczej restauracja zostalaby meta
    val q = coIle(p.linia, 50.0); var od = 0; val gdzie = u.przystanki.map { a -> od = (od..q.lastIndex).minByOrNull { dist(q[it], a.p) } ?: od; od * 50.0 }; val i = gdzie.count { it < x.metr }
    u.przystanki.add(if (u.petla) i else i.coerceAtMost(u.przystanki.lastIndex), Punkt(x.j.p, nazwaJedzenia(x.j), rodzajJedzenia(x.j.rodzaj))); u.byly.clear()
}
@Composable private fun Wynik(s: Silnik, u: Uklad, p: Propozycja) {
    val w = remember(p) { Widok(mini(p.linia)) }; val sr = remember(p) { mutableStateOf(Offset.Zero) }; val skala = remember(p) { mutableFloatStateOf(300f) }; var mapaLeci by remember { mutableStateOf(false) }; var nazwij by remember { mutableStateOf(false) }; val liczy = u.praca != null; val zapisuje = s.rysunek.zapisuje; val jedz = jedzenieTrasy(s, p.linia); val prz = rememberScrollState(); val panel = remember { StanPanelu() }
    BackHandler { if (liczy) s.przerwijUklad() else if (!zapisuje) u.wynik = null }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        MapaZPanelem(panel, prz, LocalConfiguration.current.screenWidthDp.dp, if (jedz.wybrane != null) 146.dp else 80.dp, Modifier.weight(1f), {
            key(p) { MapaRuchoma(s, sr, skala, p.linia, p.linia.first(), Modifier.fillMaxSize(), { mapaLeci = it }, u.przystanki.map { it.p }, calosc = w, jedzeniePrzy = jedz, opis = tr("Mapa proponowanej trasy", "Map of the suggested route"), widac = { panel.mapa }, okno = { panel.okno }, naw = p.naw) }
            Box(Modifier.padding(12.dp)) { Kolko { IkonaGuzik(R.drawable.ic_back, tr("Wróć do ustawień", "Back to settings"), wl = !zapisuje) { s.przerwijUklad(); u.wynik = null } } }
            StopkaMapy(panel, mapaLeci)
        }) {
            WybraneJedzenie(jedz, prz, panel, if (liczy || zapisuje || u.przystanki.size >= PRZYSTANKOW) null else { x -> val przed = u.przystanki.toList(); naTrase(u, p, x); s.uloz { u.przystanki.clear(); u.przystanki += przed } })
            Column(Modifier.padding(20.dp, 16.dp, 20.dp, 8.dp), Arrangement.spacedBy(12.dp)) {
                Row { Duza(km(p.metry), "km", Modifier.weight(1f)); Duza(okCzas(s.tempo().sekund(p.metry, 0.0)), tr("po płaskim", "on the flat"), Modifier.weight(1f)) }
                coZDlugoscia(u, p.metry)?.let { Text(it) }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { for (i in listOf(1, 2, 3, 0)) { val v = (p.udzial[i] * 100).roundToInt(); if (v > 0) UdzialNawierzchni(i, v) } }
                u.wial?.let { Text(oWietrze(it, p, u.petla, u.przystanki.isNotEmpty(), u.jakiWiatr)) }
                if (p.powtorka > maxOf(300.0, p.metry * .02)) Text(tr("Ok. ${km(p.powtorka)} km prowadzi drugi raz tą samą drogą albo tuż obok, zwykle przy starcie.", "About ${km(p.powtorka)} km repeats the same road or runs right next to it, usually near the start."), color = B.cichy)
            }
            JedzenieNaLiscie(jedz)
            Spacer(Modifier.height(12.dp))
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp, 10.dp, 20.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
            val zapisz: @Composable (Modifier) -> Unit = { m -> Glowny(if (zapisuje) tr("Sprawdzam przewyższenia", "Checking elevation") else tr("Zapisz trasę", "Save route"), m, !zapisuje) { nazwij = true } }; val inna: @Composable (Modifier) -> Unit = { m -> Drugi(tr("Pokaż inną", "Show another"), m.height(58.dp)) { if (!zapisuje) s.uloz() } }
            if (liczy) Postepy(s) else if (zapisuje) zapisz(Modifier) else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { inna(Modifier.weight(1f)); zapisz(Modifier.weight(1f)) }  // zawsze ta sama wysokosc, zeby panel nie skakal
        }
    }
    if (nazwij) NazwaTrasy(if (u.petla) tr("Pętla ${km(p.metry)} km", "${km(p.metry)} km loop") else tr("Trasa ${km(p.metry)} km", "${km(p.metry)} km route"), { nazwij = false }) { s.zapiszUklad(it) }
}
