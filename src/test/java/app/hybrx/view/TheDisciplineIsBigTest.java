package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DayPlan;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;

/**
 * <b>In «In programma» la disciplina è grande, con la sua sagoma</b> (09/11, Luca, scegliendo il mock B: <i>«voglio che la
 * disciplina degli allenamenti in programma sia scritta bella grande, devi girare POV e si deve vedere bene [...]
 * immediatamente comprensibile»</i>, e poi <i>«in minuscolo con iniziale maiuscola»</i>). Il nome della seduta è il titolo
 * grande con la sagoma della disciplina davanti, e il tipo («Ripetute») scende nella riga sotto, perché il nome resti uno.
 * Sotto la settimana la carta resta com'era. Test e gara: {@code TheTestHasItsCardTest}, {@code TheRaceHasItsCardTest}.
 */
class TheDisciplineIsBigTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 9);

    private static String render(boolean lead, PlannedSessionView session) {
        Map<String, Object> model = new HashMap<>();
        model.put("today", TODAY);
        model.put("plan", new DayPlan(TODAY, List.of(session)));
        model.put("lead", lead);
        return TemplatePages.view("fragments/week-strip :: dayCards(plan=${plan}, lead=${lead})", model);
    }

    private static String sagoma(String name) {
        return TemplatePages.view("fragments/icons :: icon(name='" + name + "')", new HashMap<>()).strip();
    }

    @Test
    @DisplayName("«Palestra» grande con il manubrio davanti, in «In programma»")
    void theGymIsBigWithItsShape() {
        PlannedSessionView gym = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, TODAY, null, null,
                (short) 60, null, null, null, PlannedStatus.PLANNED, null, null);
        String card = render(true, gym);

        assertThat(card).containsPattern("(?s)class=\"next-planned-title is-big\"><span\\s+class=\"next-planned-sport\""
                + "\\s+aria-hidden=\"true\">\\s*" + Pattern.quote(sagoma("sport-strength"))
                + "\\s*</span><span>Palestra</span></h3>");
    }

    @Test
    @DisplayName("il tipo della seduta scende sotto il nome grande; sotto la settimana resta accanto, senza sagoma")
    void theKindGoesBelow() {
        PlannedSessionView intervals = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null,
                new BigDecimal("8"), null, null, null, null, PlannedStatus.PLANNED, null, null, SessionKind.QUALITY);

        String lead = render(true, intervals);
        assertThat(lead).contains(sagoma("sport-running"))
                .containsPattern("(?s)<span>Corsa</span></h3>\\s*<span class=\"next-planned-kind\">Ripetute</span>");

        PlannedSessionView training = new PlannedSessionView(UUID.randomUUID(), SportType.TRAINING, TODAY, null, null,
                (short) 45, null, null, null, PlannedStatus.PLANNED, null, null);
        assertThat(render(true, training)).as("«Altro allenamento» ha la sagoma generica della seduta, non un posto vuoto")
                .contains(sagoma("session"));

        String below = render(false, intervals);
        assertThat(below).as("sotto la settimana, com'era")
                .doesNotContain("is-big").doesNotContain("next-planned-sport").doesNotContain("next-planned-kind")
                .containsPattern("<span>Corsa</span> · <span>Ripetute</span></h3>");
    }
}
