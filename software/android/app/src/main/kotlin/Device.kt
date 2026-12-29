package pl.licznik.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pl.licznik.core.*

val POLA get() = listOf("speed" to tr("Prędkość", "Speed"), "avg" to tr("Średnia", "Average"), "max" to tr("Maksymalna", "Maximum"), "dist" to tr("Dystans", "Distance"), "moving" to tr("Czas jazdy", "Ride time"), "elapsed" to tr("Czas całkowity", "Total time"), "clock" to tr("Godzina", "Clock"), "alt" to tr("Wysokość", "Altitude"), "asc" to tr("Podjazdy", "Ascent"), "desc" to tr("Zjazdy", "Descent"), "grade" to tr("Nachylenie", "Grade"), "vam" to tr("Wznoszenie", "Climb rate"), "power" to tr("Szacowana moc", "Est. power"), "kcal" to tr("Kalorie", "Calories"), "hr" to tr("Tętno", "Heart rate"), "hravg" to tr("Średnie tętno", "Average HR"), "cad" to tr("Kadencja", "Cadence"), "temp" to tr("Temperatura", "Temperature"), "batt" to tr("Bateria", "Battery"), "odo" to tr("Przebieg", "Odometer"), "sats" to tr("Satelity", "Satellites"), "head" to tr("Kierunek", "Heading"), "remain" to tr("Do celu", "To finish"), "eta" to tr("Przyjazd", "Arrival"), "ascleft" to tr("Pozostały podjazd", "Climb left"), "lapd" to tr("Okrążenie", "Lap distance"), "lapt" to tr("Czas okrążenia", "Lap time"), "lapv" to tr("Średnia okrążenia", "Lap average"), "sun" to tr("Do zachodu", "To sunset"), "home" to tr("Do startu", "To start"), "press" to tr("Ciśnienie", "Pressure"), "race" to tr("Do rekordu", "Vs best"), "zone" to tr("Strefa tętna", "HR zone"))
private val GRUPY get() = listOf(tr("Jazda", "Ride") to "speed avg max dist moving elapsed", tr("Wysiłek", "Effort") to "hr zone hravg cad power kcal", tr("Podjazdy", "Climbing") to "asc desc grade vam alt ascleft", tr("Trasa", "Route") to "remain eta race home head", tr("Okrążenie", "Lap") to "lapd lapt lapv", tr("Warunki i licznik", "Conditions and device") to "clock sun temp press batt sats odo")
private val JEDN = mapOf("speed" to "km/h", "avg" to "km/h", "max" to "km/h", "dist" to "km", "alt" to "m", "asc" to "m", "desc" to "m", "grade" to "%", "vam" to "m/h", "power" to "W", "kcal" to "kcal", "hr" to "bpm", "hravg" to "bpm", "temp" to "°C", "batt" to "%", "odo" to "km", "remain" to "km", "ascleft" to "m", "lapd" to "km", "lapv" to "km/h", "home" to "km", "press" to "hPa", "head" to "°")
private fun jedn(f: String) = if (f == "cad") tr("obr/min", "rpm") else JEDN[f] ?: ""
private val WZOR = mapOf("speed" to "24.6", "avg" to "21.3", "max" to "49.4", "dist" to "32.8", "moving" to "1:32:10", "elapsed" to "1:48:55", "clock" to "14:32", "alt" to "263", "asc" to "284", "desc" to "251", "grade" to "4.2", "vam" to "589", "power" to "185", "kcal" to "773", "hr" to "148", "hravg" to "139", "cad" to "82", "temp" to "17", "batt" to "86", "odo" to "1204", "sats" to "18", "head" to "275", "remain" to "12.4", "eta" to "15:07", "ascleft" to "141", "lapd" to "2.31", "lapt" to "6:12", "lapv" to "22.4", "sun" to "3:40", "home" to "8.1", "press" to "1013", "race" to "-0:42", "zone" to "Z3")
/** W czasie jazdy prawdziwe dane (kreska, gdy licznik ich nie przesyła), poza nią przykładowe. */
private fun wartosc(f: String, x: Status?): String = if (x != null && x.state in 1..3) when (f) {
    "speed" -> String.format(PL, "%.1f", x.speed * 3.6); "dist" -> km(x.dist.toDouble()); "moving" -> czas(x.moving); "asc" -> "${x.ascent}"; "sats" -> "${x.sats}"
    "avg" -> if (x.moving > 0) String.format(PL, "%.1f", x.dist.toDouble() / x.moving * 3.6) else "–"
    "hr" -> if (x.hr in 1..254) "${x.hr}" else "–"; "cad" -> if (x.cad in 0..254) "${x.cad}" else "–"
    "batt" -> if (x.battery <= 100) "${x.battery}" else "–"; "clock" -> java.text.SimpleDateFormat("HH:mm", PL).format(java.util.Date()); else -> "–"
} else (WZOR[f] ?: "–").let { if (Jezyk.en) it else it.replace('.', ',') }

