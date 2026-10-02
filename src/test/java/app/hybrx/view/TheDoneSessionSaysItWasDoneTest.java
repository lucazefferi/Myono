package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DayPlan;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;

/**
 * Una seduta del giorno gia' fatta lo dice, nella sua carta (Luca, 02/10: <i>«La camminata l'ho fatta quindi "in
 * programma oggi" deve far capire quella attività era in programma ed è stata fatta»</i>, mock C): l'occhiello «Fatta»
 * al posto di «In programma», e la spunta piena al posto della V, che apre la piega come lei. Quella ancora da fare,
 * nello stesso giorno, resta com'era.
 */
class TheDoneSessionSaysItWasDoneTest {

    private static final LocalDate OGGI = LocalDate.of(2026, 10, 2);
    private static final String CARD = "<div class=\"card next-planned week-plan";

    private static PlannedSessionView session(SportType sport, PlannedStatus status) {
        return new PlannedSessionView(UUID.randomUUID(), sport, OGGI, null, null, (short) 30, null, null, null,
                status, null, null);
    }

    private static List<String> cards(PlannedSessionView... sessions) {
        Map<String, Object> model = new HashMap<>();
        model.put("today", OGGI);
        model.put("weekPlans", List.of(new DayPlan(OGGI, List.of(sessions))));
        model.put("openDay", OGGI);
        String day = TemplatePages.element(TemplatePages.view("fragments/week-strip :: plans", model),
                "<div class=\"week-plan-day\"");
        List<String> found = new java.util.ArrayList<>();
        for (int at = day.indexOf(CARD); at >= 0; at = day.indexOf(CARD, at + 1)) {
            found.add(TemplatePages.element(day.substring(at), CARD));
        }
        return found;
    }

    private static String summary(String card) {
        return card.substring(card.indexOf("<summary"), card.indexOf("</summary>"));
    }

    @Test
    @DisplayName("la camminata fatta dice «Fatta» con la spunta; la palestra ancora da fare «In programma» con la V")
    void theDoneOneSaysSo() {
        List<String> cards = cards(session(SportType.WALKING, PlannedStatus.DONE),
                session(SportType.STRENGTH, PlannedStatus.PLANNED));
        assertThat(cards).hasSize(2);

        String done = cards.get(0);
        assertThat(done.substring(0, done.indexOf('>'))).containsPattern("class=\"[^\"]*\\bnext-planned-done\\b");
        assertThat(done).contains(">Fatta<").doesNotContain("In programma");
        assertThat(summary(done)).contains("next-planned-done-mark").doesNotContain("session-detail-mark")
                .contains("aria-label=\"Dettagli\"");

        String todo = cards.get(1);
        assertThat(todo.substring(0, todo.indexOf('>'))).doesNotContainPattern("\\bnext-planned-done\\b");
        assertThat(todo).contains("In programma").doesNotContain(">Fatta<");
        assertThat(summary(todo)).contains("session-detail-mark").doesNotContain("next-planned-done-mark");
    }
}
