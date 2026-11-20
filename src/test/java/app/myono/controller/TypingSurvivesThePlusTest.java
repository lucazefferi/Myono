package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.PlanSaveForm;
import app.myono.dto.TrainingPlanView;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.GymBuilder;
import app.myono.service.GymPlanWriter;
import app.myono.service.ScheduleVisionService;
import app.myono.service.TrainingPlanService;
import app.myono.service.UserService;
import app.myono.service.WorkoutSessionService;
import app.myono.view.GymPages;
import app.myono.view.TemplatePages;

/**
 * Quello che l'atleta ha scritto sopravvive al «+ Aggiungi serie» e alla X di una serie.
 *
 * <p>Un comando che ridisegna una carta butterebbe via quello che era scritto e non ancora salvato - <i>"risolvi il
 * problema dei +, frecce ecc"</i> - e il gesto naturale e' «scrivo, premo +, scrivo». Dal 05/10 i comandi di una
 * carta sono invii del suo modulo, con i campi: il server salva prima, e poi fa il comando. L'ordine e' la meta' che
 * conta. E la riga della serie tolta non si legge nemmeno: un carico sbagliato proprio li' fermava la X.
 *
 * <p>La meta' del browser: l'Invio in un campo preme il primo bottone d'invio del modulo, e il primo e' il salva -
 * non «+ Aggiungi serie», che sarebbe una serie nuova a ogni Invio («Invio preme il primo bottone d'invio»,
 * src/main/resources/templates/CLAUDE.md). E tutte le richieste della pagina sono in fila, cosi' un comando arriva
 * dopo i salvataggi dei campi lasciati prima di lui.
 */
class TypingSurvivesThePlusTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();
    private static final UUID EXERCISE = UUID.randomUUID();
    private static final UUID SET = UUID.randomUUID();
    private static final UUID OTHER_SET = UUID.randomUUID();

    private TrainingPlanService plans;
    private TrainingPlanController controller;

    @BeforeEach
    void setUp() {
        plans = mock(TrainingPlanService.class, RETURNS_DEEP_STUBS);
        when(plans.saveAll(any(), any(), any())).thenReturn(java.util.Optional.empty());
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
                mock(GymBuilder.class),
                mock(app.myono.service.ScheduleTemplates.class), mock(app.myono.service.PlanBookService.class), org.mockito.Mockito.mock(app.myono.service.TrashService.class));
    }

    /** La carta com'e' sullo schermo quando il comando viene premuto: due serie, una con un carico storto. */
    private static PlanSaveForm card() {
        PlanSaveForm.ExerciseRow row = new PlanSaveForm.ExerciseRow();
        row.setId(EXERCISE);
        row.setName("Panca piana");
        List<PlanSaveForm.SetRow> sets = new ArrayList<>();
        for (UUID id : List.of(SET, OTHER_SET)) {
            PlanSaveForm.SetRow set = new PlanSaveForm.SetRow();
            set.setId(id);
            set.setReps("8");
            set.setWeightKg(id.equals(SET) ? "5000" : "60");
            sets.add(set);
        }
        row.setSets(sets);
        PlanSaveForm form = new PlanSaveForm();
        form.setExercises(new ArrayList<>(List.of(row)));
        return form;
    }

    private String press(PlanSaveForm form, String command) {
        return controller.save(PLAN, form, command, null, new ExtendedModelMap(), new RedirectAttributesModelMap(),
                new MockHttpServletResponse());
    }

    @Test
    @DisplayName("«+ Aggiungi serie» apre la serie nuova, ma prima salva")
    void thePlusSavesFirst() {
        PlanSaveForm form = card();
        when(plans.addSet(ATHLETE, PLAN, EXERCISE)).thenReturn(true);

        assertThat(press(form, "addSet")).isEqualTo("redirect:/plans/" + PLAN + "#exercise-" + EXERCISE);

        InOrder order = inOrder(plans);
        order.verify(plans).saveAll(ATHLETE, PLAN, form);
        order.verify(plans).addSet(ATHLETE, PLAN, EXERCISE);
    }

    @Test
    @DisplayName("la X di una serie salva prima le altre, e la riga tolta non si legge nemmeno")
    void theXSavesTheOthersFirst() {
        press(card(), "removeSet:" + SET);

        ArgumentCaptor<PlanSaveForm> saved = ArgumentCaptor.forClass(PlanSaveForm.class);
        InOrder order = inOrder(plans);
        order.verify(plans).saveAll(org.mockito.ArgumentMatchers.eq(ATHLETE), org.mockito.ArgumentMatchers.eq(PLAN),
                saved.capture());
        order.verify(plans).removeSet(ATHLETE, PLAN, EXERCISE, SET);
        assertThat(saved.getValue().getExercises().get(0).getSets())
                .as("il 5000 della serie tolta non ferma la X").extracting(PlanSaveForm.SetRow::getId)
                .containsExactly(OTHER_SET);
    }

    @Test
    @DisplayName("un comando che non si capisce e' un salvataggio, mai un'altra azione")
    void anUnknownCommandIsASave() {
        press(card(), "removeSet:non-un-id");
        press(card(), "cancellaTutto");
        press(card(), null);

        verify(plans, org.mockito.Mockito.times(3)).saveAll(any(), any(), any());
        verify(plans, never()).removeSet(any(), any(), any(), any());
        verify(plans, never()).addSet(any(), any(), any());
    }

    @Test
    @DisplayName("nella pagina l'Invio salva, i comandi saltano la validazione, e tutto va in fila")
    void theMarkupSavesOnEnterAndQueues() {
        TrainingPlanView plan = GymPages.forzaA();
        String page = GymPages.planPage(new GymPages.Server().open(plan, null));

        Matcher cards = Pattern.compile("<form[^>]*data-plan-line[^>]*>").matcher(page);
        int seen = 0;
        while (cards.find()) {
            seen++;
            String form = TemplatePages.whole(page, cards.start());
            Matcher first = Pattern.compile("<button[^>]*type=\"submit\"[^>]*>").matcher(form);
            assertThat(first.find()).isTrue();
            assertThat(first.group()).as("il primo invio della carta e' il salva").doesNotContain("name=\"command\"");
            Matcher commands = Pattern.compile("<button[^>]*name=\"command\"[^>]*>").matcher(form);
            int commanded = 0;
            while (commands.find()) {
                commanded++;
                assertThat(commands.group()).as("un comando non lo ferma un campo storto").contains("formnovalidate");
            }
            assertThat(commanded).as("+ Aggiungi serie e una X per serie").isEqualTo(1 + 3);
            assertThat(cards.group()).contains("hx-sync=\"closest main:queue all\"");
        }
        assertThat(seen).as("una carta per esercizio").isEqualTo(plan.exercises().size());

        Matcher forms = Pattern.compile("<form[^>]*hx-post[^>]*>").matcher(page);
        while (forms.find()) {
            assertThat(forms.group()).as("ogni modulo della scheda e' in fila: " + forms.group())
                    .contains("hx-sync=\"closest main:queue all\"");
        }
    }
}
