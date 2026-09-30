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
 * Gli orari dell'atleta (V126): il modo e la settimana tipo, e le settimane con la loro griglia. Ogni istruzione filtra sull'atleta.
 *
 * <p>Dal 30/09 sera ogni settimana salvata ha la sua griglia, in tutti e due i modi: «Sempre uguali» la copia sulle settimane della
 * durata scelta. Le righe senza griglia sono quelle scritte prima, quando una settimana ripetuta rimandava alla settimana tipo: si
 * leggono ancora cosi' ({@code null} qui, la settimana tipo nel servizio).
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

    /** Le settimane fra due lunedi', con la loro griglia ({@code null}: una riga di prima, che rimanda alla settimana tipo). */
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

    /** Il modo e la settimana tipo insieme: il salva di «Sempre uguali». */
    public void saveSettings(UUID userId, String mode, LifestyleGrid typical) {
        jdbc.update("""
                INSERT INTO athlete_lifestyle (user_id, mode, typical_grid) VALUES (?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET mode = EXCLUDED.mode, typical_grid = EXCLUDED.typical_grid
                """, userId, mode, typical.cells());
    }

    /** Il modo soltanto: la settimana tipo resta quella salvata l'ultima volta con «Sempre uguali». */
    public void saveMode(UUID userId, String mode) {
        jdbc.update("""
                INSERT INTO athlete_lifestyle (user_id, mode) VALUES (?, ?)
                ON CONFLICT (user_id) DO UPDATE SET mode = EXCLUDED.mode
                """, userId, mode);
    }

    /** La stessa griglia su ognuna di queste settimane. Una griglia vuota toglie la settimana: una settimana vuota non e' una riga. */
    public void saveWeeks(UUID userId, Collection<LocalDate> weeks, LifestyleGrid grid) {
        if (grid.isEmpty()) {
            jdbc.batchUpdate("DELETE FROM athlete_lifestyle_weeks WHERE user_id = ? AND week_start = ?",
                    weeks.stream().map(w -> new Object[] {userId, Date.valueOf(w)}).toList());
            return;
        }
        jdbc.batchUpdate("""
                INSERT INTO athlete_lifestyle_weeks (user_id, week_start, grid) VALUES (?, ?, ?)
                ON CONFLICT (user_id, week_start) DO UPDATE SET grid = EXCLUDED.grid
                """, weeks.stream().map(w -> new Object[] {userId, Date.valueOf(w), grid.cells()}).toList());
    }
}
