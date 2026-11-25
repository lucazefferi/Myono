package app.myono.health

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * La voce del telefono per la pagina: ascoltare una frase e leggerne una ad alta voce (25/11, con la chat vocale in prova).
 *
 * Luca, da Android: «implementa la chat vocale anche su app android». Nel browser la pagina ascolta e legge con il
 * riconoscimento e la sintesi del browser; la WebView dell'app non ha il primo, e senza il permesso del microfono non
 * avrebbe niente da sentire. Qui ci sono le stesse due cose fatte dal sistema: [SpeechRecognizer] e [TextToSpeech].
 *
 * Solo testo esce da questa classe verso la pagina, e da li' verso il server di Myono: nessun file, nessuna registrazione,
 * nessuna rete da qui. L'audio va al riconoscitore del telefono, come quando si detta sulla tastiera, e quello puo'
 * elaborarlo sui server di chi lo fa (per questo esistono gli errori di rete qui sotto): non lo vede Myono, ma non resta
 * per forza nel telefono, e l'informativa lo deve dire cosi'.
 *
 * Una frase per volta: il riconoscitore di Android si chiude quando chi parla ha finito, e lo stato passa a "ended" con
 * il testo in [heard]. La pagina lo chiede ([MyonoHealthPlugin.voicePoll]) e decide cosa farne - la dettatura riparte, la
 * chat vocale manda la domanda.
 *
 * Tutto sul thread principale: il riconoscitore lo vuole, e i suoi avvisi arrivano li'. Quelli della sintesi arrivano su
 * un altro thread, e ci tornano con [main].
 */
internal class Voice(context: Context) {
    companion object {
        /** Quanti caratteri si leggono al piu' in una volta: la pagina manda una frase, non un capitolo. */
        const val MOST_SPOKEN = 1200
        /** Le lingue della pagina. Un elenco chiuso: dalla pagina non arriva mai una lingua qualunque. */
        fun language(asked: String?) = if (asked == "it-IT") "it-IT" else "en-GB"
    }

    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    private var recognizer: SpeechRecognizer? = null

    /** "idle", "listening", "ended" (ha finito, e [heard] dice cosa ha capito) o "error" (con [error]). */
    var state = "idle"
        private set
    /** Perche' non ha capito niente, con i nomi che la pagina conosce: no-speech, not-allowed, network, audio-capture, aborted. */
    var error = ""
        private set
    /** Quello che ha capito finora, mentre si parla. */
    var partial = ""
        private set
    /** Quello che ha capito alla fine, quando [state] e' "ended". */
    var heard = ""
        private set

    /** Se questo telefono ha un riconoscitore della voce. */
    fun available() = SpeechRecognizer.isRecognitionAvailable(context)

    /** Comincia ad ascoltare una frase. Falso se il telefono non ha un riconoscitore. Chi chiama ha gia' il permesso. */
    fun listen(lang: String): Boolean {
        if (!available()) return false
        cancel()
        partial = ""
        heard = ""
        error = ""
        val mine = SpeechRecognizer.createSpeechRecognizer(context)
        mine.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                if (recognizer === mine) partial = first(partialResults).ifEmpty { partial }
            }

            override fun onResults(results: Bundle?) {
                if (recognizer !== mine) return
                heard = first(results).ifEmpty { partial }
                state = "ended"
                release(mine)
            }

