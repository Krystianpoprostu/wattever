package pl.licznik.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

class FitRide(val start: Long, val distance: Double, val moving: Double, val ascent: Int, val avgHr: Int, val track: List<P>, val hr: List<Int> = emptyList())

/** Czyta podsumowanie i ślad z pliku FIT (tylko to, czego potrzebuje aplikacja). */
fun readFit(b: ByteArray): FitRide {
    require(b.size > 14 && String(b, 8, 4, Charsets.ISO_8859_1) == ".FIT") { tr("To nie jest plik FIT", "This is not a FIT file") }
    val h = b[0].toInt() and 255; val end = h + ByteBuffer.wrap(b, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
    require(end + 2 <= b.size) { tr("Plik FIT jest niekompletny", "The FIT file is incomplete") }
    class F(val id: Int, val size: Int); class D(val g: Int, val le: Boolean, val f: List<F>)
    val defs = arrayOfNulls<D>(16); var i = h; val trk = ArrayList<P>(); val ht = ArrayList<Int>(); var st = 0L; var dist = 0.0; var mov = 0.0; var asc = 0; var hr = 0
    fun u(k: Int) = b[k].toInt() and 255
    while (i < end) {
        val x = u(i++)
        if (x and 0x40 != 0) {
            val le = b[i + 1].toInt() == 0; val g = if (le) u(i + 2) or (u(i + 3) shl 8) else u(i + 3) or (u(i + 2) shl 8); val n = u(i + 4); i += 5
            val fs = List(n) { F(u(i + 3 * it), u(i + 3 * it + 1)) }; i += 3 * n; var dev = 0
            if (x and 0x20 != 0) { val m = u(i++); repeat(m) { dev += u(i + 1); i += 3 } }
            defs[x and 15] = D(g, le, if (dev > 0) fs + F(-1, dev) else fs); continue
        }
        val d = requireNotNull(defs[if (x and 0x80 != 0) x shr 5 and 3 else x and 15]) { tr("Uszkodzony plik FIT", "Damaged FIT file") }; val v = HashMap<Int, Long>()
        for (f in d.f) { if (f.size <= 4) { var r = 0L; for (k in 0 until f.size) r = r or (u(i + if (d.le) k else f.size - 1 - k).toLong() shl 8 * k); v[f.id] = r }; i += f.size }
        fun deg(k: Int) = v[k]?.takeIf { it != 0x7fffffffL }?.let { it.toInt() * (180 / 2147483648.0) }
        when (d.g) {
            20 -> { v[3]?.toInt()?.let { if (it in 1..254) ht += it }; val la = deg(0); val lo = deg(1); if (la != null && lo != null) trk += P(la, lo, v[78]?.takeIf { it != 0xffffffffL }?.let { it / 5.0 - 500 } ?: Double.NaN) }
            18 -> { st = (v[2] ?: 0) + 631065600; dist = (v[9] ?: 0) / 100.0; mov = (v[8] ?: 0) / 1000.0; asc = (v[22] ?: 0).toInt().let { if (it == 65535) 0 else it }; hr = (v[16] ?: 255).toInt().let { if (it == 255) 0 else it } }
        }
    }
    return FitRide(st, dist, mov, asc, hr, trk, ht)
}
