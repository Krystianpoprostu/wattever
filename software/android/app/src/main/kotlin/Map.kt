package pl.licznik.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.licznik.core.*

/** Kwadratowy wycinek mapy obejmujący trasę, w jednostkach kafelków z13. */
class Widok(l: List<DoubleArray>) {
    private val p = l.map { tileXY(P(it[0], it[1])) }
    val bok = (maxOf(p.maxOf { it.first } - p.minOf { it.first }, p.maxOf { it.second } - p.minOf { it.second }) * 1.22).coerceAtLeast(.35)
    val x = (p.maxOf { it.first } + p.minOf { it.first } - bok) / 2; val y = (p.maxOf { it.second } + p.minOf { it.second } - bok) / 2
    fun gdzie(q: P) = tileXY(q).let { Offset(((it.first - x) / bok).toFloat(), ((it.second - y) / bok).toFloat()) }
    val linia = p.map { Offset(((it.first - x) / bok).toFloat(), ((it.second - y) / bok).toFloat()) }
}

private const val PX = 1440
private fun Color.i() = toArgb()

/** Rysuje jeden kafelek: tereny, woda, drogi. Zwraca nazwy miejscowości do podpisania na końcu. */
fun rysuj(c: android.graphics.Canvas, x0: Double, y0: Double, k: Double, t: TileId, d: OsmData, b: Barwy): List<Place> {
    val km = k / 3.14;
fun sx(v: Double) = ((v - x0) * k).toFloat()
fun sy(v: Double) = ((v - y0) * k).toFloat()
    fun droga(p: List<P>, zamknij: Boolean = false) = android.graphics.Path().apply { p.forEachIndexed { i, q -> val (a, e) = tileXY(q); if (i == 0) moveTo(sx(a), sy(e)) else lineTo(sx(a), sy(e)) }; if (zamknij) close() }
    val ile = if (t.z > 13) 1.0 / (1 shl (t.z - 13)) else (1 shl (13 - t.z)).toDouble()
    c.save(); c.clipRect(RectF(sx(t.x * ile), sy(t.y * ile), sx((t.x + 1) * ile), sy((t.y + 1) * ile)))
    val f = Paint(Paint.ANTI_ALIAS_FLAG); val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    f.color = b.grunt.i(); c.drawPaint(f)
    for (woda in listOf(false, true)) { f.color = (if (woda) b.woda else b.drzewa).i(); d.areas.filter { it.water == woda }.forEach { c.drawPath(droga(it.ring, true), f) } }
    val gr = d.ways.groupBy({ it.kind * 4 + it.surf }, { it }).mapValues { (_, v) -> v.map { droga(it.pts) } }; val z = (km / 95).toFloat().coerceIn(.45f, 2.2f)
    fun linie(kind: Int, g: Float, kol: Color, e: DashPathEffect? = null, naw: IntRange = 0..3) { s.strokeWidth = g; s.color = kol.i(); s.pathEffect = e; for (n in naw) gr[kind * 4 + n]?.forEach { c.drawPath(it, s) } }
    linie(5, 2.5f * z, b.woda); linie(6, 9f * z, b.woda)
    // Szerokosc rosnie wolniej niz mapa, inaczej w miescie ulice zlewaja sie w biala plame. [km] to piksele na kilometr.
    val g = Math.pow(km / 245, .75).toFloat(); val male = 5.5f * g; val srednie = (9f * g).coerceAtLeast(1.6f); val duze = (12f * g).coerceAtLeast(2.4f)
    // sciezka rowerowa i chodnik: cienka szara kreska; gruntowa: kreskowana; szutrowa: ciagla, piaskowa
    if (km > 90) { linie(3, 2.6f * g, b.obrys, naw = 0..1); linie(3, 3f * g, b.sciezka, DashPathEffect(floatArrayOf(9f * g, 7f * g), 0f), 3..3); linie(3, 4.6f * g, b.sciezka, naw = 2..2); linie(3, 3f * g, b.szuter, naw = 2..2) }
    linie(4, 3.5f * g.coerceAtLeast(.3f), b.obrys)
    val obrys = km > 130  // dalej male ulice to jedna cienka kreska
    if (obrys) linie(2, male + 2f, b.obrys) else if (km > 50) linie(2, male.coerceAtLeast(1.3f), if (b.noc) Color(0xFF454545) else Color(0xFFD2D2CD)).also { linie(2, male.coerceAtLeast(1.3f), b.szuter, naw = 2..3) }
    linie(1, srednie + 2f, b.obrys); linie(0, duze + 2f, b.obrys)
    if (obrys) { linie(2, male, b.droga); linie(2, male, b.szuter, naw = 2..3) }; linie(1, srednie, b.droga); linie(0, duze, b.glowna)
    c.restore(); return d.places
}
private fun podpisy(c: android.graphics.Canvas, w: Widok, m: List<Place>, b: Barwy, kroj: android.graphics.Typeface?) {
    val zajete = ArrayList<RectF>(); val linia = w.linia.map { Offset(it.x * PX, it.y * PX) }; val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = kroj; textAlign = Paint.Align.CENTER; strokeJoin = Paint.Join.ROUND }
    for (q in m.distinctBy { it.name }.sortedByDescending { it.ranga }) {
        p.textSize = if (q.big) 44f else 35f; val o = w.gdzie(q.p) * PX.toFloat(); val s = p.measureText(q.name) / 2 + 14; val r = RectF(o.x - s, o.y - 42, o.x + s, o.y + 16)
        if (r.left < 12 || r.right > PX - 12 || r.top < 130 || r.bottom > PX - 40 || zajete.any { RectF.intersects(it, r) } || linia.any { r.contains(it.x, it.y) } || zajete.size > 13) continue
        zajete += r; p.style = Paint.Style.STROKE; p.strokeWidth = 9f; p.color = b.grunt.i(); c.drawText(q.name, o.x, o.y, p); p.style = Paint.Style.FILL; p.color = (if (b.noc) Color(0xFFDDDDDD) else Color(0xFF303030)).i(); c.drawText(q.name, o.x, o.y, p)
    }
}

