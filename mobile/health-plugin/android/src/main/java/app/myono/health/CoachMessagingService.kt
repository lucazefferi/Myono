package app.myono.health

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Le notifiche dei messaggi del coach su Android (27/11), da Firebase Cloud Messaging, e dal 14/12 dei flame e dei nuovi
 * follower. Il server manda solo dati - il titolo, le prime righe, l'id, il tipo e per un flame l'id dell'allenamento - e la
 * notifica la costruisce l'app: tre righe chiuse, il testo intero aperta, e niente per un messaggio del coach quando la chat
 * e' gia' sullo schermo. Il tocco apre l'app, che porta la pagina a un indirizzo fisso del sito fidato scelto dal tipo
 * (MyonoHealthPlugin.openIfAsked): mai un indirizzo che arriva con il messaggio.
 */
class CoachMessagingService : FirebaseMessagingService() {

    companion object {
        const val CHANNEL = "myono-coach"
        /** The kind of notification tapped («chat», «flame», «follow», «activity», «plan», «notices»), and the id it opens. */
        const val OPEN_KIND = "app.myono.OPEN_KIND"
        const val OPEN_TARGET = "app.myono.OPEN_TARGET"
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
        val kind = message.data["kind"]?.take(16) ?: "chat"
        if (kind == "chat" && chatOnScreen) return
        val title = message.data["title"]?.take(60) ?: return
        val body = message.data["body"]?.take(MOST_TEXT) ?: return
        val id = message.data["id"]?.take(64) ?: return
        channel(this)
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return
        launch.putExtra(OPEN_KIND, kind).putExtra(OPEN_TARGET, message.data["target"]?.take(36) ?: "")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val tap = PendingIntent.getActivity(this, id.hashCode(), launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_myono)
            .setColor(getColor(R.color.myono_notification))
            .setLargeIcon(appIcon())
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(tap)
            .setGroup(if (kind == "chat") "myono-coach" else "myono-social")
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

    /** The app's own coloured icon beside the text (14/12, Luca: «perché non puoi usare l'icona dell'App come iPhone?»). */
    private fun appIcon(): Bitmap? = try {
        val icon = packageManager.getApplicationIcon(packageName)
        val side = (64 * resources.displayMetrics.density).toInt()
        Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { bitmap ->
            icon.setBounds(0, 0, side, side)
            icon.draw(Canvas(bitmap))
        }
    } catch (_: Exception) {
        null
    }
}
