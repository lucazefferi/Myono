package app.hybrx.controller;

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

import app.hybrx.dto.WorkoutExerciseLogView;
import app.hybrx.dto.WorkoutSessionView;
import app.hybrx.service.GymPain;
import app.hybrx.service.WorkoutSessionService;
import app.hybrx.view.TemplatePages;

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

    private static final String WHY = "Hybrx consiglia 50 kg invece di 62,5. Perché: questo esercizio carica una zona"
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
        return new GymPain.Advice(WHY, List.of(new GymPain.Button(GymPain.Choice.EASE, "Usa 50 kg", true),
                new GymPain.Button(GymPain.Choice.KEEP, "Tieni 62,5 kg", false)), lighter);
    }

    /** La carta di un esercizio, dalla sua apertura a quella dopo. */
    private static String card(String page, WorkoutExerciseLogView exercise) {
        return TemplatePages.element(page, "id=\"session-exercise-" + exercise.id() + "\"");
    }

    @Test
    @DisplayName("lo squat il giorno dopo la gara: il perché, «Usa 50 kg», «Tieni 62,5 kg» e «Fallo con Goblet squat»")
    void theBoxProposesTheLowerLoadAndTheLighterExercise() {
        String squatCard = card(page(advice("Goblet squat")), squat);

        String box = TemplatePages.element(squatCard, "class=\"coach-raise-ask pain-advice\"");
        assertThat(box).contains("allenata ieri (gambe: gara «Corsa dei Santi»)")
                .contains(">Usa 50 kg</button>").contains(">Tieni 62,5 kg</button>")
                .contains("action=\"/sessions/" + workout.id() + "/exercises/" + squat.id() + "/pain\"")
                .contains("value=\"EASE\"").contains("value=\"KEEP\"");
        String lighter = TemplatePages.element(box, "class=\"pain-lighter\"");
        assertThat(lighter).as("la strada delle gambe pesanti, che mette l'alternativa per oggi")
                .contains("action=\"/sessions/" + workout.id() + "/exercises/" + squat.id() + "/legs\"")
                .contains("value=\"LIGHTEN\"").contains("hx-target=\"#workout-tracker\"")
                .contains(">Fallo con Goblet squat</button>");
        assertThat(squatCard).as("salire e scendere non si chiedono insieme").doesNotContain("Il coach consiglia di salire");
        assertThat(card(page(advice("Goblet squat")), bench)).as("la panca non ha l'avviso, e tiene l'aumento")
                .contains("Il coach consiglia di salire").doesNotContain("pain-advice");
    }

    @Test
    @DisplayName("senza un'alternativa nella scheda il riquadro non ne inventa una")
    void noLighterNoSwap() {
        String box = TemplatePages.element(card(page(advice(null)), squat), "class=\"coach-raise-ask pain-advice\"");

        assertThat(box).contains(">Usa 50 kg</button>").doesNotContain("pain-lighter").doesNotContain("/legs");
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
