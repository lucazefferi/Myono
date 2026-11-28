package app.myono.health

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Le notifiche dei messaggi del coach su Android (27/11), da Firebase Cloud Messaging. Il server manda solo dati - il
 * titolo, le prime righe, l'id del messaggio - e la notifica la costruisce l'app: tre righe chiuse, il testo intero aperta,
 * e niente quando la chat e' gia' sullo schermo. Il tocco apre l'app, che porta la pagina alla chat del sito fidato
 * (MyonoHealthPlugin.openChatIfAsked): mai un indirizzo che arriva con il messaggio.
 */
class CoachMessagingService : FirebaseMessagingService() {

    companion object {
        const val CHANNEL = "myono-coach"
        const val OPEN_CHAT = "app.myono.OPEN_CHAT"
        /** Vero quando l'app e' davanti e la pagina e' la chat: lo tiene il plugin (handleOnResume, la pagina). */
        @Volatile var chatOnScreen = false
        /** Il titolo e il testo, al piu': quello che il server manda e' gia' corto, questo e' il tetto di casa. */
        const val MOST_TEXT = 400

        fun channel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (manager.getNotificationChannel(CHANNEL) == null) {
                    manager.createNotificationChannel(NotificationChannel(CHANNEL,
                        context.getString(R.string.myono_coach_channel), NotificationManager.IMPORTANCE_HIGH))
                }
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (chatOnScreen) return
        val title = message.data["title"]?.take(60) ?: return
        val body = message.data["body"]?.take(MOST_TEXT) ?: return
        val id = message.data["id"]?.take(64) ?: return
        channel(this)
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return
        launch.putExtra(OPEN_CHAT, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val tap = PendingIntent.getActivity(this, id.hashCode(), launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(tap)
            .setGroup("myono-coach")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(id, 1, notification)
        } catch (_: SecurityException) {
            // Il permesso delle notifiche ritirato dalle impostazioni: niente da mostrare.
        }
    }

    /**
     * Un codice nuovo non si tiene qui: la pagina chiede il codice a Firebase (enableNotifications) e lo registra una volta
     * al giorno, quindi il nuovo arriva al server alla prima apertura del giorno dopo. Fino al 28/11 si scriveva in una
     * preferenza che nessuno leggeva.
     */
    override fun onNewToken(token: String) = Unit
}
