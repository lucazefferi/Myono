package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import app.hybrx.dto.PlanSaveForm;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.GymBuilder;
import app.hybrx.service.GymPlanWriter;
import app.hybrx.service.ScheduleVisionService;
import app.hybrx.service.TrainingPlanService;
import app.hybrx.service.UserService;
import app.hybrx.service.WorkoutSessionService;

/**
 * Quello che l'atleta ha scritto sopravvive al «+», al riordino e alla crocetta.
 *
 * <p>Ogni comando del costruttore risponde rimpiazzandolo per intero, quindi premerne uno buttava via
 * tutto il digitato non ancora salvato — <i>"risolvi il problema dei +, frecce ecc"</i>. Non era una
 * regressione: e' sempre stato cosi'. Ma da quando le serie nascono gia' compilabili il gesto
 * naturale e' «scrivo, premo +, scrivo», che e' esattamente la sequenza che perdeva.
 *
 * <p>Il test esegue i cinque comandi e verifica due cose: che il salvataggio parta, e che parta
 * <b>prima</b> dell'azione. L'ordine e' la meta' che conta — salvare dopo aver tolto una serie
 * significherebbe riscrivere una riga che non c'e' piu'.
 */
class TypingSurvivesThePlusTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();
    private static final UUID EXERCISE = UUID.randomUUID();
    private static final UUID SET = UUID.randomUUID();

    private TrainingPlanService plans;
    private TrainingPlanController controller;

    @BeforeEach
    void setUp() {
        plans = mock(TrainingPlanService.class, RETURNS_DEEP_STUBS);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        controller = new TrainingPlanController(plans,
                mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(ScheduleVisionService.class, RETURNS_DEEP_STUBS),
                mock(GymPlanWriter.class, RETURNS_DEEP_STUBS),
                mock(UserService.class, RETURNS_DEEP_STUBS),
                currentUser,
                mock(PhotoUploadLimit.class),
                mock(PhotoIntake.class),
                mock(GymBuilder.class));
    }

    /** Quello che c'e' nelle caselle quando il comando viene premuto. */
    private static PlanSaveForm typed() {
        PlanSaveForm form = new PlanSaveForm();
        form.setName("Forza");
        return form;
    }

    private Model model() {
        return new ExtendedModelMap();
    }

    @Test
    @DisplayName("il + apre la serie nuova, ma prima salva")
    void thePlusSavesFirst() {
        PlanSaveForm form = typed();
        controller.addSet(PLAN, EXERCISE, form, "true", model(),
                new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap(),
                new org.springframework.mock.web.MockHttpServletResponse());

        InOrder order = inOrder(plans);
        order.verify(plans).saveAll(ATHLETE, PLAN, form);
        order.verify(plans).addSet(ATHLETE, PLAN, EXERCISE);
    }

    @Test
    @DisplayName("le crocette e l'esercizio nuovo pure")
    void theOtherCommandsSaveFirst() {
        PlanSaveForm form = typed();

        controller.removeSet(PLAN, EXERCISE, SET, form, "true", model(),
                new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap(),
                new org.springframework.mock.web.MockHttpServletResponse());
        controller.removeExercise(PLAN, EXERCISE, form, "true", model(),
                new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap(),
                new org.springframework.mock.web.MockHttpServletResponse());
        controller.addExercise(PLAN, form, "true", model(),
                new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap(),
                new org.springframework.mock.web.MockHttpServletResponse());

        // Una per comando: tre comandi, tre salvataggi.
        verify(plans, org.mockito.Mockito.times(3)).saveAll(eq(ATHLETE), eq(PLAN), any());
    }

    /**
     * Un comando arrivato senza campi non deve cancellare niente.
     *
     * <p>Succede a chi ha gli script spenti — HTMX non c'e', il modulo parte da solo e porta solo i
     * suoi campi — e a una richiesta fatta a mano. Salvare un modulo vuoto rinominerebbe la scheda
     * "Scheda" e lascerebbe gli esercizi intatti: un danno piccolo ma gratuito.
     */
    @Test
    @DisplayName("senza campi non si salva niente, e il comando fa comunque il suo mestiere")
    void anEmptyFormWritesNothing() {
        controller.addSet(PLAN, EXERCISE, new PlanSaveForm(), "true", model(),
                new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap(),
                new org.springframework.mock.web.MockHttpServletResponse());

        verify(plans, never()).saveAll(any(), any(), any());
        verify(plans).addSet(ATHLETE, PLAN, EXERCISE);
    }

    /**
     * E il markup allega davvero i campi.
     *
     * <p>La meta' che il controller non puo' vedere: HTMX raccoglie i valori dal modulo che racchiude
     * il bottone, e questi bottoni stanno nei loro moduli. I campi gli sono legati dall'attributo
     * {@code form}, che il browser onora e HTMX no — senza {@code hx-include} il controller
     * riceverebbe sempre un modulo vuoto e il test sopra passerebbe descrivendo il nulla.
     */
    @Test
    @DisplayName("e i comandi del costruttore allegano i campi del salvataggio")
    void theMarkupAttachesTheFields() throws IOException {
        String builder = Files.readString(
                Path.of("src/main/resources/templates/fragments/plan-builder.html"),
                StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");

        assertThat(builder)
                .as("riordino, rimozioni e + serie restano bozze locali")
                .contains("data-plan-drag-handle")
                .contains("data-plan-draft-remove-exercise")
                .contains("data-plan-draft-remove-set")
                .contains("data-plan-draft-add-set")
                .doesNotContain("data-plan-draft-add-exercise");

        assertThat(builder)
                .as("aggiungere un esercizio salva subito anche la bozza gia' aperta")
                .contains("data-plan-add-exercise")
                .contains("hx-include=\"#plan-save, [form='plan-save']\"");
    }
}
