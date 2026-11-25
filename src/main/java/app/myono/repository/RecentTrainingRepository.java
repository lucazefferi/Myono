package app.myono.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Cosa l'atleta ha allenato negli ultimi giorni, giorno per giorno nel suo fuso: le discipline degli allenamenti e gli
 * esercizi fatti in palestra (fase B della settimana adattiva, docs/lavoro/SETTIMANA-ADATTIVA.md §3.1).
 *
 * <p>Una lettura per tipo di riga, non una per seduta: due query per il controllo del mattino, qualunque cosa sia stata
 * fatta. La finestra va dalla mezzanotte del primo giorno a quella dopo l'ultimo, nel fuso dell'atleta, sull'istante dove
 * c'è l'indice; il giorno di ogni riga lo calcola il database nello stesso fuso: un allenamento delle 23:30 di Roma è di
 * quel giorno, non del giorno dopo in UTC.
 */
@Repository
public class RecentTrainingRepository {

    /**
     * Un allenamento registrato: la disciplina come la scrive {@code activities.sport_type}, il giorno, e il titolo - che
     * per un «Altro» scritto dall'app è il nome dello sport, da cui si legge cosa carica (14/11) - e la fonte, che dice se
     * l'ha scritto l'app ({@code NamedSports.namedByTheAthlete}).
     */
    public record Done(String sport, LocalDate day, String title, String source) {

        /** Senza il titolo né la fonte: la forma di prima del 14/11. */
        public Done(String sport, LocalDate day) {
            this(sport, day, null, null);
        }
    }

    /**
     * Un esercizio di una seduta di palestra finita, con almeno una serie spuntata: l'id del catalogo quando è collegato,
     * il nome com'era scritto, e il giorno.
     */
    public record Exercise(String catalogId, String name, LocalDate day) {
    }

    /**
     * Una gara segnata in calendario: la disciplina come la scrive {@code athlete_events.sport} (o null, quando l'atleta non
     * l'ha detta), il giorno e il titolo.
     */
    public record Race(String sport, LocalDate day, String title) {
    }

    private final JdbcTemplate jdbc;

    public RecentTrainingRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Gli allenamenti dei giorni da {@code from} a {@code to}, compresi. */
    public List<Done> workouts(UUID userId, LocalDate from, LocalDate to, ZoneId zone) {
        return jdbc.query("""
                SELECT sport_type, CAST(start_time AT TIME ZONE ? AS date) AS day, title, source FROM activities
                 WHERE user_id = ? AND start_time >= ? AND start_time < ?
                """, (rs, n) -> new Done(rs.getString(1), rs.getDate(2).toLocalDate(), rs.getString(3), rs.getString(4)),
                zone.getId(), userId, midnight(from, zone), midnight(to.plusDays(1), zone));
    }

    /**
     * Gli esercizi fatti in palestra nei giorni da {@code from} a {@code to}: delle sedute finite, non lasciati fuori, e
     * con almeno una serie spuntata. Uno sostituito per la seduta conta per quello fatto, non per la voce della scheda.
     */
    public List<Exercise> gymExercises(UUID userId, LocalDate from, LocalDate to, ZoneId zone) {
        return jdbc.query("""
                SELECT n.catalog_id, n.exercise_name, CAST(s.started_at AT TIME ZONE ? AS date) AS day
                  FROM workout_exercise_notes n
                  JOIN workout_sessions s ON s.id = n.session_id
                 WHERE s.user_id = ? AND s.finished_at IS NOT NULL AND NOT n.left_out
                   AND s.started_at >= ? AND s.started_at < ?
                   AND EXISTS (SELECT 1 FROM workout_set_logs l WHERE l.exercise_note_id = n.id AND l.completed)
                """, (rs, n) -> new Exercise(rs.getString(1), rs.getString(2), rs.getDate(3).toLocalDate()),
                zone.getId(), userId, midnight(from, zone), midnight(to.plusDays(1), zone));
    }

    /**
     * Le gare segnate nei giorni da {@code from} a {@code to}, compresi (02/11, Luca: <i>«gli allenamenti pesanti e le gare
     * dei giorni prima devono contare un giorno dopo»</i>). Il giorno è già quello dell'atleta ({@code event_on}), e
     * dall'indice {@code (user_id, event_on)}. Anche quelle senza la corsa dell'orologio: il risultato scritto a mano
     * ({@code athlete_results}) non è un allenamento, e la gara di ieri non si vedeva.
     */
    public List<Race> races(UUID userId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT sport, event_on, title FROM athlete_events
                 WHERE user_id = ? AND kind = 'RACE' AND event_on >= ? AND event_on <= ?
                """, (rs, n) -> new Race(rs.getString(1), rs.getDate(2).toLocalDate(), rs.getString(3)),
                userId, java.sql.Date.valueOf(from), java.sql.Date.valueOf(to));
    }

    /** Quanti esercizi del catalogo al più mette in cima il foglio del catalogo: dopo, l'ordine del catalogo. */
    public static final int MOST_USED = 40;

    /**
     * Gli esercizi del catalogo che l'atleta fa più spesso dal giorno {@code since}, il più fatto prima (25/11, il foglio
     * del catalogo: «i più usati prima»): le sedute di palestra finite, gli esercizi non lasciati fuori. Al più
     * {@value #MOST_USED}, a pari merito l'id: il resto del foglio segue l'ordine del catalogo, che mette prima il più
     * comune. Una query, con l'indice {@code (user_id, started_at)} sulle sedute.
     */
    public List<String> mostUsed(UUID userId, Instant since) {
        return jdbc.queryForList("""
                SELECT n.catalog_id
                  FROM workout_exercise_notes n
                  JOIN workout_sessions s ON s.id = n.session_id
                 WHERE s.user_id = ? AND s.started_at >= ? AND s.finished_at IS NOT NULL
                   AND n.catalog_id IS NOT NULL AND NOT n.left_out
                 GROUP BY n.catalog_id
                 ORDER BY COUNT(*) DESC, n.catalog_id
                 LIMIT ?
                """, String.class, userId, Timestamp.from(since), MOST_USED);
    }

    /** La mezzanotte di un giorno nel fuso dell'atleta, come parametro: un {@code Instant} il driver lo rifiuta. */
    private static Timestamp midnight(LocalDate day, ZoneId zone) {
        return Timestamp.from(day.atStartOfDay(zone).toInstant());
    }
}
