package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class HealthReadPlanTest {
    @Test
    void daylightSavingDaysAreNotAssumedToHaveTwentyFourHours() {
        var plan = HealthReadPlan.windows(ZoneId.of("Europe/Rome"), Instant.parse("2026-03-30T12:00:00Z"));
        assertThat(plan).hasSize(7);
        var changed = plan.stream().filter(w -> w.date().toString().equals("2026-03-29")).findFirst().orElseThrow();
        assertThat(Duration.between(changed.start(), changed.end())).isEqualTo(Duration.ofHours(23));
        assertThat(plan.getLast().end()).isEqualTo(Instant.parse("2026-03-30T12:00:00Z"));
    }

    @Test
    void midnightDoesNotProduceAnEmptyQuery() {
        var plan = HealthReadPlan.windows(ZoneId.of("UTC"), Instant.parse("2026-09-15T00:00:00Z"));
        assertThat(plan).hasSize(6);
        assertThat(plan).allSatisfy(w -> assertThat(w.end()).isAfter(w.start()));
    }

    @Test
    void workoutReadIsBoundedToThirtyDays() {
        Instant now = Instant.parse("2026-09-15T12:00:00Z");
        var window = HealthReadPlan.workoutWindow(now);
        assertThat(window.end()).isEqualTo(now);
        assertThat(Duration.between(window.start(), window.end())).isEqualTo(Duration.ofDays(30));
    }
}
