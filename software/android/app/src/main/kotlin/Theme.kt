package pl.licznik.app

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Zieleń w trzech tonach: świeża na działania, ciemna na trasę i stromizny, najciemniejsza jako tło urządzenia.
 * Reszta jest biała albo czarna, żeby kolor niosła mapa.
 */
class Barwy(
    val noc: Boolean, val tlo: Color, val tusz: Color, val cichy: Color, val linia: Color, val pole: Color,
    val marka: Color, val trasa: Color, val las: Color, val blad: Color, val ok: Color,
    val grunt: Color, val drzewa: Color, val woda: Color, val droga: Color, val glowna: Color, val obrys: Color, val sciezka: Color, val szuter: Color,
)
val Dzien = Barwy(false, Color.White, Color.Black, Color(0xFF5A5A5A), Color(0xFFE2E2E2), Color(0xFFF0F0F0), Color(0xFF55D681), Color(0xFF00663A), Color(0xFF10402F), Color(0xFFB3261E), Color(0xFF12713F),
    Color(0xFFF3F3F1), Color(0xFFC9E2B3), Color(0xFF9FD0EE), Color.White, Color(0xFFFFDE82), Color(0xFFBDBDB8), Color(0xFFA9805A), Color(0xFFE2BC7C))
val Noc = Barwy(true, Color.Black, Color.White, Color(0xFFAAAAAA), Color(0xFF2C2C2C), Color(0xFF1F1F1F), Color(0xFF55D681), Color(0xFF63F09A), Color(0xFF0C3225), Color(0xFFFFB4AB), Color(0xFF67D397),
    Color(0xFF191919), Color(0xFF1B3A24), Color(0xFF17415C), Color(0xFF5A5A5A), Color(0xFF8D7738), Color(0xFF000000), Color(0xFF7D6348), Color(0xFF95733D))
val LocalBarwy = staticCompositionLocalOf { Dzien }
val B @Composable @ReadOnlyComposable get() = LocalBarwy.current

