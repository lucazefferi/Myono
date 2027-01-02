package app.myono.repository;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * When an athlete agreed to let this application read one kind of health data, and that they did.
 *
 * <p>The page has always had a checkbox, and a checkbox is a thing the sender controls: it decided
 * whether a button was enabled and never reached the server, so an upload was accepted whether or
 * not it had ever been ticked and afterwards nobody could say when the athlete had agreed.
 * Article 7(1) asks the controller to be able to demonstrate consent, and these are article 9 data.
 *
 * <p>So the answer to the dialogue is written when it is given ({@link #grant}), what is kept is the
 * smallest thing that answers the question - an athlete, a scope, a moment - and erasing the data
 * deletes the rows: withdrawal has to be as easy as giving, and here it is the same button.
 *
 * <p><b>And the row is the gate every upload passes (taglio 9, D6, 27/09).</b> The assertion in the
 * body ({@code consent: true}) is the sender's word, and it used to be enough: a read that arrived was
 * recorded with an upsert that wrote the consent if it was not there - so a page left open on the home,
 * back in the foreground after the athlete had withdrawn on another device, read the phone again and
 * <i>gave the consent back</i>. Now an upload only updates a row that is there, for a text still valid
 * ({@link #readUnderConsent}, {@link #STILL_VALID_FROM}); none is the 409 {@code CONSENT}, and nothing is written. Whoever erases
 * takes these rows first - «Elimina i dati importati» with {@link #revokeAll}, «Ricomincia da zero» and
 * «Elimina l'account» with {@code AccountResetRepository.takeTheGates} - so an upload half way through
 * finishes before the erasure goes on, and goes with it. The deletion of the account did not until the
 * verifications of taglio 9 (27/09): it began with the athlete's row, and an upload half way through was
 * a deadlock.
 *
 * <p>Every query names the athlete, like the other forty-three.
 */
@Repository
public class HealthConsentRepository {

    /**
     * The kinds of reading an athlete can agree to, separately: one consent each, given from its switch on «I tuoi
     * consensi» (25/10). The calories had none of their own until V175 - they travelled under the steps' one.
     */
    public static final String STEPS = "steps";
    public static final String ENERGY = "energy";
    public static final String WORKOUTS = "workouts";
    public static final String SLEEP = "sleep";
    /** Resting heart rate and HRV of each day (09/12, V278). */
    public static final String HEART = "heart";

    /**
     * La versione del testo a cui l'atleta dice sì: la domanda della scheda
     * ({@code health.consent.both}) e il §3 dell'informativa.
     *
     * <p>1 è il testo fino al 24/09, che diceva che passi e sonno «non entrano nel coach AI»; 2 è
     * quello che dice che ci entrano, e quindi arrivano al fornitore del modello (scan S-130). Un
     * consenso dato a una versione più vecchia non vale: la scheda lo chiede di nuovo, come promette
     * il §12 dell'informativa, e intanto passi e sonno non vanno al coach. <b>Si alza quando cambia
     * cosa l'atleta accetta</b>, non per una virgola: è una decisione su un testo, e la prende chi lo
     * cambia. Il 3 (20/10) nomina anche le calorie attive e a riposo del giorno.
     */
    public static final int TEXT_VERSION = 3;

    /**
     * La versione più vecchia che vale ancora: un consenso dato a lei non si chiede di nuovo.
     *
     * <p>Il 3 ha aggiunto un dato nuovo, le calorie, e non ha cambiato niente di quello che c'era: un dato nuovo si chiede
     * con il suo popup del telefono, e solo lui (20/10, Davide e Luca: «Se modifichiamo qualcosa [...] e decidiamo di
     * importare nuovi dati per cui l'utente non aveva consentito, allora deve apparire solo ed esclusivamente il pop-up
     * relativo a quei dati»). Alzarlo voleva dire fermare la lettura di tutti finché non rispondevano di nuovo: i passi di
     * Davide fermi un'ora. Il 1 resta fuori perché diceva il falso (S-130). Si alza solo quando cambia quello che si è già
     * accettato, non quando se ne aggiunge un pezzo.
     */
    public static final int STILL_VALID_FROM = 2;

    /**
     * What this athlete has agreed to, and when each reading last landed.
     *
     * <p>Two answers from one query because the card asks them together: the row is drawn only if
     * there is consent to draw it for, and it says how long ago in the same breath. Reading them
     * separately was two round trips for one line of text.
     *
     * <p>Agreed means agreed to a text still valid ({@link #STILL_VALID_FROM}): a consent given to an older
     * one is not in {@code granted}, so the card asks again. Its reads stay in {@code lastReads},
     * because they did happen.
     *
     * <p>A granted scope with no read time is the ordinary state between agreeing and the first
     * reading that actually returned something — which is why "never read" is a sentence the page
     * has to be able to say, rather than an impossible one.
     */
    public record State(Set<String> granted, Map<String, Instant> lastReads, Set<String> outdated) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public State {
            granted = granted == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(granted));
            lastReads = lastReads == null ? null : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(lastReads));
            outdated = outdated == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(outdated));
        }

        /** Nothing agreed to: what the pilot flag being off looks like, and a new account. */
        public static final State NONE = new State(Set.of(), Map.of(), Set.of());

        /** Without the readings agreed to an older text: as it was read before 20/10. */
        public State(Set<String> granted, Map<String, Instant> lastReads) {
            this(granted, lastReads, Set.of());
        }

        /**
         * Agreed once, to an older text, and not yet to this one: that reading is stopped until the athlete answers from
         * its switch. The card on Sincronizzazioni says so, inside the app (20/10: after text 3 the steps stood still for
         * an hour without a word). Not the home: Luca, «Deve sparire il messaggio».
         */
        public boolean asksAgain() {
            return !outdated.isEmpty();
        }

        /**
         * At least one reading agreed to: «Sincronizza» has something to read, and the home may read on opening. One
         * consent per reading since 25/10, so «every reading» is no longer the question - a read takes what was agreed to.
         */
        public boolean any() {
            return !granted.isEmpty();
        }

        /** The most recent of them, because the line speaks for the whole reading. Null: never. */
        public Instant lastRead() {
            return lastReads.values().stream().max(Instant::compareTo).orElse(null);
        }

        /**
         * The same moment as epoch milliseconds, or null.
         *
         * <p>For the one attribute the browser reads: the sync on opening compares it against the
         * device clock to decide whether to read again, and a formatted date would have to be
         * parsed back. Null so {@code th:attr} leaves the attribute off entirely rather than
         * writing an empty string the script would have to tell apart from a zero.
         */
        public Long lastReadMillis() {
            Instant last = lastRead();
            return last == null ? null : last.toEpochMilli();
        }
    }

    private final JdbcTemplate jdbc;

    public HealthConsentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * The moment the athlete agreed, recorded when they agreed rather than when data first arrives.
     *
     * <p>It used to be written only by an upload, which made consent unprovable in exactly the case
     * where it matters: an athlete confirms, the phone returns nothing for that scope, and the
     * application has read their health data on the strength of an agreement it kept no record of.
     * It also made the card ask again at every visit, because "did they agree" was being answered
     * with "did anything arrive".
     *
     * <p>Existing consent is left as it stands — the first agreement is the one to be able to
     * produce, and this call is a no-op for a scope already granted to the text of today. Granted to
     * an older text, the answer to the new one is written beside it ({@code renewed_at}), and the
     * first date stays: it is the consent the reads before it were made under (S-130).
     */
    public void grant(UUID userId, String scope, Instant when) {
        jdbc.update("""
                INSERT INTO health_consents (user_id, scope, granted_at, text_version)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id, scope) DO UPDATE SET
                    text_version = EXCLUDED.text_version, renewed_at = EXCLUDED.granted_at
                WHERE health_consents.text_version < EXCLUDED.text_version
                """, userId, scope(scope), java.sql.Timestamp.from(when), TEXT_VERSION);
    }

    /**
     * The gate of an upload: the moment of this read, written only on a consent that is there, to a
     * text still valid ({@link #STILL_VALID_FROM}).
     *
     * <p>One statement, and the first of the upload's transaction. It takes the lock on the consent's
     * row, so a withdrawal that arrives half way through - whoever erases takes these rows first, see the
     * head of the class - waits for the upload to finish and then takes its data too; and one that arrived before
     * leaves nothing to update. There used to be an {@code INSERT … ON CONFLICT} here, «the consent
     * under it if it is somehow not there already»: that was the door through which a withdrawn
     * consent came back (D6), and through which the quick link that grants the phone's permission
     * wrote a consent nobody had given (critica al piano, E3).
     *
     * @return false when there is no consent for this scope to a text still valid: nothing may be read
     */
    public boolean readUnderConsent(UUID userId, String scope, Instant when) {
        return jdbc.update("""
                UPDATE health_consents SET last_read_at = ?
                 WHERE user_id = ? AND scope = ? AND text_version >= ?
                """, java.sql.Timestamp.from(when), userId, scope(scope), STILL_VALID_FROM) > 0;
    }

    /**
     * Whether this consent is given, holding its row until the transaction ends, as {@link #readUnderConsent} does for an
     * upload; but it is the athlete writing a number, so the last read of the phone stays as it was.
     */
    public boolean givenFor(UUID userId, String scope) {
        return !jdbc.queryForList("""
                SELECT 1 FROM health_consents
                 WHERE user_id = ? AND scope = ? AND text_version >= ? FOR UPDATE
                """, Integer.class, userId, scope(scope), STILL_VALID_FROM).isEmpty();
    }

    /** Both answers the card needs, in one query. */
    public State state(UUID userId) {
        var granted = new java.util.HashSet<String>();
        var outdated = new java.util.HashSet<String>();
        var reads = new java.util.HashMap<String, Instant>();
        jdbc.query("SELECT scope, last_read_at, text_version FROM health_consents WHERE user_id = ?", row -> {
            String scope = row.getString("scope");
            if (row.getInt("text_version") >= STILL_VALID_FROM) {
                granted.add(scope);
            } else {
                outdated.add(scope);
            }
            java.sql.Timestamp at = row.getTimestamp("last_read_at");
            if (at != null) {
                reads.put(scope, at.toInstant());
            }
        }, userId);
        return new State(Set.copyOf(granted), Map.copyOf(reads), Set.copyOf(outdated));
    }

    /**
     * Withdrawal of every reading at once, whatever the text it was given to: the first thing
     * «Elimina i dati importati» does. The reset and the deletion of the account take the same rows first
     * with {@code AccountResetRepository.takeTheGates}, together with the import jobs.
     *
     * <p>First, and one statement: it takes the rows an upload in flight holds ({@link
     * #readUnderConsent}) and waits for it, and the deletions that follow see what it wrote. The other
     * way round - the data, then the consent - the {@code DELETE} of the steps did not see the rows of
     * an upload not yet committed, and they stayed under a consent withdrawn (critica al piano, E1).
     */
    public void revokeAll(UUID userId) {
        jdbc.update("DELETE FROM health_consents WHERE user_id = ?", userId);
    }

    /**
     * Whether there is anything to erase or withdraw: a consent, of any text, or something
     * imported - steps, nights, workouts of the phone or of a file.
     *
     * <p>For the row «Elimina i dati importati», which was drawn only with a consent to the text of today:
     * data arrived before the consents were recorded (V91), or under the text of before (S-130), could
     * not be erased from the page at all (taglio 9, D5 and the critica, E5). One query, each branch on
     * an index that starts with the athlete.
     */
    public boolean anythingToErase(UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM health_consents WHERE user_id = ?)
                    OR EXISTS (SELECT 1 FROM health_daily_steps WHERE user_id = ?)
                    OR EXISTS (SELECT 1 FROM health_sleep_nights WHERE user_id = ?)
                    OR EXISTS (SELECT 1 FROM health_heart_days WHERE user_id = ?)
                    OR EXISTS (SELECT 1 FROM activity_sources
                                WHERE user_id = ? AND provider NOT IN ('IN_APP', 'MANUAL', 'PHOTO'))
                    OR EXISTS (SELECT 1 FROM activities
                                WHERE user_id = ? AND source NOT IN ('IN_APP', 'MANUAL', 'PHOTO'))
                    OR EXISTS (SELECT 1 FROM import_jobs WHERE user_id = ?)
                """, Boolean.class, userId, userId, userId, userId, userId, userId, userId));
    }

    /**
     * Quando l'atleta ha detto sì a ciascuna lettura, a un testo che vale ancora: la prima volta, che è quella da poter
     * mostrare (vedi {@link #grant}). Per «Concesso il» della pagina «I tuoi consensi».
     */
    public Map<String, Instant> grantedAt(UUID userId) {
        var granted = new java.util.HashMap<String, Instant>();
        jdbc.query("SELECT scope, granted_at FROM health_consents WHERE user_id = ? AND text_version >= ?", row -> {
            granted.put(row.getString("scope"), row.getTimestamp("granted_at").toInstant());
        }, userId, STILL_VALID_FROM);
        return granted;
    }

    /**
     * Le letture che l'atleta ha spento dalla pagina «I tuoi consensi», con il momento in cui le ha spente (23/10, V172).
     *
     * <p>Qui e non in una classe a parte perché la domanda è la stessa del resto del file - cosa si può leggere - e i tre
     * caricamenti la fanno a questa classe. Spento non è ritirato: il consenso resta, e quello che è arrivato pure (Luca:
     * «Ferma solo la lettura»). Chi carica guarda qui prima del cancello ({@link #readUnderConsent}) e non scrive
     * niente di spento: una pagina rimasta aperta da prima dello spegnimento manda ancora, e il server non la segue.
     */
    public java.util.Map<app.myono.model.PhoneRead, Instant> switchedOff(UUID userId) {
        var off = new java.util.EnumMap<app.myono.model.PhoneRead, Instant>(app.myono.model.PhoneRead.class);
        jdbc.query("SELECT what, off_at FROM phone_reads_off WHERE user_id = ?", row -> {
            var read = app.myono.model.PhoneRead.ofId(row.getString("what"));
            if (read.isPresent()) {
                off.put(read.get(), row.getTimestamp("off_at").toInstant());
            }
        }, userId);
        return off;
    }

    /** Se questa lettura è spenta: una riga sola, sulla chiave primaria. */
    public boolean isOff(UUID userId, app.myono.model.PhoneRead read) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM phone_reads_off WHERE user_id = ? AND what = ?)",
                Boolean.class, userId, read.id()));
    }

    /**
     * Spegne o riaccende. Spegnere due volte tiene la prima data ({@code ON CONFLICT DO NOTHING}: il doppio tocco non
     * urta la chiave), riaccendere cancella la riga.
     */
    public void switchTo(UUID userId, app.myono.model.PhoneRead read, boolean on, Instant when) {
        if (on) {
            jdbc.update("DELETE FROM phone_reads_off WHERE user_id = ? AND what = ?", userId, read.id());
        } else {
            jdbc.update("""
                    INSERT INTO phone_reads_off (user_id, what, off_at) VALUES (?, ?, ?)
                    ON CONFLICT (user_id, what) DO NOTHING
                    """, userId, read.id(), java.sql.Timestamp.from(when));
        }
    }

    private static String scope(String raw) {
        if (!STEPS.equals(raw) && !ENERGY.equals(raw) && !WORKOUTS.equals(raw) && !SLEEP.equals(raw)
                && !HEART.equals(raw)) {
            throw new IllegalArgumentException("Unknown health consent scope");
        }
        return raw;
    }
}
