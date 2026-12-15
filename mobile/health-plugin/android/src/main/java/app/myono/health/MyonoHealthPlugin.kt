package app.myono.health

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.CyclingPedalingCadenceRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseLap
import androidx.health.connect.client.records.ExerciseRouteResult
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.PowerRecord
import androidx.health.connect.client.records.Record as HealthRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.StepsCadenceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.getcapacitor.*
import com.google.common.collect.ImmutableList
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.Executors
import com.getcapacitor.annotation.CapacitorPlugin
import kotlinx.coroutines.*
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlin.reflect.KClass
import org.json.JSONObject

/**
 * Foreground summaries, the heart rate of a workout averaged over a few seconds ([readHeartRate], 05/12), and since 13/12
 * every series of a workout bucketed the same way ([readWorkoutSeries]). A workout's route is read on the device for its
 * altitude and distance only: no coordinate, write or raw-sample health API crosses the bridge, nor the package of the
 * app that recorded a workout: only a brand from a closed list ([brandOf]). The one thing that runs in the background is
 * the GPS of a run the athlete started (lotto 5, 15/10: [RunTrackingService]), and its points go to the run page only -
 * never to the network from here.
 */
@CapacitorPlugin(name = "MyonoHealth")
class MyonoHealthPlugin : Plugin() {
    private companion object {
        const val MAX_WORKOUTS = 500
        /** Come ActivityLap.MOST_LAPS sul server: un maratoneta in lap automatici ne fa 43. */
        const val MAX_LAPS = 500
        /** Un tetto alla lettura della distanza di una sessione: anche un'ultra al secondo ci sta. */
        const val MAX_DISTANCE_RECORDS = 20_000
        /** Quanti punti al piu' per il battito di un allenamento: come TelemetryIntake.MOST_SAMPLES_KEPT sul server. */
        const val MAX_HEART_POINTS = 3_600
        /** Un tetto ai battiti letti per un allenamento: un'ultra al secondo ci sta. */
        const val MAX_HEART_SAMPLES = 100_000
        /** At most this many buckets per workout series, like the heart rate. */
        const val MAX_SERIES_POINTS = 3_600
        /** A ceiling on the samples read per record type for one workout's series. */
        const val MAX_SERIES_SAMPLES = 100_000
        /** A ceiling on the HRV records read for one day: a watch writes a few dozen. */
        const val MAX_HRV_RECORDS = 5_000
        /**
         * Le marche che si riconoscono dal nome del pacchetto, in quest'ordine: le stesse chiavi di DeviceBrand sul server,
         * del plugin iOS e di health-sync.js (TheBrandsAreOneListTest). Il nome del pacchetto resta qui.
         */
        val BRAND_MARKS = listOf("garmin", "suunto", "polar", "coros", "wahoo", "strava", "zwift")
    }
    private enum class ReadKind { STEPS, ENERGY, SLEEP, WORKOUTS, HEART_RATE, SERIES, HEART_DAYS, GRANT }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val stepPermissions = setOf(HealthPermission.getReadPermission(StepsRecord::class))
    /**
     * Le calorie attive e a riposo di ogni giorno (20/10, Luca: «non importa le calorie attive e basali consumate»), con
     * la loro lettura e il loro popup, come passi, sonno e allenamenti (Luca, la sera: «il permesso di leggere le calorie
     * lo deve mostrare come i pop up dei passi, sonno, ecc»). Negate, i passi arrivano lo stesso.
     */
    private val dayEnergyPermissions = setOf(
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(BasalMetabolicRateRecord::class)
    )
    private val sleepPermissions = setOf(HealthPermission.getReadPermission(SleepSessionRecord::class))
    /** Il battito di un allenamento (05/12): lo stesso permesso che gli allenamenti chiedono gia', nessuna schermata nuova. */
    private val heartRatePermissions = setOf(HealthPermission.getReadPermission(HeartRateRecord::class))
    /**
     * Every series of a workout (13/12): the workout permissions plus speed. No route permission: connect-client 1.1.0
     * has no READ_EXERCISE_ROUTES, so a route is used only when Health Connect already hands it over.
     */
    private val seriesPermissions = setOf(
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(SpeedRecord::class),
        HealthPermission.getReadPermission(StepsCadenceRecord::class),
        HealthPermission.getReadPermission(CyclingPedalingCadenceRecord::class),
        HealthPermission.getReadPermission(PowerRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class)
    )
    /** Resting heart rate and HRV of each day (09/12): Health Connect's HRV is RMSSD; since 15/12 the heart rate's two-hour bands. */
    private val heartDayPermissions = setOf(
        HealthPermission.getReadPermission(RestingHeartRateRecord::class),
        HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class)
    )
    private val workoutPermissions = setOf(
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(PowerRecord::class),
        HealthPermission.getReadPermission(StepsCadenceRecord::class),
        HealthPermission.getReadPermission(CyclingPedalingCadenceRecord::class),
        HealthPermission.getReadPermission(ElevationGainedRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        // Il totale dell'allenamento, attive piu' riposo, come lo manda l'iPhone (20/10, Luca: «Deve essere uguale con
        // Android»): il server ne toglie il riposo dei minuti, e con le sole attive la cifra veniva bassa.
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class)
    )
    private lateinit var launcher: ActivityResultLauncher<Set<String>>
    private var pending: PluginCall? = null
    private var pendingKind: ReadKind? = null
    private var deadline: Job? = null
    private var readJob: Job? = null

    /** La voce del telefono per la chat vocale e la dettatura (25/11): nasce alla prima richiesta, non con l'app. */
    private var voice: Voice? = null
    private lateinit var microphone: ActivityResultLauncher<String>
    /** Il permesso delle notifiche (Android 13+), con un lanciatore nostro come il microfono; una richiesta per volta. */
    private lateinit var notificationsAsk: ActivityResultLauncher<String>
    private var enabling: PluginCall? = null
    /** La richiesta di ascolto che aspetta la risposta dell'atleta al permesso del microfono: una per volta. */
    private var listening: PluginCall? = null

    override fun load() {
        // Il permesso del microfono lo chiede Android, la prima volta che la pagina vuole ascoltare. Con un lanciatore
        // nostro e non con i permessi dichiarati sul plugin: quelli aprono alla pagina due metodi di Capacitor
        // (checkPermissions, requestPermissions) che non controllano da quale pagina arriva la richiesta.
        microphone = bridge.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val call = listening
            listening = null
            if (call != null) {
                if (granted && trustedPage()) listen(call) else call.reject("Microphone not allowed", "PERMISSION")
            }
        }
        notificationsAsk = bridge.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val call = enabling
            enabling = null
            if (call != null) {
                if (granted && trustedPage()) tokenFor(call) else call.reject("Notifications not allowed", "DENIED")
            }
        }
        CoachMessagingService.channel(context)
        // No scroll bar on the page (14/12, Davide: «La barra laterale dello scorrimento deve sparire ovunque»).
        bridge.webView.isVerticalScrollBarEnabled = false
        bridge.webView.isHorizontalScrollBarEnabled = false
        openIfAsked(activity.intent)
        launcher = bridge.registerForActivityResult(PermissionController.createRequestPermissionResultContract()) {
            scope.launch {
                val call = pending ?: return@launch
                try {
                    val granted = HealthConnectClient.getOrCreate(context)
                        .permissionController.getGrantedPermissions()
                    continueRead(call, granted)
                } catch (_: Exception) { if (pending === call) cancel("READ_FAILED") }
            }
        }
    }

    private fun trusted(url: Uri?): Boolean {
        val origin = config.getString("origin") ?: return false
        val expected = Uri.parse(origin)
        return url != null && url.scheme == "https" && url.host == expected.host &&
            (if (url.port == -1) 443 else url.port) == (if (expected.port == -1) 443 else expected.port) &&
            url.userInfo == null
    }

    private fun trustedPage() = trusted(bridge.webView.url?.let { Uri.parse(it) })

    override fun shouldOverrideLoad(url: Uri): Boolean? {
        cancel("NAVIGATED")
        // Lo schermo acceso e' della pagina della corsa: lasciandola, si spegne come sempre.
        screenOn(false)
        // E la voce e' della pagina che l'ha chiesta: cambiata pagina, niente resta ad ascoltare o a parlare.
        voice?.quiet()
        if (url.scheme == "https" && url.host == "localhost" && url.port == -1 && url.path == "/offline.html") return false
        if (trusted(url)) return false
        if (url.scheme == "https" && trustedPage()) {
            try { activity.startActivity(Intent(Intent.ACTION_VIEW, url)) } catch (_: Exception) { }
        }
        // mailto: goes to the phone's mail app. It was swallowed with no message, and it is the
        // channel the privacy notice gives for exercising the GDPR rights (scan S-033). SENDTO, so
        // only apps that send mail are offered; nothing is loaded in the WebView either way.
        if (url.scheme == "mailto" && trustedPage()) {
            try { activity.startActivity(Intent(Intent.ACTION_SENDTO, url)) } catch (_: Exception) { }
        }
        return true
    }

    @PluginMethod
    fun status(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            val status = HealthConnectClient.getSdkStatus(context)
            // Cosa sa fare questo ponte, dichiarato invece che dedotto.
            //
            // La pagina lo chiedeva ai metodi che trovava addosso all'oggetto, il che risponde a
            // "esiste una funzione con questo nome" e non a "questo telefono sa leggere il sonno".
            // Sono due domande diverse dal giorno in cui i due magazzini non sanno fare le stesse
            // cose. Un contenitore vecchio non manda questa lista e la pagina ricade sui metodi:
            // e' il motivo per cui e' un campo in piu' e non un cambio.
            call.resolve(JSObject().put("version", 1).put("provider", "HEALTH_CONNECT")
                .put("available", status == HealthConnectClient.SDK_AVAILABLE)
                .put("reads", JSArray().apply { put("steps"); put("energy"); put("sleep"); put("workouts"); put("heartRate"); put("heart"); put("series") })
                .put("canOpenSettings", true)
                .put("runTracking", true)
                .put("updateRequired", status == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED))
        }
    }

    private data class Window(val date: String, val start: Instant, val end: Instant)
    private data class WorkoutWindow(val start: Instant, val end: Instant)
    private data class WorkoutResult(val rows: JSArray, val truncated: Boolean, val unfinished: Int)

    private fun windows(call: PluginCall): List<Window> {
        val input = call.getArray("windows") ?: error("Missing windows")
        require(input.length() in 1..7)
        val now = Instant.now()
        val result = (0 until input.length()).map { index ->
            val item = input.getJSONObject(index)
            val date = LocalDate.parse(item.getString("date")).toString()
            val start = Instant.parse(item.getString("start"))
            val end = Instant.parse(item.getString("end"))
            require(end > start && Duration.between(start, end) <= Duration.ofHours(26))
            require(start >= now.minus(Duration.ofDays(8)) && end <= now.plusSeconds(300))
            Window(date, start, end)
        }
        require(result.map { it.date }.toSet().size == result.size)
        return result
    }

    /** L'inizio e la fine di un allenamento gia' letto, per il suo battito: al piu' sette giorni, dentro l'ultimo mese. */
    private fun workoutSpan(call: PluginCall): WorkoutWindow {
        val start = Instant.parse(call.getString("start") ?: error("Missing start"))
        val end = Instant.parse(call.getString("end") ?: error("Missing end"))
        val now = Instant.now()
        require(end > start && Duration.between(start, end) <= Duration.ofDays(7))
        require(start >= now.minus(Duration.ofDays(31)) && end <= now.plusSeconds(300))
        return WorkoutWindow(start, end)
    }

    private fun workoutWindow(call: PluginCall): WorkoutWindow {
        val input = call.getObject("window") ?: error("Missing workout window")
        val start = Instant.parse(input.getString("start"))
        val end = Instant.parse(input.getString("end"))
        val now = Instant.now()
        require(end > start && Duration.between(start, end) <= Duration.ofDays(31))
        require(start >= now.minus(Duration.ofDays(31)) && end <= now.plusSeconds(300))
        return WorkoutWindow(start, end)
    }

    /**
     * Lo schermo acceso mentre si corre (lotto 1 dei moduli in esecuzione, 10/10). La WebView di Android non ha il Wake
     * Lock del browser, e a schermo spento la pagina si ferma con il suo GPS: la corsa smetteva di misurare dopo il minuto
     * dello spegnimento. Solo la finestra dell'app e solo finche' e' davanti: FLAG_KEEP_SCREEN_ON non e' un permesso, e
     * non tiene niente acceso dietro. Nessuna posizione passa da qui.
     */
    @PluginMethod
    fun keepScreenOn(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            screenOn(call.getBoolean("on") ?: false)
            call.resolve()
        }
    }

    /**
     * Le vibrazioni, come su iPhone (02/11, Luca: «implementa tutte le vibrazioni nelle app che avevamo messo (ora non
     * va)»): "tap", il tic di ogni tocco e di una tessera scelta col dito, e i tre ritmi della corsa dal vivo - una a PAUSA,
     * due a RIPRENDI, tre al bersaglio. Prima passavano da navigator.vibrate, e gli 8 ms del tic su molti telefoni non
     * muovono il motore. Uno stile da un elenco chiuso: dalla pagina non arriva mai una durata, e niente vibra per una
     * pagina che non e' la nostra. Il permesso VIBRATE e' gia' nel manifesto.
     */
    @PluginMethod
    fun haptic(call: PluginCall) {
        val effect = when (call.getString("style")) {
            // EFFECT_CLICK dal 06/11, piu' deciso di EFFECT_TICK (Luca: «un po' più intensa la vibrazione»).
            "tap" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            } else {
                VibrationEffect.createOneShot(30, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            "pause" -> VibrationEffect.createWaveform(longArrayOf(0, 220), -1)
            "resume" -> VibrationEffect.createWaveform(longArrayOf(0, 70, 120, 70), -1)
            "target" -> VibrationEffect.createWaveform(longArrayOf(0, 70, 100, 70, 100, 70), -1)
            else -> { call.reject("Unknown style", "STYLE"); return }
        }
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            try {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
                vibrator.vibrate(effect)
            } catch (_: Exception) { /* un telefono che non vibra non e' un errore */ }
            call.resolve()
        }
    }

    /**
     * La cartolina di un allenamento nella galleria o nel foglio di condivisione (27/11, Davide: «ancora non fa salvare né
     * condividere storie dalla versione app mobile»). La WebView di Android non ha navigator.share, e un <a download> non
     * scarica niente: «Salva l'immagine» non faceva nulla. Solo la pagina fidata, solo un JPEG (i primi byte), al piu'
     * 12 MB. L'immagine va in Immagini/Myono con MediaStore (da Android 10 senza permessi; prima rifiuta UNAVAILABLE e la
     * pagina fa come nel browser); «share» la manda poi dalla stessa riga, quindi resta anche nella galleria.
     */
    @PluginMethod
    fun shareImage(call: PluginCall) {
        val mode = call.getString("mode")
        if (mode != "save" && mode != "share") { call.reject("Unknown mode", "MODE"); return }
        activity.runOnUiThread {
            // Prima chi chiede, poi l'immagine: una pagina che non e' la nostra non fa decodificare niente.
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) { call.reject("Not on this Android", "UNAVAILABLE"); return@runOnUiThread }
            // La decodifica e la scrittura (fino a 12 MB) fuori dal thread dell'interfaccia; il foglio di nuovo sopra.
            Thread {
                val text = call.getString("data")
                val bytes = try {
                    if (text == null || text.length > 16_000_000) null else Base64.decode(text, Base64.DEFAULT)
                } catch (_: IllegalArgumentException) { null }
                if (bytes == null || bytes.size > 12_000_000 || bytes.size < 3 || bytes[0] != 0xFF.toByte() ||
                    bytes[1] != 0xD8.toByte() || bytes[2] != 0xFF.toByte()) {
                    call.reject("Not a picture", "IMAGE")
                    return@Thread
                }
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "myono-${System.currentTimeMillis()}.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Myono")
                    // Nascosta alla galleria finche' non e' scritta tutta.
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = try {
                    resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                } catch (_: Exception) { null }
                if (uri == null) { call.reject("Not saved", "FAILED"); return@Thread }
                val written = try {
                    resolver.openOutputStream(uri)?.use { it.write(bytes); true } ?: false
                } catch (_: Exception) { false }
                if (!written) {
                    // Una riga vuota nella galleria e' peggio di nessuna.
                    try { resolver.delete(uri, null, null) } catch (_: Exception) { }
                    call.reject("Not saved", "FAILED")
                    return@Thread
                }
                try {
                    resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
                } catch (_: Exception) { }
                if (mode == "save") { call.resolve(JSObject().put("done", true)); return@Thread }
                activity.runOnUiThread {
                    // L'immagine e' gia' salvata: se la scelta di Android non si apre, il salvataggio resta, e non e' un errore.
                    try {
                        val send = Intent(Intent.ACTION_SEND).setType("image/jpeg")
                            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        activity.startActivity(Intent.createChooser(send, null))
                    } catch (_: Exception) { }
                    call.resolve(JSObject().put("done", true))
                }
            }.start()
        }
    }

    /**
     * La cartolina con un video sotto (05/12, Luca: «basta mettere video sullo sfondo anziché foto»), come shareImage: solo la
     * pagina fidata, solo un MP4 («ftyp» dopo i primi quattro byte) o un WebM (1A 45 DF A3: la WebView che non registra MP4),
     * al piu' 40 MB. Va in Film/Myono con MediaStore, da Android 10 senza permessi; «share» lo manda poi dalla stessa riga.
     */
    @PluginMethod
    fun shareVideo(call: PluginCall) {
        val mode = call.getString("mode")
        if (mode != "save" && mode != "share") { call.reject("Unknown mode", "MODE"); return }
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) { call.reject("Not on this Android", "UNAVAILABLE"); return@runOnUiThread }
            Thread {
                val text = call.getString("data")
                // Senza memoria per decodificarlo il video non si salva, e l'app resta aperta.
                val bytes = try {
                    if (text == null || text.length > 56_000_000) null else Base64.decode(text, Base64.DEFAULT)
                } catch (_: IllegalArgumentException) { null } catch (_: OutOfMemoryError) { null }
                val mp4 = bytes != null && bytes.size > 12 && bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() &&
                    bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()
                val webm = bytes != null && bytes.size > 12 && bytes[0] == 0x1A.toByte() && bytes[1] == 0x45.toByte() &&
                    bytes[2] == 0xDF.toByte() && bytes[3] == 0xA3.toByte()
                if (bytes == null || bytes.size > 40_000_000 || (!mp4 && !webm)) {
                    call.reject("Not a video", "VIDEO")
                    return@Thread
                }
                val written = storeVideo(if (mp4) "mp4" else "webm", mode, call) { it.write(bytes) }
                if (!written) call.reject("Not saved", "FAILED")
            }.start()
        }
    }

    /**
     * Un video in Film/Myono con MediaStore (da Android 10, senza permessi), scritto da `write`; con «share» poi la scelta di
     * Android, dalla stessa riga. Risponde lei alla chiamata quando ha scritto; false se non ha scritto niente, e allora la
     * riga mezza fatta non resta.
     */
    private fun storeVideo(ext: String, mode: String?, call: PluginCall, write: (OutputStream) -> Unit): Boolean {
        val type = if (ext == "mp4") "video/mp4" else "video/webm"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "myono-${System.currentTimeMillis()}.$ext")
            put(MediaStore.Video.Media.MIME_TYPE, type)
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Myono")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = try {
            resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        } catch (_: Exception) { null } ?: return false
        val written = try {
            resolver.openOutputStream(uri)?.use { write(it); true } ?: false
        } catch (_: Exception) { false }
        if (!written) {
            try { resolver.delete(uri, null, null) } catch (_: Exception) { }
            return false
        }
        try {
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        } catch (_: Exception) { }
        if (mode == "save") { call.resolve(JSObject().put("done", true)); return true }
        activity.runOnUiThread {
            try {
                val send = Intent(Intent.ACTION_SEND).setType(type)
                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                activity.startActivity(Intent.createChooser(send, null))
            } catch (_: Exception) { }
            call.resolve(JSObject().put("done", true))
        }
        return true
    }

    /** Il video della cartolina in arrivo dalla pagina, a pezzi: il suo nome, il file e quanto e' arrivato. Solo su videoWorker. */
    private var incoming: Triple<String, File, Long>? = null
    private val videoWorker = Executors.newSingleThreadExecutor()

    /**
     * Il video scelto per la cartolina, dalla pagina al telefono a pezzi (05/12, Luca: «Fa pena come fps»; scelto «Montaggio
     * sul telefono»), come su iPhone: un pezzo in base64 al piu' 8 MB, in ordine (offset e' quanto e' gia' arrivato, 0 comincia
     * un video nuovo e butta quello di prima), il nome un UUID, il totale al piu' un gigabyte. Il file sta nella cache dell'app
     * solo fino al montaggio (composeVideo), che lo cancella comunque vada.
     */
    @PluginMethod
    fun videoChunk(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            // Prima di ricevere il video, non dopo: su Android 9 il montaggio non si salva (MediaStore), e la pagina lo sa subito.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) { call.reject("Not on this Android", "UNAVAILABLE"); return@runOnUiThread }
            videoWorker.execute {
                val id = call.getString("id")
                // getLong di Capacitor risponde solo a un Long, e org.json legge un numero piccolo come Integer (revisione).
                val offset = call.getInt("offset")?.toLong()
                val text = call.getString("data")
                val bytes = try {
                    if (text == null || text.length > 12_000_000) null else Base64.decode(text, Base64.DEFAULT)
                } catch (_: IllegalArgumentException) { null } catch (_: OutOfMemoryError) { null }
                val named = id != null && try { UUID.fromString(id).toString() == id.lowercase() } catch (_: IllegalArgumentException) { false }
                if (!named || offset == null || offset < 0 || bytes == null || bytes.isEmpty() || bytes.size > 8_400_000) {
                    call.reject("Not a piece of video", "VIDEO")
                    return@execute
                }
                if (offset == 0L) {
                    incoming?.second?.delete()
                    incoming = null
                    context.cacheDir.listFiles()?.filter { it.name.startsWith("myono-") }?.forEach { it.delete() }
                    incoming = Triple(id!!, File(context.cacheDir, "myono-source-$id"), 0L)
                }
                val current = incoming
                if (current == null || current.first != id || current.third != offset || current.third + bytes.size > 1_000_000_000L) {
                    call.reject("Out of order", "VIDEO")
                    return@execute
                }
                val written = try {
                    FileOutputStream(current.second, true).use { it.write(bytes) }
                    true
                } catch (_: Exception) { false }
                if (!written) { call.reject("Not saved", "FAILED"); return@execute }
                incoming = Triple(current.first, current.second, current.third + bytes.size)
                call.resolve(JSObject().put("received", current.third + bytes.size))
            }
        }
    }

    /**
     * Il montaggio, come su iPhone: il video arrivato com'e' - i suoi fotogrammi, la sua qualita', il suo audio, al piu' `seconds`
     * secondi - sulla cartolina da 1080 per 1920, nel rettangolo x, y, w, h (in punti della cartolina, dall'angolo in alto a
     * sinistra), con sopra `overlay`, la cartolina senza il video in PNG. Lo fa Media3 Transformer con l'hardware, in H.264 e nei
     * colori normali (un video HDR si riporta in SDR). Dove
     * un video spostato non arriva resta il nero: Media3 non ha un fondo da colorare. Poi «save» o «share» come shareVideo, e il
     * video di partenza e quello montato si cancellano comunque vada.
     */
    @OptIn(markerClass = [UnstableApi::class])
    @PluginMethod
    fun composeVideo(call: PluginCall) {
        val mode = call.getString("mode")
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            videoWorker.execute {
                // Il video arrivato si prende e si toglie per primo: da qui ogni strada lo cancella.
                val arrived = incoming
                incoming = null
                if (mode != "save" && mode != "share") {
                    arrived?.second?.delete()
                    call.reject("Unknown mode", "MODE")
                    return@execute
                }
                if (arrived == null || arrived.first != call.getString("id") || arrived.third <= 0L) {
                    arrived?.second?.delete()
                    call.reject("No video", "VIDEO")
                    return@execute
                }
                val text = call.getString("overlay")
                val png = try {
                    if (text == null || text.length > 16_000_000) null else Base64.decode(text, Base64.DEFAULT)
                } catch (_: IllegalArgumentException) { null } catch (_: OutOfMemoryError) { null }
                val card = if (png != null && png.size > 8 && png[0] == 0x89.toByte() && png[1] == 'P'.code.toByte()) {
                    try { BitmapFactory.decodeByteArray(png, 0, png.size) } catch (_: OutOfMemoryError) { null }
                } else null
                val x = call.getDouble("x")
                val y = call.getDouble("y")
                val w = call.getDouble("w")
                val h = call.getDouble("h")
                val fits = x != null && y != null && w != null && h != null && x.isFinite() && y.isFinite() && w.isFinite() &&
                    h.isFinite() && w >= 1 && h >= 1 && w <= 20_000 && h <= 20_000 && kotlin.math.abs(x) <= 20_000 &&
                    kotlin.math.abs(y) <= 20_000
                if (card == null || card.width != 1080 || card.height != 1920 || !fits) {
                    arrived.second.delete()
                    call.reject("Not a card", "IMAGE")
                    return@execute
                }
                val seconds = (call.getDouble("seconds") ?: 15.0).coerceIn(1.0, 60.0)
                val out = File(context.cacheDir, "myono-${UUID.randomUUID()}.mp4")
                activity.runOnUiThread {
                    compose(arrived.second, card, x!!.toFloat(), y!!.toFloat(), w!!.toFloat(), h!!.toFloat(), seconds, out) { made ->
                        arrived.second.delete()
                        if (!made) {
                            out.delete()
                            call.reject("Not composed", "FAILED")
                            return@compose
                        }
                        videoWorker.execute {
                            val stored = try {
                                storeVideo("mp4", mode, call) { stream -> out.inputStream().use { it.copyTo(stream) } }
                            } finally {
                                out.delete()
                            }
                            if (!stored) call.reject("Not saved", "FAILED")
                        }
                    }
                }
            }
        }
    }

    /**
     * Il montaggio vero, sul thread principale (Transformer vuole un thread con il suo giro di messaggi, e risponde li'). Il
     * video si stende sulla cartolina e poi si stringe nel suo rettangolo: le coordinate di Media3 vanno da -1 a 1, con l'alto
     * in alto. La rotazione di un video verticale la applica Transformer.
     */
    @OptIn(markerClass = [UnstableApi::class])
    private fun compose(source: File, card: android.graphics.Bitmap, x: Float, y: Float, w: Float, h: Float, seconds: Double,
                        out: File, done: (Boolean) -> Unit) {
        val clip = MediaItem.Builder().setUri(Uri.fromFile(source))
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
                .setEndPositionMs((seconds * 1000).toLong()).build())
            .build()
        val sx = w / 1080f
        val sy = h / 1920f
        val tx = (x + w / 2f) / 1080f * 2f - 1f
        val ty = 1f - (y + h / 2f) / 1920f * 2f
        val place = MatrixTransformation { _ -> Matrix().apply { postScale(sx, sy); postTranslate(tx, ty) } }
        val effects = Effects(listOf(), listOf(
            Presentation.createForWidthAndHeight(1080, 1920, Presentation.LAYOUT_STRETCH_TO_FIT),
            place,
            OverlayEffect(ImmutableList.of<TextureOverlay>(BitmapOverlay.createStaticBitmapOverlay(card)))
        ))
        val edited = EditedMediaItem.Builder(clip).setEffects(effects).build()
        // Un video HDR si riporta ai colori di tutti, come su iPhone: tenuto HDR, Transformer non farebbe un H.264 (revisione).
        val composition = Composition.Builder(EditedMediaItemSequence(edited))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
        try {
            Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(made: Composition, exportResult: ExportResult) { done(true) }
                    override fun onError(made: Composition, exportResult: ExportResult, exportException: ExportException) {
                        done(false)
                    }
                })
                .build()
                .start(composition, out.absolutePath)
        } catch (_: Exception) {
            done(false)
        }
    }

    /** Lo stato del permesso delle notifiche: concesso, negato (spente dalle impostazioni), o da chiedere. */
    @PluginMethod
    fun notificationStatus(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            val enabled = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
            val state = when {
                enabled -> "granted"
                Build.VERSION.SDK_INT >= 33 && !activity.shouldShowRequestPermissionRationale(
                    Manifest.permission.POST_NOTIFICATIONS) && !asked() -> "prompt"
                else -> "denied"
            }
            call.resolve(JSObject().put("version", 1).put("state", state))
        }
    }

    /**
     * Le notifiche dei messaggi del coach (27/11): il permesso (Android 13+, chiesto da Android una volta), poi il codice
     * di Firebase, che la pagina manda al server con la sessione. Senza Firebase configurato nell'app: UNAVAILABLE.
     */
    @PluginMethod
    fun enableNotifications(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            val allowed = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (allowed) { tokenFor(call); return@runOnUiThread }
            if (enabling != null) { call.reject("Already asking", "BUSY"); return@runOnUiThread }
            enabling = call
            context.getSharedPreferences("myono-push", Context.MODE_PRIVATE).edit().putBoolean("asked", true).apply()
            try {
                notificationsAsk.launch(Manifest.permission.POST_NOTIFICATIONS)
            } catch (_: Exception) {
                enabling = null
                call.reject("Notifications not allowed", "DENIED")
            }
        }
    }

    private fun asked() = context.getSharedPreferences("myono-push", Context.MODE_PRIVATE).getBoolean("asked", false)

    /** Il codice di Firebase per questo telefono; senza Firebase nell'app (i valori mancano nella build) UNAVAILABLE. */
    private fun tokenFor(call: PluginCall) {
        val messaging = try {
            com.google.firebase.messaging.FirebaseMessaging.getInstance()
        } catch (_: Exception) { null }
        if (messaging == null) { call.reject("Notifications not configured", "UNAVAILABLE"); return }
        messaging.token.addOnCompleteListener { task ->
            val token = if (task.isSuccessful) task.result else null
            if (token.isNullOrBlank()) call.reject("Not registered", "FAILED")
            else call.resolve(JSObject().put("version", 1).put("platform", "FCM").put("token", token))
        }
    }

    /**
     * Clears Myono's notifications when the chat is open, only with the app in front: after Home the reply swapped into
     * the page cleared its own notification a few milliseconds after it arrived (09/12).
     */
    @PluginMethod
    fun clearNotifications(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                androidx.core.app.NotificationManagerCompat.from(context).cancelAll()
            }
            call.resolve()
        }
    }

    /**
     * The page says whether the chat is on screen, so its notifications stay quiet. A yes counts only from the trusted
     * page and only while the app is in front: after Home the page lives a few seconds more, and a reply swapped in then
     * said yes again and dropped its own notification (08/12). handleOnResume sets it back from the address.
     */
    @PluginMethod
    fun chatShown(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            CoachMessagingService.chatOnScreen = call.getBoolean("on") == true &&
                activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            call.resolve()
        }
    }

    /**
     * The tap on a notification (14/12): the page goes to a fixed address of the trusted origin chosen by the kind - a flame
     * its workout, a new follower «Notifiche», the coach the chat - never to an address that came with the message.
     */
    private fun openIfAsked(intent: Intent?) {
        val kind = intent?.getStringExtra(CoachMessagingService.OPEN_KIND) ?: return
        val target = intent.getStringExtra(CoachMessagingService.OPEN_TARGET)
        intent.removeExtra(CoachMessagingService.OPEN_KIND)
        intent.removeExtra(CoachMessagingService.OPEN_TARGET)
        val origin = config.getString("origin") ?: return
        val page = Uri.parse(origin).buildUpon().path(pathOfTap(kind, target)).build()
        if (page.scheme != "https") return
        bridge.webView.post { bridge.webView.loadUrl(page.toString()) }
    }

    /**
     * The path a tap opens: a flame or a workout with an id read as a UUID that workout, a plan that plan (the card a coach
     * sends, ready before the server sends it so one build serves both), otherwise «Notifiche»; a follower or a notice
     * «Notifiche»; anything else the chat.
     */
    private fun pathOfTap(kind: String, target: String?): String {
        val id = target?.let { runCatching { java.util.UUID.fromString(it) }.getOrNull() }
        return when (kind) {
            "flame", "activity" -> id?.let { "/activities/$it" } ?: "/notifiche"
            "plan" -> id?.let { "/plans/$it" } ?: "/notifiche"
            "follow", "notices" -> "/notifiche"
            else -> "/chat"
        }
    }

    override fun handleOnNewIntent(intent: Intent) {
        super.handleOnNewIntent(intent)
        openIfAsked(intent)
    }

    /** La chat sullo schermo, a app davanti: la notifica tace (CoachMessagingService). */
    private fun watchTheChat() {
        val url = bridge.webView.url?.let { Uri.parse(it) }
        CoachMessagingService.chatOnScreen = trusted(url) && (url?.path == "/chat" || url?.path?.startsWith("/chat/") == true)
    }

    override fun handleOnResume() {
        super.handleOnResume()
        bridge.webView.post { watchTheChat() }
    }

    private fun voiceOfThePhone(): Voice = voice ?: Voice(context).also { voice = it }

    /**
     * Ascolta una frase, per la chat vocale e la dettatura (25/11, Luca da Android: «implementa la chat vocale anche su
     * app android»). La WebView non ha il riconoscimento della voce del browser: lo fa il sistema ([Voice]), e alla pagina
     * torna solo il testo, che lei chiede con [voicePoll]. Solo la pagina fidata. Il permesso del microfono lo chiede
     * Android la prima volta, qui: negato, la pagina lo dice con la frase della dettatura. La lingua da un elenco chiuso.
     */
    @PluginMethod
    fun voiceStart(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (allowed) { listen(call); return@runOnUiThread }
            if (listening != null) { call.reject("Already asking", "BUSY"); return@runOnUiThread }
            listening = call
            try {
                microphone.launch(Manifest.permission.RECORD_AUDIO)
            } catch (_: Exception) {
                listening = null
                call.reject("Microphone not allowed", "PERMISSION")
            }
        }
    }

    private fun listen(call: PluginCall) {
        try {
            if (voiceOfThePhone().listen(Voice.language(call.getString("lang")))) {
                call.resolve(JSObject().put("listening", true))
            } else {
                call.reject("Recognition unavailable", "UNAVAILABLE")
            }
        } catch (_: Exception) {
            call.reject("Recognition unavailable", "UNAVAILABLE")
        }
    }

    /** Cosa ha capito finora il telefono, e se ha finito: state, partial, final, error ([Voice]). */
    @PluginMethod
    fun voicePoll(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            val now = voiceOfThePhone()
            call.resolve(JSObject().put("state", now.state).put("partial", now.partial).put("final", now.heard)
                .put("error", now.error))
        }
    }

    /** Smette di ascoltare: con abort butta quello che arriverebbe, senza tiene le ultime parole. */
    @PluginMethod
    fun voiceStop(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            // Una richiesta di ascolto ancora ferma sul permesso del microfono si chiude qui: senza, al «Consenti» il
            // telefono cominciava ad ascoltare per una pagina che aveva gia' smesso.
            listening?.reject("Stopped", "ABORTED")
            listening = null
            if (call.getBoolean("abort") == true) voice?.cancel() else voice?.stop()
            call.resolve()
        }
    }

    /**
     * Legge una frase ad alta voce con la voce del sistema, e risponde quando ha finito: done vero se l'ha detta tutta.
     * Solo la pagina fidata, la lingua dall'elenco chiuso, e al piu' [Voice.MOST_SPOKEN] caratteri.
     */
    @PluginMethod
    fun speak(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            val text = (call.getString("text") ?: "").take(Voice.MOST_SPOKEN)
            if (text.isBlank()) { call.resolve(JSObject().put("done", true)); return@runOnUiThread }
            voiceOfThePhone().speak(text, Voice.language(call.getString("lang"))) { whole ->
                call.resolve(JSObject().put("done", whole))
            }
        }
    }

    /** Tace subito. */
    @PluginMethod
    fun speakStop(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            voice?.stopSpeaking()
            call.resolve()
        }
    }

    /**
     * Il GPS di un'attivita' che corre, anche a schermo spento e con un'altra app davanti (lotto 5, 15/10): la pagina
     * della corsa lo accende a START e RIPRENDI, lo spegne a PAUSA e STOP, e lo butta a Salva ed Elimina. Solo la
     * pagina fidata, una chiave che e' un UUID, e il permesso della posizione gia' dato: qui non si chiede niente.
     * fresh dice alla pagina che i punti ripartono da 1 (una chiave nuova, o l'app chiusa nel frattempo).
     */
    @PluginMethod
    fun startRunTracking(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            val key = call.getString("key")
            if (!RunTrack.validKey(key)) { call.reject("Invalid key", "INVALID"); return@runOnUiThread }
            if (!RunTrackingService.canTrack(context)) { call.reject("Location not allowed", "PERMISSION"); return@runOnUiThread }
            val fresh = RunTrack.begin(key!!, System.currentTimeMillis())
            try {
                RunTrackingService.start(context)
            } catch (_: Exception) {
                RunTrack.stop(key, false)
                call.reject("Tracking unavailable", "UNAVAILABLE"); return@runOnUiThread
            }
            call.resolve(JSObject().put("tracking", true).put("fresh", fresh))
        }
    }

    @PluginMethod
    fun stopRunTracking(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            val key = call.getString("key")
            if (!RunTrack.validKey(key)) { call.reject("Invalid key", "INVALID"); return@runOnUiThread }
            RunTrack.stop(key!!, call.getBoolean("forget") ?: false)
            if (!RunTrack.active) RunTrackingService.stop(context)
            call.resolve()
        }
    }

    /** I punti dopo after, in ordine; active se il telefono segue ancora questa attivita'. peek: solo active. */
    @PluginMethod
    fun runFixes(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            val key = call.getString("key")
            if (!RunTrack.validKey(key)) { call.reject("Invalid key", "INVALID"); return@runOnUiThread }
            val following = RunTrack.following(key!!)
            if (call.getBoolean("peek") == true) {
                call.resolve(JSObject().put("active", following).put("fixes", JSArray()).put("more", false))
                return@runOnUiThread
            }
            val after = (call.getDouble("after") ?: 0.0).toLong()
            val (fixes, more) = RunTrack.after(key, after)
            val rows = JSArray()
            fixes.forEach { fix ->
                val row = JSObject().put("seq", fix.seq).put("t", fix.t).put("lat", fix.lat).put("lon", fix.lon)
                    .put("acc", fix.acc.toDouble())
                fix.spd?.let { row.put("spd", it.toDouble()) }
                rows.put(row)
            }
            call.resolve(JSObject().put("active", following).put("fixes", rows).put("more", more))
        }
    }

    private fun screenOn(on: Boolean) {
        activity.runOnUiThread {
            if (on) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /**
     * Apre Health Connect, dove l'atleta puo' collegare l'app che registra gli allenamenti.
     *
     * <p>Esiste per una frase: *"lo user medio non sa collegare Health a Health Connect"*. Ed e'
     * vero: su Android 14 e successivi Health Connect non e' un'app con un'icona, sta dentro alle
     * impostazioni di sistema, e la strada a parole e' "Impostazioni, cerca Health Connect, App e
     * dispositivi, tocca l'app, permessi di scrittura". Nessuno la fa leggendo una carta.
     *
     * <p>Non chiede permessi e non legge niente: apre una schermata. Due indirizzi perche' sono due
     * epoche - dentro al sistema da Android 14, un'app separata prima - e se nessuno dei due
     * risponde torna `opened: false` e la pagina rimette le istruzioni a parole, invece di lasciare
     * un bottone che non fa niente.
     *
     * <p>Il controllo sull'origine c'e' lo stesso: e' comunque una finestra aperta da una pagina.
     */
    @PluginMethod
    fun openHealthSettings(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            val targets = listOf(
                "android.health.connect.action.HEALTH_HOME_SETTINGS",
                "androidx.health.ACTION_HEALTH_CONNECT_SETTINGS"
            )
            for (action in targets) {
                try {
                    activity.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    call.resolve(JSObject().put("version", 1).put("opened", true))
                    return@runOnUiThread
                } catch (_: Exception) { /* La prossima, o nessuna. */ }
            }
            call.resolve(JSObject().put("version", 1).put("opened", false))
        }
    }

    /**
     * Chiede il permesso di leggere gli allenamenti, e basta: nessun dato attraversa il ponte.
     *
     * <p>Esiste perche' i permessi necessari sono due e appartengono a due padroni diversi: quello
     * di *scrivere* e' dell'app che registra gli allenamenti e nessuno puo' concederlo al posto suo,
     * quello di *leggere* e' nostro e finora si otteneva solo provando a leggere. Un atleta che
     * vuole sistemare i permessi prima, con calma, non aveva modo di farlo: doveva far fallire una
     * sincronizzazione per vedersi chiedere il permesso.
     *
     * <p>Niente conferma nostra prima di questa: non si legge niente, e la finestra del sistema
     * operativo *e'* la conferma. La conferma per ogni lettura resta dov'era, su {@code readSteps} e
     * {@code readWorkouts}, che sono le due che toccano davvero il magazzino.
     */
    @PluginMethod
    fun requestWorkoutAccess(call: PluginCall) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            if (pending != null) { call.reject("Read already active", "BUSY"); return@runOnUiThread }
            if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE) {
                call.reject("Health unavailable", "UNAVAILABLE"); return@runOnUiThread
            }
            pending = call
            pendingKind = ReadKind.GRANT
            deadline = scope.launch { delay(180_000); cancel("TIMEOUT") }
            scope.launch {
                try {
                    val granted = HealthConnectClient.getOrCreate(context)
                        .permissionController.getGrantedPermissions()
                    // Il sonno viaggia con gli allenamenti: sono i due permessi che si scoprono
                    // mancanti dopo, e chiederli in due finestre separate e' una domanda in piu'.
                    val wanted = workoutPermissions + sleepPermissions
                    if (granted.containsAll(wanted)) continueRead(call, granted)
                    else launcher.launch(wanted - granted)
                } catch (_: Exception) { cancel("READ_FAILED") }
            }
        }
    }

    @PluginMethod
    fun readSteps(call: PluginCall) {
        try { windows(call) } catch (_: Exception) { call.reject("Invalid read window", "INVALID"); return }
        beginRead(call, ReadKind.STEPS, stepPermissions)
    }

    /** Le calorie della giornata, con le finestre dei passi: la pagina le unisce ai giorni dei passi prima di mandarli. */
    @PluginMethod
    fun readEnergy(call: PluginCall) {
        try { windows(call) } catch (_: Exception) { call.reject("Invalid read window", "INVALID"); return }
        beginRead(call, ReadKind.ENERGY, dayEnergyPermissions)
    }

    /**
     * Le sette notti, con le finestre che il server ha calcolato per il sonno.
     *
     * <p>Non quelle dei passi: una notte attraversa la mezzanotte, e dentro a un giorno solare si
     * spezzerebbe in due. Le finestre arrivano dal biglietto, durano diciotto ore e stanno sotto il
     * tetto di ventisei che {@code windows} accetta, quindi si leggono con lo stesso codice.
     */
    @PluginMethod
    fun readSleep(call: PluginCall) {
        try { windows(call) } catch (_: Exception) { call.reject("Invalid read window", "INVALID"); return }
        beginRead(call, ReadKind.SLEEP, sleepPermissions)
    }

    @PluginMethod
    fun readWorkouts(call: PluginCall) {
        try { workoutWindow(call) } catch (_: Exception) { call.reject("Invalid read window", "INVALID"); return }
        beginRead(call, ReadKind.WORKOUTS, workoutPermissions)
    }

    /**
     * Il battito di un allenamento (05/12, Luca: «Battito e grafici da Salute strada A»): una lettura per allenamento, con
     * le altre (una per volta), e solo di quelli che il server ha chiesto.
     */
    @PluginMethod
    fun readHeartRate(call: PluginCall) {
        try { workoutSpan(call) } catch (_: Exception) { call.reject("Invalid read window", "INVALID"); return }
        beginRead(call, ReadKind.HEART_RATE, heartRatePermissions)
    }

    /**
     * Every series of one workout the server asked for (13/12): heart rate, speed, cadence, power, altitude and distance,
     * from any app that wrote to Health Connect, one read at a time like the heart rate.
     */
    @PluginMethod
    fun readWorkoutSeries(call: PluginCall) {
        try { workoutSpan(call); seriesSessionId(call) } catch (_: Exception) { call.reject("Invalid read window", "INVALID"); return }
        beginRead(call, ReadKind.SERIES, seriesPermissions)
    }

    /** The exercise session id the workout was sent with (its metadata.id), or null when the page sent none. */
    private fun seriesSessionId(call: PluginCall): String? {
        val id = call.getString("externalId") ?: return null
        require(id.matches(Regex("[A-Za-z0-9._:-]{1,120}")))
        return id
    }

    /** Resting heart rate and HRV of each day (09/12), on the server's calendar days. */
    @PluginMethod
    fun readHeartDays(call: PluginCall) {
        try { windows(call) } catch (_: Exception) { call.reject("Invalid read window", "INVALID"); return }
        beginRead(call, ReadKind.HEART_DAYS, heartDayPermissions)
    }

    private fun beginRead(call: PluginCall, kind: ReadKind, requested: Set<String>) {
        activity.runOnUiThread {
            if (!trustedPage()) { call.reject("Origin refused", "ORIGIN"); return@runOnUiThread }
            if (pending != null) { call.reject("Read already active", "BUSY"); return@runOnUiThread }
            if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE) {
                call.reject("Health unavailable", "UNAVAILABLE"); return@runOnUiThread
            }
            pending = call
            pendingKind = kind
            deadline = scope.launch { delay(180_000); cancel("TIMEOUT") }
            // Fino al 20/10 qui c'era una conferma nostra, «Conferma accesso ai dati salute», prima di ogni lettura -
            // anche di quella automatica all'apertura: quattro popup a ogni sincronizzazione. Davide e Luca: «Non deve
            // apparire un pop-up ogni volta che importiamo un dato. Una volta che l'utente ha consentito, i pop-up
            // rimangono in vigore per sempre». Il permesso lo chiede il sistema, una volta (authorizeRead), e dal 23/11
            // per tutta la sincronizzazione insieme (alsoAsked).
            authorizeRead(call, kind, requested + alsoAsked(call))
        }
    }

    /**
     * I permessi del resto della sincronizzazione, dall'elenco `ask` della pagina (23/11): la prima lettura li chiede tutti in
     * una schermata, invece di una per passi, calorie, sonno e allenamenti - un cambio di pagina fra l'una e l'altra perdeva
     * la lettura, e il sonno di Davide al primo accesso non arrivava mai (Luca: «non è accettabile un processo così lento e
     * macchinoso sopratutto al primo accesso»). Solo nomi da un elenco chiuso; una pagina di prima non lo manda.
     * `continueRead` guarda poi solo i permessi della lettura in corso.
     */
    private fun alsoAsked(call: PluginCall): Set<String> {
        // filterIsInstance: toList fa un cast che non controlla niente, e un numero nell'elenco fermava l'app piu' avanti.
        val ask = try { call.getArray("ask")?.toList<Any>()?.filterIsInstance<String>() } catch (_: Exception) { null }
            ?: return emptySet()
        return buildSet {
            ask.take(6).forEach { one ->
                when (one) {
                    "steps" -> addAll(stepPermissions)
                    "energy" -> addAll(dayEnergyPermissions)
                    "sleep" -> addAll(sleepPermissions)
                    "workouts" -> addAll(workoutPermissions)
                    "heart" -> addAll(heartDayPermissions)
                }
            }
        }
    }

    /**
     * Il permesso di Health Connect, chiesto solo per quello che non e' mai stato chiesto.
     *
     * <p>La schermata di sistema si apre la prima volta e poi mai piu' per gli stessi permessi, come il foglio di
     * HealthKit: un si' vale per sempre, un no resta un no (si ritira dalle impostazioni o con il bottone dei permessi
     * negati, `requestWorkoutAccess`). Un dato nuovo - le calorie, il 20/10 - fa aprire la schermata solo per lui.
     * L'origine della pagina si controlla prima e dopo: il documento non apre questa strada da solo.
     */
    private fun authorizeRead(call: PluginCall, kind: ReadKind, requested: Set<String>) {
        scope.launch {
            if (pending !== call || pendingKind != kind || !trustedPage()) {
                if (pending === call) cancel("ORIGIN")
                return@launch
            }
            try {
                val granted = HealthConnectClient.getOrCreate(context)
                    .permissionController.getGrantedPermissions()
                val ask = notYetAsked(requested - granted)
                if (ask.isEmpty()) continueRead(call, granted)
                else {
                    rememberAsked(ask)
                    launcher.launch(ask)
                }
            } catch (_: Exception) { cancel("READ_FAILED") }
        }
    }

    /**
     * I permessi gia' chiesti. Fino al 22/11 qui si portava dentro anche il file del nome di prima: con l'identificativo
     * nuovo (app.myono.mobile) l'app e' un'altra, nuova sul telefono, e quel file non c'e' mai.
     */
    private val askedPrefs by lazy { context.getSharedPreferences("myono-health", Context.MODE_PRIVATE) }

    /** I permessi che questa app non ha mai chiesto: solo nomi di permesso, niente dati di salute. */
    private fun notYetAsked(missing: Set<String>): Set<String> =
        missing - askedPrefs.getStringSet("asked", emptySet()).orEmpty()

    private fun rememberAsked(permissions: Set<String>) {
        val asked = askedPrefs.getStringSet("asked", emptySet()).orEmpty() + permissions
        askedPrefs.edit().putStringSet("asked", asked).apply()
    }

    private fun continueRead(call: PluginCall, granted: Set<String>) {
        when (pendingKind) {
            ReadKind.STEPS -> if (granted.containsAll(stepPermissions)) readStepsNow(call)
                else cancel("PERMISSION")
            ReadKind.ENERGY -> if (granted.any { it in dayEnergyPermissions }) readEnergyNow(call, granted)
                else cancel("PERMISSION")
            ReadKind.SLEEP -> if (granted.containsAll(sleepPermissions)) readSleepNow(call)
                else cancel("PERMISSION")
            ReadKind.HEART_RATE -> if (granted.containsAll(heartRatePermissions)) readHeartRateNow(call)
                else cancel("PERMISSION")
            ReadKind.SERIES -> if (granted.any { it in seriesPermissions }) readWorkoutSeriesNow(call, granted)
                else cancel("PERMISSION")
            ReadKind.HEART_DAYS -> if (granted.any { it in heartDayPermissions }) readHeartDaysNow(call, granted)
                else cancel("PERMISSION")
            ReadKind.WORKOUTS -> {
                val required = HealthPermission.getReadPermission(ExerciseSessionRecord::class)
                if (required in granted) readWorkoutsNow(call, granted) else cancel("PERMISSION")
            }
            // Un rifiuto qui non e' un errore: l'atleta ha risposto "no" a una domanda che gli
            // abbiamo fatto noi. Torna com'e' andata, e la pagina lo dice senza allarmi.
            ReadKind.GRANT -> finish(call, JSObject().put("version", 1).put("granted",
                HealthPermission.getReadPermission(ExerciseSessionRecord::class) in granted))
            null -> cancel("READ_FAILED")
        }
    }

    private fun readStepsNow(call: PluginCall) {
        readJob = scope.launch {
            try {
                val plan = windows(call)
                val rows = withTimeout(30_000) {
                    withContext(Dispatchers.IO) {
                        val client = HealthConnectClient.getOrCreate(context)
                        check(client.permissionController.getGrantedPermissions().containsAll(stepPermissions))
                        val result = JSArray()
                        for (window in plan) {
                            // Aggregate uses platform source-priority deduplication; never sum raw records.
                            val total = client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL),
                                TimeRangeFilter.between(window.start, window.end)))[StepsRecord.COUNT_TOTAL]
                            if (total != null) {
                                require(total in 0L..200000L)
                                result.put(JSObject().put("date", window.date).put("steps", total))
                            }
                        }
                        result
                    }
                }
                finish(call, JSObject().put("version", 1).put("provider", "HEALTH_CONNECT")
                    .put("days", rows))
            } catch (_: TimeoutCancellationException) { if (pending === call) cancel("TIMEOUT") }
              catch (_: CancellationException) { /* Navigation already rejected the pending call. */ }
              catch (_: SecurityException) { if (pending === call) cancel("PERMISSION") }
              catch (_: Exception) { if (pending === call) cancel("READ_FAILED") }
        }
    }

    /** Le calorie attive e a riposo di ogni giorno, dall'aggregato della piattaforma; solo quelle concesse. */
    private fun readEnergyNow(call: PluginCall, granted: Set<String>) {
        readJob = scope.launch {
            try {
                val plan = windows(call)
                val rows = withTimeout(30_000) {
                    withContext(Dispatchers.IO) {
                        val client = HealthConnectClient.getOrCreate(context)
                        val metrics = buildSet<AggregateMetric<*>> {
                            if (HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class) in granted)
                                add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                            if (HealthPermission.getReadPermission(BasalMetabolicRateRecord::class) in granted)
                                add(BasalMetabolicRateRecord.BASAL_CALORIES_TOTAL)
                        }
                        val result = JSArray()
                        for (window in plan) {
                            val aggregate = client.aggregate(AggregateRequest(metrics,
                                TimeRangeFilter.between(window.start, window.end)))
                            val day = JSObject().put("date", window.date)
                            var any = false
                            // Fuori dai tetti del server o assenti restano fuori: null non e' zero.
                            aggregate[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
                                ?.takeIf { it.isFinite() && it in 0.0..20_000.0 }
                                ?.let { day.put("activeKcal", Math.round(it).toInt()); any = true }
                            aggregate[BasalMetabolicRateRecord.BASAL_CALORIES_TOTAL]?.inKilocalories
                                ?.takeIf { it.isFinite() && it in 0.0..10_000.0 }
                                ?.let { day.put("basalKcal", Math.round(it).toInt()); any = true }
                            if (any) result.put(day)
                        }
                        result
                    }
                }
                finish(call, JSObject().put("version", 1).put("provider", "HEALTH_CONNECT")
                    .put("days", rows))
            } catch (_: TimeoutCancellationException) { if (pending === call) cancel("TIMEOUT") }
              catch (_: CancellationException) { /* Navigation already rejected the pending call. */ }
              catch (_: SecurityException) { if (pending === call) cancel("PERMISSION") }
              catch (_: Exception) { if (pending === call) cancel("READ_FAILED") }
        }
    }

    /** A total per night from the platform's aggregate and, since 15/12, its stages (sleepStages): no sample crosses the bridge. */
    private fun readSleepNow(call: PluginCall) {
        readJob = scope.launch {
            try {
                val plan = windows(call)
                val rows = withTimeout(30_000) {
                    withContext(Dispatchers.IO) {
                        val client = HealthConnectClient.getOrCreate(context)
                        check(client.permissionController.getGrantedPermissions()
                            .containsAll(sleepPermissions))
                        val result = JSArray()
                        for (window in plan) {
                            val total = client.aggregate(AggregateRequest(
                                setOf(SleepSessionRecord.SLEEP_DURATION_TOTAL),
                                TimeRangeFilter.between(window.start, window.end)
                            ))[SleepSessionRecord.SLEEP_DURATION_TOTAL]
                            if (total != null) {
                                val minutes = total.toMinutes()
                                require(minutes in 0..1200)
                                val night = JSObject().put("date", window.date).put("minutes", minutes.toInt())
                                sleepStages(client, window)?.let { night.put("stages", it) }
                                result.put(night)
                            }
                        }
                        result
                    }
                }
                finish(call, JSObject().put("version", 1).put("provider", "HEALTH_CONNECT")
                    .put("nights", rows))
            } catch (_: TimeoutCancellationException) { if (pending === call) cancel("TIMEOUT") }
              catch (_: CancellationException) { /* Navigation already rejected the pending call. */ }
              catch (_: SecurityException) { if (pending === call) cancel("PERMISSION") }
              catch (_: Exception) { if (pending === call) cancel("READ_FAILED") }
        }
    }

    /**
     * Resting heart rate and HRV of each day: the platform's average for the resting rate, and the HRV records averaged here
     * (Health Connect has no aggregate for them), read a page at a time up to [MAX_HRV_RECORDS]. Only what was granted; a
     * value out of the server's bounds stays out.
     */
    private fun readHeartDaysNow(call: PluginCall, granted: Set<String>) {
        readJob = scope.launch {
            try {
                val plan = windows(call)
                val rows = withTimeout(30_000) {
                    withContext(Dispatchers.IO) {
                        val client = HealthConnectClient.getOrCreate(context)
                        val resting = HealthPermission.getReadPermission(RestingHeartRateRecord::class) in granted
                        val hrv = HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class) in granted
                        val beats = HealthPermission.getReadPermission(HeartRateRecord::class) in granted
                        val result = JSArray()
                        for (window in plan) {
                            val range = TimeRangeFilter.between(window.start, window.end)
                            val day = JSObject().put("date", window.date)
                            var any = false
                            if (resting) {
                                client.aggregate(AggregateRequest(setOf(RestingHeartRateRecord.BPM_AVG), range))[
                                    RestingHeartRateRecord.BPM_AVG]
                                    ?.takeIf { it in 25L..130L }
                                    ?.let { day.put("restingBpm", it.toInt()); any = true }
                            }
                            if (hrv) {
                                averageRmssd(client, range)?.takeIf { it.isFinite() && it in 1.0..300.0 }
                                    ?.let { day.put("hrvMs", Math.round(it).toInt()); any = true }
                            }
                            if (beats) {
                                dayBands(client, window)?.let { day.put("bands", it); any = true }
                            }
                            if (any) result.put(day)
                        }
                        result
                    }
                }
                finish(call, JSObject().put("version", 1).put("provider", "HEALTH_CONNECT")
                    .put("days", rows))
            } catch (_: TimeoutCancellationException) { if (pending === call) cancel("TIMEOUT") }
              catch (_: CancellationException) { /* Navigation already rejected the pending call. */ }
              catch (_: SecurityException) { if (pending === call) cancel("PERMISSION") }
              catch (_: Exception) { if (pending === call) cancel("READ_FAILED") }
        }
    }

    /**
     * The lowest and highest heart rate of each two hours of a day from its midnight (15/12, the home's heart tile; the same on
     * iPhone): twelve places, a slot with no reading or out of the server's bounds empty. Null when no slot has one.
     */
    private suspend fun dayBands(client: HealthConnectClient, window: Window): JSArray? {
        val groups = client.aggregateGroupByDuration(AggregateGroupByDurationRequest(
            metrics = setOf(HeartRateRecord.BPM_MIN, HeartRateRecord.BPM_MAX),
            timeRangeFilter = TimeRangeFilter.between(window.start, window.end),
            timeRangeSlicer = Duration.ofHours(2)
        ))
        val slots = arrayOfNulls<JSObject>(12)
        for (group in groups) {
            val slot = (Duration.between(window.start, group.startTime).seconds / 7200).toInt()
            val low = group.result[HeartRateRecord.BPM_MIN] ?: continue
            val high = group.result[HeartRateRecord.BPM_MAX] ?: continue
            if (slot !in 0..11 || low !in 25L..250L || high !in 25L..250L || low > high) continue
            slots[slot] = JSObject().put("min", low.toInt()).put("max", high.toInt())
        }
        if (slots.all { it == null }) return null
        val result = JSArray()
        slots.forEach { result.put(it ?: JSONObject.NULL) }
        return result
    }

    /**
     * The night as stretches of one stage, in minutes from the window's start (15/12, the sleep in steps; the same rule on iPhone).
     * Every minute takes the strongest stage written on it - deep and REM over awake, awake over light, light over a sleep with no
     * stage - so two apps writing the same night do not stack; the awake minutes before falling asleep and after waking are left
     * out. Null when the night has no stage, or more than the server's 240 stretches.
     */
    private suspend fun sleepStages(client: HealthConnectClient, window: Window): JSArray? {
        val length = minOf(1080L, Duration.between(window.start, window.end).toMinutes()).toInt()
        if (length <= 0) return null
        val minute = IntArray(length)
        val sessions = client.readRecords(ReadRecordsRequest(
            recordType = SleepSessionRecord::class,
            timeRangeFilter = TimeRangeFilter.between(window.start, window.end),
            pageSize = 50
        )).records
        for (session in sessions) {
            for (stage in session.stages) {
                val code = stageCode(stage.stage)
                if (code == 0) continue
                val from = maxOf(0L, Duration.between(window.start, stage.startTime).toMinutes()).toInt()
                val to = minOf(length.toLong(), (Duration.between(window.start, stage.endTime).seconds + 59) / 60).toInt()
                for (i in from until to) if (code > minute[i]) minute[i] = code
            }
        }
        val names = arrayOf("", "CORE", "CORE", "AWAKE", "REM", "DEEP")
        val stretches = mutableListOf<Triple<String, Int, Int>>()
        for (i in 0 until length) {
            val code = minute[i]
            if (code == 0) continue
            val last = stretches.lastOrNull()
            if (last != null && last.first == names[code] && last.third == i) {
                stretches[stretches.size - 1] = Triple(last.first, last.second, i + 1)
            } else {
                stretches.add(Triple(names[code], i, i + 1))
            }
        }
        while (stretches.firstOrNull()?.first == "AWAKE") stretches.removeAt(0)
        while (stretches.lastOrNull()?.first == "AWAKE") stretches.removeAt(stretches.size - 1)
        if (stretches.isEmpty() || stretches.size > 240) return null
        val result = JSArray()
        stretches.forEach { result.put(JSObject().put("stage", it.first).put("from", it.second).put("to", it.third)) }
        return result
    }

    /** 1 asleep with no stage and 2 light, both «CORE»; 3 awake (in bed or out of it), 4 REM, 5 deep. The order is the strength. */
    private fun stageCode(stage: Int): Int = when (stage) {
        SleepSessionRecord.STAGE_TYPE_SLEEPING -> 1
        SleepSessionRecord.STAGE_TYPE_LIGHT -> 2
        SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
        SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> 3
        SleepSessionRecord.STAGE_TYPE_REM -> 4
        SleepSessionRecord.STAGE_TYPE_DEEP -> 5
        else -> 0
    }

    private suspend fun averageRmssd(client: HealthConnectClient, range: TimeRangeFilter): Double? {
        var total = 0.0
        var count = 0
        var read = 0
        var pageToken: String? = null
        do {
            val response = client.readRecords(ReadRecordsRequest(
                recordType = HeartRateVariabilityRmssdRecord::class,
                timeRangeFilter = range,
                pageSize = 500,
                pageToken = pageToken
            ))
            for (record in response.records) {
                val value = record.heartRateVariabilityMillis
                if (value.isFinite() && value > 0) { total += value; count++ }
            }
            read += response.records.size
            pageToken = response.pageToken
        } while (pageToken != null && response.records.isNotEmpty() && read < MAX_HRV_RECORDS)
        return if (count > 0) total / count else null
    }

    /**
     * Le medie del battito a passi di qualche secondo, dall'inizio dell'allenamento: cinque secondi, o piu' larghi quanto
     * serve a stare in [MAX_HEART_POINTS] (un'ora sono 720 punti). I battiti di Health Connect si leggono a pagine e si
     * sommano per passo, senza tenerli; un passo senza battiti non c'e', un valore impossibile nemmeno. Di tutte le app,
     * come su iPhone: l'allenamento qui non c'e', solo il suo inizio e la sua fine.
     */
    private fun readHeartRateNow(call: PluginCall) {
        readJob = scope.launch {
            try {
                val span = workoutSpan(call)
                val result = withTimeout(60_000) {
                    withContext(Dispatchers.IO) {
                        val client = HealthConnectClient.getOrCreate(context)
                        val seconds = Duration.between(span.start, span.end).seconds
                        val step = maxOf(5L, (seconds + MAX_HEART_POINTS) / MAX_HEART_POINTS)
                        val buckets = (seconds / step + 1).toInt()
                        val sums = DoubleArray(buckets)
                        val counts = IntArray(buckets)
                        var read = 0
                        var pageToken: String? = null
                        do {
                            val response = client.readRecords(ReadRecordsRequest(
                                recordType = HeartRateRecord::class,
                                timeRangeFilter = TimeRangeFilter.between(span.start, span.end),
                                pageSize = 1000,
                                pageToken = pageToken
                            ))
                            for (record in response.records) for (sample in record.samples) {
                                if (sample.time < span.start || sample.time > span.end ||
                                    sample.beatsPerMinute !in 25L..250L) continue
                                val index = (Duration.between(span.start, sample.time).seconds / step).toInt()
                                if (index !in 0 until buckets) continue
                                sums[index] += sample.beatsPerMinute.toDouble()
                                counts[index]++
                                read++
                            }
                            pageToken = response.pageToken
                        } while (pageToken != null && read < MAX_HEART_SAMPLES)
                        val offsets = JSArray()
                        val beats = JSArray()
                        for (index in 0 until buckets) {
                            if (counts[index] == 0) continue
                            offsets.put(index * step)
                            beats.put(Math.round(sums[index] / counts[index]).toInt())
                        }
                        Pair(offsets, beats)
                    }
                }
                finish(call, JSObject().put("version", 1).put("provider", "HEALTH_CONNECT")
                    .put("offsets", result.first).put("heartRate", result.second))
            } catch (_: TimeoutCancellationException) { if (pending === call) cancel("TIMEOUT") }
              catch (_: CancellationException) { /* Navigation already rejected the pending call. */ }
              catch (_: SecurityException) { if (pending === call) cancel("PERMISSION") }
              catch (_: Exception) { if (pending === call) cancel("READ_FAILED") }
        }
    }

    /** Per-bucket sums of one series. */
    private class SeriesBuckets(size: Int) {
        val sums = DoubleArray(size)
        val counts = IntArray(size)
        fun add(index: Int, value: Double) { sums[index] += value; counts[index]++ }
        fun any() = counts.any { it > 0 }
        fun mean(index: Int): Double? = if (counts[index] > 0) sums[index] / counts[index] else null
    }

    /**
     * One series read from every app, kept apart for the app that recorded the session: when two apps wrote the same
     * workout (a watch and the phone), the session's own app wins, so samples are not mixed or distance counted twice.
     */
    private class SeriesSources(size: Int) {
        val own = SeriesBuckets(size)
        val other = SeriesBuckets(size)
        fun any() = own.any() || other.any()
        fun chosen() = if (own.any()) own else other
    }

    /** Metres and covered seconds per bucket, for the cumulative distance and the speed derived from it. */
    private class SeriesTrack(size: Int) {
        val meters = DoubleArray(size)
        val seconds = DoubleArray(size)
        val seen = BooleanArray(size)
        fun add(index: Int, metres: Double, covered: Double) { meters[index] += metres; seconds[index] += covered; seen[index] = true }
        fun any() = seen.any { it }
    }

    /**
     * Reads one workout's series into buckets of `step` seconds from its start, like [readHeartRateNow]: the step is five
     * seconds or wider to stay within [MAX_SERIES_POINTS]. Every series stays null where nothing was recorded, and a value
     * out of the server's bounds never enters. Health Connect has no ground contact, vertical oscillation or stride length.
     */
    private fun readWorkoutSeriesNow(call: PluginCall, granted: Set<String>) {
        readJob = scope.launch {
            try {
                val span = workoutSpan(call)
                val sessionId = seriesSessionId(call)
                val result = withTimeout(60_000) {
                    withContext(Dispatchers.IO) {
                        workoutSeries(HealthConnectClient.getOrCreate(context), span, sessionId, granted)
                    }
                }
                finish(call, result)
            } catch (_: TimeoutCancellationException) { if (pending === call) cancel("TIMEOUT") }
              catch (_: CancellationException) { /* Navigation already rejected the pending call. */ }
              catch (_: SecurityException) { if (pending === call) cancel("PERMISSION") }
              catch (_: Exception) { if (pending === call) cancel("READ_FAILED") }
        }
    }

    /**
     * The series themselves. The session (by its id) gives the app that recorded it, the sport for the cadence and the
     * route: the route's coordinates stay in this function, only altitude and distance numbers leave it. A record type
     * that fails to read leaves its series null instead of failing the others.
     */
    private suspend fun workoutSeries(client: HealthConnectClient, span: WorkoutWindow, sessionId: String?,
        granted: Set<String>): JSObject {
        val seconds = Duration.between(span.start, span.end).seconds
        val step = maxOf(5L, (seconds + MAX_SERIES_POINTS) / MAX_SERIES_POINTS)
        val size = (seconds / step + 1).toInt()
        val range = TimeRangeFilter.between(span.start, span.end)
        fun readable(type: KClass<out HealthRecord>) = HealthPermission.getReadPermission(type) in granted
        fun bucket(time: Instant): Int? {
            if (time < span.start || time > span.end) return null
            val index = (Duration.between(span.start, time).seconds / step).toInt()
            return if (index in 0 until size) index else null
        }

        val session = if (sessionId != null && readable(ExerciseSessionRecord::class))
            orNull { client.readRecord(ExerciseSessionRecord::class, sessionId).record } else null
        val origin = session?.metadata?.dataOrigin?.packageName
        fun own(record: HealthRecord) = origin != null && record.metadata.dataOrigin.packageName == origin

        val heart = SeriesSources(size)
        if (readable(HeartRateRecord::class)) eachRecord(client, HeartRateRecord::class, range) { record ->
            val into = if (own(record)) heart.own else heart.other
            for (sample in record.samples) {
                if (sample.beatsPerMinute !in 25L..250L) continue
                bucket(sample.time)?.let { into.add(it, sample.beatsPerMinute.toDouble()) }
            }
            record.samples.size
        }
        val speed = SeriesSources(size)
        if (readable(SpeedRecord::class)) eachRecord(client, SpeedRecord::class, range) { record ->
            val into = if (own(record)) speed.own else speed.other
            for (sample in record.samples) {
                val value = sample.speed.inMetersPerSecond
                if (!value.isFinite() || value !in 0.0..30.0) continue
                bucket(sample.time)?.let { into.add(it, value) }
            }
            record.samples.size
        }
        // Steps per minute for running and the rest, pedal rpm for cycling; with no session, pedalling only if no steps.
        val cycling = session?.let { sport(it.exerciseType) == "CYCLING" }
        val cadence = SeriesSources(size)
        if (cycling != true && readable(StepsCadenceRecord::class))
            eachRecord(client, StepsCadenceRecord::class, range) { record ->
                val into = if (own(record)) cadence.own else cadence.other
                for (sample in record.samples) {
                    if (!sample.rate.isFinite() || sample.rate !in 0.0..250.0) continue
                    bucket(sample.time)?.let { into.add(it, sample.rate) }
                }
                record.samples.size
            }
        if (cycling != false && !cadence.any() && readable(CyclingPedalingCadenceRecord::class))
            eachRecord(client, CyclingPedalingCadenceRecord::class, range) { record ->
                val into = if (own(record)) cadence.own else cadence.other
                for (sample in record.samples) {
                    val value = sample.revolutionsPerMinute
                    if (!value.isFinite() || value !in 0.0..250.0) continue
                    bucket(sample.time)?.let { into.add(it, value) }
                }
                record.samples.size
            }
        val power = SeriesSources(size)
        if (readable(PowerRecord::class)) eachRecord(client, PowerRecord::class, range) { record ->
            val into = if (own(record)) power.own else power.other
            for (sample in record.samples) {
                val value = sample.power.inWatts
                if (!value.isFinite() || value !in 0.0..2500.0) continue
                bucket(sample.time)?.let { into.add(it, value) }
            }
            record.samples.size
        }

        // Distance intervals spread over the buckets they cover, in proportion to time.
        val ownTrack = SeriesTrack(size)
        val otherTrack = SeriesTrack(size)
        if (readable(DistanceRecord::class)) eachRecord(client, DistanceRecord::class, range) { record ->
            val metres = record.distance.inMeters
            if (metres.isFinite() && metres in 0.0..1_000_000.0) {
                val into = if (own(record)) ownTrack else otherTrack
                val total = Duration.between(record.startTime, record.endTime).toMillis()
                if (total <= 0) bucket(record.startTime)?.let { into.add(it, metres, 0.0) }
                else {
                    val from = maxOf(record.startTime, span.start)
                    val to = minOf(record.endTime, span.end)
                    val first = bucket(from)
                    val last = bucket(to)
                    if (to > from && first != null && last != null) {
                        for (index in first..last) {
                            val bucketStart = span.start.plusSeconds(index * step)
                            val bucketEnd = bucketStart.plusSeconds(step)
                            val overlap = Duration.between(maxOf(from, bucketStart), minOf(to, bucketEnd)).toMillis()
                            if (overlap > 0) into.add(index, metres * overlap / total, overlap / 1000.0)
                        }
                    }
                }
            }
            1
        }

        // The route only when Health Connect hands it over; ConsentRequired or NoData leave altitude null.
        val route = (session?.exerciseRouteResult as? ExerciseRouteResult.Data)?.exerciseRoute?.route.orEmpty()
            .sortedBy { it.time }
        val altitude = SeriesBuckets(size)
        for (point in route) {
            val metres = point.altitude?.inMeters ?: continue
            if (!metres.isFinite() || metres !in -500.0..9000.0) continue
            bucket(point.time)?.let { altitude.add(it, metres) }
        }
        var track = if (ownTrack.any()) ownTrack else otherTrack
        if (!track.any() && route.size > 1) {
            val fromRoute = SeriesTrack(size)
            val result = FloatArray(1)
            for (index in 1 until route.size) {
                val a = route[index - 1]
                val b = route[index]
                val covered = Duration.between(a.time, b.time).toMillis() / 1000.0
                if (covered <= 0) continue
                android.location.Location.distanceBetween(a.latitude, a.longitude, b.latitude, b.longitude, result)
                val metres = result[0].toDouble()
                if (!metres.isFinite() || metres < 0 || metres / covered > 30) continue
                bucket(b.time)?.let { fromRoute.add(it, metres, covered) }
            }
            track = fromRoute
        }

        val heartRate = heart.chosen()
        val speedFound = speed.any()
        val speedRate = speed.chosen()
        val cadenceRate = cadence.chosen()
        val powerRate = power.chosen()
        val keys = listOf("heartRate", "speed", "cadence", "power", "altitude", "distance")
        val columns = keys.map { JSArray() }
        val found = IntArray(keys.size)
        val offsets = JSArray()
        var cumulative = 0.0
        for (index in 0 until size) {
            cumulative += track.meters[index]
            val derived = if (track.seen[index] && track.seconds[index] >= 1.0)
                (track.meters[index] / track.seconds[index]).takeIf { it.isFinite() && it in 0.0..30.0 } else null
            val values = listOf<Any?>(
                heartRate.mean(index)?.let { Math.round(it).toInt() },
                (if (speedFound) speedRate.mean(index) else derived)?.let { Math.round(it * 1000) / 1000.0 },
                cadenceRate.mean(index)?.let { Math.round(it).toInt() },
                powerRate.mean(index)?.let { Math.round(it).toInt() },
                altitude.mean(index)?.let { Math.round(it * 10) / 10.0 },
                if (track.seen[index] && cumulative.isFinite()) Math.round(cumulative * 10) / 10.0 else null
            )
            if (values.all { it == null }) continue
            offsets.put((index * step).toInt())
            values.forEachIndexed { column, value ->
                columns[column].put(value ?: JSONObject.NULL)
                if (value != null) found[column]++
            }
        }
        val empty = { JSArray().apply { repeat(offsets.length()) { put(JSONObject.NULL) } } }
        val result = JSObject().put("version", 1).put("provider", "HEALTH_CONNECT").put("step", step.toInt())
            .put("offsets", offsets)
        val counts = JSObject()
        keys.forEachIndexed { column, key -> result.put(key, columns[column]); counts.put(key, found[column]) }
        for (key in listOf("groundContact", "verticalOscillation", "strideLength")) {
            result.put(key, empty())
            counts.put(key, 0)
        }
        return result.put("found", counts)
    }

    /** Every record of one type in the window, from every app, a page at a time up to [MAX_SERIES_SAMPLES] samples. */
    private suspend fun <T : HealthRecord> eachRecord(client: HealthConnectClient, type: KClass<T>,
        range: TimeRangeFilter, use: (T) -> Int) {
        try {
            var read = 0
            var pageToken: String? = null
            do {
                val response = client.readRecords(ReadRecordsRequest(
                    recordType = type,
                    timeRangeFilter = range,
                    pageSize = 1000,
                    pageToken = pageToken
                ))
                for (record in response.records) read += use(record)
                pageToken = response.pageToken
            } while (pageToken != null && response.records.isNotEmpty() && read < MAX_SERIES_SAMPLES)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { /* This series stays null; the others still arrive. */ }
    }

    /** A read whose failure means "not there", without swallowing a cancellation. */
    private suspend fun <T> orNull(read: suspend () -> T): T? = try {
        read()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    /**
     * La marca dell'app che ha registrato l'allenamento, dal nome del suo pacchetto, o null (05/12, Luca: «Etichetta
     * myono+salute o myono+garmin, myono+suunto ecc»). Solo una chiave di [BRAND_MARKS]: il pacchetto non attraversa il
     * ponte (scan S-164).
     */
    private fun brandOf(packageName: String): String? {
        val name = packageName.lowercase()
        return BRAND_MARKS.firstOrNull { name.contains(it) }
    }

    private fun readWorkoutsNow(call: PluginCall, granted: Set<String>) {
        readJob = scope.launch {
            try {
                val window = workoutWindow(call)
                val result = withTimeout(150_000) {
                    withContext(Dispatchers.IO) {
                        val client = HealthConnectClient.getOrCreate(context)
                        val sessions = mutableListOf<ExerciseSessionRecord>()
                        var pageToken: String? = null
                        do {
                            val response = client.readRecords(ReadRecordsRequest(
                                recordType = ExerciseSessionRecord::class,
                                // Un giorno oltre il fondo della finestra: una sessione che finisce
                                // dopo l'istante della lettura - perche' e' in corso, o perche'
                                // l'app che l'ha scritta e' avanti con l'orologio - altrimenti non
                                // verrebbe nemmeno letta, e cio' che non si legge non si puo'
                                // nemmeno scartare con cognizione. Chi decide resta workoutRow, e
                                // decide sull'inizio.
                                timeRangeFilter = TimeRangeFilter.between(
                                    window.start, window.end.plus(Duration.ofDays(1))),
                                ascendingOrder = false,
                                pageSize = minOf(100, MAX_WORKOUTS - sessions.size),
                                pageToken = pageToken
                            ))
                            sessions.addAll(response.records)
                            pageToken = response.pageToken
                        } while (pageToken != null && sessions.size < MAX_WORKOUTS)
                        val truncated = pageToken != null
                        // Cominciate dentro la finestra ma non ancora finite: si contano e non si
                        // importano. Un allenamento a meta' entrerebbe con durata e distanza di
                        // meta' lavoro; arriva intero alla lettura successiva.
                        //
                        // Ma si contano, e questa e' la parte che mancava: prima sparivano in
                        // silenzio, e dalla pagina "nessun allenamento" non si distingueva da
                        // "uno, ma non e' ancora finito". Per questo la query sopra arriva un
                        // giorno oltre il fondo: cio' che non si legge non si puo' nemmeno contare.
                        val unfinished = sessions.count {
                            it.startTime >= window.start && it.startTime <= window.end &&
                                it.endTime > window.end
                        }
                        val output = JSArray()
                        // Bound concurrency: materially faster than N sequential aggregates without
                        // flooding Health Connect or holding hundreds of results at once.
                        for (batch in sessions.chunked(6)) {
                            val rows = coroutineScope {
                                batch.map { session -> async { workoutRow(client, session, window, granted) } }
                                    .awaitAll()
                            }
                            rows.filterNotNull().forEach { output.put(it) }
                        }
                        WorkoutResult(output, truncated, unfinished)
                    }
                }
                finish(call, JSObject().put("version", 1).put("provider", "HEALTH_CONNECT")
                    .put("workouts", result.rows)
                    .put("truncated", result.truncated)
                    .put("skipped", result.unfinished))
            } catch (_: TimeoutCancellationException) { if (pending === call) cancel("TIMEOUT") }
              catch (_: CancellationException) { /* Navigation already rejected the pending call. */ }
              catch (_: SecurityException) { if (pending === call) cancel("PERMISSION") }
              catch (_: Exception) { if (pending === call) cancel("READ_FAILED") }
        }
    }

    private suspend fun workoutRow(client: HealthConnectClient, session: ExerciseSessionRecord,
        window: WorkoutWindow, granted: Set<String>): JSObject? {
        if (session.startTime < window.start || session.endTime > window.end ||
            session.endTime <= session.startTime ||
            Duration.between(session.startTime, session.endTime) > Duration.ofDays(7)) return null
        val id = session.metadata.id
        if (!id.matches(Regex("[A-Za-z0-9._:-]{1,120}"))) return null
        val aggregate = client.aggregate(AggregateRequest(
            metrics = workoutMetrics(granted),
            timeRangeFilter = TimeRangeFilter.between(session.startTime, session.endTime),
            dataOriginFilter = setOf(session.metadata.dataOrigin)
        ))
        val row = JSObject()
            .put("externalId", id)
            .put("startTime", session.startTime.toString())
            .put("endTime", session.endTime.toString())
            .put("sportType", sport(session.exerciseType))
        session.title?.take(120)?.let { row.put("title", it) }
        // L'app che l'ha registrato e l'ora dell'ultima modifica non attraversano il ponte (scan S-164: quale app e
        // quale orologio usa l'atleta e' un dato in piu' da non chiedere). Dal 05/12 ne passa la sola marca, se e' una
        // di quelle che si conoscono, per la targhetta «Myono+Garmin».
        brandOf(session.metadata.dataOrigin.packageName)?.let { row.put("brand", it) }

        aggregate[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]?.seconds
            ?.takeIf { it in 1..Duration.between(session.startTime, session.endTime).seconds }
            ?.let { row.put("movingTimeSeconds", it.toInt()) }
        aggregate[DistanceRecord.DISTANCE_TOTAL]?.inMeters
            ?.takeIf { it.isFinite() && it > 0 && it <= 1_000_000 }
            ?.let { row.put("distanceMeters", it) }
        aggregate[HeartRateRecord.BPM_AVG]?.takeIf { it in 20L..300L }
            ?.let { row.put("averageHeartRate", it.toInt()) }
        aggregate[HeartRateRecord.BPM_MAX]?.takeIf { it in 20L..300L }
            ?.let { row.put("maxHeartRate", it.toInt()) }
        aggregate[PowerRecord.POWER_AVG]?.inWatts
            ?.takeIf { it.isFinite() && it in 1.0..5000.0 }
            ?.let { row.put("averagePowerWatts", it.toInt()) }
        aggregate[PowerRecord.POWER_MAX]?.inWatts
            ?.takeIf { it.isFinite() && it in 1.0..5000.0 }
            ?.let { row.put("maxPowerWatts", it.toInt()) }
        val cadence = if (sport(session.exerciseType) == "CYCLING")
            aggregate[CyclingPedalingCadenceRecord.RPM_AVG]
        else aggregate[StepsCadenceRecord.RATE_AVG]
        cadence?.takeIf { it.isFinite() && it > 0 && it <= 500 }
            ?.let { row.put("averageCadenceSpm", it) }
        aggregate[ElevationGainedRecord.ELEVATION_GAINED_TOTAL]?.inMeters
            ?.takeIf { it.isFinite() && it in 0.0..100_000.0 }
            ?.let { row.put("elevationGainMeters", it) }
        // Le calorie sono il totale, come su iPhone: quello di Health Connect, o le sole attive se il totale non c'e'
        // (permesso negato, o un'app che non lo scrive) - una cifra un po' bassa e' meglio di nessuna.
        val total = (aggregate[TotalCaloriesBurnedRecord.ENERGY_TOTAL]
                ?: aggregate[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL])?.inKilocalories
            ?.takeIf { it.isFinite() && it in 1.0..50_000.0 }
        if (total != null) row.put("calories", total.toInt())
        laps(client, session, granted)?.let { row.put("laps", it) }
        return row
    }

    /**
     * I lap della sessione, come li ha scritti l'app (Luca, 25/09: «I lap servono assolutamente
     * anche con healthkit e connect»).
     *
     * Health Connect li tiene dentro la sessione, senza un permesso loro. Si tengono quelli dentro
     * alla sessione, in ordine e senza sovrapposizioni, al piu' 500 come sul server. La distanza di un
     * lap e' la sua lunghezza; quando l'app non l'ha scritta si somma la distanza registrata nel suo
     * intervallo, dalla stessa app, con una lettura sola per sessione - non una per lap. Se quella
     * lettura non riesce i lap arrivano senza distanza: un lap senza distanza vale piu' di un
     * allenamento non letto.
     */
    private suspend fun laps(client: HealthConnectClient, session: ExerciseSessionRecord,
        granted: Set<String>): JSArray? {
        val kept = mutableListOf<ExerciseLap>()
        for (lap in session.laps.sortedBy { it.startTime }) {
            if (kept.size == MAX_LAPS) break
            if (lap.endTime <= lap.startTime || lap.startTime < session.startTime ||
                lap.endTime > session.endTime) continue
            if (kept.isNotEmpty() && lap.startTime < kept.last().endTime) continue
            kept.add(lap)
        }
        if (kept.isEmpty()) return null
        val distances = if (kept.any { it.length == null } &&
            HealthPermission.getReadPermission(DistanceRecord::class) in granted)
            distancesDuring(client, session) else emptyList()
        val result = JSArray()
        for (lap in kept) {
            val seconds = Duration.between(lap.startTime, lap.endTime).toMillis() / 1000.0
            if (seconds <= 0 || seconds > 86_400) continue
            val row = JSObject().put("elapsedSeconds", seconds)
            (lap.length?.inMeters ?: distanceWithin(distances, lap.startTime, lap.endTime))
                ?.takeIf { it.isFinite() && it >= 0 && it <= 1_000_000 }
                ?.let { row.put("distanceMeters", it) }
            result.put(row)
        }
        return if (result.length() == 0) null else result
    }

    /** La distanza che l'app della sessione ha registrato durante la sessione, a pagine limitate. */
    private suspend fun distancesDuring(client: HealthConnectClient,
        session: ExerciseSessionRecord): List<DistanceRecord> = try {
        val records = mutableListOf<DistanceRecord>()
        var pageToken: String? = null
        do {
            val response = client.readRecords(ReadRecordsRequest(
                recordType = DistanceRecord::class,
                timeRangeFilter = TimeRangeFilter.between(session.startTime, session.endTime),
                dataOriginFilter = setOf(session.metadata.dataOrigin),
                pageSize = 1000,
                pageToken = pageToken
            ))
            records.addAll(response.records)
            pageToken = response.pageToken
        } while (pageToken != null && records.size < MAX_DISTANCE_RECORDS)
        records
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList()
    }

    /**
     * La distanza dentro a un lap: ogni registrazione conta per la parte del suo intervallo che cade
     * nel lap. Nessuna registrazione dentro al lap vuol dire distanza sconosciuta, non zero.
     */
    private fun distanceWithin(records: List<DistanceRecord>, start: Instant, end: Instant): Double? {
        var meters = 0.0
        var found = false
        for (record in records) {
            val from = maxOf(record.startTime, start)
            val to = minOf(record.endTime, end)
            if (to <= from) continue
            val span = Duration.between(record.startTime, record.endTime).toMillis()
            meters += if (span <= 0) record.distance.inMeters
                else record.distance.inMeters * Duration.between(from, to).toMillis() / span
            found = true
        }
        return if (found) meters else null
    }

    private fun workoutMetrics(granted: Set<String>): Set<AggregateMetric<*>> = buildSet {
        add(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL)
        if (HealthPermission.getReadPermission(DistanceRecord::class) in granted)
            add(DistanceRecord.DISTANCE_TOTAL)
        if (HealthPermission.getReadPermission(HeartRateRecord::class) in granted) {
            add(HeartRateRecord.BPM_AVG); add(HeartRateRecord.BPM_MAX)
        }
        if (HealthPermission.getReadPermission(PowerRecord::class) in granted) {
            add(PowerRecord.POWER_AVG); add(PowerRecord.POWER_MAX)
        }
        if (HealthPermission.getReadPermission(StepsCadenceRecord::class) in granted)
            add(StepsCadenceRecord.RATE_AVG)
        if (HealthPermission.getReadPermission(CyclingPedalingCadenceRecord::class) in granted)
            add(CyclingPedalingCadenceRecord.RPM_AVG)
        if (HealthPermission.getReadPermission(ElevationGainedRecord::class) in granted)
            add(ElevationGainedRecord.ELEVATION_GAINED_TOTAL)
        if (HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class) in granted)
            add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
        if (HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class) in granted)
            add(TotalCaloriesBurnedRecord.ENERGY_TOTAL)
    }

    private fun sport(type: Int): String = when (type) {
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "RUNNING"
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING,
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "CYCLING"
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER,
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> "SWIMMING"
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "WALKING"
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "HIKING"
        ExerciseSessionRecord.EXERCISE_TYPE_BOOT_CAMP,
        ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS,
        ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING,
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
        ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "STRENGTH"
        else -> "TRAINING"
    }

    private fun finish(call: PluginCall, result: JSObject) {
        if (pending !== call) return
        if (!trustedPage()) { cancel("ORIGIN"); return }
        pending = null; pendingKind = null
        deadline?.cancel(); deadline = null; readJob = null
        call.resolve(result)
    }

    private fun cancel(code: String) {
        val call = pending; pending = null; pendingKind = null
        deadline?.cancel(); deadline = null
        readJob?.cancel(); readJob = null
        call?.reject("Health read stopped", code)
    }

    /**
     * The app goes behind: the microphone is let go, the voice stops, and the chat is no longer on screen, already at
     * pause and not only at stop: a reply arriving in between was dropped (09/12). handleOnResume puts the chat back.
     */
    override fun handleOnPause() { voice?.quiet(); CoachMessagingService.chatOnScreen = false }

    /** L'app non si vede più: la chat non è sullo schermo, e le notifiche tornano (27/11). */
    override fun handleOnStop() { CoachMessagingService.chatOnScreen = false }

    override fun handleOnDestroy() { cancel("CLOSED"); scope.cancel(); voice?.shutdown(); voice = null }
}
