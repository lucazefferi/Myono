package app.myono.repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.model.BodyArea;

/**
 * I dolori detti alla chat (V143), uno per zona e lato, finché non sono passati. Ogni istruzione filtra sull'atleta.
 *
 * <p>Con JDBC e non un'entità: una riga che si scrive con un {@code INSERT ... ON CONFLICT} e si cancella, senza
 * niente da caricare e rimettere. E perché due «mi fa male» mandati insieme lasciano una riga sola, non un errore
 * sul vincolo.
 */
@Repository
public class PainReportRepository {

    /**
     * Un dolore aperto: dove, quanto (da 1 a 10), dal giorno in cui l'ha detto la prima volta, quando ha dato l'ultimo
     * numero (i tre giorni di un dolore forte contano da lì), e quando la home ha proposto le sedute aggiunte dopo, o
     * null (V147).
     */
    public record PainReport(BodyArea area, BodyArea.Side side, int intensity, LocalDate startedOn,
            java.time.Instant ratedAt, java.time.Instant addedProposedAt) {

        /** Un dolore di cui la home non ha mai proposto le sedute aggiunte. */
        public PainReport(BodyArea area, BodyArea.Side side, int intensity, LocalDate startedOn,
                java.time.Instant ratedAt) {
            this(area, side, intensity, startedOn, ratedAt, null);
        }

        /**
         * Da quando una seduta è «aggiunta»: l'ultimo numero, o la proposta della home se è venuta dopo. Le sedute di
         * prima le ha già guardate la risposta al numero, o la proposta: un No resta un No.
         */
        public java.time.Instant addedSince() {
            return addedProposedAt != null && addedProposedAt.isAfter(ratedAt) ? addedProposedAt : ratedAt;
        }
    }

    private final JdbcTemplate jdbc;

    public PainReportRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** I dolori aperti di questo atleta, dal più recente: al più una riga per zona e lato. */
    public List<PainReport> openFor(UUID userId) {
        return jdbc.query("""
                SELECT area, side, intensity, started_on, rated_at, added_proposed_at FROM pain_reports
                WHERE user_id = ? ORDER BY rated_at DESC, area, side
                """, (rs, n) -> new PainReport(BodyArea.valueOf(rs.getString(1)),
                BodyArea.Side.valueOf(rs.getString(2)), rs.getInt(3), rs.getDate(4).toLocalDate(),
                rs.getTimestamp(5).toInstant(),
                rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant()), userId);
    }

    /** Il numero di prima per questa zona e questo lato, o vuoto quando non c'era. */
    public Optional<Integer> intensityOf(UUID userId, BodyArea area, BodyArea.Side side) {
        return jdbc.query("SELECT intensity FROM pain_reports WHERE user_id = ? AND area = ? AND side = ?",
                (rs, n) -> rs.getInt(1), userId, area.name(), side.name()).stream().findFirst();
    }

    /**
     * Scrive quanto fa male adesso, e quando. Il giorno d'inizio resta quello della prima volta: è il conto dei sette
     * giorni dopo cui il coach propone di segnarlo come infortunio.
     */
    public void save(UUID userId, BodyArea area, BodyArea.Side side, int intensity, LocalDate today) {
        jdbc.update("""
                INSERT INTO pain_reports (id, user_id, area, side, intensity, started_on) VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id, area, side) DO UPDATE SET intensity = EXCLUDED.intensity, rated_at = now()
                """, UUID.randomUUID(), userId, area.name(), side.name(), intensity, Date.valueOf(today));
        // Detto di nuovo (27/11): quella zona non è più un dolore passato, su nessun lato.
        jdbc.update("DELETE FROM pains_passed WHERE user_id = ? AND area = ?", userId, area.name());
    }

    /**
     * La home ha proposto in chat le sedute aggiunte dopo l'ultimo numero (V147): la sua riga non le ripropone. Non
     * tocca {@code rated_at}, quindi né «Come va?» né i tre giorni di un dolore forte.
     */
    public void addedProposed(UUID userId, BodyArea area, BodyArea.Side side, java.time.Instant at) {
        jdbc.update("UPDATE pain_reports SET added_proposed_at = ? WHERE user_id = ? AND area = ? AND side = ?",
                java.sql.Timestamp.from(at), userId, area.name(), side.name());
    }

    /**
     * Il numero di un dolore che l'atleta non ha più detto scende alla fascia sotto (30/11, DA-FARE §115 A). Non tocca
     * {@code rated_at}: i giorni senza risposta si contano ancora dall'ultimo numero dell'atleta, non da questo.
     */
    public void lower(UUID userId, BodyArea area, BodyArea.Side side, int intensity) {
        jdbc.update("UPDATE pain_reports SET intensity = LEAST(intensity, ?) WHERE user_id = ? AND area = ? AND side = ?",
                intensity, userId, area.name(), side.name());
    }

    /** La riga se ne va: un dolore che diventa infortunio (V143). Un dolore passato passa da {@link #passed}. */
    public void forget(UUID userId, BodyArea area, BodyArea.Side side) {
        jdbc.update("DELETE FROM pain_reports WHERE user_id = ? AND area = ? AND side = ?",
                userId, area.name(), side.name());
    }

    /**
     * «Passato» (27/11): la riga se ne va, e l'ora in cui l'atleta l'ha detto resta in {@code pains_passed} (V256), perché ogni
     * coach sappia che una nota o un check-up scritti prima sono storia. Fino al 27/11 la riga se ne andava e basta, e il
     * mattino dopo il buongiorno riportava il polpaccio tolto alle 16:31 come attuale.
     */
    @org.springframework.transaction.annotation.Transactional
    public void passed(UUID userId, BodyArea area, BodyArea.Side side) {
        forget(userId, area, side);
        rememberPassed(userId, area, side);
    }

    /** L'ora in cui un dolore è passato, senza una riga da togliere: un infortunio guarito (27/11). */
    public void rememberPassed(UUID userId, BodyArea area, BodyArea.Side side) {
        jdbc.update("""
                INSERT INTO pains_passed (user_id, area, side, passed_at) VALUES (?, ?, ?, now())
                ON CONFLICT (user_id, area, side) DO UPDATE SET passed_at = EXCLUDED.passed_at
                """, userId, area.name(), side.name());
    }

    /** Un dolore passato, con l'ora in cui l'atleta l'ha detto. */
    public record Passed(BodyArea area, BodyArea.Side side, java.time.Instant at) {
    }

    /** I dolori detti passati dopo {@code since}, dal più recente: per i prompt (27/11). */
    public List<Passed> passedSince(UUID userId, java.time.Instant since) {
        return jdbc.query("""
                SELECT area, side, passed_at FROM pains_passed
                WHERE user_id = ? AND passed_at >= ?
                ORDER BY passed_at DESC
                """, (rs, row) -> new Passed(BodyArea.valueOf(rs.getString("area")),
                BodyArea.Side.valueOf(rs.getString("side")), rs.getTimestamp("passed_at").toInstant()),
                userId, java.sql.Timestamp.from(since));
    }

    /** Una fetta dei dolori passati più vecchi di {@code before}, per il lavoro notturno (V256: si tengono trenta giorni). */
    public int deletePassedBefore(java.time.Instant before, int limit) {
        return jdbc.update("""
                DELETE FROM pains_passed WHERE ctid IN (SELECT ctid FROM pains_passed WHERE passed_at < ? LIMIT ?)
                """, java.sql.Timestamp.from(before), limit);
    }
}
