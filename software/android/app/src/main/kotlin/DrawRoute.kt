package pl.licznik.app

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Paint
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.IOException
import kotlin.math.*
import kotlinx.coroutines.*
import pl.licznik.core.*

/** Rysowana trasa. Mieszka w Silniku, więc obrót telefonu jej nie kasuje. */
class Rysunek {
    var start by mutableStateOf<P?>(null); val etapy = mutableStateListOf<List<P>>(); /** Nawierzchnia odcinków każdego etapu; pojawia się chwilę po nim. */ val nawierzchnie = mutableStateMapOf<List<P>, IntArray>(); var licze by mutableStateOf(false); var zapisuje by mutableStateOf(false)
    val koniec get() = etapy.lastOrNull()?.last() ?: start
    fun linia(): List<P> { val o = ArrayList<P>(); for (e in etapy) for (p in e) if (o.isEmpty() || dist(o.last(), p) > .5) o += p; return o }
    fun naw(): IntArray { val o = ArrayList<Int>(); var ost: P? = null; for (e in etapy) { val n = nawierzchnie[e]; e.forEachIndexed { i, p -> val z = ost; if (z == null) ost = p else if (dist(z, p) > .5) { ost = p; o += n?.getOrNull(i - 1) ?: n?.firstOrNull() ?: 0 } } }; return o.toIntArray() }
    fun cofnij() { if (etapy.isNotEmpty()) etapy.removeAt(etapy.lastIndex) else start = null }
    fun czysc() { etapy.clear(); nawierzchnie.clear(); start = null; licze = false }
}

private val kawalki = object : LruCache<String, Pair<ImageBitmap, List<Place>>>(120_000) { override fun sizeOf(k: String, v: Pair<ImageBitmap, List<Place>>) = v.first.width * v.first.height * 4 / 1024 }

/**
 * Mapa do przesuwania i powiększania. Kawałki dociągają się same, od środka ekranu.
 * [calosc]: na początku pokaż tę trasę w całości. [podklad]: gotowy obrazek tej trasy; dopóki wystarcza, nic więcej się nie pobiera.
 * [widac]: ile pikseli mapy od góry nie zasłania panel. [okno]: wysokość, na której środku leży środek mapy; 0 to cała mapa. [naw]: nawierzchnia każdego odcinka [linia]. [jedzeniePrzy]: pokaż tylko te miejsca z jedzeniem, zamiast wszystkich w okolicy.
 */
