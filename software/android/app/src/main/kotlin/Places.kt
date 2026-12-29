package pl.licznik.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import pl.licznik.core.*

// ---------- wyszukiwarka miejscowości ----------
/** Pole na mapie, które otwiera wyszukiwarkę. */
@Composable fun SzukajNaMapie(m: Modifier, f: () -> Unit) = Row(m.height(48.dp).clip(CircleShape).background(B.tlo).clickable(role = Role.Button, onClick = f).padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Ikona(R.drawable.ic_search, null, Modifier.size(20.dp)); Text(tr("Szukaj miejscowości", "Search for a town"), color = B.cichy, maxLines = 1, overflow = TextOverflow.Ellipsis) }

@Composable fun Wyszukiwanie(s: Silnik, blisko: P, zamknij: () -> Unit, wybierz: (Miejsce) -> Unit) {
    var q by remember { mutableStateOf("") }; var pytanie by remember { mutableStateOf("") }; var proba by remember { mutableIntStateOf(0) }; var trwa by remember { mutableStateOf(false) }; var wynik by remember { mutableStateOf<List<Miejsce>?>(null) }; var blad by remember { mutableStateOf<String?>(null) }
    val pole = remember { FocusRequester() }; val fok = LocalFocusManager.current; BackHandler { zamknij() }; LaunchedEffect(Unit) { pole.requestFocus() }
    LaunchedEffect(proba) { if (pytanie.isBlank()) return@LaunchedEffect; trwa = true; blad = null; wynik = null; try { wynik = s.szukajMiejsca(pytanie, blisko) } catch (e: CancellationException) { throw e } catch (e: Exception) { blad = s.blad(e) } finally { trwa = false } }
    fun szukaj() { if (q.isNotBlank()) { fok.clearFocus(); pytanie = q; proba++ } }
    Column(Modifier.fillMaxSize().background(B.tlo).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp, 8.dp, 16.dp, 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { IkonaGuzik(R.drawable.ic_back, tr("Wróć do mapy", "Back to the map"), f = zamknij)
            OutlinedTextField(q, { q = it.take(80) }, Modifier.weight(1f).focusRequester(pole), placeholder = { Text(tr("Nazwa miejscowości", "Town or village"), color = B.cichy) }, singleLine = true, shape = CircleShape, trailingIcon = { IkonaGuzik(R.drawable.ic_search, tr("Szukaj", "Search"), wl = q.isNotBlank()) { szukaj() } }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search), keyboardActions = KeyboardActions { szukaj() }) }
        when {
            trwa -> Row(Modifier.padding(20.dp, 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Znak(28.dp, B.trasa, true); Text(tr("Szukam…", "Searching…")) }
            blad != null -> Pozycja(blad!!, opis = tr("Dotknij, żeby spróbować ponownie", "Tap to try again"), f = { proba++ })
            wynik?.isEmpty() == true -> Text(tr("Nie znam miejscowości „$pytanie”. Sprawdź pisownię.", "I can't find “$pytanie”. Check the spelling."), Modifier.padding(20.dp, 16.dp))
            wynik == null -> Text(tr("Wpisz nazwę i naciśnij lupę. Możesz dopisać gminę albo powiat, np. Nowa Wieś Ełk.", "Type a name and tap the magnifying glass. Add the county or region if the name is common."), Modifier.padding(20.dp, 16.dp), color = B.cichy)
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) { items(wynik!!) { m -> Pozycja(m.nazwa, opis = m.opis.ifBlank { null }, f = { wybierz(m) }, koniec = {}) }; item { Drobne(tr("Dane: OpenStreetMap (Photon) i Open-Meteo", "Data: OpenStreetMap (Photon) and Open-Meteo"), Modifier.padding(20.dp, 12.dp).navigationBarsPadding()) } }
        }
    }
}

