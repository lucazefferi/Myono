package app.myono.repository;

import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.DayAvailability;
import app.myono.model.SportType;

/**
 * Le settimane di «Stile di vita e orari» (V180): una riga per settimana scritta o confermata, e i suoi sette giorni. Ogni
 * istruzione filtra sull'atleta.
 */
@Repository
public class WeekAvailabilityRepository {

    /**
     * La colonna {@code moments} (V180) resta, e con lei il suo vincolo: zero sul riposo, almeno un momento su un giorno con
     * le ore. Dal 02/11 i momenti non si scelgono piu' (Luca: «Elimina selezione fascia, non la usiamo e non ci interessa
     * per ora»): si scrivono tutti e cinque, che volevano dire «Indifferente», e non si leggono. Quelli scritti prima restano
     * nel database finche' Luca non decide di toglierli con la colonna.
     */
    private static final int EVERY_MOMENT = 31;


    /**
     * L'ultima settimana scritta fino a un lunedì, con i suoi giorni.
     *
     * @param monday    il lunedì di quella settimana scritta: lo stesso chiesto, o uno prima (una settimana copiata)
     * @param confirmed se l'atleta l'ha confermata
     * @param days      i sette giorni, da lunedì
     */
    public record Stored(LocalDate monday, boolean confirmed, List<DayAvailability> days) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Stored {
            days = days == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(days));
        }
    }

    private final JdbcTemplate jdbc;

    public WeekAvailabilityRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * La settimana in vigore il {@code monday}: l'ultima scritta fino a quel lunedì. Una lettura sola, sulla chiave primaria.
     * Un giorno che manca fra i sette (non dovrebbe: se ne scrivono sempre sette) è di riposo.
     */
    public Optional<Stored> inForce(UUID userId, LocalDate monday) {
        List<Object[]> rows = new ArrayList<>();
        jdbc.query("""
                SELECT w.week_start, w.confirmed_at IS NOT NULL AS confirmed, d.weekday, d.minutes, d.moments, d.sport,
                       d.kept_minutes
                  FROM athlete_weeks w
                  LEFT JOIN athlete_week_days d ON d.user_id = w.user_id AND d.week_start = w.week_start
                 WHERE w.user_id = ?
                   AND w.week_start = (SELECT max(week_start) FROM athlete_weeks WHERE user_id = ? AND week_start <= ?)
                """, rs -> {
            rows.add(new Object[] {rs.getDate(1).toLocalDate(), rs.getBoolean(2), rs.getObject(3, Integer.class),
                    rs.getObject(4, Integer.class), rs.getInt(5), rs.getString(6), rs.getObject(7, Integer.class)});
        }, userId, userId, Date.valueOf(monday));
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        DayAvailability[] days = new DayAvailability[7];
        for (Object[] row : rows) {
            if (row[2] == null) {
                continue;
            }
            DayOfWeek day = DayOfWeek.of((Integer) row[2]);
            days[day.getValue() - 1] = row[3] == null ? new DayAvailability(day, null, null, (Integer) row[6])
                    : new DayAvailability(day, (Integer) row[3],
                            row[5] == null ? null : SportType.valueOf((String) row[5]));
        }
        List<DayAvailability> week = new ArrayList<>(7);
        for (DayOfWeek day : DayOfWeek.values()) {
            DayAvailability known = days[day.getValue() - 1];
            week.add(known == null ? DayAvailability.rest(day) : known);
        }
        return Optional.of(new Stored((LocalDate) rows.get(0)[0], (Boolean) rows.get(0)[1], week));
    }

    /**
     * Scrive i sette giorni di una settimana, e se è confermata. Cambiare un giorno toglie la conferma: la settimana
     * confermata era un'altra, e va riconfermata.
     */
    public void save(UUID userId, LocalDate monday, List<DayAvailability> days, boolean confirmed) {
        jdbc.update("""
                INSERT INTO athlete_weeks (user_id, week_start, confirmed_at) VALUES (?, ?, CASE WHEN ? THEN now() END)
                ON CONFLICT (user_id, week_start) DO UPDATE SET confirmed_at = EXCLUDED.confirmed_at
                """, userId, Date.valueOf(monday), confirmed);
        jdbc.update("DELETE FROM athlete_week_days WHERE user_id = ? AND week_start = ?", userId, Date.valueOf(monday));
        jdbc.batchUpdate("""
                INSERT INTO athlete_week_days (user_id, week_start, weekday, minutes, moments, sport, kept_minutes)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, days, 7, (statement, day) -> {
                    statement.setObject(1, userId);
                    statement.setDate(2, Date.valueOf(monday));
                    statement.setInt(3, day.day().getValue());
                    statement.setObject(4, day.minutes(), java.sql.Types.SMALLINT);
                    statement.setInt(5, day.trains() ? EVERY_MOMENT : 0);
                    statement.setString(6, day.sport() == null ? null : day.sport().name());
                    statement.setObject(7, day.kept(), java.sql.Types.SMALLINT);
                });
    }
}
