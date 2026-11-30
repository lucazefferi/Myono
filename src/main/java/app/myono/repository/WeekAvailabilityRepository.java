package app.myono.repository;

import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.model.CycleStatus;

/**
 * Quello che decide i giorni di una settimana (13/11): i giorni toccati in «Riorganizza la settimana» ({@code athlete_weeks},
 * {@code athlete_week_days.trains}, V227) e i giorni «no» dei piani in corso ({@code macro_cycles.unavailable_days}). Ogni
 * istruzione filtra sull'atleta.
 *
 * <p>Le colonne delle ore - {@code minutes}, {@code moments}, {@code sport}, {@code kept_minutes} (V180, V201) - restano nel
 * database per questo rilascio e non si leggono né si scrivono più: si tolgono nel rilascio dopo (OPERAZIONI.md,
 * src/main/resources/db/CLAUDE.md). Una riga scritta dal codice di prima ha {@code trains} nullo, e qui non conta.
 */
@Repository
public class WeekAvailabilityRepository {

    /**
     * Una settimana che l'atleta ha toccato o confermato.
     *
     * @param confirmed se l'ha sistemata con «Applica»
     * @param touched   i giorni che ha deciso lui per questa settimana: vero si allena, falso riposa
     */
    public record Stored(boolean confirmed, Map<DayOfWeek, Boolean> touched) {
        /** La mappa ricevuta, copiata: il record non cambia con chi l'ha passata (DECISIONI 2026-11-13 (17)). */
        public Stored {
            touched = Map.copyOf(touched);
        }
    }

    private final JdbcTemplate jdbc;

    public WeekAvailabilityRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * La settimana del lunedì {@code monday}, se l'atleta l'ha toccata o confermata: quella e nessun'altra. Una lettura sola,
     * sulla chiave primaria. Fino al 13/11 valeva l'ultima settimana scritta fino a quel lunedì, copiata in avanti.
     */
    public Optional<Stored> read(UUID userId, LocalDate monday) {
        List<Object[]> rows = new ArrayList<>();
        jdbc.query("""
                SELECT w.confirmed_at IS NOT NULL AS confirmed, d.weekday, d.trains
                  FROM athlete_weeks w
                  LEFT JOIN athlete_week_days d ON d.user_id = w.user_id AND d.week_start = w.week_start
                                               AND d.trains IS NOT NULL
                 WHERE w.user_id = ? AND w.week_start = ?
                """, rs -> {
            rows.add(new Object[] {rs.getBoolean(1), rs.getObject(2, Integer.class), rs.getObject(3, Boolean.class)});
        }, userId, Date.valueOf(monday));
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Map<DayOfWeek, Boolean> touched = new EnumMap<>(DayOfWeek.class);
        for (Object[] row : rows) {
            if (row[1] != null) {
                touched.put(DayOfWeek.of((Integer) row[1]), (Boolean) row[2]);
            }
        }
        return Optional.of(new Stored((Boolean) rows.get(0)[0], touched));
    }

    /**
     * I giorni «no» dei piani in corso in quella settimana, come li tiene la colonna (i nomi separati da virgole): li legge
     * {@code ProgrammeService.readDays}, una lettura sola per la colonna. Un piano in pausa non scrive sedute, e non conta.
     */
    public List<String> planDaysOff(UUID userId, LocalDate monday) {
        return jdbc.queryForList("""
                SELECT unavailable_days FROM macro_cycles
                 WHERE user_id = ? AND status = ? AND unavailable_days IS NOT NULL
                   AND started_on <= ? AND race_on >= ?
                """, String.class, userId, CycleStatus.ACTIVE.name(), Date.valueOf(monday.plusDays(6)),
                Date.valueOf(monday));
    }

    /**
     * Un giorno di una settimana: {@code trains} vero o falso, o null per tornare a quello che dicono i piani. Cambiare un giorno
     * toglie la conferma: la settimana sistemata era un'altra, e la carta della Home la richiede. Fino al 30/11 lo chiamava il
     * tocco in «Riorganizza»; da allora nessuna pagina lo scrive, e resta per le prove della lettura finché non si decide se
     * tenere la tabella (DA-FARE).
     */
    public void setDay(UUID userId, LocalDate monday, DayOfWeek day, Boolean trains) {
        jdbc.update("""
                INSERT INTO athlete_weeks (user_id, week_start) VALUES (?, ?)
                ON CONFLICT (user_id, week_start) DO UPDATE SET confirmed_at = NULL
                """, userId, Date.valueOf(monday));
        if (trains == null) {
            jdbc.update("DELETE FROM athlete_week_days WHERE user_id = ? AND week_start = ? AND weekday = ?", userId,
                    Date.valueOf(monday), day.getValue());
            return;
        }
        jdbc.update("""
                INSERT INTO athlete_week_days (user_id, week_start, weekday, trains) VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id, week_start, weekday) DO UPDATE SET trains = EXCLUDED.trains
                """, userId, Date.valueOf(monday), day.getValue(), trains);
    }

    /** La settimana sistemata con «Applica»: i giorni restano com'erano. */
    public void confirm(UUID userId, LocalDate monday) {
        jdbc.update("""
                INSERT INTO athlete_weeks (user_id, week_start, confirmed_at) VALUES (?, ?, now())
                ON CONFLICT (user_id, week_start) DO UPDATE SET confirmed_at = now()
                """, userId, Date.valueOf(monday));
    }
}
