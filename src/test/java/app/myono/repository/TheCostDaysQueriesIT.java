package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.AdminCostsPage.Grain;
import app.myono.dto.AdminCostsPage.Period;
import app.myono.repository.AiCostDayRepository.Totals;

/**
 * Le query della pagina «Costi» degli admin (V270, 01/12) su PostgreSQL: il registro per giorno di Roma e modello, i Pro
 * contati con la regola di {@code AthletePlans} in una query, la riga di un giorno che non perde i Pro saputi, il
 * riempimento che non tocca una riga che c'è, e i periodi raggruppati nel database con l'ultimo valore saputo dei Pro.
 *
 * <p>Il database delle IT lo condividono tutte le classi: le righe di queste prove stanno nel 2097, dove nessun'altra guarda, e
 * se ne vanno dopo ognuna; i Pro si contano come differenza, perché gli account delle altre classi restano.
 */
@SpringBootTest
@RequiresDocker
class TheCostDaysQueriesIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AiCostDayRepository days;

    private final List<UUID> made = new java.util.ArrayList<>();

    @AfterEach
    void forgetThe2097() {
        jdbc.update("DELETE FROM ai_cost_days WHERE day >= '2097-01-01' AND day < '2098-01-01'");
        for (UUID id : made) {
            jdbc.update("DELETE FROM ai_calls WHERE user_id = ?", id);
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
        made.clear();
    }

    private UUID account(String tag, String plan, String status, boolean livesPlan) {
        UUID id = ItUsers.insert(jdbc, tag);
        jdbc.update("UPDATE users SET plan = ?, account_status = ?, admin_lives_plan = ? WHERE id = ?", plan, status,
                livesPlan, id);
        made.add(id);
        return id;
    }

    private void call(UUID athlete, String model, Instant at, int in, int cached, int out) {
        jdbc.update("INSERT INTO ai_calls (id, user_id, feature, created_at, input_tokens, cached_input_tokens,"
                + " output_tokens, model) VALUES (?, ?, 'chat', ?, ?, ?, ?, ?)", UUID.randomUUID(), athlete,
                Timestamp.from(at), in, cached, out, model);
    }

    @Test
    @DisplayName("il registro per giorno di Roma e modello: le 23:30 UTC sono già il giorno dopo, e una riga senza modello resta sua")
    void theLedgerByRomeDayAndModel() {
        UUID athlete = account("costi-registro", "FREE", "ACTIVE", false);
        call(athlete, "gpt-6-luna", Instant.parse("2097-03-10T10:00:00Z"), 1000, 200, 100);
        call(athlete, "gpt-6-luna", Instant.parse("2097-03-10T12:00:00Z"), 500, 0, 50);
        // Le 23:30 UTC del 10 marzo sono le 00:30 dell'11 a Roma (ora solare, +1).
        call(athlete, "gpt-6-luna", Instant.parse("2097-03-10T23:30:00Z"), 300, 0, 30);
        call(athlete, null, Instant.parse("2097-03-11T08:00:00Z"), 70, 0, 7);
        // Fuori dalla finestra: il 12 a Roma.
        call(athlete, "gpt-6-luna", Instant.parse("2097-03-11T23:10:00Z"), 9999, 0, 999);

        List<AiCostDayRepository.DayModelSpend> rows = days.spendByDayAndModel(Instant.parse("2097-03-09T23:00:00Z"),
                Instant.parse("2097-03-11T23:00:00Z"));

        assertThat(rows).containsExactly(
                new AiCostDayRepository.DayModelSpend(LocalDate.of(2097, 3, 10), "gpt-6-luna", 1500, 200, 150, 2),
                new AiCostDayRepository.DayModelSpend(LocalDate.of(2097, 3, 11), "gpt-6-luna", 300, 0, 30, 1),
                new AiCostDayRepository.DayModelSpend(LocalDate.of(2097, 3, 11), null, 70, 0, 7, 1));
    }

    @Test
    @DisplayName("i Pro adesso: il Pro salvato sì, il Gratuito no, l'admin «Senza limiti» no, l'admin che vive il Pro sì")
    void theProUsersNow() {
        String adminEmail = "costi-admin-" + UUID.randomUUID() + "@admin.test";
        int before = days.countProUsers(List.of(adminEmail));
        account("costi-pro", "PRO", "ACTIVE", false);
        account("costi-gratuito", "FREE", "ACTIVE", false);
        UUID unlimited = account("costi-admin", "PRO", "ACTIVE", false);
        jdbc.update("UPDATE users SET email = ? WHERE id = ?", adminEmail, unlimited);
        assertThat(days.countProUsers(List.of(adminEmail))).as("il Pro, non l'admin senza limiti").isEqualTo(before + 1);
        assertThat(days.countProUsers(List.of())).as("senza elenco degli admin, l'admin è un Pro come gli altri")
                .isEqualTo(before + 2);

        jdbc.update("UPDATE users SET admin_lives_plan = true WHERE id = ?", unlimited);
        assertThat(days.countProUsers(List.of(adminEmail))).as("l'admin che vive il suo Pro conta").isEqualTo(before + 2);
        jdbc.update("UPDATE users SET admin_lives_plan = false, account_status = 'SUSPENDED' WHERE id = ?", unlimited);
        assertThat(days.countProUsers(List.of(adminEmail))).as("un'email in elenco non attiva non è admin: il suo Pro conta")
                .isEqualTo(before + 2);
    }

    @Test
    @DisplayName("un giorno si riscrive senza perdere i Pro saputi; il riempimento non tocca una riga che c'è")
    void writingAndFilling() {
        LocalDate day = LocalDate.of(2097, 4, 2);
        days.writeDay(day, new Totals(new BigDecimal("1.25"), 10, 1000, 100, 200), 7);
        days.writeDay(day, new Totals(new BigDecimal("1.50"), 12, 1200, 120, 240), null);
        Map<String, Object> row = jdbc.queryForMap("SELECT dollars, calls, input_tokens, pro_users FROM ai_cost_days"
                + " WHERE day = ?", java.sql.Date.valueOf(day));
        assertThat((BigDecimal) row.get("dollars")).isEqualByComparingTo("1.50");
        assertThat(row).containsEntry("calls", 12).containsEntry("input_tokens", 1200L).containsEntry("pro_users", 7);

        assertThat(days.fillDay(day, new Totals(new BigDecimal("0.10"), 1, 1, 0, 1))).isFalse();
        assertThat(jdbc.queryForObject("SELECT dollars FROM ai_cost_days WHERE day = ?", BigDecimal.class,
                java.sql.Date.valueOf(day))).isEqualByComparingTo("1.50");
        assertThat(days.fillDay(day.minusDays(1), new Totals(new BigDecimal("0.10"), 1, 1, 0, 1))).isTrue();
        assertThat(jdbc.queryForObject("SELECT pro_users FROM ai_cost_days WHERE day = ?", Integer.class,
                java.sql.Date.valueOf(day.minusDays(1)))).as("riempito: i Pro non si sanno").isNull();
        assertThat(days.writtenDays(LocalDate.of(2097, 4, 1), LocalDate.of(2097, 4, 30)))
                .containsExactly(day.minusDays(1), day);
    }

    @Test
    @DisplayName("i periodi nel database: le somme per settimana dal lunedì e per mese, i Pro dell'ultimo giorno che li sa")
    void thePeriods() {
        // Lunedì 1 aprile 2097, due giorni con i Pro e uno senza dopo; poi una settimana dopo, e maggio.
        days.writeDay(LocalDate.of(2097, 4, 1), new Totals(new BigDecimal("1.00"), 1, 1, 0, 1), 5);
        days.writeDay(LocalDate.of(2097, 4, 3), new Totals(new BigDecimal("2.00"), 1, 1, 0, 1), 6);
        days.fillDay(LocalDate.of(2097, 4, 5), new Totals(new BigDecimal("0.50"), 1, 1, 0, 1));
        days.fillDay(LocalDate.of(2097, 4, 9), new Totals(new BigDecimal("0.25"), 1, 1, 0, 1));
        days.writeDay(LocalDate.of(2097, 5, 2), new Totals(new BigDecimal("3.00"), 1, 1, 0, 1), 9);
        LocalDate from = LocalDate.of(2097, 1, 1);
        LocalDate to = LocalDate.of(2097, 12, 31);

        assertThat(days.periods(Grain.DAY, LocalDate.of(2097, 4, 2), LocalDate.of(2097, 4, 5)))
                .extracting(Period::start, Period::pro)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(LocalDate.of(2097, 4, 3), 6),
                        org.assertj.core.groups.Tuple.tuple(LocalDate.of(2097, 4, 5), null));
        List<Period> weeks = days.periods(Grain.WEEK, from, to);
        assertThat(weeks).extracting(Period::start).containsExactly(LocalDate.of(2097, 4, 1), LocalDate.of(2097, 4, 8),
                LocalDate.of(2097, 4, 29));
        assertThat(weeks.get(0).dollars()).isEqualByComparingTo("3.50");
        assertThat(weeks.get(0).pro()).as("il 5 non li sa: vale il 3").isEqualTo(6);
        assertThat(weeks.get(1).pro()).as("una settimana che non li sa mai").isNull();
        List<Period> months = days.periods(Grain.MONTH, from, to);
        assertThat(months).extracting(Period::start).containsExactly(LocalDate.of(2097, 4, 1), LocalDate.of(2097, 5, 1));
        assertThat(months.get(0).dollars()).isEqualByComparingTo("3.75");
        assertThat(months.get(0).pro()).isEqualTo(6);
        assertThat(months.get(1).pro()).isEqualTo(9);
    }
}