@OptIn(ExperimentalTextApi::class) private fun gab(w: Int) = Font(R.font.gabarito, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
val Gabarito = FontFamily(gab(400), gab(500), gab(600), gab(800))
/** Krój z ekranu licznika, używany tylko na jego rysunku. */
val Barlow = FontFamily(Font(R.font.barlow_semibold, FontWeight.Normal), Font(R.font.barlow_bold, FontWeight.Bold))

@Composable fun Motyw(c: @Composable () -> Unit) {
    val b = if (isSystemInDarkTheme()) Noc else Dzien; val t = TextStyle(fontFamily = Gabarito, fontSize = 17.sp, lineHeight = 23.sp)
    val k = if (b.noc) darkColorScheme() else lightColorScheme()
    MaterialTheme(k.copy(primary = b.tusz, onPrimary = b.tlo, background = b.tlo, onBackground = b.tusz, surface = b.tlo, onSurface = b.tusz, onSurfaceVariant = b.cichy, surfaceVariant = b.pole, secondaryContainer = b.marka, onSecondaryContainer = Color.Black, outline = b.cichy, outlineVariant = b.linia,
        surfaceContainer = b.tlo, surfaceContainerLow = if (b.noc) Color(0xFF161616) else b.tlo, surfaceContainerHigh = if (b.noc) b.pole else b.tlo, surfaceContainerHighest = b.pole, error = b.blad),
        typography = Typography(bodyLarge = t, bodyMedium = t, bodySmall = t.copy(fontSize = 15.sp), labelLarge = t.copy(fontWeight = FontWeight(600)), labelMedium = t.copy(fontSize = 14.sp, fontWeight = FontWeight(500)), titleLarge = t, headlineSmall = t.copy(fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight(800)))) {
        CompositionLocalProvider(LocalBarwy provides b, LocalTextStyle provides t, LocalContentColor provides b.tusz, content = c)
    }
}

@Composable fun Naglowek(t: String, m: Modifier = Modifier, kolor: Color = Color.Unspecified) = Text(t, m, kolor, fontSize = 36.sp, lineHeight = 38.sp, fontWeight = FontWeight(800))
@Composable fun Srodtytul(t: String, m: Modifier = Modifier) = Text(t, m, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight(800))
@Composable fun Drobne(t: String, m: Modifier = Modifier, kolor: Color = B.cichy) = Text(t, m, kolor, fontSize = 15.sp, lineHeight = 20.sp)
@Composable fun Ikona(@DrawableRes i: Int, opis: String?, m: Modifier = Modifier, kolor: Color = LocalContentColor.current) = Icon(painterResource(i), opis, m.size(24.dp), kolor)
@Composable fun IkonaGuzik(@DrawableRes i: Int, opis: String, m: Modifier = Modifier, wl: Boolean = true, f: () -> Unit) = IconButton(f, m.size(48.dp), wl) { Ikona(i, opis) }

/** Główne działanie na ekranie: świeża zieleń, jedno na widok. */
@Composable fun Glowny(t: String, m: Modifier = Modifier, wl: Boolean = true, f: () -> Unit) = Button(f, m.fillMaxWidth().heightIn(min = 58.dp), wl, CircleShape, ButtonDefaults.buttonColors(B.marka, Color.Black, B.pole, B.cichy)) { Text(t, fontSize = 19.sp, fontWeight = FontWeight(600)) }
@Composable fun Drugi(t: String, m: Modifier = Modifier, @DrawableRes ikona: Int? = null, f: () -> Unit) = Button(f, m.heightIn(min = 50.dp), shape = CircleShape, colors = ButtonDefaults.buttonColors(B.pole, B.tusz)) { if (ikona != null) { Ikona(ikona, null, Modifier.padding(end = 0.dp)); Spacer(Modifier.width(8.dp)) }; Text(t, fontWeight = FontWeight(600)) }

/** Przycisk, który w trakcie pracy sam jest paskiem postępu. */
@Composable fun Pasek(ile: Float, t: String, m: Modifier = Modifier) { val a by animateFloatAsState(ile, label = "postep"); val c = B.marka; Box(m.fillMaxWidth().heightIn(min = 58.dp).clip(CircleShape).background(B.pole).drawBehind { drawRect(c, size = Size(size.width * a, size.height)) }, Alignment.Center) { Text("$t ${(a * 100).toInt()}%", fontSize = 19.sp, fontWeight = FontWeight(600), color = if (B.noc && a < .5f) Color.White else Color.Black) } }

@Composable fun Pozycja(t: String, m: Modifier = Modifier, opis: String? = null, f: (() -> Unit)? = null, koniec: @Composable () -> Unit = { if (f != null) Ikona(R.drawable.ic_forward, null, kolor = B.cichy) }) =
    Row(m.fillMaxWidth().then(if (f != null) Modifier.clickable(role = Role.Button, onClick = f) else Modifier).heightIn(min = 60.dp).padding(20.dp, 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(t, fontSize = 18.sp); if (opis != null) Drobne(opis) }; koniec() }
@Composable fun Wlacznik(t: String, w: Boolean, opis: String? = null, f: (Boolean) -> Unit) = Pozycja(t, opis = opis, f = { f(!w) }) { Switch(w, null, colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = B.marka, uncheckedThumbColor = B.cichy, uncheckedTrackColor = B.pole, uncheckedBorderColor = B.cichy)) }

const val SERPENTYNA = "M0,42 H39 a8,8 0 0 0 0,-16 H13 a7,7 0 0 1 0,-14 H31 a6,6 0 0 0 0,-12 H22"
/** Znak aplikacji. Gdy [ruch], droga rysuje się od nowa: znaczy to „pracuję”. */
@Composable fun Znak(szer: Dp, kolor: Color, ruch: Boolean = false, grubosc: Float = 7f) {
    val sciezka = remember { PathParser().parsePathString(SERPENTYNA).toPath() }; val dl = remember { PathMeasure().apply { setPath(sciezka, false) } }
    val u = if (ruch) rememberInfiniteTransition(label = "znak").animateFloat(0f, 2f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "znak").value else 1f
    Canvas(Modifier.size(szer, szer * .92f)) { val k = size.width / 54f; val q = Path(); dl.getSegment(dl.length * (u - 1).coerceAtLeast(0f), dl.length * u.coerceAtMost(1f), q, true)
        scale(k, Offset.Zero) { translate2(4f, 4f) { drawPath(q, kolor, style = Stroke(grubosc, cap = StrokeCap.Round, join = StrokeJoin.Round)) } } }
}
private inline fun androidx.compose.ui.graphics.drawscope.DrawScope.translate2(x: Float, y: Float, f: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) { drawContext.transform.translate(x, y); f(); drawContext.transform.translate(-x, -y) }
