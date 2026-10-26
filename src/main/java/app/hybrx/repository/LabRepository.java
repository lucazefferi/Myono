package app.hybrx.repository;

import java.math.BigDecimal;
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

import app.hybrx.dto.LabLine;
import app.hybrx.dto.LabReading;
import app.hybrx.dto.LabReportRow;

/**
 * Le analisi dell'atleta: il consenso, i referti e i loro valori (V174, 25/10).
 *
 * <p><b>Il consenso è il cancello del salvataggio</b>, come quello del telefono ({@link HealthConsentRepository}): un
 * salvataggio comincia aggiornando la riga del consenso ({@link #saveUnderConsent}), e chi ritira o ricomincia da zero
 * la cancella per prima ({@link #withdraw}, {@code AccountResetRepository.takeTheGates}). Un salvataggio a metà
 * finisce prima e se ne va con il resto; uno che arriva dopo non trova niente da aggiornare e non scrive niente.
 *
 * <p>Ogni query nomina l'atleta, anche quella che cerca un referto per id: un id che il browser manda e non è suo non
 * trova niente.
 */
@Repository
public class LabRepository {

    /**
     * La versione del testo a cui l'atleta dice sì: la casella del foglio di caricamento ({@code labs.consent.ask}) e
     * il §3 dell'informativa. Si alza quando cambia cosa l'atleta accetta, come {@link HealthConsentRepository#TEXT_VERSION}.
     */
    public static final int TEXT_VERSION = 1;

    /** Quanti referti al più nell'elenco della pagina: una difesa, non una finestra (sono pochi l'anno). */
    static final int MOST_REPORTS = 200;

    /** Quanti prelievi al più nello storico di un esame: anni di referti, e un grafico che resta leggibile. */
    public static final int MOST_READINGS = 60;

    /** Il consenso dato, e se i valori arrivano al coach. */
    public record Consent(Instant grantedAt, Instant coachOffAt) {

        public boolean toTheCoach() {
            return coachOffAt == null;
        }
    }

    private final JdbcTemplate jdbc;

    public LabRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Il consenso di questo atleta a un testo che vale, o niente. */
    public Optional<Consent> consent(UUID userId) {
        return jdbc.query("""
                SELECT granted_at, coach_off_at FROM lab_consents WHERE user_id = ? AND text_version >= ?
                """, (row, n) -> new Consent(row.getTimestamp("granted_at").toInstant(),
                        instant(row.getTimestamp("coach_off_at"))), userId, TEXT_VERSION)
                .stream().findFirst();
    }

    /**
     * Il sì, scritto quando è dato: alla prima lettura, con la casella del foglio. Un secondo sì tiene il primo, che è
     * quello da poter mostrare; un sì a un testo nuovo lo aggiorna.
     */
    public void grant(UUID userId, Instant when) {
        jdbc.update("""
                INSERT INTO lab_consents (user_id, granted_at, text_version) VALUES (?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET text_version = EXCLUDED.text_version
                WHERE lab_consents.text_version < EXCLUDED.text_version
                """, userId, Timestamp.from(when), TEXT_VERSION);
    }

    /** Accende o spegne «Analisi al coach». Senza consenso non c'è riga, e non succede niente. */
    public void coach(UUID userId, boolean on, Instant when) {
        jdbc.update("UPDATE lab_consents SET coach_off_at = ? WHERE user_id = ?",
                on ? null : Timestamp.from(when), userId);
    }

    /**
     * Il cancello: il primo passo della transazione che salva un referto. Prende la riga del consenso, così un ritiro
     * che arriva a metà aspetta, e uno arrivato prima lascia niente da aggiornare.
     *
     * @return falso senza consenso a un testo che vale: non si scrive niente
     */
    public boolean saveUnderConsent(UUID userId, Instant when) {
        return jdbc.update("UPDATE lab_consents SET last_saved_at = ? WHERE user_id = ? AND text_version >= ?",
                Timestamp.from(when), userId, TEXT_VERSION) > 0;
    }

