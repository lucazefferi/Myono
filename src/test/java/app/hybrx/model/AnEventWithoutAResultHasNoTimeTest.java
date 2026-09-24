package app.hybrx.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

/**
 * L'ora e la durata di una data segnata valgono solo per una gara e un test.
 *
 * <p>Il commento del modulo diceva che lo script le nascondeva sugli altri tipi e che il server le
 * ignorava: lo script non le guardava, quindi un intervento mostrava «ora di partenza» e «durata», e
 * il server le salvava (scan, giro 3, S-179). Ora il modello non le tiene su un tipo senza risultato,
 * e lo script le nasconde sugli stessi tipi di {@link EventKind#canHaveAResult()} - due elenchi, uno
 * per lato, che questa prova tiene uguali come quello della disciplina.
 */
class AnEventWithoutAResultHasNoTimeTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");

    @Test
    void anEventWithoutAResultDoesNotKeepATime() {
        for (EventKind kind : EventKind.values()) {
            AthleteEvent event = new AthleteEvent(
                    UUID.randomUUID(), LocalDate.of(2026, 10, 4), kind, "x", null, null);
            event.planTiming(LocalTime.of(8, 30), (short) 105);
            if (kind.canHaveAResult()) {
                assertThat(event.getStartsAt()).as(kind.name()).isEqualTo(LocalTime.of(8, 30));
                assertThat(event.getExpectedMinutes()).as(kind.name()).isEqualTo((short) 105);
            } else {
                assertThat(event.getStartsAt()).as(kind.name()).isNull();
                assertThat(event.getExpectedMinutes()).as(kind.name()).isNull();
            }
        }
    }

    @Test
    void theScriptHidesTheSameFieldsTheServerDrops() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        assertThat(listIn(script, "CON_DISCIPLINA")).as("CON_DISCIPLINA in app.js")
                .isEqualTo(kindsWhere(EventKind::hasDiscipline));
        assertThat(listIn(script, "CON_ORARIO")).as("CON_ORARIO in app.js")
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
