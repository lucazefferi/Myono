package app.myono.health

/**
 * I punti GPS di un'attivita' che corre, tenuti nel telefono finche' la pagina non li prende (lotto 5, 15/10).
 *
 * Luca: «il gps e il timer delle corse deve funzionare in background anche quando telefono bloccato o altre app
 * avviate come la musica». La pagina non riceve posizioni quando non e' davanti; il servizio ([RunTrackingService])
 * le scrive qui, numerate, e la pagina se le fa dare dal plugin quando torna. Una attivita' per volta, con la chiave
 * che le da' la pagina: una chiave nuova butta i punti di prima.
 *
 * Mai su disco, mai in rete: se il telefono chiude l'app, i punti se ne vanno con lei, e la pagina fa come prima (la
 * corsa in pausa all'ultima volta vista). Al piu' [MOST_FIXES] punti: un'ultra di dodici ore a un punto al secondo.
 */
object RunTrack {
    const val MOST_FIXES = 50_000
    /** Al piu' tanti punti per risposta: il resto alla domanda dopo (more). */
    const val PER_ANSWER = 2_000
    /** Dopo tanto il GPS si spegne da solo: un'attivita' dimenticata non scarica il telefono per giorni. */
    const val LONGEST_MS = 12L * 3600 * 1000

    data class Fix(val seq: Long, val t: Long, val lat: Double, val lon: Double, val acc: Float, val spd: Float?)

    private val fixes = ArrayList<Fix>()
    var key: String? = null
        private set
    var startedAt = 0L
        private set
    @Volatile var active = false
    private var seq = 0L

    /** La chiave della pagina: un UUID, niente altro attraversa il ponte come nome. */
    fun validKey(key: String?): Boolean =
        key != null && Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$").matches(key)

    /** Comincia, o riprende dopo una pausa, l'attivita' con questa chiave. true se e' nuova (i punti ripartono da 1). */
    @Synchronized
    fun begin(newKey: String, now: Long): Boolean {
        val fresh = newKey != key
        if (fresh) {
            fixes.clear()
            seq = 0
            key = newKey
            startedAt = now
        }
        active = true
        return fresh
    }

    @Synchronized
    fun add(t: Long, lat: Double, lon: Double, acc: Float, spd: Float?) {
        if (!active || fixes.size >= MOST_FIXES) return
        seq += 1
        fixes.add(Fix(seq, t, lat, lon, acc, spd))
    }

    /** I punti dopo [after], al piu' [PER_ANSWER]; more se ce ne sono altri. */
    @Synchronized
    fun after(askedKey: String, after: Long): Pair<List<Fix>, Boolean> {
        if (askedKey != key) return Pair(emptyList(), false)
        val newer = fixes.filter { it.seq > after }
        return Pair(newer.take(PER_ANSWER), newer.size > PER_ANSWER)
    }

    @Synchronized
    fun stop(askedKey: String, forget: Boolean) {
        if (askedKey != key) return
        active = false
        if (forget) {
            fixes.clear()
            key = null
            seq = 0
        }
    }

    @Synchronized
    fun following(askedKey: String): Boolean = active && askedKey == key
}
