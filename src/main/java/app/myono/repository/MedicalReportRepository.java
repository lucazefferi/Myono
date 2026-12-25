package app.myono.repository;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.MedicalReport;
import app.myono.model.BodyArea;

/**
 * I referti medici dell'atleta: il consenso e i referti (V237, 20/11).
 *
 * <p><b>Il consenso è il cancello del salvataggio</b>, come per le analisi ({@link LabRepository}): un referto si scrive solo
 * con una riga di consenso acceso nella stessa istruzione ({@link #saveUnderConsent}): spento da «I tuoi consensi» non si
 * scrive niente (29/11), e chi ricomincia da zero la cancella per prima ({@code AccountResetRepository.takeTheGates}). Ogni query nomina l'atleta, anche quella che cerca un referto per id: un id che
 * il browser manda e non è suo non trova niente.
 */
@Repository
public class MedicalReportRepository {

    /** La versione del testo a cui l'atleta dice sì (la casella del foglio di caricamento, {@code reports.consent.ask}). */
    public static final int TEXT_VERSION = 1;

    /** Quanti referti al più per atleta: una difesa, non una finestra (sono pochi l'anno). */
    public static final int MOST_REPORTS = 60;

    private final JdbcTemplate jdbc;

    public MedicalReportRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Il consenso dato, e se è acceso (V262), come {@code LabRepository.Consent}: spento non si legge e non si salva
     * niente di nuovo e il coach non li vede, ma quelli salvati restano.
     */
    public record Consent(Instant grantedAt, Instant coachOffAt) {

        public boolean on() {
            return coachOffAt == null;
        }
    }

    /** Il consenso dell'atleta alla lettura dei referti, o vuoto. */
    public Optional<Consent> consent(UUID userId) {
        return jdbc.query("SELECT granted_at, coach_off_at FROM report_consents WHERE user_id = ?",
                (rs, row) -> {
                    Timestamp off = rs.getTimestamp("coach_off_at");
                    return new Consent(rs.getTimestamp("granted_at").toInstant(), off == null ? null : off.toInstant());
                }, userId).stream().findFirst();
    }

    /**
     * When the athlete switched off reports or lab results, whichever came last; empty while both are on or were never given.
     * Two switches in the page and one date here: what the coach wrote does not say which of the two it read.
     */
    public Optional<Instant> papersOffSince(UUID userId) {
        return jdbc.query("""
                SELECT max(off) AS off FROM (
                    SELECT coach_off_at AS off FROM report_consents WHERE user_id = ?
                    UNION ALL
                    SELECT coach_off_at FROM lab_consents WHERE user_id = ?) switched
                """, (rs, row) -> Optional.ofNullable(rs.getTimestamp("off")).map(Timestamp::toInstant), userId, userId)
                .getFirst();
    }

    /** Accende o spegne il consenso ai referti, da «I tuoi consensi». Senza consenso non c'è riga, e non succede niente. */
    public void coach(UUID userId, boolean on, Instant when) {
        jdbc.update("UPDATE report_consents SET coach_off_at = ? WHERE user_id = ?",
                on ? null : Timestamp.from(when), userId);
    }

    /** Scrive il consenso; chi lo aveva già non lo cambia. */
    public void grantConsent(UUID userId, Instant when) {
        jdbc.update("""
                INSERT INTO report_consents (user_id, granted_at, text_version) VALUES (?, ?, ?)
                ON CONFLICT (user_id) DO NOTHING
                """, userId, Timestamp.from(when), TEXT_VERSION);
    }

