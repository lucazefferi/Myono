package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteEventView;
import app.hybrx.dto.WeekAtAGlance;
import app.hybrx.model.AthleteEvent;
import app.hybrx.model.EventKind;
import app.hybrx.model.SportType;

/**
 * Una corsa registrata all'ora della gara è la gara (01/11, Luca con la settimana di domenica cerchiata: <i>«nonostante abbia
 * registrato attività di corsa nell'orario previsto per la gara, anziché contarla come gara e dare conclusa la gara segna una
 * nuova attività di corsa chiusa e lascia la gara come non completata nella settimana»</i>). Quale corsa è la gara lo dice
 * {@code RaceRuns}, che il foglio del risultato usava già; la settimana della home ora lo chiede
 * ({@code AthleteEventService.racesRun}) e disegna la gara fatta, una volta sola.
 */
class ARaceRunIsTheRaceTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 26);
    private static final LocalDate SUNDAY = MONDAY.plusDays(6);

    private static AthleteEventView race() {
        AthleteEvent event = new AthleteEvent(UUID.randomUUID(), SUNDAY, EventKind.RACE, "10k Chiavari", null,
                SportType.RUNNING);
        event.planTiming(LocalTime.of(9, 30), null);
        return AthleteEventView.of(event, SUNDAY);
    }

    /** La settimana di Luca: palestra e corsa fatte la domenica, con la gara di corsa quel giorno. */
    private static WeekAtAGlance week() {
        List<WeekAtAGlance.Day> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            days.add(new WeekAtAGlance.Day(MONDAY.plusDays(i), i == 6
                    ? List.of(new WeekAtAGlance.Sport("strength", false, true), new WeekAtAGlance.Sport("running", false, true))
                    : List.of(), i == 6 ? WeekAtAGlance.State.DONE : WeekAtAGlance.State.REST));
        }
        return new WeekAtAGlance(days);
    }

    private static String render(WeekAtAGlance week) {
        Map<String, Object> model = new HashMap<>();
        model.put("today", SUNDAY);
        model.put("week", week);
        String html = TemplatePages.view("fragments/week-strip :: days(week=${week})", model);
        return html.substring(html.lastIndexOf("<li"));
    }

    @Test
    @DisplayName("la corsa della gara: nel cerchio la bandierina con la spunta, e la gara non si ripete sotto come da fare")
    void theRunIsTheRace() {
        AthleteEventView race = race();
        WeekAtAGlance week = week().withEvents(List.of(race), Set.of(race.id()));
        WeekAtAGlance.Day sunday = week.days().get(6);
        assertThat(sunday.raceRun()).isTrue();
        assertThat(sunday.primary().name()).as("la corsa che è stata la gara, nel cerchio").isEqualTo("running");

        String column = render(week);
        assertThat(column).contains("week-done-tick").contains(">Gara<")
                .as("niente scarpa della gara sotto, da arrivare").doesNotContain("week-event-sport");
    }

    @Test
    @DisplayName("senza una corsa della gara, la gara resta una data da venire sotto al cerchio")
    void withoutTheRunTheRaceWaits() {
        AthleteEventView race = race();
        WeekAtAGlance week = week().withEvents(List.of(race), Set.of());
        assertThat(week.days().get(6).raceRun()).isFalse();
        assertThat(week.days().get(6).primary().name()).isEqualTo("strength");
        assertThat(render(week)).contains("week-event-sport").doesNotContain(">Gara<");
    }
}