/** Jedno pole, z tymi samymi proporcjami co na e-papierze (core/src/ui.cpp, App::cell). */
@Composable private fun Pole(f: String, x: Status?, k: Float, px: Int, py: Int, w: Int, h: Int, duze: Boolean, f1: () -> Unit) {
    val g = LocalDensity.current;
fun d(v: Float): Dp = with(g) { (v * k).toDp() }

fun t(v: Float) = with(g) { (v * k).toSp() }
val nazwa = POLA.find { it.first == f }?.second ?: f; val v = wartosc(f, x)
    val ls = if (duze) 28f else if (h < 84 || w < 200) 20f else 24f; val ob = v.sumOf { c -> if (c in ",.:") .26 else if (c == '-') .38 else .54 }.toFloat()
    val z = listOf(190f, 150f, 120f, 92f, 72f, 58f, 46f, 36f, 28f, 20f).firstOrNull { it * .74f <= h - ls - 20 && it * ob <= w - 20 } ?: 20f
    Box(Modifier.offset(d(px.toFloat()), d(py.toFloat())).size(d(w.toFloat()), d(h.toFloat())).border(Dp.Hairline, Color.Black).clickable(onClick = f1).clearAndSetSemantics { contentDescription = tr("Pole $nazwa. Zmień", "$nazwa field. Change"); onClick { f1(); true } }) {
        Row(Modifier.fillMaxWidth().padding(d(10f), d(3f), d(10f), 0.dp), Arrangement.SpaceBetween) { val s = TextStyle(Color.Black, t(ls), fontFamily = Barlow, lineHeight = t(ls * 1.15f)); Text(nazwa, Modifier.weight(1f), style = s, maxLines = 1, overflow = TextOverflow.Clip); Text(jedn(f), style = s, maxLines = 1) }
        Text(v, Modifier.align(Alignment.Center).offset(y = d(ls / 2)).wrapContentSize(unbounded = true), Color.Black, fontSize = t(z), lineHeight = t(z), fontWeight = FontWeight.Bold, fontFamily = Barlow, maxLines = 1)
    }
}
@Composable private fun Siatka(l: List<String>, x: Status?, k: Float, y0: Int, h0: Int, hero: Boolean, f: (Int) -> Unit) {
    if (l.isEmpty()) return; val n = l.size; var y = y0; var h = h0; var od = 0
    if (hero && n != 2) { val hh = if (n == 1) h else if (n < 4) h / 2 else if (n < 8) h * 36 / 100 else h * 27 / 100; Pole(l[0], x, k, 0, y, 480, hh, true) { f(0) }; y += hh; h -= hh; od = 1 }
    val r = l.drop(od); val rz = (r.size + 1) / 2; r.forEachIndexed { i, p -> val a = y + i / 2 * h / rz; val b = y + (i / 2 + 1) * h / rz; val szer = i == r.lastIndex && r.size % 2 == 1; Pole(p, x, k, i % 2 * 240, a, if (szer) 480 else 240, b - a, false) { f(od + i) } }
}

