package pl.licznik.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import java.util.Locale
import kotlinx.coroutines.launch
import pl.licznik.core.*

val PL get() = if (Jezyk.en) Locale.UK else Locale("pl")
fun km(m: Double) = String.format(PL, if (m < 9995) "%.2f" else "%.1f", m / 1000)
fun czas(t: Long) = if (t >= 3600) String.format(PL, "%d:%02d:%02d", t / 3600, t % 3600 / 60, t % 60) else String.format(PL, "%d:%02d", t / 60, t % 60)

class MainActivity : ComponentActivity() {
    private val s get() = (application as Aplikacja).silnik; private val zakladka = mutableIntStateOf(0)
    override fun onCreate(b: Bundle?) { super.onCreate(b); enableEdgeToEdge(); if (b == null) odbierz(intent) else zakladka.intValue = b.getInt("z"); setContent { Motyw { val j by s.jezyk.collectAsState(); key(j) { Calosc(s, zakladka) } } } }
    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); b.putInt("z", zakladka.intValue) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); odbierz(i) }
    override fun onStart() { super.onStart(); s.start() }
    @Suppress("DEPRECATION") private fun odbierz(i: Intent?) {
        val u = i?.data
        if (BuildConfig.DEBUG) i?.getStringExtra("symulator")?.let { s.symulator(it) }
        when {
            i?.action == Intent.ACTION_VIEW && u?.scheme == "bikemonitor" -> { s.powrot(u); s.otworz.value = "" ; zakladka.intValue = 0 }
            i?.action == Intent.ACTION_VIEW && u?.scheme == "content" -> { s.dodajGpx(u); zakladka.intValue = 0 }
            i?.action == Intent.ACTION_SEND -> { val f = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM); if (f != null) s.dodajGpx(f) else i.getStringExtra(Intent.EXTRA_TEXT)?.let { s.udostepnionyTekst(it) }; zakladka.intValue = 0 }
        }
    }
}

/** Trzy zakładki i jeden poziom szczegółów nad nimi. */
@Composable fun Calosc(s: Silnik, z: MutableIntState) {
    val bar = remember { SnackbarHostState() }; LaunchedEffect(Unit) { s.info.collect { t -> if (t != null) { s.info.value = null; launch { bar.currentSnackbarData?.dismiss(); bar.showSnackbar(t) } } } }
    var szczegol by rememberSaveable { mutableStateOf("") }; val otworz by s.otworz.collectAsState(); LaunchedEffect(otworz) { otworz?.let { szczegol = it; s.otworz.value = null } }
    val stany = rememberSaveableStateHolder(); BackHandler(szczegol.isNotEmpty()) { szczegol = "" }; BackHandler(szczegol.isEmpty() && z.intValue != 0) { z.intValue = 0 }
    val v = LocalView.current; val jasneIkony = B.noc || (szczegol.isEmpty() && z.intValue == 2)
    SideEffect { (v.context as? ComponentActivity)?.window?.let { WindowCompat.getInsetsController(it, v).isAppearanceLightStatusBars = !jasneIkony } }
    Scaffold(containerColor = B.tlo, contentWindowInsets = WindowInsets(0), snackbarHost = { SnackbarHost(bar, if (szczegol.isNotEmpty()) Modifier.navigationBarsPadding().padding(bottom = 76.dp) else Modifier) }, bottomBar = {
        if (szczegol.isEmpty()) Column { HorizontalDivider(color = B.linia); NavigationBar(containerColor = B.tlo, tonalElevation = 0.dp) {
            listOf(Triple(R.drawable.ic_routes, tr("Trasy", "Routes"), 0), Triple(R.drawable.ic_rides, tr("Jazdy", "Rides"), 1), Triple(R.drawable.ic_device, tr("Licznik", "Computer"), 2)).forEach { (i, t, n) ->
                NavigationBarItem(z.intValue == n, { z.intValue = n }, { Ikona(i, null) }, label = { Text(t) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Color.Black, selectedTextColor = B.tusz, indicatorColor = B.marka, unselectedIconColor = B.cichy, unselectedTextColor = B.cichy)) }
        } } }) { p ->
        AnimatedContent(szczegol, Modifier.fillMaxSize().background(B.tlo), transitionSpec = { if (targetState.isNotEmpty()) (slideInHorizontally(tween(260)) { it / 4 } + fadeIn(tween(200))) togetherWith fadeOut(tween(120)) else fadeIn(tween(200)) togetherWith (slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(160))) }, label = "ekran") { d ->
            val wroc = { szczegol = "" }
            when {
                d.isEmpty() -> Box(Modifier.padding(p)) { stany.SaveableStateProvider(z.intValue) { when (z.intValue) { 0 -> Trasy(s) { szczegol = it }; 1 -> Jazdy(s) { szczegol = it }; else -> Licznik(s) { szczegol = it } } } }
                d.startsWith("t:") -> SzczegolyTrasy(s, d.drop(2), wroc)
                d.startsWith("j:") -> SzczegolyJazdy(s, d.drop(2), wroc)
                d == "rysuj" -> RysujTrase(s, wroc)
                d == "uloz" -> UlozTrase(s, wroc)
                d == "stat" -> EkranStatystyk(s, { szczegol = it }, wroc)
                d == "serwis" -> Serwis(s, wroc)
                d == "strava" -> KontoStrava(s, wroc)
                else -> Garmin(wroc)
            }
        }
    }
}
