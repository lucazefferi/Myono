package app.hybrx.repository;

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
 * <p>So the assertion travels with the upload, the server refuses without it, and what is kept is
 * the smallest thing that answers the question: an athlete, a scope, a moment. Erasing that source
 * deletes the row — withdrawal has to be as easy as giving, and here it is the same button.
 *
 * <p>Every query names the athlete, like the other forty-three.
 */
@Repository
public class HealthConsentRepository {

    /** The kinds of reading an athlete can agree to, separately. */
    public static final String STEPS = "steps";
    public static final String WORKOUTS = "workouts";
    public static final String SLEEP = "sleep";

    /**
     * La versione del testo a cui l'atleta dice sì: la domanda della scheda
     * ({@code health.consent.both}) e il §3 dell'informativa.
     *
     * <p>1 è il testo fino al 24/09, che diceva che passi e sonno «non entrano nel coach AI»; 2 è
     * quello che dice che ci entrano, e quindi arrivano al fornitore del modello (scan S-130). Un
     * consenso dato a una versione più vecchia non vale: la scheda lo chiede di nuovo, come promette
     * il §12 dell'informativa, e intanto passi e sonno non vanno al coach. <b>Si alza quando cambia
     * cosa l'atleta accetta</b>, non per una virgola: è una decisione su un testo, e la prende chi lo
     * cambia.
     */
    public static final int TEXT_VERSION = 2;

    /**
     * What this athlete has agreed to, and when each reading last landed.
     *
     * <p>Two answers from one query because the card asks them together: the row is drawn only if
     * there is consent to draw it for, and it says how long ago in the same breath. Reading them
     * separately was two round trips for one line of text.
     *
     * <p>Agreed means agreed to the text of today ({@link #TEXT_VERSION}): a consent given to an older
     * one is not in {@code granted}, so the card asks again. Its reads stay in {@code lastReads},
     * because they did happen.
     *
     * <p>A granted scope with no read time is the ordinary state between agreeing and the first
     * reading that actually returned something — which is why "never read" is a sentence the page
     * has to be able to say, rather than an impossible one.
     */
    public record State(Set<String> granted, Map<String, Instant> lastReads) {

        /** Nothing agreed to: what the pilot flag being off looks like, and a new account. */
        public static final State NONE = new State(Set.of(), Map.of());

        /** Every reading agreed to, which is what the one button on the card asks for. */
        public boolean complete() {
            return granted.contains(STEPS) && granted.contains(WORKOUTS) && granted.contains(SLEEP);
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
     * Records the moment of this read, and the consent under it if it is somehow not there already.
     *
     * <p>The assertion travels with every upload and the server refuses without it, so a row that
     * is missing here is a row that should exist: writing it is the safe half of the answer. The
     * read time is what the card shows and what the sync on opening compares against. A row already
     * there keeps its text: a read is not an answer, and only {@link #grant} renews a consent.
     */
    public void record(UUID userId, String scope, Instant when) {
        jdbc.update("""
                INSERT INTO health_consents (user_id, scope, granted_at, last_read_at, text_version)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (user_id, scope) DO UPDATE SET last_read_at = EXCLUDED.last_read_at
                """, userId, scope(scope), java.sql.Timestamp.from(when),
                java.sql.Timestamp.from(when), TEXT_VERSION);
    }

    /** Both answers the card needs, in one query. */
    public State state(UUID userId) {
        var granted = new java.util.HashSet<String>();
        var reads = new java.util.HashMap<String, Instant>();
        jdbc.query("SELECT scope, last_read_at, text_version FROM health_consents WHERE user_id = ?", row -> {
            String scope = row.getString("scope");
            if (row.getInt("text_version") >= TEXT_VERSION) {
                granted.add(scope);
            }
            java.sql.Timestamp at = row.getTimestamp("last_read_at");
            if (at != null) {
                reads.put(scope, at.toInstant());
            }
        }, userId);
        return new State(Set.copyOf(granted), Map.copyOf(reads));
    }

    /** Withdrawal. Called by the same request that erases the data read under it. */
    public void revoke(UUID userId, String scope) {
        jdbc.update("DELETE FROM health_consents WHERE user_id = ? AND scope = ?",
                userId, scope(scope));
    }

    private static String scope(String raw) {
        if (!STEPS.equals(raw) && !WORKOUTS.equals(raw) && !SLEEP.equals(raw)) {
            throw new IllegalArgumentException("Unknown health consent scope");
        }
        return raw;
    }
}