private val pamiec = object : LruCache<String, ImageBitmap>(40_000) { override fun sizeOf(k: String, v: ImageBitmap) = v.width * v.height * 4 / 1024 }
/** Zmień, gdy mapa ma wyglądać inaczej, żeby zapisane obrazki narysowały się od nowa. */
const val WYGLAD = "3"
private fun plik(s: Silnik, id: String, noc: Boolean) = File(s.mag.obrazy, "$id-${if (noc) "n" else "d"}$WYGLAD.png")

private val kolejka = kotlinx.coroutines.sync.Mutex()
/** Mapa na listę, pomniejszona. Jeśli jeszcze jej nie ma, rysuje się w tle, po jednej; rzędy tylko przewinięte nic nie pobierają. */
@Composable fun miniatura(s: Silnik, id: String, w: Widok, zmniejsz: Int): ImageBitmap? { val b = B; val k = "$id-${b.noc}-$zmniejsz"; val ctx = androidx.compose.ui.platform.LocalContext.current
    return produceState(pamiec[k], k) { if (value != null) return@produceState; val f = plik(s, id, b.noc); suspend fun zDysku() = withContext(Dispatchers.IO) { obraz(f, zmniejsz) }
        value = (zDysku() ?: try { kotlinx.coroutines.delay(300); kolejka.lock(); try { if (!f.exists()) maluj(s, w, b, ctx, Bitmap.createBitmap(PX, PX, Bitmap.Config.ARGB_8888), f) {} } finally { kolejka.unlock() }; zDysku() } catch (_: IOException) { null })?.also { pamiec.put(k, it) } }.value }
