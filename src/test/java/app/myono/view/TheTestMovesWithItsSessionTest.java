package app.myono.view;

import static app.myono.view.AgendaPages.LUNEDI;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteEventView;
import app.myono.dto.PlannedSessionView;
import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.service.PlannedSessionService.AgendaDay;

/**
 * Nel calendario il test è la sua seduta (06/11, Davide: <i>«va solo lo spostamento delle icone degli allenamenti che doppiano
 * i test e non quello dei test»</i>): nel giorno di un test la seduta della sua disciplina si disegna come test, in giallo, ed è
 * l'icona che si trascina; la sagoma fissa del test non si ripete accanto. Una seduta sola è il test: la prima della sua
 * disciplina.
 */
class TheTestMovesWithItsSessionTest {

    private static AthleteEventView test(LocalDate day, SportType sport) {
        return AthleteEventView.of(new AthleteEvent(UUID.randomUUID(), day, EventKind.TEST, "Test dei 5 km", null, sport),
                AgendaPages.OGGI);
    }

    @Test
    @DisplayName("il giorno del test: la corsa è il test, gialla e trascinabile; la sagoma fissa non c'è; la seconda corsa no")
    void theSessionIsTheTest() {
        LocalDate friday = LUNEDI.plusDays(4);
        PlannedSessionView run = AgendaPages.corsa(friday);
        PlannedSessionView second = AgendaPages.corsa(friday);
        AgendaDay day = new AgendaDay(friday, List.of(run, second)).withEvents(List.of(test(friday, SportType.RUNNING)));
        assertThat(day.isTheTest(run)).isTrue();
        assertThat(day.isTheTest(second)).as("due corse non sono due test").isFalse();

        String page = AgendaPages.planned(model -> model.put("agendaWeek", java.util.stream.IntStream.range(0, 7)
                .mapToObj(LUNEDI::plusDays).map(d -> d.equals(friday) ? day : new AgendaDay(d, List.of())).toList()));
        assertThat(page).containsPattern("class=\"agenda-disc is-tinted tint-test\\s+is-test\"")
                .doesNotContain("class=\"agenda-event-sport\"");

        AgendaDay otherSport = new AgendaDay(friday, List.of(run)).withEvents(List.of(test(friday, SportType.STRENGTH)));
        assertThat(otherSport.isTheTest(run)).as("un test di palestra non è la corsa").isFalse();
        assertThat(otherSport.coveredByTest(otherSport.events().get(0))).isFalse();
    }
}
