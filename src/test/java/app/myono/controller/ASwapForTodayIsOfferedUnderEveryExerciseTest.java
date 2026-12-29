package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.ui.ExtendedModelMap;

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.WorkoutSessionView;
import app.myono.service.ExerciseCatalog;
import app.myono.service.GymCandidates;
import app.myono.service.WorkoutSessionService.TodaySwap;
import app.myono.view.TemplatePages;

/**
 * <b>«Sostituisci per oggi con un altro esercizio»</b> sotto il titolo di ogni esercizio in esecuzione (Luca, 08/10),
 * con il suo «?». Il controller è quello vero, le pagine sono rese.
 *
 * <p>Il comando c'è su ogni carta della seduta aperta (non su quella tolta per oggi: non c'è niente da sostituire), il
 * «?» dice che vale solo per questa volta e che l'altro esercizio ha carichi e profili di resistenza diversi ma lo
 * stesso bersaglio muscolare; il foglio arriva in {@code #trend-slot} con le alternative, e il modulo scrive sulla
 * riga della seduta e non sulla scheda.
 */
class ASwapForTodayIsOfferedUnderEveryExerciseTest {

    private static final GymCandidates CANDIDATES = new GymCandidates(new ExerciseCatalog(app.myono.TestJson.mapper()));
    private static final String SQUAT = "Barbell_Squat";

