package pl.licznik.app

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import pl.licznik.core.tr

/** Gdzie zatrzymuje się panel pod mapą. */
enum class Poziom { OPCJE, ZWYKLE, MAPA }

/**
 * [mapa]: wysokość odsłoniętej mapy w pikselach. Czytana dopiero przy układaniu, więc przeciąganie niczego nie buduje od nowa.
 * [okno]: zwykła wysokość mapy; na jej środku mapa ustawia swój środek i nie rusza się, gdy panel jedzie.
 */
@Stable class StanPanelu {
    var mapa by mutableFloatStateOf(-1f); internal set
    var okno by mutableFloatStateOf(0f); internal set
    internal var stopnie = floatArrayOf(0f, 0f, 0f); var poziom by mutableStateOf(Poziom.ZWYKLE); private set
    private var ruch: Job? = null
    /** Palec zawsze wygrywa z trwającą animacją, inaczej panel by się wyrywał. */
    internal fun rusz(d: Float): Float { ruch?.cancel(); val n = (mapa + d).coerceIn(stopnie[0], stopnie[2]); val o = n - mapa; mapa = n; return o }
    suspend fun ustaw(p: Poziom, predkosc: Float = 0f): Unit = coroutineScope { ruch?.cancel(); poziom = p; if (mapa < 0) mapa = stopnie[p.ordinal] else { val j = launch { animate(mapa, stopnie[p.ordinal], predkosc, spring(stiffness = Spring.StiffnessMediumLow)) { v, _ -> mapa = v } }; ruch = j; j.join() } }
    /** Powyżej zwykłego położenia panel zostaje tam, gdzie go puszczono, jak przewijana strona. Niżej zatrzymuje się na stopniach. */
    internal suspend fun pusc(v: Float) { if (mapa <= stopnie[1] + 1 && v <= 600) { poziom = if (mapa < stopnie[1] - 1) Poziom.OPCJE else Poziom.ZWYKLE; return }; val i = if (v > 600) stopnie.indexOfFirst { it > mapa + 1 }.let { if (it < 0) 2 else it } else if (v < -600) stopnie.indexOfLast { it < mapa - 1 }.coerceAtLeast(0) else stopnie.indices.minBy { abs(stopnie[it] - mapa) }; ustaw(Poziom.entries[i], v) }
}

private val ZAKLADKA = 22.dp
/**
 * Mapa na całą wysokość, a na niej panel z treścią. Mapa stoi, przesuwa się tylko panel: przeciągnięcie panelu w dół odsłania mapę, w górę robi miejsce treści.
 * [wysokosc]: zwykła wysokość mapy; [zostaje]: ile panelu widać, gdy mapa jest największa.
 */
@Composable fun MapaZPanelem(st: StanPanelu, przewijanie: ScrollState, wysokosc: Dp, zostaje: Dp, m: Modifier, mapa: @Composable BoxScope.() -> Unit, tresc: @Composable ColumnScope.() -> Unit) = BoxWithConstraints(m.clipToBounds()) {
    val g = LocalDensity.current; val calosc = constraints.maxHeight.toFloat(); val sc = rememberCoroutineScope()
    val stopnie = with(g) { val mx = max(calosc - (zostaje + 28.dp).toPx(), calosc * .3f); val zw = wysokosc.toPx().coerceAtMost(calosc * .6f).coerceAtMost(mx); floatArrayOf(96.dp.toPx().coerceAtMost(zw), zw, mx) }
    if (st.mapa < 0) st.stopnie = stopnie; if (stopnie[1] > st.okno) st.okno = stopnie[1]  // klawiatura zmniejsza ekran, ale mapa ma zostac na miejscu
    LaunchedEffect(stopnie[0], stopnie[1], stopnie[2]) { st.stopnie = stopnie; if (st.poziom == Poziom.OPCJE && st.mapa in stopnie[0]..stopnie[1]) return@LaunchedEffect; st.ustaw(st.poziom) }
    fun ile() = if (st.mapa < 0) stopnie[1] else st.mapa
    val laczy = remember(st) { object : NestedScrollConnection {
        fun stopnie1() = st.stopnie[1]
        override fun onPreScroll(available: Offset, source: NestedScrollSource) = if (available.y < 0 && (source == NestedScrollSource.UserInput || st.mapa <= stopnie1())) Offset(0f, st.rusz(available.y)) else Offset.Zero
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = if (available.y > 0) Offset(0f, st.rusz(if (source == NestedScrollSource.UserInput) available.y else available.y.coerceAtMost((stopnie1() - st.mapa).coerceAtLeast(0f)))) else Offset.Zero
        override suspend fun onPreFling(available: Velocity): Velocity { if (st.mapa <= stopnie1() + 1) { st.pusc(0f); return Velocity.Zero }; if (abs(st.mapa - st.stopnie[2]) < 1) { st.ustaw(Poziom.MAPA); return Velocity.Zero }; st.pusc(available.y); return available }
        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity { if (st.mapa <= stopnie1() + 1) st.pusc(0f); return Velocity.Zero }
    } }
    Box(Modifier.fillMaxSize()) { mapa() }
    Column(Modifier.layout { mm, c -> val y = ile().roundToInt(); val p = mm.measure(Constraints.fixed(c.maxWidth, (c.maxHeight - y).coerceAtLeast(0))); layout(c.maxWidth, c.maxHeight) { p.place(0, y) } }.clip(RoundedCornerShape(topStart = ZAKLADKA, topEnd = ZAKLADKA)).background(B.tlo)) {
        val duza = st.poziom == Poziom.MAPA
        Box(Modifier.fillMaxWidth().height(28.dp).draggable(rememberDraggableState { st.rusz(it) }, Orientation.Vertical, onDragStopped = { st.pusc(it) }).clickable(onClickLabel = if (duza) tr("Pokaż opcje", "Show the options") else tr("Powiększ mapę", "Enlarge the map"), role = Role.Button) { sc.launch { st.ustaw(if (duza) Poziom.ZWYKLE else Poziom.MAPA) } }, Alignment.Center) { Box(Modifier.size(40.dp, 5.dp).clip(CircleShape).background(B.linia)) }
        Column(Modifier.weight(1f).nestedScroll(laczy).verticalScroll(przewijanie), content = tresc)
    }
}
/** Podpis i kółko ładowania w dolnych rogach mapy, tuż nad panelem. */
@Composable fun StopkaMapy(panel: StanPanelu, laduje: Boolean, dopisek: String? = null) = Box(Modifier.layout { mm, c -> val h = (max(panel.mapa, panel.stopnie[1]) + ZAKLADKA.toPx()).roundToInt().coerceIn(0, c.maxHeight); val p = mm.measure(Constraints.fixed(c.maxWidth, h)); layout(p.width, p.height) { p.place(0, 0) } }) {
    if (laduje || dopisek != null) Row(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = ZAKLADKA + 24.dp).clip(CircleShape).background(B.tlo).padding(14.dp, 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { if (laduje) Znak(24.dp, B.trasa, true); if (dopisek != null) Drobne(dopisek) }
    androidx.compose.material3.Text("© OpenMapTiles © OpenStreetMap", Modifier.align(Alignment.BottomEnd).padding(bottom = ZAKLADKA).background(B.tlo.copy(alpha = .75f)).padding(6.dp, 1.dp), fontSize = 12.sp, lineHeight = 16.sp, color = B.tusz)
}