@Composable fun MapaRuchoma(s: Silnik, sr: MutableState<Offset>, skala: MutableFloatState, linia: List<P>, start: P?, m: Modifier, laduje: (Boolean) -> Unit, przystanki: List<P> = emptyList(), wybrany: P? = null, calosc: Widok? = null, podklad: ImageBitmap? = null, jedzeniePrzy: StanJedzenia? = null, punkt: P? = null, opis: String? = null, widac: () -> Float = { 0f }, okno: () -> Float = { 0f }, naw: IntArray? = null, stuk: (P, Jedzenie?) -> Unit = { _, _ -> }) {
    val b = B; val ctx = LocalContext.current; var roz by remember { mutableStateOf(IntSize.Zero) }; val nowe = remember { mutableIntStateOf(0) }; val px = if (skala.floatValue > 640f) 1536 else 768; val poziom = poziomMapy(skala.floatValue); val stuk2 by rememberUpdatedState(stuk); val maObrazek by rememberUpdatedState(podklad != null)
    fun srodekY(h: Float) = okno().let { if (it > 0) it / 2 else h / 2 }
    /** Dolny brzeg tego, co widać. */
    fun dolY() = max(widac(), okno()).let { if (it > 0) min(it, roz.height.toFloat()) else roz.height.toFloat() }
    // kawalek mapy to cztery kafelki danego poziomu; [ile] to jego bok w jednostkach z13
    fun widoczne(): List<TileId> { if (roz.width == 0) return emptyList(); val z = poziomMapy(skala.floatValue) - 1; val ile = bokKawalka(z); val hw = roz.width / skala.floatValue / 2; val cy = srodekY(roz.height.toFloat()); val gora = cy / skala.floatValue; val dol = (roz.height - cy) / skala.floatValue; val dolW = (dolY() - cy) / skala.floatValue; val c = sr.value; val o = ArrayList<TileId>(); if (maObrazek && calosc != null && skala.floatValue < 1440 / calosc.bok * 1.4 && calosc.bok.let { e -> val l = e * .01; c.x - hw > calosc.x - l && c.x + hw < calosc.x + e + l && c.y - gora > calosc.y - l && c.y + dolW < calosc.y + e + l }) return o; for (x in floor((c.x - hw) / ile).toInt()..floor((c.x + hw) / ile).toInt()) for (y in floor((c.y - gora) / ile).toInt()..floor((c.y + dol) / ile).toInt()) if (y in 0 until (1 shl z)) o += TileId(x, y, z); return o.sortedBy { hypot((it.x + .5) * ile - c.x, (it.y + .5) * ile - c.y) } }
    fun klucz(t: TileId, p: Int) = "${t.z}/${t.x}/${t.y}/$p/${b.noc}"
    val potrzebne by remember(b.noc) { derivedStateOf { widoczne() } }; var gotowe by remember(b.noc) { mutableStateOf(emptyList<TileId>()) }  // zostaja pod spodem przy zmianie powiekszenia
    LaunchedEffect(potrzebne, px, b.noc) {
        val brak = potrzebne.filter { kawalki[klucz(it, px)] == null }; if (brak.isEmpty()) { gotowe = potrzebne; laduje(false); return@LaunchedEffect }; laduje(true); delay(120)
        try { coroutineScope { for (t in brak) launch {
            val d = (0..3).map { TileId(t.x * 2 + it % 2, t.y * 2 + it / 2, t.z + 1) }.map { async { it to s.podglad.kafelek(it) } }.awaitAll()
            val (o, pl) = withContext(Dispatchers.Default) { val o = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(o); val pl = d.flatMap { (q, v) -> rysuj(c, t.x * bokKawalka(t.z), t.y * bokKawalka(t.z), px / bokKawalka(t.z), q, v, b) }; (o.copy(Bitmap.Config.HARDWARE, false) ?: o).asImageBitmap() to pl }
            kawalki.put(klucz(t, px), o to pl); nowe.intValue++
        } } } catch (e: CancellationException) { throw e } catch (e: IOException) { s.info.value = tr("Nie udało się pobrać części mapy. Sprawdź internet.", "Couldn't download part of the map. Check your connection.") }
        gotowe = potrzebne; laduje(false)
    }
    // Jedzenie jest tylko w najdokladniejszych kafelkach, wiec dociaga sie dopiero po przyblizeniu.
    val jedzenie = remember { mutableStateMapOf<TileId, List<Jedzenie>>() }
    val zJedzeniem by remember { derivedStateOf { if (jedzeniePrzy != null || skala.floatValue < SKALA_JEDZENIA || roz.width == 0) emptyList() else { val hw = roz.width / skala.floatValue / 2; val cy = srodekY(roz.height.toFloat()); val gora = cy / skala.floatValue; val dol = (dolY() - cy) / skala.floatValue; val c = sr.value; val o = ArrayList<TileId>(); for (x in floor((c.x - hw) * 2).toInt()..floor((c.x + hw) * 2).toInt()) for (y in floor((c.y - gora) * 2).toInt()..floor((c.y + dol) * 2).toInt()) o += TileId(x, y, 14); o.sortedBy { hypot((it.x + .5) / 2 - c.x, (it.y + .5) / 2 - c.y) } } } }
    LaunchedEffect(zJedzeniem) { delay(250); try { coroutineScope { for (t in zJedzeniem) if (t !in jedzenie) launch { val j = s.podglad.jedzenie(t); if (jedzenie.size > 400) jedzenie.clear(); jedzenie[t] = j } } } catch (e: CancellationException) { throw e } catch (_: IOException) { } }  // o braku internetu mowi juz mapa
    val dp = androidx.compose.ui.platform.LocalDensity.current.density
    val znaczki by remember { derivedStateOf { val k = skala.floatValue; przerzedz((jedzeniePrzy?.widoczne?.map { it.j } ?: zJedzeniem.sortedWith(compareBy({ it.x }, { it.y })).flatMap { jedzenie[it] ?: emptyList() }.sortedWith(compareBy({ it.nazwa == null }, { it.typ }))).map { it to tileXY(it.p) }, dp * (if (k > 2600) 25 else if (jedzeniePrzy != null) 34 else if (k > 1500) 42 else 58)) { (_, p) -> Offset((p.first * k).toFloat(), (p.second * k).toFloat()) } } }
    // miejsce wybrane z listy albo na profilu bywa poza ekranem lub pod panelem
    fun odslon(p: P) { val (x, y) = tileXY(p); val k = skala.floatValue; val h = widac().let { if (it > 0) min(it, roz.height.toFloat()) else roz.height.toFloat() }; val ax = (x - sr.value.x) * k + roz.width / 2; val cy = srodekY(roz.height.toFloat()); val ay = (y - sr.value.y) * k + cy; if (roz.width > 0 && (ax < roz.width * .05 || ax > roz.width * .95 || ay < h * .08 || ay > h * .92)) sr.value = Offset(x.toFloat(), (y + (cy - h / 2) / k).toFloat()) }
    LaunchedEffect(jedzeniePrzy?.wybrane) { jedzeniePrzy?.wybrane?.let { odslon(it.j.p) } }; LaunchedEffect(punkt) { punkt?.let { odslon(it) } }
    val pisak = pisakNumerow(); val slad = remember(linia) { linia.map { tileXY(it) } }; val odcinki = remember(slad, naw) { odcinkiNawierzchni(slad, naw) }; val q = remember { Path() }; val kroj = remember { androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.gabarito) }
    val pisz = remember(b.noc) { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = kroj; textAlign = Paint.Align.CENTER; strokeJoin = Paint.Join.ROUND } }
    Canvas(m.background(b.grunt).clipToBounds().onSizeChanged { if (roz.width == 0 && calosc != null) { sr.value = Offset((calosc.x + calosc.bok / 2).toFloat(), (calosc.y + calosc.bok / 2).toFloat()); skala.floatValue = (min(it.width.toFloat(), srodekY(it.height.toFloat()) * 2) / calosc.bok).toFloat().coerceIn(14f, 3600f) }; roz = it }.semantics { contentDescription = opis ?: tr("Mapa do rysowania trasy", "Map for drawing a route") }
        .pointerInput(Unit) { detectTapGestures { a -> val k = skala.floatValue; val x = sr.value.x + (a.x - size.width / 2) / k; val y = sr.value.y + (a.y - srodekY(size.height.toFloat())) / k; val j = znaczki.minByOrNull { (_, p) -> hypot(p.first - x, p.second - y) }?.takeIf { (_, p) -> hypot(p.first - x, p.second - y) * k < 22.dp.toPx() }?.first; if (jedzeniePrzy != null) j?.let { q -> jedzeniePrzy.wybrane = jedzeniePrzy.widoczne.find { it.j === q } } else stuk2(j?.p ?: zKafelka(x.toDouble(), y.toDouble()), j) } }
        .pointerInput(Unit) { detectTransformGestures { c, pan, zoom, _ -> val k0 = skala.floatValue; val k = (k0 * zoom).coerceIn(14f, 3600f); val dx = c.x - size.width / 2; val dy = c.y - srodekY(size.height.toFloat()); sr.value = Offset(sr.value.x + dx / k0 - (dx + pan.x) / k, sr.value.y + dy / k0 - (dy + pan.y) / k); skala.floatValue = k } }) {
        nowe.intValue; val k = skala.floatValue; val cy = srodekY(size.height); fun gdzie(x: Double, y: Double) = Offset(((x - sr.value.x) * k + size.width / 2).toFloat(), ((y - sr.value.y) * k + cy).toFloat())
        if (podklad != null && calosc != null) { val a = gdzie(calosc.x, calosc.y); val e = (calosc.bok * k).roundToInt(); drawImage(podklad, dstOffset = IntOffset(a.x.roundToInt(), a.y.roundToInt()), dstSize = IntSize(e, e), filterQuality = FilterQuality.Medium) }
        val miejsca = ArrayList<Place>()
        fun mam(t: TileId) = kawalki[klucz(t, px)] ?: kawalki[klucz(t, if (px == 768) 1536 else 768)]
        for (t in (if (potrzebne.all { mam(it) != null }) emptyList() else gotowe) + potrzebne) { val (o, pl) = mam(t) ?: continue; val ile = bokKawalka(t.z); val a = gdzie(t.x * ile, t.y * ile); val e = gdzie((t.x + 1) * ile, (t.y + 1) * ile); drawImage(o, dstOffset = IntOffset(a.x.roundToInt(), a.y.roundToInt()), dstSize = IntSize(e.x.roundToInt() - a.x.roundToInt(), e.y.roundToInt() - a.y.roundToInt()), filterQuality = FilterQuality.Medium); if (t.z == poziom - 1) miejsca += pl }
        val zajete = ArrayList<android.graphics.RectF>(); val c = drawContext.canvas.nativeCanvas
        for (n in miejsca.distinctBy { it.name }.sortedByDescending { it.ranga }) { pisz.textSize = (if (n.big) 17.sp else 14.sp).toPx(); val a = tileXY(n.p).let { gdzie(it.first, it.second) }; val luz = (if (poziom < 13) 12 else 5).dp.toPx(); val w = pisz.measureText(n.name) / 2 + luz; val r = android.graphics.RectF(a.x - w, a.y - pisz.textSize - luz / 2, a.x + w, a.y + luz); if (r.right < 0 || r.left > size.width || r.bottom < 0 || r.top > size.height || zajete.any { android.graphics.RectF.intersects(it, r) }) continue
            zajete += r; pisz.style = Paint.Style.STROKE; pisz.strokeWidth = 3.dp.toPx(); pisz.color = b.grunt.toArgb(); c.drawText(n.name, a.x, a.y, pisz); pisz.style = Paint.Style.FILL; pisz.color = (if (b.noc) Color(0xFFDDDDDD) else Color(0xFF303030)).toArgb(); c.drawText(n.name, a.x, a.y, pisz) }
        if (slad.size > 1) { q.rewind(); slad.forEachIndexed { i, p -> val a = gdzie(p.first, p.second); if (i == 0) q.moveTo(a.x, a.y) else q.lineTo(a.x, a.y) }; val g = 5.dp.toPx(); drawPath(q, if (b.noc) Color.Black else Color.White, style = Stroke(g * 1.75f, cap = StrokeCap.Round, join = StrokeJoin.Round)); 
            for ((od, do_, n) in scal(odcinki, k, 14.dp.toPx())) { q.rewind(); for (i in od..do_) { val a = gdzie(slad[i].first, slad[i].second); if (i == od) q.moveTo(a.x, a.y) else q.lineTo(a.x, a.y) }; drawPath(q, if (n < 0) b.trasa else kolorNawierzchni(n, b.noc), style = wzorNawierzchni(n, g)) } }
        fun kropka(p: P, kol: Color) { val a = tileXY(p).let { gdzie(it.first, it.second) }; drawCircle(Color.White, 10.dp.toPx(), a); drawCircle(kol, 7.dp.toPx(), a) }
        start?.let { kropka(it, b.trasa) }; if (linia.size > 1) kropka(linia.last(), Color.Black)
        val wyb = jedzeniePrzy?.wybrane?.j; for ((j, p) in znaczki) if (j !== wyb) znaczek(j.typ, gdzie(p.first, p.second), b)
        przystanki.forEachIndexed { i, p -> numer(i + 1, tileXY(p).let { gdzie(it.first, it.second) }, pisak) }
        wyb?.let { znaczek(it.typ, tileXY(it.p).let { p -> gdzie(p.first, p.second) }, b, true) }; punkt?.let { kropka(it, Color.Black) }
        wybrany?.let { p -> val a = tileXY(p).let { gdzie(it.first, it.second) }; drawCircle(Color.White, 15.dp.toPx(), a, style = Stroke(6.dp.toPx())); drawCircle(Color.Black, 15.dp.toPx(), a, style = Stroke(3.dp.toPx())); drawCircle(Color.Black, 3.dp.toPx(), a) }
    }
}
/** Kawałek linii od punktu [od] do [do_] o jednej nawierzchni (-1: jeszcze nieznana); [dl] w jednostkach z13. */
private data class Odcinek(val od: Int, val do_: Int, val naw: Int, val dl: Double)
private fun odcinkiNawierzchni(l: List<Pair<Double, Double>>, naw: IntArray?): List<Odcinek> { if (l.size < 2) return emptyList(); if (naw == null || naw.size != l.size - 1) return listOf(Odcinek(0, l.lastIndex, -1, 1e9)); val o = ArrayList<Odcinek>(); var a = 0; while (a < naw.size) { var e = a; var d = 0.0; while (e < naw.size && naw[e] == naw[a]) { d += hypot(l[e + 1].first - l[e].first, l[e + 1].second - l[e].second); e++ }; o += Odcinek(a, e, naw[a], d); a = e }; return o }
/** Kawałki, których przy tej skali i tak by nie było widać, dołączają do sąsiada. */
private fun scal(l: List<Odcinek>, skala: Float, min: Float): List<Odcinek> { val o = ArrayList<Odcinek>(); for (x in l) { val p = o.lastOrNull(); if (p != null && (x.naw == p.naw || x.dl * skala < min)) o[o.lastIndex] = p.copy(do_ = x.do_, dl = p.dl + x.dl) else if (p != null && p.dl * skala < min) o[o.lastIndex] = Odcinek(p.od, x.do_, x.naw, p.dl + x.dl) else o += x }; return o }
/** Od tego powiększenia widać jedzenie; mniej więcej 5 km na szerokość ekranu. */
const val SKALA_JEDZENIA = 700f
private fun poziomMapy(skala: Float) = (13 + floor(log2(skala / 300f)).toInt()).coerceIn(8, 13)
private fun bokKawalka(z: Int) = 2.0.pow(13 - z)
fun zKafelka(x: Double, y: Double): P { val n = 8192.0; return P(Math.toDegrees(atan(sinh(PI * (1 - 2 * y / n)))), x / n * 360 - 180) }

