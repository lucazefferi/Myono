package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.ActivityFilter;
import app.hybrx.dto.ActivitySummary;
import app.hybrx.repository.ActivityQueryRepository.FirstOnRecord;
import app.hybrx.repository.ActivityQueryRepository.MonthFigures;

/**
 * Le tre letture che fanno rispondere il coach a «com'era la cadenza quando ho iniziato a correre?»
 * (Luca, 04/10), su PostgreSQL vero: dal più vecchio, il primo registrato di ogni disciplina, e i mesi
 * con le cifre dei grafici - <i>«deve valere per tutti i dati presenti nei grafici»</i>.
 */
@SpringBootTest
@RequiresDocker
class TheCoachReadsTheFirstRunsIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ActivityQueryRepository activities;

    @Test
    @DisplayName("dal più vecchio, con il filtro: le prime corse, e la potenza massima e il dislivello nel riepilogo")
    void theOldestFirst() {
        UUID athlete = ItUsers.insert(jdbc, "prime-corse");
        UUID someoneElse = ItUsers.insert(jdbc, "altre-corse");
        UUID first = workout(athlete, "RUNNING", "2025-11-03T07:00:00Z", 76, 140, 160, null, null, null);
        UUID second = workout(athlete, "RUNNING", "2025-11-06T07:00:00Z", 78, 142, 165, 250, 520, 85.5);
        workout(athlete, "CYCLING", "2025-10-01T07:00:00Z", 85, 130, 150, null, null, null);
        workout(athlete, "RUNNING", "2026-09-30T07:00:00Z", 82, 150, 175, null, null, null);
        workout(someoneElse, "RUNNING", "2025-01-01T07:00:00Z", 70, 150, 175, null, null, null);

        List<ActivitySummary> oldest = activities.findOldest(athlete,
                new ActivityFilter("RUNNING", null, null, ROME), 2);

        assertThat(oldest).extracting(ActivitySummary::id).containsExactly(first, second);
        assertThat(oldest.get(1).maxPowerWatts()).isEqualTo(520);
        assertThat(oldest.get(1).elevationGainMeters()).isEqualTo(85.5);
        assertThat(activities.findNewest(athlete, new ActivityFilter("RUNNING", null, null, ROME), 1))
                .extracting(ActivitySummary::sportType).containsExactly("RUNNING");
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, someoneElse);
    }

    @Test
    @DisplayName("il primo allenamento registrato di ogni disciplina, solo dell'atleta")
    void theFirstOfEachDiscipline() {
        UUID athlete = ItUsers.insert(jdbc, "primo-di-ognuna");
        UUID someoneElse = ItUsers.insert(jdbc, "primo-di-altri");
        workout(athlete, "RUNNING", "2025-11-06T07:00:00Z", 78, null, null, null, null, null);
        workout(athlete, "RUNNING", "2025-11-03T07:00:00Z", 76, null, null, null, null, null);
        workout(athlete, "CYCLING", "2026-02-10T08:00:00Z", 85, null, null, null, null, null);
        workout(someoneElse, "RUNNING", "2024-01-01T07:00:00Z", 70, null, null, null, null, null);

        assertThat(activities.firstOnRecord(athlete)).containsExactly(
                new FirstOnRecord("RUNNING", Instant.parse("2025-11-03T07:00:00Z")),
                new FirstOnRecord("CYCLING", Instant.parse("2026-02-10T08:00:00Z")));
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, someoneElse);
    }

    /**
     * Un mese per disciplina, nel mese dell'atleta; ogni media senza gli allenamenti che quella cifra
     * non l'hanno - una corsa senza fascia non è una frequenza di zero.
     */
    @Test
    @DisplayName("i mesi con passo, frequenza, cadenza, potenza e dislivello, nel mese dell'atleta")
    void theMonthsWithTheChartFigures() {
        UUID athlete = ItUsers.insert(jdbc, "mesi-con-cifre");
        // 10 km in 3000 s e 5 km in 1500 s: 300 s/km. Cadenze 80 e 84, frequenza solo sulla prima.
        workout(athlete, "RUNNING", "2026-05-03T07:00:00Z", 80, 150, 170, 240, 600, 100.0, 10_000, 3_000);
        workout(athlete, "RUNNING", "2026-05-20T07:00:00Z", 84, null, null, 260, null, 50.0, 5_000, 1_500);
        // Le 23:30 UTC del 31 maggio sono le 01:30 del 1° giugno a Roma: è di giugno.
        workout(athlete, "RUNNING", "2026-05-31T23:30:00Z", 90, 160, 180, null, null, null, 8_000, 2_400);
        // Prima della finestra: non conta.
        workout(athlete, "RUNNING", "2026-03-01T07:00:00Z", 70, 140, 150, null, null, null, 8_000, 2_400);

        List<MonthFigures> months = activities.monthlyFigures(athlete,
                LocalDate.of(2026, 4, 7).atStartOfDay(ROME).toInstant(), ROME);

        assertThat(months).extracting(MonthFigures::month)
                .containsExactly(YearMonth.of(2026, 5), YearMonth.of(2026, 6));
        MonthFigures may = months.get(0);
        assertThat(may.sportType()).isEqualTo("RUNNING");
        assertThat(may.paceSecondsPerKm()).isEqualTo(300.0);
        assertThat(may.avgHeartRate()).isEqualTo(150);
        assertThat(may.maxHeartRate()).isEqualTo(170);
        assertThat(may.avgCadence()).isEqualTo(82.0);
        assertThat(may.avgPowerWatts()).isEqualTo(250);
        assertThat(may.climbMeters()).isEqualTo(150.0);
        assertThat(months.get(1).avgCadence()).isEqualTo(90.0);
        assertThat(months.get(1).avgPowerWatts()).isNull();
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /**
     * Gli ultimi allenamenti con una misura (04/10, la sera): le corse scritte con km e minuti e basta
     * non contano, quella di luglio con cadenza, potenza e frequenza sì - e solo dell'atleta.
     */
    @Test
    @DisplayName("gli ultimi allenamenti con una frequenza, una cadenza, una potenza o un dislivello")
    void theNewestMeasured() {
        UUID athlete = ItUsers.insert(jdbc, "misurati");
        UUID someoneElse = ItUsers.insert(jdbc, "misurati-altri");
        UUID july = workout(athlete, "RUNNING", "2026-07-15T16:47:00Z", 81, 165, 181, 346, 511, null);
        UUID climbOnly = workout(athlete, "HIKING", "2026-08-20T08:00:00Z", null, null, null, null, null, 640.0);
        workout(athlete, "RUNNING", "2026-09-22T17:00:00Z", null, null, null, null, null, null);
        workout(athlete, "RUNNING", "2026-09-30T17:00:00Z", null, null, null, null, null, 0.4);
        workout(someoneElse, "RUNNING", "2026-10-01T17:00:00Z", 85, 150, 170, 300, 400, null);

        assertThat(activities.findNewestMeasured(athlete, 4)).extracting(ActivitySummary::id)
                .containsExactly(climbOnly, july);
        assertThat(activities.findNewestMeasured(athlete, 1)).extracting(ActivitySummary::id)
                .containsExactly(climbOnly);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, someoneElse);
    }

    /**
     * I totali di un periodo per disciplina, con le cifre dei grafici (04/10, «la ricerca si deve adattare»):
     * ogni media senza gli allenamenti che quella cifra non l'hanno, il massimo dei massimi, il dislivello
     * sommato, il tempo in movimento sommato.
     */
    @Test
    @DisplayName("i totali di un periodo con frequenza, cadenza, potenza e dislivello")
    void thePeriodTotalsCarryTheChartFigures() {
        UUID athlete = ItUsers.insert(jdbc, "periodo");
        workout(athlete, "RUNNING", "2026-05-03T07:00:00Z", 80, 150, 170, 240, 600, 100.0, 10_000, 3_000);
        workout(athlete, "RUNNING", "2026-05-20T07:00:00Z", 84, null, 182, 260, null, 50.0, 5_000, 1_500);
        workout(athlete, "RUNNING", "2026-03-01T07:00:00Z", 70, 140, 199, 999, 999, 900.0, 8_000, 2_400);

        List<ActivityQueryRepository.SportPeriod> may = activities.periodBySport(athlete,
                Instant.parse("2026-05-01T00:00:00Z"), Instant.parse("2026-06-01T00:00:00Z"));

        assertThat(may).hasSize(1);
        ActivityQueryRepository.SportPeriod running = may.get(0);
        assertThat(running.sessions()).isEqualTo(2);
        assertThat(running.movingSeconds()).isEqualTo(4_500L);
        assertThat(running.paceSecondsPerKm()).isEqualTo(300.0);
        assertThat(running.avgHeartRate()).isEqualTo(150);
        assertThat(running.maxHeartRate()).as("il massimo dei massimi, non quello di marzo").isEqualTo(182);
        assertThat(running.avgCadence()).isEqualTo(82.0);
        assertThat(running.avgPowerWatts()).isEqualTo(250);
        assertThat(running.maxPowerWatts()).isEqualTo(600);
        assertThat(running.climbMeters()).isEqualTo(150.0);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private UUID workout(UUID athlete, String sport, String at, Integer cadence, Integer avgHr, Integer maxHr,
            Integer power, Integer maxPower, Double climb) {
        return workout(athlete, sport, at, cadence, avgHr, maxHr, power, maxPower, climb, 8_000, 2_400);
    }

    private UUID workout(UUID athlete, String sport, String at, Integer cadence, Integer avgHr, Integer maxHr,
            Integer power, Integer maxPower, Double climb, int metres, int seconds) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, title, source, external_id,
                                        duration_s, distance_m, avg_cadence, avg_hr, max_hr, avg_power_w,
                                        max_power_w, elevation_gain_m)
                VALUES (?, ?, ?, ?, 'Allenamento', 'MANUAL', ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, athlete, Timestamp.from(Instant.parse(at)), sport, id.toString(), seconds, metres,
                cadence, avgHr, maxHr, power, maxPower, climb);
        return id;
    }
}
