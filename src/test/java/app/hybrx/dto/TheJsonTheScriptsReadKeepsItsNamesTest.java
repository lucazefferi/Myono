package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The records a script reads as JSON keep the names it reads.
 *
 * <p>Nothing in Java calls {@code TelemetrySeries.offsets()} or {@code HealthStepsView.timeZone()}:
 * Jackson reads them by reflection and {@code app.js} / {@code health-sync.js} read the result by
 * name. So a bytecode search for dead code finds them unread - the pruning of scan S-139 had them on
 * its list - and a rename leaves the suite green and the charts and the health tables empty. This
 * pins the names the scripts use, through the {@code ObjectMapper} Spring Boot builds, so the date
 * format counts too: the script prints {@code date} as it arrives.
 */
class TheJsonTheScriptsReadKeepsItsNamesTest {

    private final ApplicationContextRunner boot = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class));

    @Test
    @DisplayName("the activity charts get metric, unit, offsets and values (app.js)")
    void theChartsGetTheirSeries() {
        boot.run(context -> {
            JsonNode series = json(context.getBean(ObjectMapper.class),
                    new TelemetrySeries("hr", "bpm", List.of(0, 5), Arrays.asList(141.0, null)));

            assertThat(names(series)).contains("metric", "unit", "offsets", "values");
            assertThat(series.get("values").get(1).isNull())
                    .as("a gap is a null, which Chart.js draws as a gap")
                    .isTrue();
        });
    }

    @Test
    @DisplayName("the health tables get provider, date, timeZone and the amount (health-sync.js)")
    void theHealthTablesGetTheirRows() {
        boot.run(context -> {
            ObjectMapper mapper = context.getBean(ObjectMapper.class);
            JsonNode steps = json(mapper, new HealthStepsView("HEALTHKIT",
                    LocalDate.of(2026, 9, 24), "Europe/Rome", 8200, Instant.EPOCH));
            JsonNode sleep = json(mapper, new HealthSleepView("HEALTH_CONNECT",
                    LocalDate.of(2026, 9, 24), "Europe/Rome", 431, Instant.EPOCH));

            assertThat(names(steps)).contains("provider", "date", "timeZone", "steps");
            assertThat(names(sleep)).contains("provider", "date", "timeZone", "minutes");
            assertThat(steps.get("date").asText())
                    .as("printed as it arrives, so a date and not an array of numbers")
                    .isEqualTo("2026-09-24");
        });
    }

    private static JsonNode json(ObjectMapper mapper, Object value) throws Exception {
        return mapper.readTree(mapper.writeValueAsString(value));
    }

    private static List<String> names(JsonNode node) {
        List<String> names = new java.util.ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
