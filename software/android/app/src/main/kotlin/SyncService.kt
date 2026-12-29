package pl.licznik.app

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import pl.licznik.core.tr

/** Trzyma połączenie w tle, żeby jazda trafiła na Stravę bez otwierania aplikacji. */
class Usluga : Service() {
    private val scope = MainScope()
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        val s = (application as Aplikacja).silnik
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("lacze", tr("Połączenie z licznikiem", "Bike computer connection"), NotificationManager.IMPORTANCE_LOW))
        fun n(t: String) = NotificationCompat.Builder(this, "lacze").setSmallIcon(R.drawable.ic_routes).setContentTitle(tr("Licznik", "Computer")).setContentText(t).setOngoing(true).setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build()
        try { ServiceCompat.startForeground(this, 1, n(tr("Czekam na licznik", "Waiting for the bike computer")), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) } catch (e: RuntimeException) { stopSelf(); return START_NOT_STICKY }
        scope.coroutineContext.cancelChildren()
        combine(s.lacze, s.synch, s.jezyk) { l, y, _ -> if (y) tr("Pobieram jazdy", "Downloading rides") else if (l == Lacze.POLACZONY) tr("Połączony", "Connected") else tr("Czekam na licznik", "Waiting for the bike computer") }.distinctUntilChanged().onEach { getSystemService(NotificationManager::class.java).notify(1, n(it)) }.launchIn(scope)
        s.start(); return START_STICKY
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
