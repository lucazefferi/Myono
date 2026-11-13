package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il tempo di lavoro di un'attività: quello in movimento, e il trascorso solo se manca.
 *
 * <p>Davide, 25/09, con la foto di una ripetuta: «ho stoppato il timer nei riposi tra ripetute.
 * Garmin legge effettivi 28 min ma app prende il tempo totale». La card mostrava TEMPO 36:23 accanto
 * a PASSO 4:50/km, cioè 28:59 su 6 km: il passo era sul tempo in movimento, il tempo no.
 */
class ActivityTimeTest {

    @Test
    @DisplayName("the moving time when there is one, the elapsed one when it is missing or zero")
    void theMovingTimeFirst() {
        assertThat(ActivityTime.workSeconds(null, 1739, 2183)).isEqualTo(1739);
        assertThat(ActivityTime.workSeconds(null, null, 2183)).isEqualTo(2183);
        assertThat(ActivityTime.workSeconds(null, 0, 2183)).isEqualTo(2183);
        assertThat(ActivityTime.workSeconds(null, null, null)).isNull();
        assertThat(ActivityTime.workSeconds(1500, 1739, 2183))
                .as("the athlete's effective time wins over both")
                .isEqualTo(1500);
    }

    @Test
    @DisplayName("the activity answers with the same rule")
    void theActivityUsesTheRule() {
        Activity run = new Activity(UUID.randomUUID(), UUID.randomUUID(), Instant.now(), "RUNNING");
        run.setDurationSeconds(2183);
        run.setMovingTimeSeconds(1739);

        assertThat(run.getWorkSeconds()).isEqualTo(1739);
    }

    @Test
    @DisplayName("and the same rule in SQL, for the queries: the same expression with and without the alias")
    void theSameRuleInSql() {
        assertThat(ActivityTime.SQL)
                .isEqualTo("COALESCE(effective_time_s, NULLIF(moving_time_s, 0), duration_s)");
        assertThat(ActivityTime.SQL_A).as("la stessa espressione, con le colonne di «a»")
                .isEqualTo(ActivityTime.SQL.replaceAll("\\b(effective_time_s|moving_time_s|duration_s)\\b", "a.$1"));
    }
}
