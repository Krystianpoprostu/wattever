package pl.licznik.app

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.*
import android.os.Build
import android.os.ParcelUuid
import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.licznik.core.Link
import pl.licznik.core.tr

private val SVC = UUID.fromString("8f1d0001-6c1b-4a52-9d6e-52b1c0a7e510")
private val RX = UUID.fromString("8f1d0002-6c1b-4a52-9d6e-52b1c0a7e510")
private val TX = UUID.fromString("8f1d0003-6c1b-4a52-9d6e-52b1c0a7e510")
private val NAZWY = setOf("Wattever", "Licznik")
private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

@SuppressLint("MissingPermission")  // uprawnienia sprawdza Silnik przed polaczeniem
@Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
class BleLink private constructor(private val ctx: Context) : BluetoothGattCallback(), Link {
    override val incoming = Channel<ByteArray>(Channel.UNLIMITED)
    override var maxPayload = 20; private set
    private lateinit var gatt: BluetoothGatt; private lateinit var rx: BluetoothGattCharacteristic
    private val up = CompletableDeferred<Unit>(); @Volatile private var op: CompletableDeferred<Int>? = null; private val m = Mutex()

    override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) {
        if (state == BluetoothProfile.STATE_CONNECTED && status == 0) up.complete(Unit)
        else if (state == BluetoothProfile.STATE_DISCONNECTED) { val e = IOException(tr("Licznik się rozłączył ($status)", "Bike computer disconnected ($status)")); up.completeExceptionally(e); op?.completeExceptionally(e); incoming.close(); g.close() }
    }
    override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { if (status == 0) maxPayload = (mtu - 3).coerceIn(20, 500); op?.complete(status) }
    override fun onServicesDiscovered(g: BluetoothGatt, status: Int) { op?.complete(status) }
    override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) { op?.complete(status) }
    override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { op?.complete(status) }
    override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) { if (Build.VERSION.SDK_INT < 33) c.value?.let { incoming.trySend(it.copyOf()) } }
    override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, v: ByteArray) { incoming.trySend(v) }

    private suspend fun run(what: String, t: Long = 10000, start: () -> Boolean): Int = m.withLock {
        val d = CompletableDeferred<Int>(); op = d
        try { var n = 0; while (!start()) { if (++n > 40) throw IOException(tr("Bluetooth: nie udało się rozpocząć ($what)", "Bluetooth: could not start ($what)")); delay(25) }; withTimeoutOrNull(t) { d.await() } ?: throw IOException(tr("Bluetooth: brak odpowiedzi ($what)", "Bluetooth: no response ($what)")) } finally { op = null }
    }
    private suspend fun need(what: String, start: () -> Boolean) { val s = run(what, start = start); if (s != 0) throw IOException(tr("Bluetooth: błąd $s ($what)", "Bluetooth: error $s ($what)")) }
    override suspend fun send(b: ByteArray) {
        val type = if (b[0].toInt() == 5) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        need(tr("zapis", "write")) { if (Build.VERSION.SDK_INT >= 33) gatt.writeCharacteristic(rx, b, type) == BluetoothStatusCodes.SUCCESS else { rx.writeType = type; rx.value = b; gatt.writeCharacteristic(rx) } }
    }
    override fun close() { if (::gatt.isInitialized) { gatt.disconnect(); gatt.close() }; incoming.close() }

    private suspend fun bond(d: BluetoothDevice) {
        if (d.bondState == BluetoothDevice.BOND_BONDED) return
        val done = CompletableDeferred<Boolean>()
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { val x = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE); if (x?.address != d.address) return; when (i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, 0)) { BluetoothDevice.BOND_BONDED -> done.complete(true); BluetoothDevice.BOND_NONE -> done.complete(false) } } }
        val f = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED); if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(r, f, Context.RECEIVER_EXPORTED) else ctx.registerReceiver(r, f)
        try { if (d.bondState != BluetoothDevice.BOND_BONDING && !d.createBond()) throw IOException(tr("Nie mogę rozpocząć parowania", "Can't start pairing")); if (withTimeoutOrNull(60000) { done.await() } != true) throw IOException(tr("Parowanie się nie udało. Wpisz kod z ekranu licznika.", "Pairing failed. Enter the code shown on the bike computer.")) } finally { ctx.unregisterReceiver(r) }
    }

    companion object {
        /** cierpliwie = czekaj bez limitu, aż licznik pojawi się w zasięgu */
        suspend fun connect(ctx: Context, addr: String, cierpliwie: Boolean): BleLink {
            val a = ctx.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled } ?: throw IOException(tr("Włącz Bluetooth", "Turn on Bluetooth"))
            val d = a.getRemoteDevice(addr); val l = BleLink(ctx); l.gatt = d.connectGatt(ctx, cierpliwie, l, BluetoothDevice.TRANSPORT_LE) ?: throw IOException(tr("Bluetooth nie działa", "Bluetooth is not working"))
            try {
                if (cierpliwie) l.up.await() else try { withTimeoutOrNull(15000) { l.up.await() } ?: throw NieWidac() } catch (e: IOException) { throw NieWidac() }
                l.bond(d); l.run("MTU") { l.gatt.requestMtu(517) }; l.need(tr("usługi", "services")) { l.gatt.discoverServices() }
                val s = l.gatt.getService(SVC) ?: throw IOException(tr("To nie jest licznik", "This is not the bike computer")); l.rx = s.getCharacteristic(RX); val tx = s.getCharacteristic(TX)
                l.gatt.setCharacteristicNotification(tx, true); val c = tx.getDescriptor(CCCD); val v = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                l.need(tr("powiadomienia", "notifications")) { if (Build.VERSION.SDK_INT >= 33) l.gatt.writeDescriptor(c, v) == BluetoothStatusCodes.SUCCESS else { c.value = v; l.gatt.writeDescriptor(c) } }
                return l
            } catch (e: Throwable) { l.close(); throw e }
        }
        fun predkosc(l: Link, szybko: Boolean) { (l as? BleLink)?.gatt?.requestConnectionPriority(if (szybko) BluetoothGatt.CONNECTION_PRIORITY_HIGH else BluetoothGatt.CONNECTION_PRIORITY_LOW_POWER) }
        suspend fun find(ctx: Context): String {
            val s = ctx.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: throw IOException(tr("Włącz Bluetooth", "Turn on Bluetooth"))
            // Telefon mogl juz sam polaczyc sie z licznikiem po sparowaniu w ustawieniach. Wtedy licznik nie nadaje i skanowanie go nie znajdzie.
            ctx.getSystemService(BluetoothManager::class.java).getConnectedDevices(BluetoothProfile.GATT).find { it.bondState == BluetoothDevice.BOND_BONDED && it.name in NAZWY }?.let { return it.address }
            val r = CompletableDeferred<String>(); val cb = object : ScanCallback() { override fun onScanResult(t: Int, x: ScanResult) { r.complete(x.device.address) }; override fun onScanFailed(e: Int) { r.completeExceptionally(IOException(tr("Nie udało się wyszukać urządzeń ($e)", "Couldn't search for devices ($e)"))) } }
            s.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SVC)).build()), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
            try { return withTimeoutOrNull(20000) { r.await() } ?: throw IOException(tr("Nie widzę licznika. Obudź go przyciskiem i podejdź bliżej.", "Can't find the bike computer. Wake it with a button and move closer.")) } finally { s.stopScan(cb) }
        }
    }
}

