package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Scan S-043, su PostgreSQL vero: le query che leggevano tutta la storia hanno un limite, e dicono
 * ancora le stesse cose.
 *
 * <p>I grafici settimanali legavano un'attività alla sua settimana con un'uguaglianza su
 * un'espressione, che nessun indice ha: ogni ricalcolo leggeva tutti gli allenamenti dell'atleta.
 * Ora c'è anche un limite inferiore su {@code start_time}. Il lavoro notturno filtrava quattro
 * tabelle per data, da cui nessun indice parte; ora chiede, per ogni atleta, se c'è qualcosa. SQL con
 * parametri nuovi e un {@code make_interval} con un cast: si prova dove gira, non su un mock.
 */
@SpringBootTest
@RequiresDocker
class TheHistoryIsReadWithABoundIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityQueryRepository activities;
    @Autowired private UserActivitySummaryRepository engaged;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        jdbc.update("DELETE FROM users");
        athlete = app.myono.ItUsers.insert(jdbc, "bound");
    }

    private void run(UUID who, Instant when, int metres) {
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type,
                                        duration_s, distance_m)
                VALUES (?, ?, 'WATCH', ?, ?, 'RUNNING', 1800, ?)
                """, UUID.randomUUID(), who, UUID.randomUUID().toString(), Timestamp.from(when), metres);
    }

    @Test
    @DisplayName("le settimane del grafico contano gli allenamenti della finestra, e solo quelli")
    void theWeeksCountWhatIsInTheWindow() {
        Instant now = Instant.now();
        run(athlete, now.minus(1, ChronoUnit.HOURS), 5000);
        run(athlete, now.minus(15, ChronoUnit.DAYS), 7000);
        run(athlete, now.minus(200, ChronoUnit.DAYS), 42000);
        // Il lunedi' della settimana piu' vecchia della finestra, all'una: e' prima di "adesso meno
        // otto settimane", ed e' per questo che il limite su start_time ha due settimane di margine.
        // Senza questa corsa un limite troppo stretto restava verde (giro 3 dello scan).
        run(athlete, LocalDate.now(ROME).with(java.time.DayOfWeek.MONDAY).minusWeeks(8)
                .atTime(1, 0).atZone(ROME).toInstant(), 3000);

        double metres = activities.weeklyVolumes(athlete, 8, ROME, null).stream()
                .mapToDouble(week -> week.distanceMeters())
                .sum();
        double bySport = activities.weeklyVolumesBySport(athlete, 8, ROME, List.of("RUNNING")).stream()
                .mapToDouble(ActivityQueryRepository.SportWeek::distanceMeters)
                .sum();

        assertThat(metres).isEqualTo(15000);
        assertThat(bySport).isEqualTo(15000);
    }

    /**
     * Dal 15/11 uno sport «Altro» puo' avere i km del GPS (il motocross dal vivo): sessanta chilometri in moto non sono
     * volume di allenamento. Per l'atleta senza un obiettivo in km le settimane contavano la distanza di ogni attivita', e
     * il motocross sarebbe entrato nelle barre, nel «Recent weeks» del coach e nella memoria di ventisei settimane. La
     * seduta si conta, i suoi km no: si leggono sul suo allenamento.
     */
    @Test
    @DisplayName("i km di uno sport «Altro» non entrano nel volume della settimana; la sua seduta si conta")
    void theKilometresOfAnotherSportAreNotVolume() {
        Instant now = Instant.now();
        run(athlete, now.minus(1, ChronoUnit.HOURS), 5000);
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, title,
                                        duration_s, distance_m)
                VALUES (?, ?, 'IN_APP', ?, ?, 'OTHER', 'Motocross', 4320, 60000)
                """, UUID.randomUUID(), athlete, UUID.randomUUID().toString(), Timestamp.from(now.minus(3, ChronoUnit.HOURS)));

        // E uno sport importato che l'app non riconosce (Luca, 15/11: «Escludi gli sport importati dal volume settimanale
        // se l'app non lo riconosce»): uno sci di fondo di un orologio sta nel database con il nome del fornitore, e l'app
        // lo legge come «Altro» (SportType.normalize). Una bici con un nome che l'app riconosce conta.
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, distance_m)
                VALUES (?, ?, 'WATCH', ?, ?, 'BackcountrySki', 7200, 18000), (?, ?, 'WATCH', ?, ?, 'EBikeRide', 3600, 20000)
                """, UUID.randomUUID(), athlete, UUID.randomUUID().toString(), Timestamp.from(now.minus(5, ChronoUnit.HOURS)),
                UUID.randomUUID(), athlete, UUID.randomUUID().toString(), Timestamp.from(now.minus(7, ChronoUnit.HOURS)));

        var weeks = activities.weeklyVolumes(athlete, 2, ROME, null);

        assertThat(weeks).as("una riga per settimana, anche con piu' sport dentro").hasSize(3);
        assertThat(weeks.stream().mapToDouble(week -> week.distanceMeters()).sum()).as("la corsa e la bici")
                .isEqualTo(25000);
        assertThat(weeks.stream().mapToInt(week -> week.sessions()).sum()).as("quattro allenamenti, due senza km di volume")
                .isEqualTo(4);
        assertThat(activities.weeklyVolumes(athlete, 2, ROME, List.of("RUNNING")).stream()
                .mapToDouble(week -> week.distanceMeters()).sum()).as("con un obiettivo in km, solo quello sport")
                .isEqualTo(5000);
    }

    @Test
    @DisplayName("il lavoro notturno trova chi ha fatto qualcosa, e non chi non ha fatto niente")
    void theNightFindsWhoWasActive() {
        UUID quiet = app.myono.ItUsers.insert(jdbc, "quiet");
        run(quiet, Instant.now().minus(60, ChronoUnit.DAYS), 5000);
        jdbc.update("INSERT INTO weight_entries (user_id, weighed_on, weight_kg) VALUES (?, ?, 70)",
                athlete, java.sql.Date.valueOf(LocalDate.now()));

        List<UUID> found = engaged.findEngagedSince(Instant.now().minus(7, ChronoUnit.DAYS),
                LocalDate.now().minusDays(8));

        assertThat(found).containsExactly(athlete);
    }
}