    /**
     * La carta «Novità» sulla Home (V238): vera finché l'atleta non ha risposto e non ha già dato il consenso. Una query sola,
     * sulla riga dell'account.
     */
    public boolean noticeDue(UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT u.report_notice_at IS NULL
                       AND NOT EXISTS (SELECT 1 FROM report_consents c WHERE c.user_id = u.id)
                FROM users u WHERE u.id = ?
                """, Boolean.class, userId));
    }

    /** Segna la carta come risposta: la prima risposta resta, una seconda non la cambia. */
    public void answerNotice(UUID userId, Instant when) {
        jdbc.update("UPDATE users SET report_notice_at = ? WHERE id = ? AND report_notice_at IS NULL",
                Timestamp.from(when), userId);
    }

    /** Un infortunio da scegliere nel foglio del referto: l'id, il nome e se è guarito. */
    public record InjuryChoice(UUID id, String name, boolean resolved) {
    }

    /** Gli infortuni dell'atleta da collegare a un referto, i più recenti per primi (V239). */
    public List<InjuryChoice> injuryChoices(UUID userId, int most) {
        return jdbc.query("""
                SELECT id, name, resolved_on IS NOT NULL AS resolved FROM athlete_injuries
                WHERE user_id = ? ORDER BY started_on DESC, id DESC LIMIT ?
                """, (rs, n) -> new InjuryChoice(rs.getObject("id", UUID.class), rs.getString("name"), rs.getBoolean("resolved")),
                userId, most);
    }

    /** I referti, per zona e lato, il più recente per primo dentro la zona. */
    public List<MedicalReport> reports(UUID userId) {
        return jdbc.query(SELECT + " WHERE user_id = ? ORDER BY taken_on DESC, created_at DESC LIMIT " + MOST_REPORTS,
                MedicalReportRepository::row, userId);
    }

    /** Un referto di questo atleta, o vuoto. */
    public Optional<MedicalReport> ofReport(UUID userId, UUID reportId) {
        return jdbc.query(SELECT + " WHERE user_id = ? AND id = ?", MedicalReportRepository::row, userId, reportId)
                .stream().findFirst();
    }

    /** I referti collegati a questi infortuni dell'atleta (V239), per la pagina degli infortuni: il più recente per primo. */
    public List<MedicalReport> linkedTo(UUID userId, java.util.Collection<UUID> injuryIds) {
        if (injuryIds == null || injuryIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query(SELECT + " WHERE user_id = ? AND injury_id = ANY(CAST(? AS uuid[])) ORDER BY taken_on DESC,"
                + " created_at DESC LIMIT " + MOST_REPORTS, MedicalReportRepository::row, userId, SqlArrays.uuids(injuryIds));
    }

    /**
     * I più recenti, per il coach, con il consenso acceso: spento non esce niente (V262). Il
     * cancello è nella query, come per le analisi: chi spegne non lascia un referto nel prompt successivo.
     */
    public List<MedicalReport> latestForTheCoach(UUID userId, int most) {
        return jdbc.query(SELECT + " WHERE user_id = ? AND EXISTS (SELECT 1 FROM report_consents c"
                + " WHERE c.user_id = medical_reports.user_id AND c.coach_off_at IS NULL)"
                + " ORDER BY taken_on DESC, created_at DESC LIMIT ?", MedicalReportRepository::row, userId, most);
    }

    /**
     * Scrive un referto solo se il consenso c'è e c'è ancora posto. Una riga sola, sullo stesso istruzione del consenso: chi
     * ritira un attimo prima non lascia niente scritto.
     *
     * @return se è stato scritto
     */
    public boolean saveUnderConsent(UUID userId, MedicalReport report) {
        return jdbc.update("""
                INSERT INTO medical_reports (id, user_id, name, kind, area, side, taken_on, reported_on, center, body, injury_id)
                SELECT ?, c.user_id, ?, ?, ?, ?, ?, ?, ?, ?,
                       (SELECT i.id FROM athlete_injuries i WHERE i.id = ? AND i.user_id = c.user_id)
                FROM report_consents c
                WHERE c.user_id = ? AND c.coach_off_at IS NULL AND (SELECT count(*) FROM medical_reports WHERE user_id = ?) < ?
                """, report.id(), report.name(), report.kind().name(), report.area() == null ? null : report.area().name(),
                report.side().name(), Date.valueOf(report.takenOn()),
                report.reportedOn() == null ? null : Date.valueOf(report.reportedOn()), report.center(), report.body(),
                report.injuryId(), userId, userId, MOST_REPORTS) == 1;
    }

    /** Corregge un referto; il testo cambiato toglie la spiegazione, che non parla più di lui. */
    public boolean update(UUID userId, MedicalReport report) {
        return jdbc.update("""
                UPDATE medical_reports SET name = ?, kind = ?, area = ?, side = ?, taken_on = ?, reported_on = ?, center = ?,
                       body = ?,
                       injury_id = (SELECT i.id FROM athlete_injuries i WHERE i.id = ? AND i.user_id = ?),
                       explanation = CASE WHEN body = ? THEN explanation ELSE NULL END,
                       explained_at = CASE WHEN body = ? THEN explained_at ELSE NULL END
                WHERE user_id = ? AND id = ?
                """, report.name(), report.kind().name(), report.area() == null ? null : report.area().name(),
                report.side().name(), Date.valueOf(report.takenOn()),
                report.reportedOn() == null ? null : Date.valueOf(report.reportedOn()), report.center(), report.body(),
                report.injuryId(), userId, report.body(), report.body(), userId, report.id()) == 1;
    }

    /** Links a report to an injury of the same athlete (13/12, the injury its saving opened). */
    public boolean linkInjury(UUID userId, UUID reportId, UUID injuryId) {
        return jdbc.update("""
                UPDATE medical_reports SET injury_id = (SELECT i.id FROM athlete_injuries i WHERE i.id = ? AND i.user_id = ?)
                WHERE user_id = ? AND id = ?
                """, injuryId, userId, userId, reportId) == 1;
    }

    /** Scrive la spiegazione di un referto. */
    public boolean setExplanation(UUID userId, UUID reportId, String explanation, Instant when) {
        return jdbc.update("UPDATE medical_reports SET explanation = ?, explained_at = ? WHERE user_id = ? AND id = ?",
                explanation, Timestamp.from(when), userId, reportId) == 1;
    }

    /** Toglie un referto. */
    public boolean delete(UUID userId, UUID reportId) {
        return jdbc.update("DELETE FROM medical_reports WHERE user_id = ? AND id = ?", userId, reportId) == 1;
    }

    private static final String SELECT = """
            SELECT id, name, kind, area, side, taken_on, reported_on, center, body, explanation, explained_at, created_at,
                   injury_id, (SELECT i.name FROM athlete_injuries i WHERE i.id = medical_reports.injury_id) AS injury_name
            FROM medical_reports
            """;

    private static MedicalReport row(ResultSet rs, int n) throws SQLException {
        String area = rs.getString("area");
        Timestamp explained = rs.getTimestamp("explained_at");
        Date reported = rs.getDate("reported_on");
        return new MedicalReport(rs.getObject("id", UUID.class), rs.getString("name"),
                MedicalReport.Kind.of(rs.getString("kind")), area == null ? null : BodyArea.from(area).orElse(null),
                BodyArea.Side.from(rs.getString("side")).orElse(BodyArea.Side.NONE),
                rs.getObject("taken_on", LocalDate.class), reported == null ? null : reported.toLocalDate(),
                rs.getString("center"), rs.getString("body"), rs.getString("explanation"),
                explained == null ? null : explained.toInstant(), rs.getTimestamp("created_at").toInstant(),
                rs.getObject("injury_id", UUID.class), rs.getString("injury_name"));
    }
}
