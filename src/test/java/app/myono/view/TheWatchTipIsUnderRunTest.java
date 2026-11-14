package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlannedSessionView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;

/**
 * L'avviso dell'orologio sta sotto «Esegui», dove «Esegui» c'è (10/10).
 *
 * <p>Luca: <i>«metti un avviso sotto esegui: se hai un dispositivo esterno per misurare i battiti fallo partire e fermalo
 * in concomitanza con esegui e termina, in modo che Myono riesca a capire che i due allenamenti sono collegati»</i>. Per
 * tutti e sempre, sulla scheda di palestra, su quella a blocchi e sulla seduta di oggi della home; non dove «Esegui» non
 * si può premere. Le pagine vere, rese con il controller vero.
 */
class TheWatchTipIsUnderRunTest {

    /** Dal 26/10 una riga sola con il «?» (la parte alta della scheda compattata, mock A); la spiegazione nel fumetto. */
    private static final String TIP = "class=\"plan-watch-tip\"";
    private static final String WORDS = "Usi un orologio o una fascia cardio?";
    /**
     * Dal 26/10 sera «avvialo anche lui»: «Con l'orologio: avvialo con «Esegui»» si leggeva come se l'orologio facesse
     * partire la scheda (Luca: «sembra anche con esegui da orologio parta anche la scheda»).
     */
    private static final String SHORT = "Usi un orologio? Avvialo anche lui quando premi «Esegui»";

    @Test
    @DisplayName("sulla scheda di palestra, sotto «Esegui scheda»; non su una scheda vuota")
    void underRunOnTheGymSchedule() {
        String page = GymPages.planPage(new GymPages.Server().open(GymPages.forzaA(), null));
        assertThat(page).contains(TIP).contains(WORDS).contains(SHORT);
        assertThat(TemplatePages.element(page, TIP)).as("la frase intera nel «?»")
                .contains("class=\"explain-body\"").contains(WORDS);
        assertThat(page.indexOf(TIP)).isGreaterThan(page.indexOf("/execute\""));

        assertThat(GymPages.planPage(new GymPages.Server().open(GymPages.vuota(), null))).doesNotContain(TIP);
    }

    @Test
    @DisplayName("sulla scheda a blocchi, sotto «Esegui scheda»; non senza blocchi")
    void underRunOnABlockSchedule() {
        TrainingPlanView hyrox = new TrainingPlanView(UUID.randomUUID(), "Hyrox simulazione", null, List.of(), 0,
                SportType.HYROX, List.of(app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 8, 1000, null,
                        null, 60, null)));
        String page = TemplatePages.main("plan/blocks", new GymPages.Server().openBlocks(hyrox, Map.of()));
        assertThat(page).contains(TIP);
        assertThat(page.indexOf(TIP)).isGreaterThan(page.indexOf("form=\"plan-blocks-execute\""));

        TrainingPlanView empty = new TrainingPlanView(UUID.randomUUID(), "Hyrox", null, List.of(), 0, SportType.HYROX,
                List.of());
        assertThat(TemplatePages.main("plan/blocks", new GymPages.Server().openBlocks(empty, Map.of())))
                .doesNotContain(TIP);
    }

    @Test
    @DisplayName("sulla seduta di oggi della home, sotto «Inizia l'attività», una volta per carta")
    void underRunOnTodaysSession() throws Exception {
        HomePages pages = new HomePages();
        LocalDate today = BodyPages.NOW.today();
        UUID legs = UUID.randomUUID();
        PlannedSessionView gym = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, today, null, null,
                (short) 75, legs, "Gambe", null, PlannedStatus.PLANNED, null, null, null, null);
        when(pages.planned.next(any())).thenReturn(List.of(gym));
        when(pages.planned.plannedBetween(any(), any(), any())).thenReturn(List.of(gym));
        when(pages.planned.gymToday(any())).thenReturn(Optional.of(gym));
        when(pages.plans.all(any())).thenReturn(List.of(new TrainingPlanView(legs, "Gambe", null, List.of(), 0)));
        String main = pages.render(Map.of());

        // Dal 06/11 «Inizia l'attività» è l'ultima casella della seduta, e la scheda la esegue PlannedSessionController.start.
        String run = "action=\"/planned/" + gym.id() + "/inizia\"";
        String sheet = TemplatePages.element(TemplatePages.element(main, "class=\"week-today\""),
                "class=\"agenda-sheet next-planned-sheet\"");
        assertThat(sheet).contains(TIP);
        assertThat(sheet.indexOf(TIP)).isGreaterThan(sheet.indexOf(run));
        assertThat(count(main, TIP)).as("tante quante le carte con «Inizia»").isEqualTo(count(main, run));
    }

    private static int count(String text, String what) {
        return text.split(java.util.regex.Pattern.quote(what), -1).length - 1;
    }
}