/** Pobiera kafelki, rysuje mapę na [o] i zapisuje ją do [f]. */
private suspend fun maluj(s: Silnik, w: Widok, b: Barwy, ctx: android.content.Context, o: Bitmap, f: File, krok: () -> Unit) {
    o.eraseColor(b.grunt.toArgb()); val c = android.graphics.Canvas(o); val m = ArrayList<Place>()
    coroutineScope { for (t in kafelkiPodgladu(w.x, w.y, w.bok)) launch { val d = s.podglad.kafelek(t); m += withContext(Dispatchers.Default) { synchronized(o) { rysuj(c, w.x, w.y, PX / w.bok, t, d, b) } }; krok() } }
    withContext(Dispatchers.Default) { podpisy(c, w, m, b, androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.gabarito)) }; krok()
    withContext(Dispatchers.IO) { val n = File(f.path + System.nanoTime() + ".tmp"); n.outputStream().use { o.compress(Bitmap.CompressFormat.PNG, 90, it) }; n.renameTo(f) }
}
/** Bitmapa od razu w pamięci grafiki, więc lista nie kopiuje jej w trakcie przewijania. */
private fun obraz(f: File, zmniejsz: Int): ImageBitmap? = if (!f.exists()) null else BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = zmniejsz; inPreferredConfig = Bitmap.Config.HARDWARE })?.asImageBitmap()
fun zapomnijObraz(id: String) { pamiec.snapshot().keys.filter { it.startsWith("$id-") }.forEach { pamiec.remove(it) } }

private fun numerki() = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = android.graphics.Color.WHITE; typeface = android.graphics.Typeface.DEFAULT_BOLD }
@Composable fun pisakNumerow() = remember { numerki() }
/** Przystanek: czarne kółko z numerem. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.numer(n: Int, a: Offset, p: Paint) { drawCircle(Color.White, 14.dp.toPx(), a); drawCircle(Color.Black, 12.dp.toPx(), a); p.textSize = 15.dp.toPx(); drawContext.canvas.nativeCanvas.drawText("$n", a.x, a.y + p.textSize * .36f, p) }

enum class StanMapy { LADUJE, GOTOWA, BLAD }
/** Mapa pod trasą. Pojawia się kawałkami, w miarę pobierania. */
@Composable fun mapaTrasy(s: Silnik, id: String, w: Widok?, proba: Int): Pair<ImageBitmap?, StanMapy> {
    val b = B; val ctx = androidx.compose.ui.platform.LocalContext.current; var st by remember(id, proba) { mutableStateOf(StanMapy.LADUJE) }; var nr by remember(id) { mutableIntStateOf(0) }
    val bmp = remember(id, b.noc) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(id, w == null, proba, b.noc) {
        if (w == null) return@LaunchedEffect; val f = plik(s, id, b.noc)
        if (f.exists()) { withContext(Dispatchers.IO) { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.HARDWARE }) }?.let { bmp.value = it; st = StanMapy.GOTOWA; return@LaunchedEffect } }
        val o = Bitmap.createBitmap(PX, PX, Bitmap.Config.ARGB_8888); bmp.value = o
        try {
            maluj(s, w, b, ctx, o, f) { nr++ }; zapomnijObraz(id); st = StanMapy.GOTOWA
        } catch (e: IOException) { st = StanMapy.BLAD }
    }
    val obraz = bmp.value?.let { v -> remember(v, nr) { v.asImageBitmap() } }
    return obraz to st
}

