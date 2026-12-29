package pl.licznik.core

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Połączenie z licznikiem: ramka w jedną stronę = jedna ramka po drugiej. */
interface Link { val maxPayload: Int; val incoming: Channel<ByteArray>; suspend fun send(b: ByteArray); fun close() }

data class Status(val state: Int, val battery: Int, val sats: Int, val fix: Boolean, val speed: Double, val dist: Long, val moving: Long, val ascent: Int, val hr: Int, val cad: Int, val route: String)
class RemoteFile(val name: String, val size: Long)
class DeviceError(val code: Int) : IOException(when (code) { 2 -> tr("Licznik nie ma tego pliku", "The bike computer doesn't have this file"); 3 -> tr("Karta SD licznika nie działa", "The bike computer's SD card is not working"); 5 -> tr("Plik uszkodził się podczas przesyłania", "The file was damaged during transfer"); else -> tr("Licznik odrzucił polecenie ($code)", "The bike computer rejected the command ($code)") })

class DeviceClient(private val link: Link, scope: CoroutineScope) {
    val status = MutableStateFlow<Status?>(null); var version = ""; private set
    private val answers = Channel<ByteArray>(Channel.UNLIMITED); private val m = Mutex()
    private val job = scope.launch {
        try { for (f in link.incoming) { if (f.isEmpty()) continue; if (f[0] == 0x90.toByte()) parse(f)?.let { status.value = it } else answers.send(f) } }
        finally { answers.close(IOException(tr("Licznik się rozłączył", "Bike computer disconnected"))) }
    }
    fun close() { job.cancel(); link.close() }
    private fun buf(n: Int) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
    private fun ByteArray.le() = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)
    private fun parse(f: ByteArray): Status? { if (f.size < 19) return null; val b = f.le(); 
        fun u(i: Int): Int { return f[i].toInt() and 255 }
        return Status(u(1), u(2), u(3), u(4) == 1, (b.getShort(5).toInt() and 0xffff) / 100.0, b.getInt(7).toLong(), b.getInt(11).toLong(), b.getShort(15).toInt() and 0xffff, u(17), u(18), String(f, 19, f.size - 19).trimEnd('\u0000')) }
    private suspend fun next(t: Long = 8000): ByteArray { val f = withTimeoutOrNull(t) { answers.receive() } ?: throw IOException(tr("Licznik nie odpowiada", "The bike computer is not responding")); if (f[0] == 0x8F.toByte()) throw DeviceError(f[2].toInt()); return f }
    private suspend fun <T> cmd(fn: suspend () -> T): T = m.withLock { while (answers.tryReceive().isSuccess) Unit; fn() }
    private suspend fun expect(op: Int): ByteArray { while (true) { val f = next(); if (f[0] == op.toByte()) return f } }

    suspend fun hello(utc: Long, tzMin: Int, pos: P?) = cmd {
        link.send(buf(16).put(1).put(1).putInt(utc.toInt()).putShort(tzMin.toShort()).putInt(pos?.let { (it.lat * 1e7).toInt() } ?: 0x7fffffff).putInt(pos?.let { (it.lon * 1e7).toInt() } ?: 0x7fffffff).array())
        val f = expect(0x81); version = String(f, 3, f.size - 3); f[2].toInt() == 1
    }
    suspend fun list(dir: String): List<RemoteFile> = cmd {
        link.send(byteArrayOf(2) + dir.toByteArray()); val o = ArrayList<RemoteFile>()
        while (true) { val f = next(); if (f[0] == 0x83.toByte()) break; if (f[0] == 0x82.toByte()) o += RemoteFile(String(f, 5, f.size - 5), f.le().getInt(1).toLong()) }
        o
    }
    suspend fun get(path: String, progress: (Float) -> Unit = {}): ByteArray = cmd {
        link.send(buf(5).put(3).putInt(0).array() + path.toByteArray()); val size = expect(0x84).le().getInt(1); require(size in 0..50_000_000); val o = ByteArray(size); var n = 0
        while (true) {
            val f = next()
            if (f[0] == 0x86.toByte()) { val c = CRC32().apply { update(o) }.value.toInt(); if (n != size || c != f.le().getInt(1)) throw DeviceError(5); break }
            if (f[0] != 0x85.toByte()) continue
            val at = f.le().getInt(1); if (at != n || n + f.size - 5 > size) throw DeviceError(5)
            f.copyInto(o, n, 5); n += f.size - 5; progress(if (size > 0) n.toFloat() / size else 1f)
        }
        o
    }
    suspend fun put(path: String, data: ByteArray, progress: (Float) -> Unit = {}) = cmd {
        val crc = CRC32().apply { update(data) }.value.toInt(); link.send(buf(9).put(4).putInt(data.size).putInt(crc).array() + path.toByteArray()); expect(0x87)
        var sent = 0; var acked = 0; val chunk = link.maxPayload - 5; var retries = 0
        while (true) {
            while (sent < data.size && sent - acked < WINDOW) { val k = minOf(chunk, data.size - sent); val b = buf(5 + k).put(5).putInt(sent); b.put(data, sent, k); link.send(b.array()); sent += k }
            val f = next(15000)
            when (f[0]) {
                0x88.toByte() -> { acked = f.le().getInt(1); progress(acked.toFloat() / data.size) }
                0x8C.toByte() -> { val at = f.le().getInt(1); if (++retries > 200) throw DeviceError(5); delay(60); while (answers.tryReceive().isSuccess) Unit; sent = at; acked = at }
                0x89.toByte() -> { if (f[1].toInt() != 0) throw DeviceError(f[1].toInt()); progress(1f); return@cmd }
            }
        }
    }
    suspend fun delete(path: String) = cmd { link.send(byteArrayOf(6) + path.toByteArray()); expect(0x8A)[1].toInt() == 0 }
    suspend fun select(route: String) = cmd { link.send(byteArrayOf(9) + route.toByteArray()); if (expect(0x8B)[1].toInt() != 0) throw DeviceError(2) }
    /** Każe licznikowi wgrać program zapisany wcześniej jako /firmware.bin. */
    suspend fun install() = cmd { link.send(byteArrayOf(11)); val r = expect(0x8D)[1].toInt(); if (r != 0) throw IOException(when (r) { 6 -> tr("Najpierw zakończ jazdę", "Finish your ride first"); 7 -> tr("Naładuj licznik do co najmniej 20%", "Charge the bike computer to at least 20%"); else -> tr("Licznik nie przyjął aktualizacji", "The bike computer rejected the update") }) }
    suspend fun note(t: String) = m.withLock { link.send(byteArrayOf(10) + t.toByteArray()) }
    companion object { const val WINDOW = 12288 }
}