/** Licznik nie odpowiedział na próbę połączenia: jest wyłączony, śpi albo jest za daleko. */
class NieWidac : IOException(tr("Nie mogę połączyć się z licznikiem", "Can't connect to the bike computer"))

/** Tylko wersja testowa: łączy z symulatorem na komputerze. */
class TcpLink(private val s: Socket, scope: CoroutineScope) : Link {
    override val maxPayload = 500; override val incoming = Channel<ByteArray>(Channel.UNLIMITED)
    init { scope.launch(Dispatchers.IO) { try { val i = DataInputStream(s.getInputStream().buffered()); while (true) { val a = i.readUnsignedByte(); val n = a or (i.readUnsignedByte() shl 8); incoming.send(ByteArray(n).also { i.readFully(it) }) } } catch (_: IOException) {} finally { incoming.close() } } }
    override suspend fun send(b: ByteArray) = withContext(Dispatchers.IO) { s.getOutputStream().write(byteArrayOf(b.size.toByte(), (b.size shr 8).toByte()) + b) }
    override fun close() { runCatching { s.close() }; incoming.close() }
    companion object { suspend fun connect(hp: String, scope: CoroutineScope) = withContext(Dispatchers.IO) { val (h, p) = hp.split(":"); TcpLink(Socket().apply { tcpNoDelay = true; connect(InetSocketAddress(h, p.toInt()), 4000) }, scope) } }
}