            override fun onError(code: Int) {
                if (recognizer !== mine) return
                val why = nameOf(code)
                // Chi ha parlato e poi e' stato fermato, o non ha avuto la frase chiusa, non ha detto «niente»: le parole
                // gia' capite valgono come quelle finali.
                if (partial.isNotEmpty() && (why == "no-speech" || why == "aborted")) {
                    heard = partial
                    state = "ended"
                } else {
                    error = why
                    state = "error"
                }
                release(mine)
            }
        })
        recognizer = mine
        state = "listening"
        mine.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        )
        return true
    }

    /** Smette di ascoltare e tiene le ultime parole: arrivano con [RecognitionListener.onResults]. */
    fun stop() {
        try { recognizer?.stopListening() } catch (_: Exception) { }
    }

    /** Smette subito e butta quello che arriverebbe: il microfono torna libero. */
    fun cancel() {
        val old = recognizer ?: return
        recognizer = null
        if (state == "listening") state = "idle"
        try { old.cancel() } catch (_: Exception) { }
        release(old)
    }

    /** Il riconoscitore si butta al giro dopo: distrutto dentro al suo stesso avviso, su qualche telefono si pianta. */
    private fun release(old: SpeechRecognizer) {
        if (recognizer === old) recognizer = null
        main.post { try { old.destroy() } catch (_: Exception) { } }
    }

    private fun first(results: Bundle?) =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

    private fun nameOf(code: Int) = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "no-speech"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "not-allowed"
        SpeechRecognizer.ERROR_AUDIO -> "audio-capture"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> "network"
        // Il telefono non riconosce questa lingua, o non l'ha scaricata (Android 12 e dopo): un guasto da dire, non una
        // sessione chiusa in silenzio.
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "language-not-supported"
        // ERROR_CLIENT, ERROR_RECOGNIZER_BUSY: una sessione chiusa sotto di lui, non una cosa da dire all'atleta.
        else -> "aborted"
    }

    private var speech: TextToSpeech? = null
    private var speechReady = false
    private var utterance = 0
    private var whenSaid: ((Boolean) -> Unit)? = null
    /** La frase che aspetta che la voce del sistema si accenda: l'ultima chiesta, una sola. */
    private var waiting: Triple<String, String, String>? = null

    /**
     * Legge una frase ad alta voce, e avvisa quando ha finito: vero se l'ha detta tutta, falso se e' stata fermata o il
     * telefono non ha una voce. Una frase nuova fa tacere quella di prima.
     */
    fun speak(text: String, lang: String, said: (Boolean) -> Unit) {
        stopSpeaking()
        val id = "myono-" + (++utterance)
        whenSaid = said
        val ready = speech
        if (ready != null && speechReady) {
            say(ready, id, text, lang)
            return
        }
        // La voce del sistema si accende alla prima frase, e resta: accenderla costa mezzo secondo. Una frase chiesta
        // mentre si accende prende il posto di quella che aspettava, e non ne accende una seconda.
        waiting = Triple(id, text, lang)
        if (ready != null) return
        lateinit var starting: TextToSpeech
        starting = TextToSpeech(context) { status ->
            main.post {
                val next = waiting
                waiting = null
                if (speech !== starting) {
                    try { starting.shutdown() } catch (_: Exception) { }
                } else if (status == TextToSpeech.SUCCESS) {
                    speechReady = true
                    if (next != null && next.first == current()) say(starting, next.first, next.second, next.third)
                } else {
                    speech = null
                    try { starting.shutdown() } catch (_: Exception) { }
                    if (next != null) finish(next.first, false)
                }
            }
        }
        speech = starting
    }

    private fun current() = "myono-$utterance"

    private fun say(engine: TextToSpeech, id: String, text: String, lang: String) {
        try {
            // Senza una voce per questa lingua non si legge: la voce di un'altra lingua su queste parole non si capisce,
            // e la risposta e' comunque scritta in chat.
            if (engine.setLanguage(Locale.forLanguageTag(lang)) < TextToSpeech.LANG_AVAILABLE) {
                finish(id, false)
                return
            }
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { main.post { finish(utteranceId, true) } }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { main.post { finish(utteranceId, false) } }
                override fun onError(utteranceId: String?, errorCode: Int) { main.post { finish(utteranceId, false) } }
                override fun onStop(utteranceId: String?, interrupted: Boolean) { main.post { finish(utteranceId, false) } }
            })
            if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) finish(id, false)
        } catch (_: Exception) {
            finish(id, false)
        }
    }

    /** La frase [id] e' finita: si avvisa una volta sola, e solo se e' ancora quella in corso. */
    private fun finish(id: String?, whole: Boolean) {
        if (id != current()) return
        val said = whenSaid ?: return
        whenSaid = null
        said(whole)
    }

    /** Tace subito. Chi aspettava la fine della frase la riceve come non detta. */
    fun stopSpeaking() {
        val said = whenSaid
        whenSaid = null
        utterance += 1
        try { speech?.stop() } catch (_: Exception) { }
        said?.invoke(false)
    }

    /** L'app va dietro, o la pagina cambia: niente resta ad ascoltare o a parlare. */
    fun quiet() {
        cancel()
        stopSpeaking()
    }

    /** L'app si chiude: la voce del sistema si restituisce. */
    fun shutdown() {
        quiet()
        try { speech?.shutdown() } catch (_: Exception) { }
        speech = null
        speechReady = false
        waiting = null
    }
}
