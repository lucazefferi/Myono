package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DayPlan;
import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.SportType;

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

    /**
     * «Stesse dimensioni del font per il titolo di tutte le card» (09/11, Luca, subito dopo): la seduta, il check-up, il test,
     * la gara e il risultato hanno il titolo della stessa misura. Chiesto alla cascata, sulle catene vere della Home (prese
     * dal banco), perché una regola scritta dopo con un altro selettore può batterla.
     */
    @Test
    @DisplayName("in «In programma» il titolo di ogni carta ha la stessa misura")
    void everyTitleIsTheSameSize() throws IOException {
        String box = "section#in-programma.card.coming-up-box";
        Map<String, List<Cascade.El>> titoli = Map.of(
                "check-up", Cascade.chain("html", "body", "main.app-shell", box, "a.card.next-planned.week-plan.checkup-card",
                        "div.card-head", "h3.next-planned-title"),
                "seduta", Cascade.chain("html", "body", "main.app-shell", box, "div.week-today", "div.week-plan-day",
                        "div.card.next-planned.week-plan", "div.card-head", "h3.next-planned-title.is-big"),
                "test", Cascade.chain("html", "body", "main.app-shell", box, "div.card.next-planned.week-plan.race-card.test-card",
                        "div.card-head", "h3.next-planned-title.is-big"),
                "risultato", Cascade.chain("html", "body", "main.app-shell", box,
                        "div.card.next-planned.week-plan.race-card.result-card.test-card", "div.card-head", "h3.next-planned-title"),
                "gara", Cascade.chain("html", "body", "main.app-shell", box, "div.card.next-planned.week-plan.race-card",
                        "div.card-head", "h3.next-planned-title.is-big"));
        Cascade css = Cascade.app();
        titoli.forEach((carta, catena) -> {
            Cascade.Winner vince = css.winner(catena, "font-size", Cascade.Context.PHONE);
            assertThat(vince).as("%s: nessuna regola gli dà una misura", carta).isNotNull();
            assertThat(vince.value()).as("%s: vince «%s»", carta, vince.selector()).isEqualTo("28px");
        });
    }
}
