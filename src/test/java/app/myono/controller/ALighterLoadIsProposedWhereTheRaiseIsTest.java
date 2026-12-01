package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;

import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.service.GymPain;
import app.myono.service.WorkoutSessionService;
import app.myono.view.TemplatePages;

/**
 * Nel tracker, nello stesso punto in cui il coach propone di salire, la proposta di scendere: «Usa 50 kg» / «Tieni 62,5
 * kg», e un esercizio più leggero da fare al suo posto quando la scheda ne ha uno. Luca, 02/11: <i>«prima nello stesso punto
 * in cui il coach consiglia di salire di carico allo stesso modo consigliava di scendere con la modifica autonoma sua da
 * approvare e addirittura consigliava esercizi più leggeri con cui sostituire, deve tornare così»</i>.
 *
 * <p>Il controller e il template veri; la frase e i bottoni li scrive {@link GymPain} (le sue prove sono in
 * {@code GymPainTest}), qui si guarda che arrivino sulla pagina e che il riquadro dell'aumento si faccia da parte.
 */
class ALighterLoadIsProposedWhereTheRaiseIsTest {

    private static final String WHY = "Myono consiglia 50 kg invece di 62,5. Perché: questo esercizio carica una zona"
            + " allenata ieri (gambe: gara «Corsa dei Santi»), e la stanchezza di una zona allenata da poco vale come un"
            + " dolore da 3 a 5: si carica il 20% in meno.";

