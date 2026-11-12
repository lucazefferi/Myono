package app.myono.health

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * Il GPS di un'attivita' che corre, anche a schermo spento e con un'altra app davanti (lotto 5, 15/10).
 *
 * Un servizio in primo piano di tipo posizione, con la sua notifica «Corsa in corso»: e' il modo che Android lascia a
 * un'app per seguire la posizione dietro senza ACCESS_BACKGROUND_LOCATION. Parte solo dalla pagina della corsa, mentre
 * l'app e' davanti e con il permesso della posizione gia' dato (quello che la pagina chiede per il GPS di «pronto»), e
 * si ferma con PAUSA, STOP, Salva, Elimina, o dopo [RunTrack.LONGEST_MS]. I punti vanno in [RunTrack], e da li' solo
 * alla pagina: nessuna rete, nessun file. Solo le API di sistema (minSdk 28): nessuna dipendenza in piu'.
 */
class RunTrackingService : Service(), LocationListener {

    companion object {
        private const val CHANNEL = "myono-run"
        /** Il canale di prima del cambio di nome del 12/11: resterebbe nelle impostazioni del telefono, vuoto. */
        private const val CHANNEL_BEFORE = "hybrx-run"
        private const val NOTIFICATION = 4107

        fun canTrack(context: Context): Boolean =
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

        fun start(context: Context) {
            context.startForegroundService(Intent(context, RunTrackingService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RunTrackingService::class.java))
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val giveUp = Runnable { RunTrack.active = false; stopSelf() }
    private var listening = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!canTrack(this) || !RunTrack.active) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION, notification())
        }
        listen()
        handler.removeCallbacks(giveUp)
        val left = RunTrack.LONGEST_MS - (System.currentTimeMillis() - RunTrack.startedAt)
        handler.postDelayed(giveUp, left.coerceAtLeast(60_000L))
        // Chiuso dal sistema, non riparte da solo: la pagina sa riprendere, e un GPS che si riaccende senza nessuno no.
        return START_NOT_STICKY
    }

    private fun listen() {
        if (listening) return
        val manager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
            listening = true
        } catch (_: SecurityException) {
            stopSelf()
        } catch (_: IllegalArgumentException) {
            // Un telefono senza GPS: niente da seguire.
            stopSelf()
        }
    }

    override fun onLocationChanged(location: Location) {
        RunTrack.add(location.time, location.latitude, location.longitude, location.accuracy,
            if (location.hasSpeed()) location.speed else null)
    }

    override fun onDestroy() {
        handler.removeCallbacks(giveUp)
        if (listening) {
            (getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(this)
            listening = false
        }
        super.onDestroy()
    }

    /** «Corsa in corso»: toccandola si torna all'app. Senza azioni: la corsa si ferma dalla sua pagina. */
    private fun notification(): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.deleteNotificationChannel(CHANNEL_BEFORE)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Corsa in corso", NotificationManager.IMPORTANCE_LOW))
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("Myono · Corsa in corso")
            .setContentText("Il GPS segue la corsa anche a schermo spento.")
            .setSmallIcon(applicationInfo.icon)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(open)
            .build()
    }
}
