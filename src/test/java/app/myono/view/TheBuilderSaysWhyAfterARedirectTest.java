package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.controller.PhotoIntake;
import app.myono.controller.PhotoUploadLimit;
import app.myono.controller.TrainingPlanController;
import app.myono.dto.PlanExerciseView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.GymBuilder;
import app.myono.service.ScheduleVisionService;
import app.myono.service.TrainingPlanService;
import app.myono.service.UserService;
import app.myono.service.WorkoutSessionService;

/**
 * Senza script il costruttore risponde con un redirect, e il perché di un rifiuto arriva di là.
 *
 * <p>Il messaggio sopra al costruttore attraversa il redirect come attributo flash, e di là il
 * frammento lo legge per nome: il nome scritto dal controller e quello letto dalla pagina devono
 * essere lo stesso. Il 24/09 l'attributo del frammento è stato rinominato per il messaggio della
 * scheda piena (scan S-109) e la lettura di una foto, senza script, continuava a mandarlo con il nome
 * vecchio: nessun errore, nessuna prova rossa, e la pagina che torna senza dire perché. Per questo la
 * prova prende gli attributi flash com'escono dal controller e rende il frammento con quelli, invece
 * di confrontare due stringhe.
 */
class TheBuilderSaysWhyAfterARedirectTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private final TrainingPlanService plans = mock(TrainingPlanService.class);
    private final PhotoIntake intake = mock(PhotoIntake.class);
    private final TrainingPlanController controller = controller();

    private TrainingPlanController controller() {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        return new TrainingPlanController(plans,
                mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(ScheduleVisionService.class, RETURNS_DEEP_STUBS),
                mock(UserService.class, RETURNS_DEEP_STUBS),
                currentUser,
                mock(PhotoUploadLimit.class),
                intake,
                mock(GymBuilder.class),
                mock(app.myono.service.ScheduleTemplates.class), mock(app.myono.service.PlanBookService.class), org.mockito.Mockito.mock(app.myono.service.TrashService.class),
                app.myono.controller.GymWishesForTests.page(mock(UserService.class)), app.myono.controller.PlanPagesForTests.carousel());
    }

    /** La pagina di là: il frammento, con nel modello quello che il redirect ha portato. */
    private static String builderAfter(RedirectAttributesModelMap redirect) {
        TrainingPlanView plan = new TrainingPlanView(PLAN, "Push Day", null,
                List.of(new PlanExerciseView(UUID.randomUUID(), "Panca piana", null, List.of(), null)),
                0);
        return UnbornPlanTest.render(plan, redirect.getFlashAttributes());
    }

    @Test
    @DisplayName("il + su una scheda piena, senza script: di là la pagina dice che è piena")
    void aFullScheduleSaysSoAfterTheRedirect() {
        when(plans.addExercise(ATHLETE, PLAN)).thenReturn(Optional.empty());
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = controller.addExercise(PLAN, null, null, null, new ExtendedModelMap(), redirect,
                new org.springframework.mock.web.MockHttpServletResponse());

        // Di là la lista degli esercizi, dove il comando stava (dal 05/10 la scheda si modifica dove si legge).
        assertThat(view).isEqualTo("redirect:/plans/" + PLAN + "#plan-read");
        assertThat(builderAfter(redirect)).contains("alert-error").contains("plan.exercise.full");
    }

    /**
     * La foto si legge solo dalla terza strada della creazione guidata: prima dalla libreria, da
     * quando l'«Analizza» della scheda aperta è stato tolto insieme al suo endpoint (scan S-139), e
     * dal 26/09 da {@code /plans/new}. La garanzia - senza script, di là la pagina dice perché - si è
     * spostata con lei: {@code scanError} è il nome che {@code plan/new.html} legge, nel pannello
     * {@code #foto}.
     */
    @Test
    @DisplayName("una foto che non si legge, senza script: la sua carta dice perché")
    void anUnreadPhotoSaysWhyAfterTheRedirect() {
        when(intake.from(org.mockito.ArgumentMatchers.eq(List.of()), org.mockito.ArgumentMatchers.any())).thenReturn(new PhotoIntake.Taken(List.of(), null));
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = controller.importPlan(List.of(), redirect, new org.springframework.mock.web.MockHttpServletRequest(),
                new org.springframework.mock.web.MockHttpServletResponse());

        assertThat(view).isEqualTo("redirect:/plans/new?strada=foto#foto");
        assertThat(redirect.getFlashAttributes().get("scanError"))
                .isEqualTo("plan.scan.error.noPhoto");
    }
}