// ---------- jedzenie ----------
fun rodzajJedzenia(r: String) = when (r) { "restaurant" -> tr("restauracja", "restaurant"); "fast_food" -> tr("fast food", "fast food"); "food_court" -> tr("strefa restauracyjna", "food court"); "pub" -> tr("pub", "pub"); "bar" -> tr("bar", "bar"); "biergarten" -> tr("ogródek piwny", "beer garden"); "cafe" -> tr("kawiarnia", "café"); "ice_cream" -> tr("lodziarnia", "ice cream"); "bakery" -> tr("piekarnia", "bakery"); "confectionery" -> tr("cukiernia", "pastry shop"); "supermarket" -> tr("supermarket", "supermarket"); "greengrocer" -> tr("warzywniak", "greengrocer"); "deli" -> tr("delikatesy", "deli"); else -> tr("sklep spożywczy", "grocery shop") }
fun nazwaJedzenia(j: Jedzenie) = j.nazwa ?: rodzajJedzenia(j.rodzaj).replaceFirstChar { it.uppercase() }
private fun grupa(t: Posilek) = when (t) { Posilek.JEDZENIE -> tr("Restauracje i bary", "Restaurants"); Posilek.KAWA -> tr("Kawiarnie i piekarnie", "Cafés and bakeries"); Posilek.SKLEP -> tr("Sklepy", "Shops") }

private val GLIFY = mapOf(  // w polu 24 x 24
    Posilek.JEDZENIE to "M7,4 V9 a2.5,2.5 0 0 0 5,0 V4 M9.5,4 V20 M16.5,20 V4 C14.5,6 14.5,11 16.5,13", Posilek.KAWA to "M5,9 H16 V14 a4,4 0 0 1 -4,4 H9 a4,4 0 0 1 -4,-4 Z M16,10.5 H17.5 a2,2 0 0 1 0,4.5 H16 M8.5,3.5 V6 M12.5,3.5 V6", Posilek.SKLEP to "M5.5,9 H18.5 L17.5,20 H6.5 Z M9,9 V7.5 a3,3 0 0 1 6,0 V9").mapValues { PathParser().parsePathString(it.value).toPath() }
