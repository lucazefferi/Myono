package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

/**
 * Il luogo, la distanza e il dislivello di una data segnata valgono solo per una gara e un test: su un intervento il server non
 * li tiene (scan, giro 3, S-179, quando i campi erano l'ora e la durata), e lo script nasconde i campi sugli stessi tipi di
 * {@link EventKind#canHaveAResult()} - due elenchi, uno per lato, che questa prova tiene uguali come quello della disciplina.
 */
class AnEventWithoutAResultHasNoCourseTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");

    @Test
    void anEventWithoutAResultKeepsNoCourse() {
        app.myono.dto.RaceCourse course = app.myono.dto.RaceCourse.typed("21,1", "300", "Genova");
        for (EventKind kind : EventKind.values()) {
            AthleteEvent event = new AthleteEvent(
                    UUID.randomUUID(), LocalDate.of(2026, 10, 4), kind, "x", null, null);
            event.describeCourse(course);
            assertThat(event.course()).as(kind.name())
                    .isEqualTo(kind.canHaveAResult() ? course : app.myono.dto.RaceCourse.NONE);
        }
    }

    @Test
    void theScriptHidesTheSameFieldsTheServerDrops() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        assertThat(listIn(script, "CON_DISCIPLINA")).as("CON_DISCIPLINA in app.js")
                .isEqualTo(kindsWhere(EventKind::hasDiscipline));
        assertThat(listIn(script, "WITH_A_COURSE")).as("WITH_A_COURSE in app.js")
                .isEqualTo(kindsWhere(EventKind::canHaveAResult));
    }

    private static String kindsWhere(java.util.function.Predicate<EventKind> rule) {
        return Arrays.stream(EventKind.values()).filter(rule).map(Enum::name).sorted()
                .collect(Collectors.joining(","));
    }

    private static String listIn(String script, String name) {
        Matcher m = Pattern.compile("var " + name + " = \\[([^\\]]*)\\]").matcher(script);
        if (!m.find()) {
            return "(manca)";
        }
        return Arrays.stream(m.group(1).split(",")).map(s -> s.trim().replace("'", ""))
                .sorted().collect(Collectors.joining(","));
    }
}
