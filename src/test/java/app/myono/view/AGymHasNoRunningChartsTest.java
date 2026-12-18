package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivityDetail;

/**
 * Luca, 18/12, with the charts of a gym workout from his watch, a «Cadenza (/min)» under the heart rate: <i>«il passo non ha
 * senso in palestra»</i>. A gym workout draws the heart rate and the power; pace, cadence, climb and running form are a run's.
 */
class AGymHasNoRunningChartsTest {

    private static ActivityDetail workout(String sport) {
        return new ActivityDetail(UUID.randomUUID(), Instant.parse("2026-12-18T13:07:00Z"), sport, "Allenamento", 5635,
                null, null, 98, null, null, 12, List.of(), 5635, false, null, 115, 494, true, null);
    }

    private static String charts(String sport) {
        return TemplatePages.element(ActivityPages.render(new ActivityPages.Server().open(workout(sport), Map.of(), true,
                new app.myono.dto.ActivityLaps(List.of()))),
                "id=\"charts\"");
    }

    @Test
    @DisplayName("una palestra ha il battito e la potenza, non passo, cadenza, quota e dinamiche di corsa")
    void theGymDrawsWhatItHas() {
        assertThat(charts("STRENGTH")).contains("chart-hr").contains("chart-power").doesNotContain("chart-pace")
                .doesNotContain("chart-cadence").doesNotContain("chart-altitude").doesNotContain("chart-grade")
                .doesNotContain("chart-ground-contact");
        assertThat(charts("RUNNING")).contains("chart-pace").contains("chart-cadence").contains("chart-altitude");
    }
}