@Composable fun NazwaTrasy(domyslna: String, zamknij: () -> Unit, zapisz: (String) -> Unit) { var n by remember { mutableStateOf(domyslna) }
    AlertDialog(zamknij, { TextButton({ zamknij(); zapisz(n.trim()) }, enabled = n.isNotBlank()) { Text(tr("Zapisz", "Save")) } }, dismissButton = { TextButton(zamknij) { Text(tr("Anuluj", "Cancel")) } }, title = { Text(tr("Nazwa trasy", "Route name")) }, text = { OutlinedTextField(n, { n = it.take(60) }, singleLine = true) }, containerColor = if (B.noc) B.pole else B.tlo) }

/** Rysowanie trasy: każde stuknięcie dokłada odcinek poprowadzony drogami. */
@Composable fun RysujTrase(s: Silnik, wroc: () -> Unit) {
    val r = s.rysunek; val linia = remember(r.etapy.toList()) { r.linia() }; val dl = remember(linia) { length(linia) }; var mapaLeci by remember { mutableStateOf(false) }; var porzuc by remember { mutableStateOf(false) }; var nazwij by remember { mutableStateOf(false) }
    val sr = remember { val (x, y) = tileXY(r.koniec ?: s.srodekMapy()); mutableStateOf(Offset(x.toFloat(), y.toFloat())) }; val skala = remember { mutableFloatStateOf(900f) }
    fun doMnie() { s.gdzieJestem()?.let { val (x, y) = tileXY(it); sr.value = Offset(x.toFloat(), y.toFloat()); skala.floatValue = 1100f } ?: run { s.info.value = tr("Nie mogę ustalić Twojej pozycji. Włącz lokalizację.", "Can't find your position. Turn on location.") } }
    val lok = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { doMnie() }
    fun wyjdz() { if (r.etapy.isEmpty()) { r.czysc(); wroc() } else porzuc = true }
    BackHandler { wyjdz() }
    var szukam by remember { mutableStateOf(false) }; if (szukam) { Wyszukiwanie(s, zKafelka(sr.value.x.toDouble(), sr.value.y.toDouble()), { szukam = false }) { m -> val (x, y) = tileXY(m.p); sr.value = Offset(x.toFloat(), y.toFloat()); skala.floatValue = 900f; szukam = false }; return }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Box(Modifier.weight(1f)) {
            MapaRuchoma(s, sr, skala, linia, r.start, Modifier.fillMaxSize(), { mapaLeci = it }, naw = remember(r.etapy.toList(), r.nawierzchnie.size) { r.naw() }) { p, _ -> s.dorysuj(p) }
            Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(8.dp)) { Kolko { IkonaGuzik(R.drawable.ic_back, tr("Wróć", "Back")) { wyjdz() } }; SzukajNaMapie(Modifier.weight(1f)) { szukam = true }; Kolko { IkonaGuzik(R.drawable.ic_my_location, tr("Pokaż moją pozycję", "Show my position")) { if (s.gdzieJestem() != null) doMnie() else lok.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) } } }
            if (mapaLeci || r.licze) Row(Modifier.align(Alignment.BottomStart).padding(16.dp).clip(CircleShape).background(B.tlo).padding(14.dp, 9.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Znak(24.dp, B.trasa, true); Text(if (r.licze) tr("Wyznaczam trasę", "Finding a route") else tr("Pobieram mapę", "Downloading map")) }
            Text("© OpenMapTiles © OpenStreetMap", Modifier.align(Alignment.BottomEnd).background(B.tlo.copy(alpha = .75f)).padding(6.dp, 1.dp), fontSize = 12.sp, lineHeight = 16.sp)
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp, 14.dp, 20.dp, 12.dp), Arrangement.spacedBy(12.dp)) {
            if (r.etapy.isEmpty()) { Srodtytul(if (r.start == null) tr("Dotknij miejsca startu", "Tap your starting point") else tr("Teraz dotknij celu", "Now tap your destination")); Text(tr("Poprowadzę trasę drogami. Mapę powiększysz dwoma palcami.", "The route will follow the roads. Zoom the map with two fingers."), color = B.cichy) }
            else Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("${km(dl)} km", fontSize = 32.sp, lineHeight = 34.sp, fontWeight = FontWeight(800)); Drobne(tr("ok. ", "about ") + okCzas(s.tempo().sekund(dl, 0.0)) + tr(" po płaskim", " on the flat")) }; val a = r.start; if (a != null && dist(a, r.koniec!!) > 200) TextButton({ s.dorysuj(a) }, enabled = !r.licze) { Text(tr("Wróć do startu", "Back to start"), color = B.ok) } }
            if (r.start != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Drugi(tr("Cofnij", "Undo"), Modifier.height(58.dp), R.drawable.ic_undo) { if (!r.licze) r.cofnij() }; Glowny(if (r.zapisuje) tr("Sprawdzam przewyższenia", "Checking elevation") else tr("Zapisz trasę", "Save route"), Modifier.weight(1f), r.etapy.isNotEmpty() && !r.licze && !r.zapisuje) { nazwij = true } }
        }
    }
    if (nazwij) NazwaTrasy(tr("Trasa ${km(dl)} km", "${km(dl)} km route"), { nazwij = false }) { s.zapiszRysunek(it) }
    if (porzuc) AlertDialog({ porzuc = false }, { TextButton({ porzuc = false; r.czysc(); wroc() }) { Text(tr("Odrzuć", "Discard"), color = B.blad) } }, dismissButton = { TextButton({ porzuc = false }) { Text(tr("Rysuj dalej", "Keep drawing")) } }, title = { Text(tr("Odrzucić tę trasę?", "Discard this route?")) }, containerColor = if (B.noc) B.pole else B.tlo)
}
