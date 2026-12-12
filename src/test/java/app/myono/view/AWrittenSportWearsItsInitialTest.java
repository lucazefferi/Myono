package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlannedSessionView;
import app.myono.model.SportType;

/**
 * A sport the athlete wrote by hand wears its initial in a circle, in the plan and in the calendar (12/12, Luca: «icona
 * della disciplina nel piano prende l'iniziale della disciplina»); our sports keep their silhouette.
 */
class AWrittenSportWearsItsInitialTest {

    @Test
    @DisplayName("«Calcio» è la C in un cerchio; senza nome, o per uno sport nostro, resta la sagoma")
    void theNameIsTheInitial() {
        assertThat(SportType.iconFor("other", "calcio")).isEqualTo("letter-C");
        assertThat(SportType.iconFor("OTHER", "  mma")).isEqualTo("letter-M");
        assertThat(SportType.iconFor("other", " ")).isEqualTo(SportType.iconFor("other"));
        assertThat(SportType.iconFor("running", "Calcio")).isEqualTo(SportType.iconFor("running"));
    }

    @Test
    @DisplayName("la seduta del calendario con il nome scritto porta la sua iniziale")
    void theCalendarRowWearsIt() {
        PlannedSessionView view = new PlannedSessionView(UUID.randomUUID(), SportType.OTHER,
                java.time.LocalDate.of(2026, 12, 14), null, null, null, null, null, null,
                app.myono.model.PlannedStatus.PLANNED, null, null, null, null, null, "Padel");
        assertThat(view.iconName()).isEqualTo("letter-P");
    }

    @Test
    @DisplayName("la riga del piano dice il nome scritto al posto di «Altro», con la sua iniziale")
    void thePlanRowSaysTheName() {
        java.util.Map<String, Object> model = new HashMap<>();
        model.put("r", new app.myono.dto.PlanWeekView.Row(null, "lun 9", "other", SportType.iconFor("other", "Calcio"),
                "Calcio", "90′", false, false, null, null, "Calcio", null));
        String row = TemplatePages.view("training/plan :: planSessionBody(row=${r})", model);
        assertThat(row).contains(" · Calcio").doesNotContain(" · Altro").containsPattern(">\\s*C\\s*</text>");
    }

    @Test
    @DisplayName("il set di icone disegna la lettera in un cerchio, e lo switch resta per le altre")
    void theIconSetDrawsTheLetter() {
        String letter = TemplatePages.view("fragments/icons :: icon(name='letter-C')", new HashMap<>());
        assertThat(letter).contains("ico-letter").contains("<circle").containsPattern(">\\s*C\\s*</text>");
        String run = TemplatePages.view("fragments/icons :: icon(name='sport-running')", new HashMap<>());
        assertThat(run).contains("<svg").doesNotContain("ico-letter");
    }
}
