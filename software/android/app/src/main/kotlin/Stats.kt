package pl.licznik.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Date
import kotlinx.coroutines.CancellationException
import pl.licznik.core.*

fun okCzas(s: Double): String { val m = (s / 60).toInt().let { if (it > 60) (it + 2) / 5 * 5 else it.coerceAtLeast(1) }; return if (m < 60) "$m min" else if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60} min" }
private fun calk(d: Double) = String.format(PL, "%,d", (d / 1000).toLong()).replace(' ', ' ')

@Composable fun LiczbaDialog(tytul: String, teraz: Int?, zakres: IntRange, jedn: String, zamknij: () -> Unit, zapisz: (Int) -> Unit) { var v by remember { mutableStateOf(teraz?.toString() ?: "") }; val ok = v.toIntOrNull()?.let { it in zakres } == true
    AlertDialog(zamknij, { TextButton({ zapisz(v.toInt()); zamknij() }, enabled = ok) { Text(tr("Zapisz", "Save")) } }, dismissButton = { TextButton(zamknij) { Text(tr("Anuluj", "Cancel")) } }, title = { Text(tytul) }, containerColor = if (B.noc) B.pole else B.tlo,
        text = { OutlinedTextField(v, { n -> v = n.filter(Char::isDigit).take(5) }, suffix = { Text(jedn) }, isError = v.isNotEmpty() && !ok, supportingText = { Text(tr("Od ${zakres.first} do ${zakres.last} $jedn", "${zakres.first} to ${zakres.last} $jedn")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) }) }

// ---------- nawierzchnia ----------
private val NAW_DZIEN = listOf(Color(0xFFD8D8D8), Dzien.trasa, Color(0xFFC77700), Color(0xFF7B4A1E)); private val NAW_NOC = listOf(Color(0xFF3A3A3A), Noc.trasa, Color(0xFFFFB02E), Color(0xFFD08A55))
fun kolorNawierzchni(i: Int, noc: Boolean) = (if (noc) NAW_NOC else NAW_DZIEN)[i]
/** Asfalt to linia ciągła, szuter kreskowana, grunt kropkowana, więc rozróżni je też ktoś, kto słabo widzi kolory. [g]: grubość linii. */
fun wzorNawierzchni(i: Int, g: Float) = Stroke(g, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = when (i) { 2 -> PathEffect.dashPathEffect(floatArrayOf(g * 1.5f, g * 1.9f)); 3 -> PathEffect.dashPathEffect(floatArrayOf(.01f, g * 1.7f)); else -> null })
private val NAW_KOLOR @Composable get() = if (B.noc) NAW_NOC else NAW_DZIEN
private fun nawNazwa(i: Int) = when (i) { 1 -> tr("asfalt i kostka", "paved"); 2 -> tr("szuter", "gravel"); 3 -> tr("drogi gruntowe i leśne", "dirt and forest tracks"); else -> tr("brak danych", "no data") }
@Composable fun UdzialNawierzchni(i: Int, proc: Int) = Row(verticalAlignment = Alignment.CenterVertically) { val kol = NAW_KOLOR[i]; Canvas(Modifier.size(42.dp, 12.dp)) { val g = 5.dp.toPx(); drawPath(Path().apply { moveTo(g / 2, size.height / 2); lineTo(size.width - g / 2, size.height / 2) }, kol, style = wzorNawierzchni(i, g)) }; Spacer(Modifier.width(12.dp)); Text("$proc%", Modifier.width(52.dp), fontWeight = FontWeight(600)); Text(nawNazwa(i)) }
/** Pas nawierzchni pod profilem, w tej samej skali, z podpisami. */
@Composable fun PasNawierzchni(n: IntArray) { val kol = NAW_KOLOR; Column { Canvas(Modifier.fillMaxWidth().height(14.dp).semantics { contentDescription = tr("Nawierzchnia wzdłuż trasy", "Surface along the route") }) { var a = 0; while (a < n.size) { var e = a + 1; while (e < n.size && n[e] == n[a]) e++; drawRect(kol[n[a]], Offset(size.width * a / n.size, 0f), Size(size.width * (e - a) / n.size + .5f, size.height)); a = e } }
    Column(Modifier.padding(20.dp, 12.dp, 20.dp, 4.dp), Arrangement.spacedBy(4.dp)) { for (i in listOf(1, 2, 3, 0)) { val p = Math.round(n.count { it == i } * 100f / n.size); if (p > 0) UdzialNawierzchni(i, p) } } } }

/** Zajmuje miejsce pasa nawierzchni, dopóki się nie pobierze. */
@Composable fun LadowanieNawierzchni(ile: Float, blad: Boolean, ponow: () -> Unit) = if (blad) Pozycja(tr("Nie udało się pobrać nawierzchni", "Couldn't load the surface"), opis = tr("Dotknij, żeby spróbować ponownie", "Tap to try again"), f = ponow) else Column {
    val x by androidx.compose.animation.core.animateFloatAsState(ile.coerceIn(.04f, 1f), label = "nawierzchnia"); val b = B
    Canvas(Modifier.fillMaxWidth().height(14.dp)) { drawRect(b.linia); drawRect(b.marka, size = Size(size.width * x, size.height)) }
    Row(Modifier.padding(20.dp, 12.dp, 20.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) { Znak(24.dp, B.trasa, true); Spacer(Modifier.width(12.dp)); Text(tr("Sprawdzam nawierzchnię…", "Checking the surface…"), color = B.cichy) }
}

// ---------- pogoda ----------
/** Wybór godziny startu: 0 to teraz, dalej kolejne pełne godziny. */
@Composable fun Godziny(za: Int, f: (Int) -> Unit) { val godz = remember { Calendar.getInstance().apply { set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis / 1000 }
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items((0..47).toList()) { i -> val d = Date((godz + i * 3600L) * 1000); val jutro = SimpleDateFormat("H", PL).format(d) == "0"; Pigulka(if (i == 0) tr("Teraz", "Now") else SimpleDateFormat(if (jutro) "EEE H:mm" else "H:mm", PL).format(d), i == za) { f(i) } } } }
@Composable fun PogodaNaTrasie(s: Silnik, id: String, pkt: List<P>, sekund: Double) {
    var blad by remember { mutableStateOf(false) }; var proba by remember { mutableIntStateOf(0) }; val c = LocalContext.current; val w by produceState<Prognoza?>(null, id, proba) { blad = false; try { value = s.prognozaTrasy(id, pkt) } catch (e: CancellationException) { throw e } catch (e: Exception) { blad = true } }
    var za by remember { mutableIntStateOf(0) }; val godz = remember { Calendar.getInstance().apply { set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis / 1000 }
    Srodtytul(tr("Pogoda na trasie", "Weather on the route"), Modifier.padding(20.dp, 22.dp, 20.dp, 8.dp)); val p = w
    if (blad) { Pozycja(tr("Nie udało się pobrać prognozy", "Couldn't load the forecast"), opis = tr("Dotknij, żeby spróbować ponownie", "Tap to try again"), f = { proba++ }); return }
    if (p == null) { Box(Modifier.padding(20.dp, 8.dp)) { Znak(28.dp, B.trasa, true) }; return }
    Godziny(za) { za = it }
    val x = remember(p, za, sekund) { pogodaTrasy(pkt, p, if (za == 0) System.currentTimeMillis() / 1000 else godz + za * 3600L, sekund) }; fun st(v: Double) = Math.round(v)
    Column(Modifier.padding(20.dp, 14.dp, 20.dp, 0.dp), Arrangement.spacedBy(3.dp)) {
        Text((if (st(x.tMin) == st(x.tMax)) "${st(x.tMin)}°" else tr("${st(x.tMin)} do ${st(x.tMax)}°", "${st(x.tMin)} to ${st(x.tMax)}°")) + ", " + if (x.szansa < 15 && x.deszcz < .1) tr("bez deszczu", "dry") else tr("szansa opadów ${x.szansa}%", "${x.szansa}% chance of rain") + if (x.deszcz >= .1) String.format(PL, ", %.1f mm", x.deszcz) else "", fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight(600))
        val pr = { v: Double -> "${Math.round(v * 100)}%" }; Text(tr("Wiatr ${st(x.wiatr)} km/h: ", "Wind ${st(x.wiatr)} km/h: ") + if (x.wiatr < 5) tr("prawie niewyczuwalny", "barely noticeable") else tr("${pr(x.pod)} trasy pod wiatr, ${pr(x.zWiatrem)} z wiatrem", "headwind for ${pr(x.pod)} of the route, tailwind for ${pr(x.zWiatrem)}"))
        Drobne(tr("Prognoza: Open-Meteo.com, CC BY 4.0", "Weather data by Open-Meteo.com, CC BY 4.0"), Modifier.clickable { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/"))) }.padding(vertical = 8.dp)) }
}

// ---------- statystyki ----------
private val DM get() = DateTimeFormatter.ofPattern("d MMM", PL)
@Composable fun Rok(s: Silnik, st: Statystyki, f: () -> Unit) { val cel by s.cel.collectAsState(); Column(Modifier.fillMaxWidth().clickable(onClick = f).padding(20.dp, 6.dp, 20.dp, 18.dp)) { Row(verticalAlignment = Alignment.Bottom) { Text(calk(st.rok), fontSize = 56.sp, lineHeight = 56.sp, fontWeight = FontWeight(800)); Text(tr(" km w ${LocalDate.now().year}", " km in ${LocalDate.now().year}"), Modifier.padding(bottom = 7.dp), fontSize = 19.sp); Spacer(Modifier.weight(1f)); Ikona(R.drawable.ic_forward, tr("Statystyki", "Statistics"), Modifier.padding(bottom = 10.dp), B.cichy) }
    if (cel > 0) { Pasek2((st.rok / 1000 / cel).toFloat()); Drobne(if (st.rok / 1000 >= cel) tr("Cel ${calk(cel * 1000.0)} km osiągnięty", "Goal of ${calk(cel * 1000.0)} km reached") else tr("Do celu zostało ${calk(cel * 1000.0 - st.rok)} km", "${calk(cel * 1000.0 - st.rok)} km to your goal"), Modifier.padding(top = 6.dp)) } } }
@Composable private fun Pasek2(ile: Float, kolor: Color = B.trasa) = Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(10.dp).clip(CircleShape).background(B.pole)) { Box(Modifier.fillMaxWidth(ile.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(kolor)) }

@Composable private fun Tygodnie(l: List<Tydzien>) { var w by remember { mutableIntStateOf(l.lastIndex) }; val b = B; val mx = l.maxOf { it.dystans }.coerceAtLeast(1000.0); val t = l[w]
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) { Column { Text("${calk(t.dystans)} km", fontSize = 28.sp, lineHeight = 31.sp, fontWeight = FontWeight(800)); Drobne((if (w == l.lastIndex) tr("ten tydzień", "this week") else "${t.od.format(DM)} – ${t.od.plusDays(6).format(DM)}") + tr(", jazdy: ${t.jazd}", ", rides: ${t.jazd}")) }; Drobne(tr("najwięcej ${calk(mx)} km", "most ${calk(mx)} km")) }
    Canvas(Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = l.joinToString { "${it.od.format(DM)}: ${calk(it.dystans)} km" } }.pointerInput(l) { detectTapGestures { w = (it.x / size.width * l.size).toInt().coerceIn(l.indices) } }) {
        val kr = size.width / l.size; val sz = minOf(kr - 2.dp.toPx(), 22.dp.toPx()); val h0 = size.height - 1.dp.toPx(); drawLine(b.linia, Offset(0f, h0), Offset(size.width, h0), 1.dp.toPx())
        l.forEachIndexed { i, x -> val h = ((h0 - 8.dp.toPx()) * x.dystans / mx).toFloat(); val q = 4.dp.toPx(); if (h > 0) drawPath(Path().apply { addRoundRect(RoundRect(Rect(kr * i + (kr - sz) / 2, h0 - maxOf(h, q), kr * i + (kr + sz) / 2, h0), CornerRadius(q), CornerRadius(q), CornerRadius.Zero, CornerRadius.Zero)) }, if (i == w) b.trasa else b.marka) } }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Drobne(l.first().od.format(DM)); Drobne(tr("teraz", "now")) } }

@Composable fun EkranStatystyk(s: Silnik, idz: (String) -> Unit, wroc: () -> Unit) = Strona(tr("Statystyki", "Statistics"), wroc) {
    val j by s.jazdy.collectAsState(); val st = remember(j) { statystyki(s.przejazdy()) }; val cel by s.cel.collectAsState(); var pytaj by remember { mutableStateOf(false) }
    Srodtytul(tr("Ostatnie 12 tygodni", "Last 12 weeks")); Tygodnie(st.tygodnie)
    Spacer(Modifier.height(6.dp)); Srodtytul(tr("Rok ${LocalDate.now().year}", "Year ${LocalDate.now().year}")); Row { Duza(calk(st.rok), "km", Modifier.weight(1f)); Duza("${(st.rokCzas / 3600).toInt()}", tr("godzin", "hours"), Modifier.weight(1f)); Duza(String.format(PL, "%,d", st.rokPodjazd.toLong()), tr("m podjazdów", "m climbed"), Modifier.weight(1f)) }
    if (cel > 0) { Pasek2((st.rok / 1000 / cel).toFloat()); val dni = LocalDate.now().let { it.lengthOfYear() - it.dayOfYear + 1 }; val z = cel - st.rok / 1000; Text(if (z <= 0) tr("Cel $cel km osiągnięty.", "You reached your $cel km goal.") else tr("Do celu $cel km zostało ${z.toInt()} km, czyli ${String.format(PL, "%.1f", z / dni)} km dziennie.", "${z.toInt()} km left of $cel km, or ${String.format(PL, "%.1f", z / dni)} km a day.")) }
    Drugi(if (cel > 0) tr("Zmień cel roczny", "Change yearly goal") else tr("Ustaw cel roczny", "Set a yearly goal"), Modifier.fillMaxWidth()) { pytaj = true }
    Spacer(Modifier.height(6.dp)); Srodtytul(tr("Rekordy", "Records"))
    if (st.najdluzsza == null) Text(tr("Pojawią się po pierwszej jeździe.", "They appear after your first ride."), color = B.cichy)
    @Composable fun R(t: String, v: String, p: Przejazd?) { if (p != null) Row(Modifier.fillMaxWidth().clickable { j.find { it.start == p.start }?.let { idz("j:" + it.plik) } }.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(t, fontSize = 18.sp); Drobne(SimpleDateFormat("d MMMM yyyy", PL).format(Date(p.start * 1000))) }; Text(v, fontSize = 20.sp, fontWeight = FontWeight(800)) } }
    R(tr("Najdłuższa jazda", "Longest ride"), "${km(st.najdluzsza?.dystans ?: 0.0)} km", st.najdluzsza); R(tr("Najwięcej podjazdów", "Most climbing"), "${st.najwyzsza?.podjazd?.toInt()} m", st.najwyzsza); R(tr("Najszybsza, min. 20 km", "Fastest, 20 km or more"), String.format(PL, "%.1f km/h", st.najszybsza?.let { it.dystans / it.czas * 3.6 } ?: 0.0), st.najszybsza)
    if (pytaj) LiczbaDialog(tr("Cel roczny", "Yearly goal"), cel.takeIf { it > 0 }, 100..50000, "km", { pytaj = false }) { s.ustawCel(it) }
}

/** Czas w strefach tętna, granice z tętna maksymalnego. */
@Composable fun Strefy(hr: List<Int>, max: Int) { val z = remember(hr, max) { strefy(hr, max) }; val m = z.max().coerceAtLeast(1); Column(Modifier.padding(20.dp, 10.dp, 20.dp, 8.dp), Arrangement.spacedBy(8.dp)) { Srodtytul(tr("Strefy tętna", "Heart rate zones")); val gr = listOf(0, 60, 70, 80, 90, 100)
    for (i in 4 downTo 0) Row(verticalAlignment = Alignment.CenterVertically) { Text("Z${i + 1}", Modifier.width(36.dp), fontWeight = FontWeight(800)); Drobne(if (i == 0) tr("do ${max * 60 / 100}", "to ${max * 60 / 100}") else if (i == 4) tr("od ${max * 90 / 100}", "from ${max * 90 / 100}") else "${max * gr[i] / 100}–${max * gr[i + 1] / 100}", Modifier.width(74.dp)); Box(Modifier.weight(1f)) { Box(Modifier.fillMaxWidth((z[i].toFloat() / m).coerceAtLeast(.01f)).height(16.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(0.dp, 4.dp, 4.dp, 0.dp)).background(B.marka)) }; Text(czas(z[i].toLong()), Modifier.width(76.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End) } } }

// ---------- serwis ----------
/** Część roweru: co ile km zajrzeć i kiedy zrobiono to ostatnio (sekundy, 0 = nigdy). */
class Czesc(val id: String, val co: Int, val od: Long)
val CZESCI = listOf(Czesc("smar", 200, 0), Czesc("lancuch", 1500, 0), Czesc("klocki", 2000, 0), Czesc("opony", 3000, 0), Czesc("przeglad", 5000, 0))
fun nazwaCzesci(i: String) = when (i) { "smar" -> tr("Smarowanie łańcucha", "Chain lube"); "lancuch" -> tr("Kontrola łańcucha", "Chain check"); "klocki" -> tr("Klocki hamulcowe", "Brake pads"); "opony" -> tr("Opony", "Tyres"); else -> tr("Przegląd roweru", "Full service") }
fun przebieg(c: Czesc, j: List<Jazda>) = j.filter { it.start > c.od }.sumOf { it.dystans } / 1000
@Composable fun Serwis(s: Silnik, wroc: () -> Unit) = Strona(tr("Serwis roweru", "Bike service"), wroc) {
    val cz by s.serwis.collectAsState(); val j by s.jazdy.collectAsState(); var ktora by remember { mutableStateOf<Czesc?>(null) }; var zmien by remember { mutableStateOf<Czesc?>(null) }
    Text(tr("Kilometry zliczam z Twoich jazd. Odstępy są orientacyjne, możesz je zmienić.", "Distance is counted from your rides. The intervals are only a guide, and you can change them."), color = B.cichy)
    for (c in cz) { val k = przebieg(c, j); val po = k >= c.co; Column(Modifier.fillMaxWidth().clickable { ktora = c }.padding(vertical = 10.dp)) { Row { Text(nazwaCzesci(c.id), Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight(600)); Text("${k.toInt()} / ${c.co} km") }; Pasek2((k / c.co).toFloat(), if (po) B.blad else B.trasa); Drobne(if (po) tr("Czas to zrobić", "Due now") else tr("Za ${(c.co - k).toInt()} km", "In ${(c.co - k).toInt()} km"), Modifier.padding(top = 5.dp), if (po) B.blad else B.cichy) } }
    ktora?.let { c -> AlertDialog({ ktora = null }, { TextButton({ s.serwisZrobiony(c); ktora = null }) { Text(tr("Zrobione dzisiaj", "Done today")) } }, dismissButton = { TextButton({ zmien = c; ktora = null }) { Text(tr("Zmień odstęp", "Change interval")) } }, title = { Text(nazwaCzesci(c.id)) }, text = { Text(if (c.od > 0) tr("Ostatnio: ", "Last time: ") + SimpleDateFormat("d MMMM yyyy", PL).format(Date(c.od * 1000)) else tr("Jeszcze tego nie zapisano.", "Not recorded yet.")) }, containerColor = if (B.noc) B.pole else B.tlo) }
    zmien?.let { c -> LiczbaDialog(nazwaCzesci(c.id), c.co, 50..20000, "km", { zmien = null }) { s.serwisOdstep(c, it) } }
}