/** Znaczek jedzenia. Wybrany jest większy i zielony. */
fun DrawScope.znaczek(t: Posilek, a: Offset, b: Barwy, wybrany: Boolean = false) {
    val r = (if (wybrany) 15 else 10).dp.toPx(); drawCircle(if (b.noc) Color.White else Color.Black, r + 1.dp.toPx(), a); drawCircle(if (wybrany) b.marka else if (b.noc) Color.Black else Color.White, r, a); val k = r * 1.35f / 24
    withTransform({ translate(a.x - 12 * k, a.y - 12 * k); scale(k, k, Offset.Zero) }) { drawPath(GLIFY.getValue(t), if (wybrany || !b.noc) Color.Black else Color.White, style = Stroke(2.3f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
}
/** Pomija znaczki, które zasłoniłyby inne. [gdzie] daje położenie w pikselach, stałe przy przesuwaniu mapy. */
fun <T> przerzedz(l: List<T>, odstep: Float, gdzie: (T) -> Offset): List<T> {
    val pola = HashMap<Long, Offset>(); fun k(x: Int, y: Int) = x * 1000003L + y
    return l.filter { val a = gdzie(it); val x = floor(a.x / odstep).toInt(); val y = floor(a.y / odstep).toInt(); val wolne = (-1..1).none { i -> (-1..1).any { j -> pola[k(x + i, y + j)]?.let { o -> (o - a).getDistance() < odstep } == true } }; if (wolne) pola[k(x, y)] = a; wolne }
}

/** Jedzenie przy jednej trasie: wspólne dla mapy i listy pod nią. */
class StanJedzenia { var lista by mutableStateOf<List<JedzenieNaTrasie>?>(null); var blad by mutableStateOf(false); var proba by mutableIntStateOf(0); var typ by mutableStateOf(Posilek.JEDZENIE); var wybrane by mutableStateOf<JedzenieNaTrasie?>(null); val widoczne get() = lista?.filter { it.j.typ == typ } ?: emptyList() }
/** [gotowe]: czekaj, aż ktoś inny pobierze te same kafelki, żeby nie ściągać ich dwa razy. */
@Composable fun jedzenieTrasy(s: Silnik, l: List<P>?, gotowe: Boolean = true): StanJedzenia { val st = remember(l) { StanJedzenia() }; LaunchedEffect(l, gotowe, st.proba) { if (l == null || !gotowe || st.lista != null) return@LaunchedEffect; st.blad = false; try { val o = s.podglad.jedzenie(l); st.typ = Posilek.entries.firstOrNull { t -> o.any { it.j.typ == t } } ?: st.typ; st.lista = o } catch (e: CancellationException) { throw e } catch (e: Exception) { st.blad = true } }; return st }

private fun gdzieToJest(x: JedzenieNaTrasie): String { val k = (x.metr / 1000).roundToInt(); val o = (x.obok / 10).roundToInt() * 10
    return (if (k == 0) tr("na początku trasy", "at the start") else tr("na $k. kilometrze", "at km $k")) + ", " + if (o < 40) tr("przy samej trasie", "right on the route") else tr("$o m od trasy", "$o m off the route") }
private fun opisJedzenia(x: JedzenieNaTrasie) = (if (x.j.nazwa != null) rodzajJedzenia(x.j.rodzaj) + ", " else "") + gdzieToJest(x)
/** Karta pod mapą: miejsce wybrane na mapie albo z listy niżej. Ekran wraca do mapy, żeby było widać, gdzie to jest. */
@Composable fun WybraneJedzenie(st: StanJedzenia, przewijanie: ScrollState, panel: StanPanelu, dodaj: ((JedzenieNaTrasie) -> Unit)? = null) { LaunchedEffect(st.wybrane) { if (st.wybrane != null) { launch { przewijanie.animateScrollTo(0) }; if (panel.poziom == Poziom.OPCJE) panel.ustaw(Poziom.ZWYKLE) } }; val x = st.wybrane ?: return
    Column(Modifier.fillMaxWidth().background(B.pole).padding(20.dp, 8.dp, 8.dp, 12.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(nazwaJedzenia(x.j), fontWeight = FontWeight(600), maxLines = 1, overflow = TextOverflow.Ellipsis); Drobne(opisJedzenia(x)) }; IkonaGuzik(R.drawable.ic_close, tr("Odznacz", "Deselect")) { st.wybrane = null } }
        if (dodaj != null) Button({ dodaj(x) }, Modifier.fillMaxWidth().padding(top = 6.dp, end = 12.dp).heightIn(min = 50.dp), shape = CircleShape, colors = ButtonDefaults.buttonColors(B.tlo, B.tusz)) { Text(tr("Zatrzymaj się tu po drodze", "Make this a stop"), fontWeight = FontWeight(600)) } } }
@OptIn(ExperimentalLayoutApi::class) @Composable fun JedzenieNaLiscie(st: StanJedzenia) = Column {
    val l = st.lista; var wszystko by remember(st, st.typ) { mutableStateOf(false) }
    Srodtytul(tr("Jedzenie po drodze", "Food along the way"), Modifier.padding(20.dp, 22.dp, 20.dp, 10.dp))
    when {
        st.blad -> Pozycja(tr("Nie udało się pobrać miejsc z jedzeniem", "Couldn't load places to eat"), opis = tr("Dotknij, żeby spróbować ponownie", "Tap to try again"), f = { st.proba++ })
        l == null -> Box(Modifier.padding(20.dp, 4.dp)) { Znak(28.dp, B.trasa, true) }
        l.isEmpty() -> Text(tr("Przy tej trasie nie ma żadnego baru ani sklepu. Weź jedzenie ze sobą.", "There's nowhere to eat or shop near this route. Take food with you."), Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp))
        else -> {
            FlowRow(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { for (t in Posilek.entries) { val n = l.count { it.j.typ == t }; if (n > 0) Pigulka("${grupa(t)} $n", t == st.typ) { st.typ = t; st.wybrane = null } } }
            Spacer(Modifier.height(6.dp)); val w = st.widoczne
            for (x in if (wszystko) w.take(150) else if (w.size <= 6) w else (w.last().metr / 6 + 1).let { co -> w.groupBy { (it.metr / co).toInt() }.values.map { g -> g.minWith(compareBy({ it.j.nazwa == null }, { it.obok })) } }) { val ten = x === st.wybrane
                Row(Modifier.fillMaxWidth().background(if (ten) B.pole else B.tlo).clickable(role = Role.Button) { st.wybrane = x }.heightIn(min = 60.dp).padding(20.dp, 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(nazwaJedzenia(x.j), fontWeight = FontWeight(600), maxLines = 2, overflow = TextOverflow.Ellipsis); Drobne(opisJedzenia(x)) } } }
            if (w.size > 6) TextButton({ wszystko = !wszystko }, Modifier.padding(horizontal = 8.dp)) { Text(if (wszystko) tr("Pokaż mniej", "Show fewer") else if (w.size > 150) tr("Pokaż pierwsze 150", "Show the first 150") else tr("Pokaż wszystkie (${w.size})", "Show all (${w.size})"), color = B.ok) }
        }
    }
}
