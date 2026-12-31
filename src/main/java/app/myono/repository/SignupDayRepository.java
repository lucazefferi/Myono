package app.myono.repository;

import java.sql.Date;
import java.time.LocalDate;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** How many accounts activated themselves, day by day ({@code signup_days}, V311). No athlete's data: a day and a number. */
@Repository
public class SignupDayRepository {

    private final JdbcTemplate jdbc;

    public SignupDayRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Takes one of the day's places, if one is left. One statement, so two sign-ups at once never pass the ceiling: the second
     * waits on the row, and a rollback gives the place back.
     */
    public boolean take(LocalDate day, int ceiling) {
        return ceiling > 0 && jdbc.update("""
                INSERT INTO signup_days (day, activated) VALUES (?, 1)
                ON CONFLICT (day) DO UPDATE SET activated = signup_days.activated + 1 WHERE signup_days.activated < ?
                """, Date.valueOf(day), ceiling) == 1;
    }

    /** How many places the day has given. */
    public int taken(LocalDate day) {
        return jdbc.queryForList("SELECT activated FROM signup_days WHERE day = ?", Integer.class, Date.valueOf(day))
                .stream().findFirst().orElse(0);
    }
}