/** Rysunek licznika. Dotknięcie pola otwiera listę zamienników. */
@Composable private
fun Urzadzenie(e: String, l: List<String>, x: Status?, linia: List<DoubleArray>?, f: (Int) -> Unit) = Column(Modifier.width(276.dp).clip(RoundedCornerShape(26.dp)).background(Color(0xFF1B1B1B)).padding(12.dp, 14.dp, 12.dp, 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {

    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(.6f).clip(RoundedCornerShape(3.dp)).background(Color(0xFFECECE8))) {
        val g = LocalDensity.current; val k = constraints.maxWidth / 480f;
fun t(v: Float) = with(g) { (v * k).toSp() }
fun d(v: Float) = with(g) { (v * k).toDp() }
        Row(Modifier.fillMaxWidth().height(d(40f)).padding(horizontal = d(12f)), Arrangement.SpaceBetween, Alignment.CenterVertically) { val s = TextStyle(Color.Black, t(24f), FontWeight.Bold, fontFamily = Barlow, lineHeight = t(28f)); Text(wartosc("clock", x), style = s); Text(wartosc("batt", x) + "%", style = s) }
        when (e) {
            "p0" -> { Siatka(l, x, k, 40, 730, true, f); Text(tr("Leśna", "Forest Road"), Modifier.offset(y = d(772f)).fillMaxWidth(), Color.Black, fontSize = t(24f), lineHeight = t(26f), fontFamily = Barlow, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
            "p3" -> Siatka(l, x, k, 40, 760, false, f)
            else -> { Canvas(Modifier.offset(y = d(40f)).size(d(480f), d(650f)).semantics { contentDescription = tr("Podgląd mapy", "Map preview") }) { drawLine(Color.Black, Offset.Zero, Offset(size.width, 0f), 1f)
                    val w = linia?.takeIf { it.size > 1 }?.let { Widok(it) }; val q = Path(); if (w != null) w.linia.forEachIndexed { i, p -> val a = Offset(p.x * size.width, p.y * size.width + (size.height - size.width) / 2); if (i == 0) q.moveTo(a.x, a.y) else q.lineTo(a.x, a.y) } else { q.moveTo(size.width * .3f, 0f); q.cubicTo(size.width * .9f, size.height * .3f, size.width * .1f, size.height * .5f, size.width / 2, size.height * .75f) }
                    drawPath(q, Color.Black, style = Stroke(9 * k, cap = StrokeCap.Round, join = StrokeJoin.Round)); val c = if (w != null) w.linia[w.linia.size / 3].let { Offset(it.x * size.width, it.y * size.width + (size.height - size.width) / 2) } else Offset(size.width / 2, size.height * .75f)
                    val a = Path().apply { moveTo(c.x, c.y - 30 * k); lineTo(c.x + 22 * k, c.y + 26 * k); lineTo(c.x, c.y + 14 * k); lineTo(c.x - 22 * k, c.y + 26 * k); close() }; drawPath(a, Color(0xFFECECE8), style = Stroke(8 * k)); drawPath(a, Color.Black) }
                l.forEachIndexed { i, p -> val sz = 480 / l.size; Pole(p, x, k, i * sz, 690, sz, 110, false) { f(i) } } }
        }
    }
    Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(16.dp)) { repeat(3) { Box(Modifier.size(62.dp, 20.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF3A3A3A))) } }
}

@OptIn(ExperimentalMaterial3Api::class) @Composable fun Licznik(s: Silnik, idz: (String) -> Unit) {
    val cfg by s.cfg.collectAsState(); val x by s.status.collectAsState(); val l by s.lacze.collectAsState(); val sp by s.sparowany.collectAsState(); val pr by s.problem.collectAsState(); val trasy by s.trasy.collectAsState(); val on by s.strava.collectAsState(); val post by s.postep.collectAsState()
    val strony = rememberPagerState { UKLADY.size }; val e = UKLADY[strony.currentPage]; val zakres = rememberCoroutineScope(); var ktore by remember { mutableStateOf<Int?>(null) }; var wybor by remember { mutableStateOf<Lista?>(null) }; var waga by remember { mutableStateOf<String?>(null) }; var ekrany by remember { mutableStateOf(false) }
    val pola = (cfg[e] ?: "").split(",").filter { it.isNotBlank() }; val mx = mapOf("p0" to 9, "p1" to 3, "p3" to 14)[e]!!; fun u(n: List<String>) = s.ustaw(e, n.joinToString(","))
    val upr = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (s.wolnoBle()) s.sparuj() else s.info.value = tr("Zezwól na Bluetooth, żeby połączyć licznik", "Allow Bluetooth to connect your bike computer") }
    val lok = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { s.okolica() }
    fun polacz() = upr.launch((Silnik.uprawnieniaBle() + if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()).toTypedArray())
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        CompositionLocalProvider(LocalContentColor provides Color.White) { Column(Modifier.fillMaxWidth().background(B.las), horizontalAlignment = Alignment.CenterHorizontally) {
            Gora(tr("Licznik", "Computer")) { val b = x?.battery; if (l == Lacze.POLACZONY) Text(if (b != null && b <= 100) tr("Połączony, $b%", "Connected, $b%") else tr("Połączony", "Connected")) else if (l == Lacze.SZUKAM) { Znak(22.dp, B.marka, true); Text(tr("Szukam", "Searching")) }; Spacer(Modifier.width(8.dp)) }
            Row(Modifier.padding(bottom = 18.dp).clip(CircleShape).background(Color(0x33000000)).padding(4.dp)) { listOf("p0" to tr("Jazda", "Ride"), "p1" to tr("Mapa", "Map"), "p3" to tr("Dane", "Data")).forEach { (k, t) -> val w = e == k; Box(Modifier.clip(CircleShape).background(if (w) B.marka else Color.Transparent).selectable2(w) { zakres.launch { strony.animateScrollToPage(UKLADY.indexOf(k)) } }.heightIn(min = 44.dp).padding(22.dp, 0.dp), Alignment.Center) { Text(t, color = if (w) Color.Black else Color.White, fontWeight = FontWeight(600)) } } }
            HorizontalPager(strony, Modifier.fillMaxWidth(), beyondViewportPageCount = 1) { n -> val k = UKLADY[n]; Box(Modifier.fillMaxWidth(), Alignment.Center) { Urzadzenie(k, (cfg[k] ?: "").split(",").filter { it.isNotBlank() }, x, (trasy.find { it.plik == x?.route } ?: trasy.firstOrNull())?.linia) { if (strony.currentPage == n && !strony.isScrollInProgress) ktore = it } } }
            Text(tr("Dotknij pola, żeby je zmienić", "Tap a field to change it"), Modifier.padding(top = 14.dp), fontSize = 16.sp)
            Row(Modifier.padding(20.dp, 8.dp, 20.dp, 20.dp).heightIn(min = 48.dp), Arrangement.spacedBy(8.dp)) { if (pola.size < mx) TextButton({ u(pola + POLA.first { it.first !in pola }.first); ktore = pola.size }) { Text(tr("Dodaj pole", "Add field"), color = B.marka, fontSize = 17.sp) }; if (cfg[e] != Silnik.DOMYSLNE[e]) TextButton({ s.ustaw(e, Silnik.DOMYSLNE[e]!!) }) { Text(tr("Przywróć domyślne", "Restore default"), color = B.marka, fontSize = 17.sp) } }
        } }
        if (l != Lacze.POLACZONY) Column(Modifier.padding(20.dp, 20.dp, 20.dp, 6.dp), Arrangement.spacedBy(12.dp)) { if (sp) { Text(tr("Połączę się z licznikiem, gdy będzie w pobliżu, i zapiszę na nim zmiany.", "Connects when the bike computer is nearby and saves your changes to it."), color = B.cichy); pr?.let { Text(tr("Ostatnia próba: $it", "Last attempt: $it"), color = B.cichy) }; Drugi(tr("Sparuj od nowa", "Pair again"), Modifier.fillMaxWidth()) { polacz() } }
            else { Text(tr("Obudź licznik dowolnym przyciskiem i trzymaj go blisko. Na jego ekranie pojawi się kod.", "Wake your bike computer with any button and keep it close. A code will appear on its screen."), color = B.cichy); Glowny(tr("Połącz licznik", "Pair bike computer")) { polacz() } } }
        val np = s.nowyProgram; val wer by s.wersja.collectAsState(); if (np != null && wer != null && nowsza(np, wer!!)) Column(Modifier.padding(20.dp, 22.dp, 20.dp, 4.dp), Arrangement.spacedBy(10.dp)) { Srodtytul(tr("Aktualizacja licznika", "Update for your bike computer")); Text(tr("Dostępna jest wersja $np, na liczniku masz $wer. Podczas aktualizacji trzymaj telefon obok licznika.", "Version $np is available, you have $wer. Keep your phone next to the bike computer during the update."), color = B.cichy); val p = post; if (p?.id == "program") Pasek(p.ile, p.opis) else Glowny(tr("Zaktualizuj licznik", "Update bike computer")) { s.aktualizuj() } }
        fun lista(k: String, t: String, o: List<Pair<String, String>>) = Lista(t, o, cfg[k] ?: "") { s.ustaw(k, it) }
        @Composable fun Wiersz(k: String, t: String, vararg w: Pair<String, String>) { val o = lista(k, t, w.toList()); Pozycja(t, f = { wybor = o }) { Text(o.opcje.find { it.first == o.teraz }?.second ?: o.teraz, color = B.cichy) } }
        @Composable fun Dzial(t: String) = Srodtytul(t, Modifier.padding(20.dp, 24.dp, 20.dp, 6.dp))
        Dzial(tr("Jazda", "Riding"))
        Wiersz("first", tr("Ekran po starcie", "Screen at start"), "2" to tr("Mapa, jeśli jest trasa", "Map if there's a route"), "0" to tr("Zawsze dane jazdy", "Always ride data"), "1" to tr("Zawsze mapa", "Always map"))
        Wlacznik(tr("Autopauza", "Auto pause"), cfg["autopause"] == "1", tr("Zatrzymuje czas, gdy stoisz", "Stops the clock when you stop")) { s.ustaw("autopause", if (it) "1" else "0") }
        Wiersz("lap", tr("Automatyczne okrążenia", "Auto lap"), "0" to tr("Wyłączone", "Off"), "1" to tr("Co 1 km", "Every 1 km"), "5" to tr("Co 5 km", "Every 5 km"), "10" to tr("Co 10 km", "Every 10 km"))
        Wlacznik(tr("Pokazuj podjazdy", "Show climbs"), cfg["climbauto"] == "1", tr("Ekran podjazdu włącza się na początku góry", "The climb screen opens when a climb starts")) { s.ustaw("climbauto", if (it) "1" else "0") }
        val co = listOf("0" to tr("Wyłączone", "Off")) + listOf(10, 15, 20, 30, 45, 60).map { "$it" to tr("Co $it min", "Every $it min") }
        Wiersz("drink", tr("Przypomnienie o piciu", "Drink reminder"), *co.toTypedArray()); Wiersz("eat", tr("Przypomnienie o jedzeniu", "Food reminder"), *co.toTypedArray())
        Dzial(tr("Mapa", "Map"))
        Wlacznik(tr("Pokazuj mapę przed skrętem", "Show map before turns"), cfg["turnmap"] == "1", tr("Pojawia się 150 m przed skrętem", "Appears 150 m before a turn")) { s.ustaw("turnmap", if (it) "1" else "0") }
        Wlacznik(tr("Północ zawsze u góry", "Keep north up"), cfg["north"] == "1", tr("Wyłączone: kierunek jazdy u góry", "Off: your heading is up")) { s.ustaw("north", if (it) "1" else "0") }
        Wiersz("zoom", tr("Skala", "Scale"), "0" to "100 m", "1" to "250 m", "2" to "500 m", "3" to "1 km")
        Column(Modifier.padding(20.dp, 8.dp), Arrangement.spacedBy(12.dp)) { val p = post; if (p?.id == "okolica") Pasek(p.ile, p.opis) else { Drugi(tr("Wgraj mapę okolicy", "Load local map"), Modifier.fillMaxWidth()) { lok.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) }; Drobne(tr("Obejmuje 10 km wokół Ciebie, przydaje się bez trasy", "Covers 10 km around you, handy without a route")) } }
        Dzial(tr("Ekran i bateria", "Screen and battery"))
        val ukryte = EKRANY.filter { it.first !in (cfg["pages"] ?: "").split(",") }
        Pozycja(tr("Ekrany licznika", "Screens"), opis = if (ukryte.isEmpty()) tr("Wszystkie", "All") else tr("Ukryte: ", "Hidden: ") + ukryte.joinToString { it.second }, f = { ekrany = true })
        Wiersz("refresh", tr("Odświeżanie", "Refresh"), "1" to tr("Co sekundę", "Every second"), "2" to tr("Co 2 sekundy", "Every 2 seconds"), "5" to tr("Co 5 sekund, oszczędza baterię", "Every 5 seconds, saves battery"))
        Wiersz("sleep", tr("Usypianie", "Sleep"), "5" to tr("Po 5 minutach", "After 5 minutes"), "10" to tr("Po 10 minutach", "After 10 minutes"), "20" to tr("Po 20 minutach", "After 20 minutes"), "60" to tr("Po godzinie", "After an hour"))
        Srodtytul(tr("Ty i rower", "You and your bike"), Modifier.padding(20.dp, 24.dp, 20.dp, 0.dp)); Drobne(tr("Potrzebne do obliczania kalorii i mocy", "Used to estimate calories and power"), Modifier.padding(20.dp, 0.dp, 20.dp, 6.dp))
        for ((k, t) in listOf("kg" to tr("Twoja waga", "Your weight"), "bike" to tr("Waga roweru", "Bike weight"))) Pozycja(t, f = { waga = k }) { Text("${cfg[k]?.toDoubleOrNull()?.toInt() ?: "–"} kg", color = B.cichy) }
        Pozycja(tr("Tętno maksymalne", "Maximum heart rate"), opis = tr("Na jego podstawie wyznaczam strefy", "Your zones are based on it"), f = { waga = "hrmax" }) { Text(cfg["hrmax"] ?: "190", color = B.cichy) }
        val cz by s.serwis.collectAsState(); val jz by s.jazdy.collectAsState(); val pora = cz.filter { przebieg(it, jz) >= it.co }; Pozycja(tr("Serwis roweru", "Bike service"), opis = if (pora.isEmpty()) tr("Na razie nic do zrobienia", "Nothing to do for now") else tr("Do zrobienia: ", "Due: ") + pora.joinToString { nazwaCzesci(it.id).lowercase() }, f = { idz("serwis") })
        Srodtytul(tr("Konta", "Accounts"), Modifier.padding(20.dp, 24.dp, 20.dp, 6.dp))
        Pozycja("Strava", opis = if (on) tr("Połączona", "Connected") else tr("Trasy i automatyczne wysyłanie jazd", "Routes and automatic ride uploads"), f = { idz("strava") }); Pozycja("Garmin", opis = tr("Tętno z zegarka i import jazd", "Heart rate from your watch, ride import"), f = { idz("garmin") })
        val j = Lista("Język / Language", listOf("pl" to "Polski", "en" to "English"), if (Jezyk.en) "en" else "pl") { s.ustawJezyk(it) }; Pozycja(j.tytul, f = { wybor = j }) { Text(if (Jezyk.en) "English" else "Polski", color = B.cichy) }
        Drobne(tr("Dane mapy $OSM_CREDIT. Podgląd: OpenFreeMap © OpenMapTiles", "Map data $OSM_CREDIT. Previews: OpenFreeMap © OpenMapTiles"), Modifier.padding(20.dp, 20.dp, 20.dp, 28.dp))
    }
    Box(Modifier.fillMaxWidth().background(B.las).statusBarsPadding())
    ktore?.let { i -> if (i < pola.size) ModalBottomSheet({ ktore = null }, sheetState = rememberModalBottomSheetState(true), containerColor = B.tlo) {
        Row(Modifier.padding(20.dp, 0.dp, 12.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Srodtytul(POLA.find { it.first == pola[i] }?.second ?: "", Modifier.weight(1f)); fun zamien(n: Int) { u(pola.toMutableList().also { it.add(n, it.removeAt(i)) }); ktore = n }
            IkonaGuzik(R.drawable.ic_up, tr("Przesuń wyżej", "Move up"), wl = i > 0) { zamien(i - 1) }; IkonaGuzik(R.drawable.ic_down, tr("Przesuń niżej", "Move down"), wl = i < pola.lastIndex) { zamien(i + 1) }; IkonaGuzik(R.drawable.ic_delete, tr("Usuń pole", "Remove field"), wl = pola.size > 1) { ktore = null; u(pola.filterIndexed { k, _ -> k != i }) } }
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) { GRUPY.forEach { (g, l2) -> Text(g, Modifier.padding(20.dp, 14.dp, 20.dp, 4.dp), B.cichy, fontWeight = FontWeight(600)); l2.split(" ").forEach { f -> val w = pola[i] == f; Row(Modifier.fillMaxWidth().background(if (w) B.marka else Color.Transparent).clickable { u(pola.toMutableList().also { it[i] = f }); ktore = null }.heightIn(min = 52.dp).padding(horizontal = 20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { val c = if (w) Color.Black else B.tusz; Text(POLA.first { it.first == f }.second, color = c, fontSize = 18.sp); Text("${wartosc(f, x)} ${jedn(f)}", color = if (w) Color.Black else B.cichy) } } }; Spacer(Modifier.height(16.dp)) }
    } }
    if (ekrany) ModalBottomSheet({ ekrany = false }, containerColor = B.tlo) { val w = (cfg["pages"] ?: "").split(","); Srodtytul(tr("Ekrany licznika", "Screens"), Modifier.padding(20.dp, 0.dp, 20.dp, 4.dp)); Drobne(tr("Jazda i mapa są zawsze widoczne", "Ride and map are always shown"), Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp))
        EKRANY.forEach { (k, t) -> Wlacznik(t, k in w) { on -> s.ustaw("pages", EKRANY.map { it.first }.filter { if (it == k) on else it in w }.joinToString(",")) } }; Spacer(Modifier.height(20.dp)) }
    wybor?.let { o -> ModalBottomSheet({ wybor = null }, containerColor = B.tlo) { Srodtytul(o.tytul, Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp)); o.opcje.forEach { (k, t) -> Pozycja(t, f = { wybor = null; o.zmien(k) }) { if (k == o.teraz) Ikona(R.drawable.ic_ok, tr("Wybrane", "Selected"), kolor = B.ok) } }; Spacer(Modifier.height(20.dp)) } }
    waga?.let { k -> LiczbaDialog(when (k) { "kg" -> tr("Twoja waga", "Your weight"); "bike" -> tr("Waga roweru", "Bike weight"); else -> tr("Tętno maksymalne", "Maximum heart rate") }, cfg[k]?.toDoubleOrNull()?.toInt(), when (k) { "kg" -> 30..200; "bike" -> 4..60; else -> 120..230 }, if (k == "hrmax") tr("ud./min", "bpm") else "kg", { waga = null }) { s.ustaw(k, "$it") } }
}
/** Układy do edycji, w kolejności zakładek i przesuwania. */
private val UKLADY = listOf("p0", "p1", "p3")
private val EKRANY get() = listOf("climb" to tr("Podjazdy", "Climbs"), "data" to tr("Dane", "Data"), "compass" to tr("Kompas", "Compass"), "laps" to tr("Okrążenia", "Laps"))
private class Lista(val tytul: String, val opcje: List<Pair<String, String>>, val teraz: String, val zmien: (String) -> Unit)
private fun Modifier.selectable2(w: Boolean, f: () -> Unit) = this.then(Modifier.clickable(role = androidx.compose.ui.semantics.Role.Tab, onClick = f)).semantics { this[androidx.compose.ui.semantics.SemanticsProperties.Selected] = w }