    /** Un referto e i suoi valori: due istruzioni, quale che sia il numero dei valori. */
    public void insert(UUID reportId, UUID userId, String name, java.time.LocalDate takenOn, String lab,
            List<UUID> ids, List<LabLine> lines) {
        jdbc.update("INSERT INTO lab_reports (id, user_id, name, taken_on, lab) VALUES (?, ?, ?, ?, ?)",
                reportId, userId, name, Date.valueOf(takenOn), lab);
        insertValues(reportId, userId, ids, lines);
    }

    /**
     * Valori nuovi in una voce che c'è già (25/10, «+ Integra referto»): un esame che la voce ha già è sostituito da
     * quello nuovo - un referto ha un valore per esame, e il grafico non riceve due punti nello stesso giorno. Tre
     * istruzioni, quale che sia il numero dei valori, e ognuna nomina l'atleta.
     *
     * @return falso per una voce che non è di questo atleta: non si scrive niente
     */
    public boolean append(UUID reportId, UUID userId, List<UUID> ids, List<LabLine> lines) {
        // La riga della voce sotto lucchetto: un «Elimina il referto» nello stesso istante aspetta, o è già passato.
        boolean mine = !jdbc.queryForList("SELECT id FROM lab_reports WHERE user_id = ? AND id = ? FOR UPDATE",
                UUID.class, userId, reportId).isEmpty();
        if (!mine) {
            return false;
        }
        jdbc.update(con -> {
            var statement = con.prepareStatement(
                    "DELETE FROM lab_values WHERE user_id = ? AND report_id = ? AND analyte = ANY(?::varchar[])");
            statement.setObject(1, userId);
            statement.setObject(2, reportId);
            statement.setArray(3, con.createArrayOf("varchar", lines.stream().map(LabLine::key).toArray()));
            return statement;
        });
        insertValues(reportId, userId, ids, lines);
        return true;
    }

    /** I valori di una voce, in un'istruzione sola con gli array. */
    private void insertValues(UUID reportId, UUID userId, List<UUID> ids, List<LabLine> lines) {
        jdbc.update(con -> {
            var statement = con.prepareStatement("""
                    INSERT INTO lab_values (id, report_id, user_id, analyte, name, value, unit, ref_low, ref_high,
                                            qualifier)
                    SELECT v.id, ?, ?, v.analyte, v.name, v.value, v.unit, v.ref_low, v.ref_high, v.qualifier
                      FROM unnest(?::uuid[], ?::varchar[], ?::varchar[], ?::numeric[], ?::varchar[], ?::numeric[],
                                  ?::numeric[], ?::varchar[])
                           AS v(id, analyte, name, value, unit, ref_low, ref_high, qualifier)
                    """);
            statement.setObject(1, reportId);
            statement.setObject(2, userId);
            statement.setArray(3, con.createArrayOf("uuid", ids.toArray()));
            statement.setArray(4, con.createArrayOf("varchar", lines.stream().map(LabLine::key).toArray()));
            statement.setArray(5, con.createArrayOf("varchar", lines.stream().map(LabLine::name).toArray()));
            statement.setArray(6, con.createArrayOf("numeric", lines.stream().map(LabLine::value).toArray()));
            statement.setArray(7, con.createArrayOf("varchar", lines.stream().map(LabLine::unit).toArray()));
            statement.setArray(8, con.createArrayOf("numeric", lines.stream().map(LabLine::refLow).toArray()));
            statement.setArray(9, con.createArrayOf("numeric", lines.stream().map(LabLine::refHigh).toArray()));
            statement.setArray(10, con.createArrayOf("varchar", lines.stream().map(LabLine::qualifier).toArray()));
            return statement;
        });
    }

    /**
     * L'ultimo valore di ogni esame, quando l'atleta li manda al coach: il blocco del prompt ({@code LabFacts}). Una
     * query, con {@code DISTINCT ON} (a pari data vince il referto caricato dopo) e il consenso nella condizione: spento
     * l'interruttore, o ritirato il consenso, non esce niente.
     */
    public List<LabReading> latestForTheCoach(UUID userId) {
        return jdbc.query("""
                SELECT DISTINCT ON (v.analyte) r.id AS report_id, r.taken_on, r.lab, v.id AS value_id,
                       v.analyte, v.name, v.value, v.unit, v.ref_low, v.ref_high, v.qualifier
                  FROM lab_values v JOIN lab_reports r ON r.id = v.report_id
                  JOIN lab_consents c ON c.user_id = v.user_id AND c.coach_off_at IS NULL AND c.text_version >= ?
                 WHERE v.user_id = ?
                 ORDER BY v.analyte, r.taken_on DESC, r.id DESC, v.id DESC
                """, LabRepository::reading, TEXT_VERSION, userId);
    }

