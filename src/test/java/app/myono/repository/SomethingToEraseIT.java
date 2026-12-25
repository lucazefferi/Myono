package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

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
 * La riga «Elimina i dati importati» c'è quando c'è qualcosa da cancellare o un consenso da ritirare
 * ({@link HealthConsentRepository#anythingToErase}), su PostgreSQL (verifiche del taglio 9, 27/09).
 *
 * <p>La query è nuova del taglio 9 e le prove della pagina la tenevano in un mock: tolto il ramo degli allenamenti
 * dal telefono, tutto restava verde (M05), e tornava E5 - chi ha solo allenamenti dal telefono, e un consenso al
 * testo di prima o nessuno, restava senza un modo di cancellarli. Un caso per ramo, e i dati di un'altra atleta,
 * che non contano.
 */
@SpringBootTest
@RequiresDocker
class SomethingToEraseIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private HealthConsentRepository consents;

    @Test
    @DisplayName("niente del telefono, niente da cancellare")
    void nothing() {
        assertThat(consents.anythingToErase(ItUsers.insert(jdbc, "niente-da-cancellare"))).isFalse();
    }

    @Test
    @DisplayName("solo un consenso al testo di prima, senza dati")
    void onlyAnOldConsent() {
        UUID athlete = ItUsers.insert(jdbc, "solo-consenso-v1");
        jdbc.update("INSERT INTO health_consents (user_id, scope, granted_at, text_version) VALUES (?, 'steps', now(), 1)",
                athlete);
        assertThat(consents.anythingToErase(athlete)).isTrue();
    }

    @Test
    @DisplayName("solo i passi")
    void onlySteps() {
        UUID athlete = ItUsers.insert(jdbc, "solo-passi");
        jdbc.update("""
                INSERT INTO health_daily_steps (user_id, provider, day, time_zone, steps, observed_at)
                VALUES (?, 'HEALTH_CONNECT', current_date, 'Europe/Rome', 6200, now())""", athlete);
        assertThat(consents.anythingToErase(athlete)).isTrue();
    }

    @Test
    @DisplayName("solo le notti")
    void onlyNights() {
        UUID athlete = ItUsers.insert(jdbc, "solo-notti");
        jdbc.update("""
                INSERT INTO health_sleep_nights (user_id, provider, day, time_zone, minutes_asleep, observed_at)
                VALUES (?, 'HEALTHKIT', current_date, 'Europe/Rome', 420, now())""", athlete);
        assertThat(consents.anythingToErase(athlete)).isTrue();
    }

    @Test
    @DisplayName("solo il battito a riposo e la HRV")
    void onlyTheHeart() {
        UUID athlete = ItUsers.insert(jdbc, "solo-battito");
        jdbc.update("""
                INSERT INTO health_heart_days (user_id, provider, day, time_zone, resting_bpm, hrv_ms, observed_at)
                VALUES (?, 'HEALTH_CONNECT', current_date, 'Europe/Rome', NULL, 58, now())""", athlete);
        assertThat(consents.anythingToErase(athlete)).isTrue();
    }

    @Test
    @DisplayName("solo gli allenamenti importati, dai due telefoni o da un file")
    void onlyImportedWorkouts() {
        for (String provider : new String[] {"HEALTH_CONNECT", "HEALTHKIT", "FIT_UPLOAD"}) {
            UUID athlete = ItUsers.insert(jdbc, "solo-allenamenti-" + provider.toLowerCase());
            aWorkoutFrom(athlete, provider);
            assertThat(consents.anythingToErase(athlete)).as(provider).isTrue();
        }
    }

    @Test
    @DisplayName("un allenamento fatto con Myono non conta, e nemmeno i dati di un'altra atleta")
    void notAnotherSourceNorAnotherAthlete() {
        UUID athlete = ItUsers.insert(jdbc, "solo-myono");
        aWorkoutFrom(athlete, "IN_APP");
        aWorkoutFrom(athlete, "MANUAL");
        aWorkoutFrom(athlete, "PHOTO");
        UUID other = ItUsers.insert(jdbc, "altra-atleta");
        jdbc.update("INSERT INTO health_consents (user_id, scope, granted_at, text_version) VALUES (?, 'steps', now(), 2)",
                other);
        jdbc.update("""
                INSERT INTO health_daily_steps (user_id, provider, day, time_zone, steps, observed_at)
                VALUES (?, 'HEALTH_CONNECT', current_date, 'Europe/Rome', 6200, now())""", other);
        aWorkoutFrom(other, "HEALTHKIT");

        assertThat(consents.anythingToErase(athlete)).isFalse();
    }

    /** Un allenamento e la sua sorgente, com'è scritto da un caricamento. */
    private void aWorkoutFrom(UUID athlete, String provider) {
        UUID activity = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, title, source, external_id)
                VALUES (?, ?, now() - interval '1 day', 'RUNNING', 'Corsa', ?, ?)""",
                activity, athlete, provider, "ext-" + activity);
        jdbc.update("""
                INSERT INTO activity_sources (id, user_id, activity_id, provider, external_id, start_time, sport_type,
                                              data_quality)
                VALUES (?, ?, ?, ?, ?, now() - interval '1 day', 'RUNNING', 80)""",
                UUID.randomUUID(), athlete, activity, provider, "ext-" + activity);
    }
}