@Composable fun Strona(t: String, wroc: () -> Unit, c: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())) { IkonaGuzik(R.drawable.ic_back, tr("Wróć", "Back"), Modifier.padding(start = 8.dp, top = 8.dp), f = wroc); Naglowek(t, Modifier.padding(20.dp, 6.dp, 20.dp, 14.dp)); Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp), content = c); Spacer(Modifier.height(28.dp)) }
@Composable private fun Krok(n: Int, t: String, c: @Composable ColumnScope.() -> Unit) = Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(14.dp)) { Box(Modifier.size(34.dp).clip(CircleShape).background(B.marka), Alignment.Center) { Text("$n", color = Color.Black, fontWeight = FontWeight(800)) }; Column(Modifier.weight(1f).padding(top = 4.dp), Arrangement.spacedBy(10.dp)) { Srodtytul(t); c() } }

@Composable fun KontoStrava(s: Silnik, wroc: () -> Unit) = Strona("Strava", wroc) {
    val on by s.strava.collectAsState(); val auto by s.auto.collectAsState(); val c = LocalContext.current; fun www(u: Uri) = c.startActivity(Intent(Intent.ACTION_VIEW, u))
    if (on) { Text(tr("Konto połączone. Trasy znajdziesz w zakładce Trasy.", "Account connected. Find your routes in the Routes tab."), color = B.cichy); Row(Modifier.fillMaxWidth().clickable { s.autoStrava(!auto) }.heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) { Text(tr("Wysyłaj jazdy automatycznie", "Upload rides automatically"), Modifier.weight(1f), fontSize = 18.sp); Switch(auto, null, colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = B.marka)) }; Drugi(tr("Odłącz konto", "Disconnect account"), Modifier.fillMaxWidth()) { s.odlaczStrava() } }
    else {
        var id by rememberSaveable { mutableStateOf(s.mag.klientId) }; var se by remember { mutableStateOf(s.mag.klientSekret) }
        Text(tr("Strava wymaga własnego klucza. Tworzysz go tylko raz, zajmuje to kilka minut.", "Strava needs your own key. You create it once, and it takes a few minutes."), color = B.cichy)
        Krok(1, tr("Utwórz klucz na Stravie", "Create a key on Strava")) { Text(tr("Nazwa może być dowolna. W polu „Authorization Callback Domain” wpisz:", "Any name works. In “Authorization Callback Domain” enter:")); Drugi("localhost", ikona = R.drawable.ic_copy) { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("localhost", "localhost")) }; Drugi(tr("Otwórz stronę Stravy", "Open Strava"), Modifier.fillMaxWidth()) { www(Uri.parse("https://www.strava.com/settings/api")) } }
        Krok(2, tr("Wklej oba klucze", "Paste both keys")) { OutlinedTextField(id, { id = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), label = { Text("Client ID") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)); OutlinedTextField(se, { se = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Client Secret") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)) }
        Krok(3, tr("Zezwól na dostęp", "Allow access")) { Glowny(tr("Połącz ze Stravą", "Connect Strava"), wl = id.isNotBlank() && se.length >= 20) { www(s.polaczStrava(id, se)) } }
    }
}
@Composable fun Garmin(wroc: () -> Unit) = Strona("Garmin", wroc) {
    val c = LocalContext.current
    Srodtytul(tr("Tętno z zegarka", "Heart rate from your watch")); Text(tr("W ustawieniach tętna na zegarku włącz transmitowanie podczas aktywności i uruchom Rower. Za pierwszym razem otwórz menu licznika, wejdź w Czujniki, wybierz „Szukaj czujników” i wskaż zegarek. Przy kolejnych jazdach licznik połączy się sam.", "In the heart rate settings on your watch, turn on broadcasting during activities, then start a Bike activity. The first time, open the bike computer menu, go to Sensors, choose “Find sensors” and pick your watch. On later rides it connects by itself.")); Drobne(tr("Nie każdy zegarek wysyła tętno przez Bluetooth. Jeśli Twój tego nie robi, użyj pasa piersiowego z Bluetooth.", "Not every watch sends heart rate over Bluetooth. If yours doesn't, use a Bluetooth chest strap."))
    Spacer(Modifier.height(10.dp)); Srodtytul(tr("Jazdy w Garmin Connect", "Rides in Garmin Connect")); Text(tr("Otwórz jazdę, zapisz jej plik FIT i wczytaj go na stronie Garmina. Garmin nie udostępnia osobom prywatnym automatycznego importu.", "Open a ride, save its FIT file and import it on Garmin's site. Garmin doesn't offer automatic import to individuals.")); Drugi(tr("Otwórz import Garmina", "Open Garmin import"), Modifier.fillMaxWidth()) { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://connect.garmin.com/modern/import-data"))) }
}
