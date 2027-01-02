package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import app.myono.dto.PlannedSessionForm;
import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedSession;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** A planned session is a day (29/12: «Tolgo orario ovunque»): no page but the one of the night asks an hour, and nothing that carries it can hold one. */
class APlannedSessionHasNoHourTest {

    @Test
    @DisplayName("nessuna pagina chiede un'ora, tranne quella della notte, e il foglio di una seduta non ne manda")
    void noPageAsksForIt() throws IOException {
        try (Stream<Path> pages = Files.walk(Path.of("src/main/resources/templates"))) {
            // The night written by hand asks when it began and when it ended (02/01): hours already lived, not a plan's.
            List<String> asking = pages.filter(page -> page.toString().endsWith(".html") && !page.endsWith("health/history.html"))
                    .filter(page -> read(page).contains("type=\"time\"")).map(Path::toString).toList();
            assertThat(asking).as("un campo ora in una pagina").isEmpty();
        }
        String agenda = AgendaPages.planned(model -> model.put("agendaWeek", AgendaPages.settimana(AgendaPages.corsa(AgendaPages.OGGI))));
        assertThat(agenda).contains("name=\"distanceKm\"").doesNotContain("name=\"time\"");
    }

    @Test
    @DisplayName("né la seduta, né la sua riga, né il suo modulo hanno dove tenerla")
    void nothingCarriesIt() {
        assertThat(Arrays.stream(PlannedSession.class.getDeclaredFields()).map(java.lang.reflect.Field::getType))
                .doesNotContain(LocalTime.class);
        assertThat(Arrays.stream(PlannedSessionView.class.getRecordComponents()).map(java.lang.reflect.RecordComponent::getType))
                .doesNotContain(LocalTime.class);
        assertThat(Arrays.stream(PlannedSessionForm.class.getRecordComponents()).map(java.lang.reflect.RecordComponent::getName))
                .contains("day").doesNotContain("time");
    }

    private static String read(Path page) {
        try {
            return Files.readString(page, StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new java.io.UncheckedIOException(unreadable);
        }
    }
}