    @BeforeEach
    void italian() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
    }

    @AfterEach
    void forget() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    @DisplayName("ogni carta aperta lo offre sotto il titolo, e il foglio dice a cosa serve")
    void everyOpenCardOffersItWithItsQuestionMark() {
        WorkoutSessionView workout = TrackerPages.inCorso();
        TrackerPages pages = new TrackerPages().with(workout);

        String page = pages.open(workout.id()).page();

        // Tre esercizi, l'ultimo tolto per oggi: due comandi, uno per carta che c'è da sostituire.
        assertThat(page.split("class=\"session-tool session-swap-open\"", -1)).as("squat e rematore, non gli affondi tolti")
                .hasSize(3);
        for (var exercise : workout.exercises().subList(0, 2)) {
            assertThat(page).contains("hx-get=\"/sessions/" + workout.id() + "/exercises/" + exercise.id()
                    + "/similar\"");
        }
        // Dal 26/10 «Sostituisci per oggi», con la sua icona, accanto a «Come si esegue» in una riga sotto la testa della
        // carta (Luca: «compatta la sezione cerchiata», dai mock la B); dal 06/11 di nuovo con il suo «?» accanto (Davide:
        // «Metti ? affianco a sostituisci per oggi»), con la spiegazione di prima.
        // Dal 10/12 «Sostituisci», uno dei tre comandi in una riga con «Come si fa» e «Trend» (Davide: «Trend carichi spostalo
        // lì così accorciamo le card degli esercizi»): il «?» accanto dice ancora che vale solo per oggi.
        assertThat(page).contains("hx-target=\"#trend-slot\"").contains(">Sostituisci</span>");
        // Since 29/12 the «?» is in the sheet, beside «Solo per oggi»: the commands are one row of tiles (Davide: «troppo alta e
        // dispersiva questa zona»).
        assertThat(page).doesNotContain("Serve a cambiare l&#39;esercizio solo per questa volta");
        String head = page.substring(page.indexOf("<summary class=\"card-top session-exercise-head\">"),
                page.indexOf("</summary>"));
        assertThat(head).doesNotContain("session-swap");
    }

    @Test
    @DisplayName("il foglio porta le alternative dello stesso movimento e scrive sulla seduta, non sulla scheda")
    void theSheetWritesOnTheWorkoutNotOnThePlan() {
        UUID session = UUID.randomUUID();
        UUID exercise = UUID.randomUUID();
        TrackerPages pages = new TrackerPages();
        when(pages.sessions.todaySwapsFor(TrackerPages.ATHLETE, session, exercise)).thenReturn(Optional.of(
                new TodaySwap("Squat con bilanciere", null, 3, "8", (short) 90, CANDIDATES.similarTo(SQUAT))));
        ExtendedModelMap model = new ExtendedModelMap();

        String view = pages.controller.similarToday(session, exercise, model);
        String sheet = TemplatePages.view(view, new HashMap<>(model));

        assertThat(view).isEqualTo("fragments/replace-exercise :: today");
        assertThat(sheet).contains("data-trend-sheet").contains("data-trend-close")
                .contains("action=\"/sessions/" + session + "/exercises/" + exercise + "/swap\"")
                .contains("data-sheet-closes-after")
                .contains("Solo per oggi: la scheda non cambia")
                .contains("explain-mark").contains("Serve a cambiare l&#39;esercizio solo per questa volta")
                .doesNotContain("/plans/")
                .doesNotContain("name=\"undo\"");
        // Le alternative e, ultima, «Un altro esercizio» con il nome da scrivere: una scelta in più dello stesso elenco.
        assertThat(sheet.split("name=\"catalogId\"", -1)).hasSize(CANDIDATES.similarTo(SQUAT).size() + 2);
        // NELLO STESSO MODULO, prima di «Sostituisci per oggi» (02/11, Luca, con le quattro alternative: «Alcuni esercizi non
        // posso scriverli io»): il nome scritto a mano stava in un secondo modulo sotto al primo, che con quattro carte
        // riempiva il foglio - c'era, sotto il bordo, e non ci si arrivava.
        String first = sheet.substring(0, sheet.indexOf("</form>"));
        assertThat(first).as("e sempre il nome scritto a mano, anche con le alternative")
                .contains("value=\"" + WorkoutSessionController.SWAP_OTHER + "\"").contains("elenco? Scrivilo")
                .contains("name=\"name\"").contains("data-catalog-field").contains("name=\"pickedId\"");
        // In cima, sopra le alternative (Luca: «Non è nell'elenco? Scrivilo deve stare in alto sopra le alternative»).
        int other = first.indexOf("value=\"" + WorkoutSessionController.SWAP_OTHER + "\"");
        int firstOption = first.indexOf("value=\"" + CANDIDATES.similarTo(SQUAT).get(0).id() + "\"");
        assertThat(other).isPositive().isLessThan(firstOption);
        assertThat(first.indexOf("name=\"name\"")).isLessThan(first.indexOf("Sostituisci per oggi</button>"));
        assertThat(sheet).as("un modulo solo per scegliere: non c'è più il secondo sotto").doesNotContain("Usa questo esercizio");
        assertThat(sheet).as("con i numeri di oggi, già scritti come sono sulla carta, e la frase che dice dove restano")
                .contains("name=\"sets\"").contains("name=\"reps\"").contains("name=\"kg\"").contains("name=\"rest\"")
                .contains("value=\"3\"").contains("value=\"8\"").contains("value=\"90\"")
                .contains("restano nello storico di questo esercizio");
    }

    @Test
    @DisplayName("già sostituito: il foglio offre di rimettere quello della scheda")
    void aReplacedOneCanBePutBack() {
        UUID session = UUID.randomUUID();
        UUID exercise = UUID.randomUUID();
        TrackerPages pages = new TrackerPages();
        when(pages.sessions.todaySwapsFor(TrackerPages.ATHLETE, session, exercise)).thenReturn(Optional.of(
                new TodaySwap("Squat bulgaro", "Squat con bilanciere", 3, "8", (short) 90, CANDIDATES.similarTo(SQUAT))));
        ExtendedModelMap model = new ExtendedModelMap();

        String sheet = TemplatePages.view(pages.controller.similarToday(session, exercise, model),
                new HashMap<>(model));

        assertThat(sheet).contains("name=\"undo\"").contains("Rimetti «Squat con bilanciere»");
    }

    @Test
    @DisplayName("senza alternative il foglio lo dice e non ha l'invio; una seduta chiusa non apre niente")
    void noAlternativeSaysSoAndAClosedWorkoutOpensNothing() {
        UUID session = UUID.randomUUID();
        UUID exercise = UUID.randomUUID();
        TrackerPages pages = new TrackerPages();
        when(pages.sessions.todaySwapsFor(TrackerPages.ATHLETE, session, exercise))
                .thenReturn(Optional.of(new TodaySwap("Il mio circuito", null, 1, "10", (short) 60, List.of())));
        ExtendedModelMap model = new ExtendedModelMap();

        String sheet = TemplatePages.view(pages.controller.similarToday(session, exercise, model),
                new HashMap<>(model));

        assertThat(sheet).contains("Per questo esercizio non conosco")
                .doesNotContain("name=\"catalogId\"").doesNotContain("Sostituisci per oggi</button>");
        assertThat(sheet).as("ma non è un vicolo cieco: il nome si scrive").contains("name=\"name\"")
                .contains("Usa questo esercizio");

        UUID closed = UUID.randomUUID();
        when(pages.sessions.todaySwapsFor(TrackerPages.ATHLETE, closed, exercise)).thenReturn(Optional.empty());
        assertThat(pages.controller.similarToday(closed, exercise, new ExtendedModelMap()))
                .isEqualTo("fragments/load-trend :: nothing");
    }

    @Test
    @DisplayName("l'invio passa l'id scelto al servizio, «rimetti» passa null, e senza niente non si scrive")
    void thePostCallsTheServiceWithWhatWasAsked() {
        WorkoutSessionView workout = TrackerPages.inCorso();
        UUID exercise = workout.exercises().get(0).id();
        TrackerPages pages = new TrackerPages().with(workout);

        var chosen = pages.controllerSwap(workout.id(), exercise, SQUAT, null, true);
        assertThat(chosen.view()).as("torna la carta").isEqualTo("fragments/workout-tracker :: exerciseCard");
        verify(pages.sessions).swapToday(eq(TrackerPages.ATHLETE), eq(workout.id()), eq(exercise), eq(SQUAT),
                anyString(), any());

        pages.controllerSwap(workout.id(), exercise, null, "1", true);
        verify(pages.sessions).swapToday(eq(TrackerPages.ATHLETE), eq(workout.id()), eq(exercise), isNull(),
                anyString(), any());

        pages.controllerSwapNamed(workout.id(), exercise, "La mia macchina", "Barbell_Squat", true);
        verify(pages.sessions).swapTodayToName(TrackerPages.ATHLETE, workout.id(), exercise, "La mia macchina",
                "Barbell_Squat", new app.myono.service.WorkoutSessionService.TodayFigures("4", "10", "40", "60"));

        // Il modulo unico: una carta scelta parte con il nome vuoto, e vale la carta; «Un altro esercizio» vale il nome.
        TrackerPages one = new TrackerPages().with(workout);
        one.controllerSwapChosen(workout.id(), exercise, SQUAT, "", true);
        verify(one.sessions).swapToday(eq(TrackerPages.ATHLETE), eq(workout.id()), eq(exercise), eq(SQUAT), anyString(), any());
        verify(one.sessions, never()).swapTodayToName(any(), any(), any(), any(), any(), any());
        TrackerPages other = new TrackerPages().with(workout);
        other.controllerSwapChosen(workout.id(), exercise, WorkoutSessionController.SWAP_OTHER, "La mia macchina", true);
        verify(other.sessions).swapTodayToName(eq(TrackerPages.ATHLETE), eq(workout.id()), eq(exercise), eq("La mia macchina"),
                eq(""), any());
        verify(other.sessions, never()).swapToday(any(), any(), any(), any(), any(), any());

        TrackerPages nothing = new TrackerPages().with(workout);
        nothing.controllerSwap(workout.id(), exercise, null, null, true);
        verify(nothing.sessions, never()).swapToday(any(), any(), any(), any(), any(), any());
    }
}
