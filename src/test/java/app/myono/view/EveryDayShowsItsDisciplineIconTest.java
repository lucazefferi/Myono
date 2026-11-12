package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WeekAtAGlance;

/**
 * Nei giorni della settimana ogni disciplina programmata e' un'icona, non una parola (Luca, 29/09, ridisegnando la
 * settimana a bento: <i>«non dimenticare le icone delle discipline programmate nei giorni della settimana»</i>). Erano tre -
 * corsa, camminata, palestra - e il nuoto, l'escursione e la bici uscivano come una sigla («Nuo»): ora sono icone, nel
 * cerchio del giorno e nella riga sotto.
 */
class EveryDayShowsItsDisciplineIconTest {

    private static String render(List<List<WeekAtAGlance.Sport>> perDay) {
        LocalDate monday = LocalDate.of(2026, 9, 28);
        List<WeekAtAGlance.Day> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            days.add(new WeekAtAGlance.Day(monday.plusDays(i), i < perDay.size() ? perDay.get(i) : List.of(),
                    WeekAtAGlance.State.AHEAD));
        }
        Map<String, Object> model = new HashMap<>();
        model.put("today", monday);
        model.put("week", new WeekAtAGlance(days));
        return TemplatePages.view("fragments/week-strip :: days(week=${week})", model);
    }

    private static WeekAtAGlance.Sport sport(String name) {
        return new WeekAtAGlance.Sport(name, false, false);
    }

    @Test
    @DisplayName("corsa, camminata, palestra, nuoto, escursione e bici: un'icona ciascuna, nel cerchio e nella riga sotto")
    void everyDisciplineIsAnIcon() {
        for (String name : List.of("running", "walking", "strength", "swimming", "hiking", "cycling")) {
            String alone = render(List.of(List.of(sport(name))));
            assertThat(alone).as("%s da sola nel cerchio", name).contains("week-disc-icon")
                    .containsPattern("(?s)week-disc-icon.*?<svg").doesNotContain("week-disc-name");
            String second = render(List.of(List.of(sport("running"), sport(name))));
            if (!name.equals("running")) {
                assertThat(second).as("%s come seconda disciplina, nella riga sotto", name)
                        .containsPattern("(?s)week-sport-icon.*?<svg").doesNotContain("week-sport-name");
            }
        }
    }

    /**
     * «Altro» (un'attivita' con il nome scritto) e' l'omino che corre, come la riga «Aggiungi attivita'»: la pillola della
     * domenica diceva «ALTRO» a lettere (09/11, Luca: <i>«Deve apparire logo omino che corre per le attivita' "altro"»</i>).
     */
    @Test
    @DisplayName("«Altro» e' l'omino che corre, nel cerchio e nella riga sotto, non la parola")
    void anotherSportIsTheRunningMan() {
        String runningMan = TemplatePages.view("fragments/icons :: icon(name='add-activity')", new HashMap<>()).strip();
        String alone = render(List.of(List.of(sport("other"))));
        assertThat(alone).doesNotContain("week-disc-name")
                .containsPattern("(?s)week-disc-icon[^>]*>\\s*<span>\\s*" + java.util.regex.Pattern.quote(runningMan));
        String second = render(List.of(List.of(sport("running"), sport("other"))));
        assertThat(second).doesNotContain("week-sport-name")
                .containsPattern("(?s)week-sport-icon[^>]*>\\s*<span>\\s*" + java.util.regex.Pattern.quote(runningMan));
    }
}
