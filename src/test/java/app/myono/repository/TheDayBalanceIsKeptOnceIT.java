package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * <b>Il bilancio di ogni giorno si tiene una volta per atleta e giorno, e si riscrive solo se cambia</b> (V271, 01/12: il
 * grafico «Deficit e surplus»). La carta del cibo lo scrive a ogni disegno: la seconda scrittura uguale non tocca la riga
 * ({@code updated_at} resta), una diversa la cambia, un numero fuori dai tetti si tiene al bordo invece di fermare la home, e
 * la lettura è dell'atleta e della sua finestra.
 */
@SpringBootTest
@RequiresDocker
class TheDayBalanceIsKeptOnceIT extends DatabaseIntegrationTestBase {

    private static final LocalDate MONDAY = LocalDate.parse("2026-11-30");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private NutritionDayBalances balances;

    private Timestamp touched(UUID athlete, LocalDate day) {
        return jdbc.queryForObject("SELECT updated_at FROM nutrition_day_balances WHERE user_id = ? AND day = ?",
                Timestamp.class, athlete, day);
    }

    @Test
    @DisplayName("una riga per giorno; la stessa scrittura non la tocca, una diversa sì; ai bordi i numeri fuori dai tetti")
    void oneRowADay() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "bilancio-giorno");
        UUID other = ItUsers.insert(jdbc, "bilancio-altro");

        balances.record(athlete, MONDAY, 2600, 429);
        Timestamp first = touched(athlete, MONDAY);
        Thread.sleep(20);
        balances.record(athlete, MONDAY, 2600, 429);
        assertThat(touched(athlete, MONDAY)).as("la stessa scrittura non riscrive").isEqualTo(first);

        balances.record(athlete, MONDAY, 2600, 512);
        assertThat(touched(athlete, MONDAY)).as("le attive cambiate sì").isAfter(first);
        balances.record(athlete, MONDAY.plusDays(1), null, 40_000);
        balances.record(other, MONDAY, 1800, 0);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM nutrition_day_balances WHERE user_id = ?", Integer.class,
                athlete)).isEqualTo(2);
        assertThat(balances.between(athlete, MONDAY, MONDAY.plusDays(6))).containsExactly(
                new NutritionDayBalances.Day(MONDAY, 2600, 512),
                new NutritionDayBalances.Day(MONDAY.plusDays(1), null, 30_000));
        assertThat(balances.between(athlete, MONDAY.plusDays(1), MONDAY.plusDays(1))).hasSize(1);
        assertThat(balances.firstDay(athlete)).isEqualTo(MONDAY);
        assertThat(balances.firstDay(UUID.randomUUID())).isNull();
    }
}