    /**
     * Le voci della pagina: i referti, dal più recente, con quanti valori ha ciascuno e quanti cadono fuori dal
     * riferimento del laboratorio. Una query.
     */
    public List<LabReportRow> reports(UUID userId) {
        return jdbc.query(REPORTS + """
                 WHERE r.user_id = ?
                 GROUP BY r.id, r.name, r.taken_on, r.lab, r.notes
                 ORDER BY r.taken_on DESC, r.id DESC
                 LIMIT ?
                """, LabRepository::report, userId, MOST_REPORTS);
    }

    /** La testata di un referto di questo atleta, o niente per un id non suo. */
    public Optional<LabReportRow> report(UUID userId, UUID reportId) {
        return jdbc.query(REPORTS + """
                 WHERE r.user_id = ? AND r.id = ?
                 GROUP BY r.id, r.name, r.taken_on, r.lab, r.notes
                """, LabRepository::report, userId, reportId).stream().findFirst();
    }

    /**
     * Nome, data, laboratorio e appunti di un referto di questo atleta («Modifica», 25/10: la data letta male si
     * corregge dal calendario, e la voce torna al suo posto nell'elenco; 26/10, gli appunti). Una data nulla resta
     * com'era, e il laboratorio e gli appunti cambiano solo quando il modulo li manda. Falso per un id non suo.
     */
    public boolean edit(UUID userId, UUID reportId, String name, LocalDate takenOn, boolean labSent, String lab,
            boolean notesSent, String notes) {
        return jdbc.update("""
                UPDATE lab_reports SET name = ?, taken_on = COALESCE(CAST(? AS date), taken_on),
                       lab = CASE WHEN CAST(? AS boolean) THEN CAST(? AS varchar) ELSE lab END,
                       notes = CASE WHEN CAST(? AS boolean) THEN CAST(? AS varchar) ELSE notes END
                 WHERE user_id = ? AND id = ?
                """, name, takenOn == null ? null : Date.valueOf(takenOn), labSent, lab, notesSent, notes, userId,
                reportId) > 0;
    }

    /** Un valore corretto a mano, dalla sua penna. Falso per un valore che non è di questo atleta e di questa voce. */
    public boolean updateValue(UUID userId, UUID reportId, UUID valueId, LabLine line) {
        return jdbc.update("""
                UPDATE lab_values SET analyte = ?, name = ?, value = ?, unit = ?, ref_low = ?, ref_high = ?, qualifier = ?
                 WHERE user_id = ? AND report_id = ? AND id = ?
                """, line.key(), line.name(), line.value(), line.unit(), line.refLow(), line.refHigh(), line.qualifier(),
                userId, reportId, valueId) > 0;
    }

    /** Toglie un valore solo da una voce di questo atleta. Falso per un valore non suo o già tolto. */
    public boolean deleteValue(UUID userId, UUID reportId, UUID valueId) {
        return jdbc.update("DELETE FROM lab_values WHERE user_id = ? AND report_id = ? AND id = ?", userId, reportId,
                valueId) > 0;
    }

    /** Un referto con i suoi conti, per le voci e per la testata della sua pagina. */
    private static final String REPORTS = """
            SELECT r.id, r.name, r.taken_on, r.lab, r.notes, COUNT(v.id) AS how_many,
                   COUNT(v.id) FILTER (WHERE v.value < v.ref_low OR v.value > v.ref_high) AS outside
              FROM lab_reports r LEFT JOIN lab_values v ON v.report_id = r.id
            """;