/** Nieruchoma mapa z trasą, na listy. Mapa z linią jest gotową teksturą: przewijanie tylko ją przesuwa. */
@Composable fun MapaZTrasa(w: Widok, obraz: ImageBitmap?, m: Modifier = Modifier, opis: String, grubosc: Float = 5f, konce: Boolean = true) {
    val b = B; val slad = remember { Path() }
    Canvas(m.background(b.grunt).clipToBounds().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).semantics { contentDescription = opis }) {
        val s = size.width; fun q(p: Offset) = p * s
        if (obraz != null) drawImage(obraz, dstSize = IntSize(ceil(s).toInt(), ceil(s).toInt()), filterQuality = FilterQuality.Medium)
        slad.rewind(); w.linia.forEachIndexed { i, p -> val a = q(p); if (i == 0) slad.moveTo(a.x, a.y) else slad.lineTo(a.x, a.y) }
        val gr = grubosc.dp.toPx(); drawPath(slad, if (b.noc) Color.Black else Color.White, style = Stroke(gr * 1.75f, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawPath(slad, b.trasa, style = Stroke(gr, cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (konce) { val a = q(w.linia.last()); drawCircle(Color.White, gr * 1.7f, a); drawCircle(Color.Black, gr * 1.15f, a); val e = q(w.linia.first()); drawCircle(Color.White, gr * 1.7f, e); drawCircle(b.trasa, gr * 1.15f, e) }
    }
}

/** Wysokości co stały krok, wygładzone, razem z nachyleniem i miejscem na mapie. */
class Profil(p: List<P>, n: Int = 220) {
    val dl = length(p); val wys = FloatArray(n); val pkt = ArrayList<P>(n); val nach = FloatArray(n)
    init {
        var i = 1; var d = 0.0; val raw = FloatArray(n)
        for (k in 0 until n) { val x = dl * k / (n - 1); while (i < p.size - 1 && d + dist(p[i - 1], p[i]) < x) { d += dist(p[i - 1], p[i]); i++ }; val l = dist(p[i - 1], p[i]); val u = if (l > 0) ((x - d) / l).coerceIn(0.0, 1.0) else 0.0
            val a = p[i - 1]; val b = p[i]; pkt += P(a.lat + (b.lat - a.lat) * u, a.lon + (b.lon - a.lon) * u); raw[k] = (a.ele + (b.ele - a.ele) * u).toFloat() }
        for (k in 0 until n) wys[k] = (maxOf(0, k - 1)..minOf(n - 1, k + 1)).map { raw[it] }.average().toFloat()
        val r = maxOf(1, ceil(150 / (dl / (n - 1))).toInt()); for (k in 0 until n) { val a = maxOf(0, k - r); val b = minOf(n - 1, k + r); nach[k] = ((wys[b] - wys[a]) / (dl * (b - a) / (n - 1)) * 100).toFloat() }
    }
    val sa = wys.none { it.isNaN() } && dl > 200; val najw = nach.maxOrNull() ?: 0f
}
private fun stromo(n: Float, b: Barwy) = when { n < 3 -> if (b.noc) Color(0xFF1F3D2B) else Color(0xFFCDF3D9); n < 6 -> b.marka; else -> if (b.noc) Color(0xFFC9FFDD) else b.trasa }

/** Profil wysokości; przeciągnięcie palcem pokazuje to miejsce na mapie. */
@Composable fun ProfilTrasy(p: Profil, gdzie: Int?, m: Modifier = Modifier, f: (Int?) -> Unit) {
    val b = B; val lo = remember(p) { p.wys.min() }; val hi = remember(p) { p.wys.max() }
    Canvas(m.fillMaxWidth().height(164.dp).semantics { contentDescription = tr("Profil wysokości od ${lo.toInt()} do ${hi.toInt()} m", "Elevation profile from ${lo.toInt()} to ${hi.toInt()} m") }
        .pointerInput(p) { detectTapGestures { f((it.x / size.width * (p.wys.size - 1)).toInt().coerceIn(p.wys.indices)) }
}

        .pointerInput(p) { detectHorizontalDragGestures { c, _ -> c.consume(); f((c.position.x / size.width * (p.wys.size - 1)).toInt().coerceIn(p.wys.indices)) } }) {
        val n = p.wys.size; val sk = maxOf(hi - lo, 40f);
fun y(i: Int) = size.height - 6.dp.toPx() - (p.wys[i] - lo) / sk * (size.height - 16.dp.toPx())
fun x(i: Int) = size.width * i / (n - 1)
        val pola = LinkedHashMap<Color, Path>(); var a = 0
        while (a < n - 1) { val c = stromo(p.nach[a], b); var e = a + 1; while (e < n - 1 && stromo(p.nach[e], b) == c) e++  // jeden ksztalt na odcinek tej samej stromizny
            pola.getOrPut(c) { Path() }.apply { moveTo(x(a), size.height); for (i in a..e) lineTo(x(i), y(i)); if (e < n - 1) lineTo(x(e) + .7f, y(e)); lineTo(x(e) + (if (e < n - 1) .7f else 0f), size.height); close() }; a = e }
        for ((c, q) in pola) drawPath(q, c)
        val g = Path(); for (i in 0 until n) if (i == 0) g.moveTo(x(0), y(0)) else g.lineTo(x(i), y(i)); drawPath(g, b.tusz, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
        gdzie?.let { drawLine(b.tusz, Offset(x(it), 0f), Offset(x(it), size.height), 1.5.dp.toPx()); drawCircle(b.tlo, 7.dp.toPx(), Offset(x(it), y(it))); drawCircle(b.tusz, 5.dp.toPx(), Offset(x(it), y(it))) }
    }
}
