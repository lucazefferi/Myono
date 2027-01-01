package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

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
 * Una scheda piena lo dice, invece di dire «salvato».
 *
 * <p><b>Scan S-109.</b> Il «+» degli esercizi ora si ferma al tetto della seduta; senza questa riga
 * il controller avrebbe risposto con il segno di «esercizio salvato» per un esercizio che non è mai
 * nato, e l'atleta avrebbe premuto di nuovo.
 */
class AFullScheduleSaysSoTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    @Test
    @DisplayName("il + su una scheda piena risponde con il perché, non con «salvato»")
    void aFullScheduleExplains() {
        TrainingPlanService plans = mock(TrainingPlanService.class);
        when(plans.addExercise(ATHLETE, PLAN)).thenReturn(Optional.empty());
        when(plans.find(ATHLETE, PLAN)).thenReturn(Optional.of(mock(TrainingPlanView.class)));
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        TrainingPlanController controller = new TrainingPlanController(plans,
                mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(ScheduleVisionService.class, RETURNS_DEEP_STUBS),
                mock(UserService.class, RETURNS_DEEP_STUBS),
                currentUser,
                mock(PhotoUploadLimit.class),
                mock(PhotoIntake.class),
                mock(GymBuilder.class),
                mock(app.myono.service.ScheduleTemplates.class), mock(app.myono.service.PlanBookService.class), org.mockito.Mockito.mock(app.myono.service.TrashService.class),
                app.myono.controller.GymWishesForTests.page(mock(UserService.class)), app.myono.controller.PlanPagesForTests.carousel());
        ExtendedModelMap model = new ExtendedModelMap();

        controller.addExercise(PLAN, null, null, "true", model, new RedirectAttributesModelMap(),
                new org.springframework.mock.web.MockHttpServletResponse());

        assertThat(model.getAttribute("builderError")).isEqualTo("plan.exercise.full");
        assertThat(model.getAttribute("savedKey")).isNull();
    }
}
