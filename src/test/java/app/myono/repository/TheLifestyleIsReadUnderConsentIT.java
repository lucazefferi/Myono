package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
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
import app.myono.dto.SleepAverage;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;

/**
 * <b>Il sonno e i passi medi per le abitudini della notte, solo con il consenso per il coach; e la seduta spostata
 * che lo dice (V171).</b>
 *
 * <p>Luca, 22/10: le osservazioni con <i>«media del sonno, media passi, se sposta spesso delle sedute»</i>. Le medie
 * finiscono nelle note che il coach legge, quindi la query chiede lo stesso consenso di {@code forTheCoach}: senza,
 * niente, nemmeno come media. Una lettura per giorno (la più recente, mai due telefoni sommati), e oggi fuori.
 */
@SpringBootTest
@RequiresDocker
class TheLifestyleIsReadUnderConsentIT extends DatabaseIntegrationTestBase {

    private static final LocalDate TODAY = LocalDate.parse("2026-10-22");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private HealthConsentRepository consents;
    @Autowired
    private HealthSleepRepository nights;
    @Autowired
    private HealthStepsRepository days;
    @Autowired
    private PlannedSessionRepository planned;

    private void night(UUID athlete, String provider, LocalDate day, int minutes, Instant observed) {
        jdbc.update("""
                INSERT INTO health_sleep_nights (user_id, provider, day, time_zone, minutes_asleep, observed_at)
                VALUES (?, ?, ?, 'Europe/Rome', ?, ?)""", athlete, provider, day, minutes, Timestamp.from(observed));
    }

    private void steps(UUID athlete, String provider, LocalDate day, int steps, Instant observed) {
        jdbc.update("""
                INSERT INTO health_daily_steps (user_id, provider, day, time_zone, steps, observed_at)
                VALUES (?, ?, ?, 'Europe/Rome', ?, ?)""", athlete, provider, day, steps, Timestamp.from(observed));
    }

    @Test
    @DisplayName("senza consenso niente; con il consenso una lettura per giorno, la piu' recente, e oggi fuori")
    void averagesUnderConsent() {
        UUID athlete = ItUsers.insert(jdbc, "stile-di-vita");
        Instant early = Instant.parse("2026-10-21T06:00:00Z");
        Instant later = Instant.parse("2026-10-21T09:00:00Z");
        night(athlete, "HEALTH_CONNECT", TODAY.minusDays(2), 360, early);
        night(athlete, "HEALTHKIT", TODAY.minusDays(2), 999, early.minusSeconds(60));
        night(athlete, "HEALTH_CONNECT", TODAY.minusDays(1), 400, later);
        night(athlete, "HEALTH_CONNECT", TODAY, 10, later);
        night(athlete, "HEALTH_CONNECT", TODAY.minusDays(40), 10, later);
        steps(athlete, "HEALTH_CONNECT", TODAY.minusDays(1), 4000, early);
        steps(athlete, "HEALTHKIT", TODAY.minusDays(1), 6000, later);
        steps(athlete, "HEALTH_CONNECT", TODAY, 50, later);

        LocalDate from = TODAY.minusDays(28);
        assertThat(nights.averageForTheCoach(athlete, from, TODAY)).as("senza consenso, niente").isEmpty();
        assertThat(days.averageForTheCoach(athlete, from, TODAY)).isEmpty();

        consents.grant(athlete, HealthConsentRepository.SLEEP, later);
        consents.grant(athlete, HealthConsentRepository.STEPS, later);

        assertThat(nights.averageForTheCoach(athlete, from, TODAY))
                .as("360 e 400: la lettura piu' recente del giorno, oggi e il mese scorso fuori")
                .contains(new SleepAverage(380, 2));
        assertThat(days.averageForTheCoach(athlete, from, TODAY))
                .as("6000 del telefono letto dopo, non la somma").contains(new HealthStepsRepository.StepsAverage(6000, 1));
    }

    @Test
    @DisplayName("una seduta trascinata su un altro giorno resta segnata come spostata nel database")
    void aMovedSessionIsStored() {
        UUID athlete = ItUsers.insert(jdbc, "seduta-spostata");
        PlannedSession session = new PlannedSession(athlete);
        session.describe(SportType.RUNNING, TODAY, null, null, null, null, null);
        planned.saveAndFlush(session);
        PlannedSession loaded = planned.findById(session.getId()).orElseThrow();
        loaded.moveTo(TODAY.plusDays(1));
        planned.saveAndFlush(loaded);

        assertThat(jdbc.queryForObject("SELECT moved FROM planned_sessions WHERE id = ?", Boolean.class,
                session.getId())).isTrue();
    }
}