    private static LabReportRow report(ResultSet row, int n) throws SQLException {
        return new LabReportRow(row.getObject("id", UUID.class), row.getString("name"),
                row.getDate("taken_on").toLocalDate(), row.getString("lab"), row.getInt("how_many"),
                row.getInt("outside"), row.getString("notes"));
    }

    /**
     * Ogni esame di questo atleta con il nome del prelievo più recente: i passi fra gli esami. Una query, con
     * {@code DISTINCT ON}; un atleta ha qualche decina di esami.
     */
    public java.util.Map<String, String> latestNames(UUID userId) {
        java.util.Map<String, String> names = new java.util.LinkedHashMap<>();
        jdbc.query("""
                SELECT DISTINCT ON (v.analyte) v.analyte, v.name
                  FROM lab_values v JOIN lab_reports r ON r.id = v.report_id
                 WHERE v.user_id = ?
                 ORDER BY v.analyte, r.taken_on DESC, r.id DESC, v.id DESC
                """, row -> {
            names.put(row.getString("analyte"), row.getString("name"));
        }, userId);
        return names;
    }

    /** I valori di un esame, dal prelievo più recente: il grafico e le righe sotto. */
    public List<LabReading> history(UUID userId, String analyte) {
        return jdbc.query("""
                SELECT r.id AS report_id, r.taken_on, r.lab, v.id AS value_id, v.analyte, v.name, v.value, v.unit, v.ref_low, v.ref_high, v.qualifier
                  FROM lab_values v JOIN lab_reports r ON r.id = v.report_id
                 WHERE v.user_id = ? AND v.analyte = ?
                 ORDER BY r.taken_on DESC, r.id DESC
                 LIMIT ?
                """, LabRepository::reading, userId, analyte, MOST_READINGS);
    }

    /** I valori di un referto di questo atleta, nell'ordine in cui sono stati salvati. Vuoto per un id non suo. */
    public List<LabReading> ofReport(UUID userId, UUID reportId) {
        return jdbc.query("""
                SELECT r.id AS report_id, r.taken_on, r.lab, v.id AS value_id, v.analyte, v.name, v.value, v.unit, v.ref_low, v.ref_high, v.qualifier
                  FROM lab_values v JOIN lab_reports r ON r.id = v.report_id
                 WHERE r.user_id = ? AND r.id = ?
                 ORDER BY v.id
                """, LabRepository::reading, userId, reportId);
    }

    /** Toglie un referto di questo atleta, con i suoi valori per cascata. Falso per un id non suo o già tolto. */
    public boolean deleteReport(UUID userId, UUID reportId) {
        return jdbc.update("DELETE FROM lab_reports WHERE user_id = ? AND id = ?", userId, reportId) > 0;
    }

    /**
     * Il ritiro del consenso, da «I tuoi consensi»: il consenso per primo (è il cancello, vedi la testa della classe),
     * poi i valori e i referti. Ritirare vuol dire che Hybrx non tiene più niente di quello che aveva letto.
     *
     * @return quante righe se ne sono andate
     */
    public int withdraw(UUID userId) {
        int removed = jdbc.update("DELETE FROM lab_consents WHERE user_id = ?", userId);
        removed += jdbc.update("DELETE FROM lab_values WHERE user_id = ?", userId);
        removed += jdbc.update("DELETE FROM lab_reports WHERE user_id = ?", userId);
        return removed;
    }

    private static LabReading reading(ResultSet row, int n) throws SQLException {
        LabLine line = new LabLine(row.getString("analyte"), row.getString("name"), decimal(row, "value"),
                row.getString("unit"), decimal(row, "ref_low"), decimal(row, "ref_high"), row.getString("qualifier"));
        return new LabReading(row.getObject("report_id", UUID.class), row.getDate("taken_on").toLocalDate(),
                row.getString("lab"), line, row.getObject("value_id", UUID.class));
    }

    /** {@code NUMERIC} si legge con {@code getBigDecimal} (src/main/java/app/hybrx/repository/CLAUDE.md). */
    private static BigDecimal decimal(ResultSet row, String column) throws SQLException {
        return row.getBigDecimal(column);
    }

    private static Instant instant(Timestamp at) {
        return at == null ? null : at.toInstant();
    }
}
