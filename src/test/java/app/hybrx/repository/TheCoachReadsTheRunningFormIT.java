package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.RunningForm;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Il tempo di contatto, l'oscillazione e il rapporto verticale delle corse che legge il coach, su un PostgreSQL vero
 * (15/10): una query per tutte, solo le righe dell'atleta, e il {@code SMALLINT} e i {@code NUMERIC} letti per quello
 * che il driver restituisce.
 */
@SpringBootTest
@RequiresDocker
class TheCoachReadsTheRunningFormIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityQueryRepository activities;

    private UUID run(UUID athlete, BigDecimal oscillationMm, BigDecimal ratio, Integer contactMs) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s,
                                        distance_m, avg_vertical_oscillation_mm, avg_vertical_ratio,
                                        avg_ground_contact_ms)
                VALUES (?, ?, 'FIT_UPLOAD', ?, now(), 'RUNNING', 1471, 4020, ?, ?, ?)
                """, id, athlete, UUID.randomUUID().toString(), oscillationMm, ratio, contactMs);
        return id;
    }

    @Test
    @DisplayName("le tre medie delle corse dell'atleta, solo di quelle che le hanno, e mai di un altro")
    void theFormOfTheAthletesRuns() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "forma");
        UUID other = app.hybrx.ItUsers.insert(jdbc, "altro");
        UUID measured = run(athlete, new BigDecimal("84.0"), new BigDecimal("8.10"), 280);
        UUID onlyContact = run(athlete, null, null, 231);
        UUID none = run(athlete, null, null, null);
        UUID theirs = run(other, new BigDecimal("90.0"), null, 300);

        Map<UUID, RunningForm> forms = activities.runningForms(athlete,
                List.of(measured, onlyContact, none, theirs));

        assertThat(forms).containsOnlyKeys(measured, onlyContact);
        assertThat(forms.get(measured)).isEqualTo(new RunningForm(new BigDecimal("84.0"), new BigDecimal("8.10"), 280));
        assertThat(forms.get(onlyContact).groundContactMs()).isEqualTo(231);
        assertThat(forms.get(onlyContact).verticalOscillationMm()).isNull();
        assertThat(activities.runningForms(athlete, List.of())).isEmpty();
    }
}
