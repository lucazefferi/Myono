package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.HealthHeartUpload;
import app.myono.dto.HealthHeartView;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Resting heart rate and HRV of each day (V278): the latest read wins without erasing a value it did not send, the coach
 * reads them only under the heart consent, and the purge takes only what is older than the year.
 */
@SpringBootTest
@RequiresDocker
class TheHeartOfEachDayIsKeptIT extends DatabaseIntegrationTestBase {

    private static final LocalDate DAY = LocalDate.parse("2026-12-08");
    private static final Instant FIRST = Instant.parse("2026-12-08T20:00:00Z");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private HealthHeartRepository heart;
    @Autowired
    private HealthConsentRepository consents;

    @Test
    @DisplayName("una lettura più recente aggiorna il giorno, e non cancella il valore che non porta")
    void theLatestReadWinsWithoutErasing() {
        UUID athlete = ItUsers.insert(jdbc, "battito-giorno");
        heart.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST, List.of(new HealthHeartUpload.Day(DAY, 54, 48)));
        heart.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST.plusSeconds(3600),
                List.of(new HealthHeartUpload.Day(DAY, 52, null)));
        heart.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST.minusSeconds(3600),
                List.of(new HealthHeartUpload.Day(DAY, 70, 90)));
        consents.grant(athlete, HealthConsentRepository.HEART, FIRST);

        assertThat(heart.forTheCoach(athlete)).containsExactly(new HealthHeartView("HEALTHKIT", DAY, 52, 48));
    }

    @Test
    @DisplayName("il coach li legge solo con il consenso al battito, e solo quelli dell'atleta")
    void theCoachReadsThemUnderTheConsent() {
        UUID athlete = ItUsers.insert(jdbc, "battito-consenso");
        UUID other = ItUsers.insert(jdbc, "battito-altro");
        heart.save(athlete, "HEALTH_CONNECT", "Europe/Rome", FIRST, List.of(new HealthHeartUpload.Day(DAY, 50, 61)));
        heart.save(other, "HEALTH_CONNECT", "Europe/Rome", FIRST, List.of(new HealthHeartUpload.Day(DAY, 60, 30)));
        consents.grant(athlete, HealthConsentRepository.SLEEP, FIRST);
        assertThat(heart.forTheCoach(athlete)).isEmpty();

        consents.grant(athlete, HealthConsentRepository.HEART, FIRST);
        assertThat(heart.forTheCoach(athlete)).containsExactly(new HealthHeartView("HEALTH_CONNECT", DAY, 50, 61));
    }

    @Test
    @DisplayName("la pulizia toglie solo i giorni più vecchi del limite")
    void thePurgeTakesOnlyTheOldDays() {
        UUID athlete = ItUsers.insert(jdbc, "battito-pulizia");
        LocalDate old = DAY.minusYears(1).minusDays(1);
        heart.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST,
                List.of(new HealthHeartUpload.Day(old, 55, null), new HealthHeartUpload.Day(DAY, 53, null)));

        assertThat(heart.deleteBefore(DAY.minusYears(1), 100)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_heart_days WHERE user_id = ?", Integer.class, athlete))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("il database rifiuta un giorno senza valori e un battito impossibile")
    void theTableRefusesTheImpossible() {
        UUID athlete = ItUsers.insert(jdbc, "battito-vincoli");
        for (String values : List.of("NULL, NULL", "10, NULL", "NULL, 301")) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO health_heart_days (user_id, provider, day, time_zone, resting_bpm, hrv_ms, observed_at)
                    VALUES (?, 'HEALTHKIT', current_date, 'Europe/Rome', %s, now())""".formatted(values), athlete))
                    .as(values).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        }
    }
}