    private final WorkoutExerciseLogView squat = raised("Squat");
    private final WorkoutExerciseLogView bench = raised("Panca piana");
    private final WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Ipertrofia",
            Instant.parse("2026-11-02T09:00:00Z"), null, null, null, List.of(squat, bench), null);

    @BeforeEach
    void italian() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
    }

    @AfterEach
    void forget() {
        LocaleContextHolder.resetLocaleContext();
    }

    /** Un esercizio con l'aumento del coach ancora da confermare: 2,5 kg sopra i 62,5. */
    private static WorkoutExerciseLogView raised(String name) {
        return new WorkoutExerciseLogView(UUID.randomUUID(), name, null, false, new BigDecimal("2.5"), true,
                List.of(TrackerPages.serie(false), TrackerPages.serie(false)));
    }

    private String page(GymPain.Advice advice) {
        TrackerPages pages = new TrackerPages().with(workout);
        when(pages.sessions.painAdvice(eq(TrackerPages.ATHLETE), any(), any())).thenReturn(Map.of(squat.id(), advice));
        return pages.open(workout.id()).page();
    }

    private static GymPain.Advice advice(String lighter) {
        return new GymPain.Advice(WHY, List.of(new GymPain.Button(GymPain.Choice.EASE, "Abbassa", true),
                new GymPain.Button(GymPain.Choice.KEEP, "Decido io", false)), lighter);
    }

    /** La carta di un esercizio, dalla sua apertura a quella dopo. */
    private static String card(String page, WorkoutExerciseLogView exercise) {
        return TemplatePages.element(page, "id=\"session-exercise-" + exercise.id() + "\"");
    }

    /**
     * Dal 06/11 (Davide: «sotto due bottoni affiancati "abbassa" "decido io" e sotto un bottone "sostituisci con altro
     * esercizio"»): «Abbassa» e «Decido io», e sotto la sostituzione - a un tocco con l'alternativa più leggera della scheda.
     */
    @Test
    @DisplayName("lo squat il giorno dopo la gara: la frase, «Abbassa», «Decido io» e «Sostituisci con Goblet squat»")
    void theBoxProposesTheLowerLoadAndTheLighterExercise() {
        String squatCard = card(page(advice("Goblet squat")), squat);

        String box = TemplatePages.element(squatCard, "class=\"coach-raise-ask pain-advice\"");
        assertThat(box).contains("allenata ieri (gambe: gara «Corsa dei Santi»)")
                .contains(">Abbassa</button>").contains(">Decido io</button>")
                .contains("action=\"/sessions/" + workout.id() + "/exercises/" + squat.id() + "/pain\"")
                .contains("value=\"EASE\"").contains("value=\"KEEP\"");
        assertThat(box.indexOf(">Abbassa<")).as("«Abbassa» e «Decido io» prima della sostituzione")
                .isLessThan(box.indexOf("pain-swap"));
        String swap = TemplatePages.element(box, "class=\"pain-swap\"");
        assertThat(swap).as("la strada delle gambe pesanti, che mette l'alternativa per oggi")
                .contains("action=\"/sessions/" + workout.id() + "/exercises/" + squat.id() + "/legs\"")
                .contains("value=\"LIGHTEN\"").contains("hx-target=\"#workout-tracker\"")
                .contains(">Sostituisci con Goblet squat</button>");
        assertThat(squatCard).as("salire e scendere non si chiedono insieme").doesNotContain("Il coach consiglia di salire");
        assertThat(card(page(advice("Goblet squat")), bench)).as("la panca non ha l'avviso, e tiene l'aumento")
                .contains("Il coach consiglia di salire").doesNotContain("pain-advice");
    }

    @Test
    @DisplayName("senza un'alternativa nella scheda, «Sostituisci con un altro esercizio» apre il foglio di sempre")
    void noLighterOpensTheSwapSheet() {
        String box = TemplatePages.element(card(page(advice(null)), squat), "class=\"coach-raise-ask pain-advice\"");

        assertThat(box).contains(">Abbassa</button>").doesNotContain("/legs")
                .contains("hx-get=\"/sessions/" + workout.id() + "/exercises/" + squat.id() + "/similar\"")
                .contains(">Sostituisci con un altro esercizio</button>");
    }

    /**
     * Dal 01/12 la proposta segue la fascia del dolore (Luca): con un dolore medio la sostituzione è il bottone pieno; con uno
     * forte «Toglilo per oggi», e l'esercizio tolto ha la riga che lo dice e «Rimetti».
     */
    @Test
    @DisplayName("dolore medio: la sostituzione è il bottone pieno; dolore forte: «Toglilo per oggi», poi «Rimetti»")
    void theBoxFollowsThePain() {
        GymPain.Advice moderate = new GymPain.Advice("Lo sostituisco?", List.of(
                new GymPain.Button(GymPain.Choice.EASE, "Abbassa", false),
                new GymPain.Button(GymPain.Choice.KEEP, "Decido io", false)), null, null, true);
        String box = TemplatePages.element(card(page(moderate), squat), "class=\"coach-raise-ask pain-advice\"");
        assertThat(box).contains("class=\"btn btn-primary btn-sm pain-swap\"")
                .contains(">Sostituisci con un altro esercizio</button>")
                .containsPattern("class=\"btn btn-secondary btn-sm\"\\s+type=\"submit\"\\s*>Abbassa</button>");

        GymPain.Advice strong = new GymPain.Advice("Lo tolgo?", List.of(
                new GymPain.Button(GymPain.Choice.LEAVE_OUT, "Toglilo per oggi", true),
                new GymPain.Button(GymPain.Choice.KEEP, "Decido io", false)), null);
        assertThat(TemplatePages.element(card(page(strong), squat), "class=\"coach-raise-ask pain-advice\""))
                .contains("value=\"LEAVE_OUT\"").contains(">Toglilo per oggi</button>")
                .contains("class=\"btn btn-secondary btn-sm pain-swap\"");

        WorkoutExerciseLogView leftOut = new WorkoutExerciseLogView(UUID.randomUUID(), "Leg extension", null, false, null,
                false, List.of(TrackerPages.serie(false)), true, null);
        WorkoutSessionView withIt = new WorkoutSessionView(workout.id(), "Ipertrofia", workout.startedAt(), null, null, null,
                List.of(leftOut), null);
        String outCard = card(new TrackerPages().with(withIt).open(withIt.id()).page(), leftOut);
        assertThat(TemplatePages.element(outCard, "class=\"coach-raise-ask pain-advice\""))
                .contains(">Tolto per oggi</p>").contains("value=\"PUT_BACK\"").contains(">Rimetti</button>");
    }

    @Test
    @DisplayName("«Fallo con Goblet squat» arriva al servizio come LIGHTEN, e il nome lo prende lui dalla scheda")
    void theSwapIsTheHeavyLegsOne() {
        TrackerPages pages = new TrackerPages().with(workout);

        pages.legs(workout.id(), squat.id(), "LIGHTEN", true);

        verify(pages.sessions).heavyLegs(TrackerPages.ATHLETE, workout.id(), squat.id(),
                WorkoutSessionService.HeavyLegsAction.LIGHTEN);
    }
}
