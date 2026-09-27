package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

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
 * <p>Nothing in Java calls {@code TelemetrySeries.offsets()}: Jackson reads it by reflection and
 * {@code app.js} reads the result by name. So a bytecode search for dead code finds it unread - the
 * pruning of scan S-139 had it on its list - and a rename leaves the suite green and the charts empty.
 * This pins the names the script uses, through the {@code ObjectMapper} Spring Boot builds.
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

    private static JsonNode json(ObjectMapper mapper, Object value) throws Exception {
        return mapper.readTree(mapper.writeValueAsString(value));
    }

    private static List<String> names(JsonNode node) {
        List<String> names = new java.util.ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
