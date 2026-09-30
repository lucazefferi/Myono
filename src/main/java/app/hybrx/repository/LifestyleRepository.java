package app.hybrx.repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.hybrx.dto.LifestyleGrid;

/**
 * Gli orari dell'atleta (V126): la settimana tipo e il modo, e le settimane - quelle in cui la settimana tipo si ripete (senza griglia) o
 * quelle dei turni (con la sua). Ogni istruzione filtra sull'atleta.
 */
@Repository
public class LifestyleRepository {

    /** Il modo e la settimana tipo. */
    public record Settings(String mode, LifestyleGrid typical) {
    }

    private final JdbcTemplate jdbc;

    public LifestyleRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Settings> settings(UUID userId) {
        return jdbc.query("SELECT mode, typical_grid FROM athlete_lifestyle WHERE user_id = ?",
                (rs, n) -> new Settings(rs.getString(1), new LifestyleGrid(rs.getString(2))), userId).stream().findFirst();
    }

    /**
     * Le settimane fra due lunedi', con la loro griglia o {@code null} dove si ripete la settimana tipo. Una finestra, non tutto: la
     * pagina ne mostra al piu' un anno.
     */
    public Map<LocalDate, LifestyleGrid> weeks(UUID userId, LocalDate from, LocalDate until) {
        Map<LocalDate, LifestyleGrid> weeks = new LinkedHashMap<>();
        jdbc.query("""
                SELECT week_start, grid FROM athlete_lifestyle_weeks
                WHERE user_id = ? AND week_start >= ? AND week_start < ? ORDER BY week_start
                """, rs -> {
            String grid = rs.getString(2);
            weeks.put(rs.getDate(1).toLocalDate(), grid == null ? null : new LifestyleGrid(grid));
        }, userId, Date.valueOf(from), Date.valueOf(until));
        return weeks;
    }

    public void saveSettings(UUID userId, String mode, LifestyleGrid typical) {
        jdbc.update("""
                INSERT INTO athlete_lifestyle (user_id, mode, typical_grid) VALUES (?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET mode = EXCLUDED.mode, typical_grid = EXCLUDED.typical_grid
                """, userId, mode, typical.cells());
    }

    /**
     * «Sempre uguali»: da {@code from} in poi le settimane sono esattamente quelle scelte, senza griglia. Le settimane passate non si
     * toccano; quelle dei turni da {@code from} in poi se ne vanno - un modo alla volta per le settimane che devono ancora venire.
     */
    public void replaceRepeatedWeeks(UUID userId, LocalDate from, Collection<LocalDate> weeks) {
        jdbc.update("DELETE FROM athlete_lifestyle_weeks WHERE user_id = ? AND week_start >= ?", userId, Date.valueOf(from));
        jdbc.batchUpdate("INSERT INTO athlete_lifestyle_weeks (user_id, week_start, grid) VALUES (?, ?, NULL)",
                weeks.stream().map(w -> new Object[] {userId, Date.valueOf(w)}).toList());
    }

    /**
     * «Turni che cambiano»: la griglia di una settimana. Una settimana vuota non e' una riga. Passando dai turni a una settimana
     * ripetuta, le settimane senza griglia da {@code from} in poi se ne vanno.
     */
    public void saveShiftWeek(UUID userId, LocalDate from, LocalDate week, LifestyleGrid grid) {
        jdbc.update("DELETE FROM athlete_lifestyle_weeks WHERE user_id = ? AND week_start >= ? AND grid IS NULL",
                userId, Date.valueOf(from));
        if (grid.isEmpty()) {
            jdbc.update("DELETE FROM athlete_lifestyle_weeks WHERE user_id = ? AND week_start = ?", userId, Date.valueOf(week));
            return;
        }
        jdbc.update("""
                INSERT INTO athlete_lifestyle_weeks (user_id, week_start, grid) VALUES (?, ?, ?)
                ON CONFLICT (user_id, week_start) DO UPDATE SET grid = EXCLUDED.grid
                """, userId, Date.valueOf(week), grid.cells());
    }
}
