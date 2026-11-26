package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteNow;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.controller.CurrentAthlete;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.GymBuilder;
import app.myono.service.PlanBookService;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;
import app.myono.service.UserService;
import app.myono.util.RateLimiter;

/**
 * <b>«Nuovo piano» sa già il passo</b> (26/11, Luca): il passo sul km secco detto alla registrazione arriva scritto nelle due
 * caselle, con la frase che dice di cambiarlo se è migliorato. Prima si scriveva due volte, e dal telefono la prima non si
 * poteva (la tastiera numerica dell'iPhone non ha i due punti).
 */
class ThePlanKnowsThePaceAlreadyGivenTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static ExtendedModelMap open(List<AthleteDiscipline> disciplines) {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@example.com", "Ada", Role.USER));
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.now()).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.of(2026, 11, 26), LocalTime.NOON));
        PlanBookController controller = new PlanBookController(mock(PlanBookService.class), mock(ProgrammeService.class),
                mock(AthleteEventService.class), mock(PlannedSessionService.class, org.mockito.Mockito.RETURNS_DEEP_STUBS), currentUser, athlete, new RateLimiter(),
                30, mock(app.myono.service.OnboardingService.class), mock(GymBuilder.class),
                mock(app.myono.service.WeekAvailabilityService.class), mock(app.myono.service.PlanNoteReader.class));
        UserService users = mock(UserService.class);
        when(users.getDisciplines(any())).thenReturn(disciplines);
        controller.setUsers(users);
        ExtendedModelMap model = new ExtendedModelMap();
        controller.create(null, null, null, Locale.ITALIAN, model);
        return model;
    }

    private static AthleteDiscipline running(Integer paceOneKm) {
        return running(paceOneKm, null);
    }

    private static AthleteDiscipline running(Integer paceOneKm, Integer paceFiveKm) {
        return new AthleteDiscipline(SportType.RUNNING, null, 3,
                new AthleteDiscipline.Level(null, paceOneKm, paceFiveKm, null, null));
    }

    @Test
    @DisplayName("anche il passo sui 5 km arriva scritto, accanto al km secco")
    void theFiveKmPaceIsThereToo() {
        PlanBookController.PlanDraft draft = (PlanBookController.PlanDraft) open(List.of(running(285, 310))).get("draft");
        assertThat(draft.paceFiveMin()).isEqualTo("5");
        assertThat(draft.paceFiveSec()).isEqualTo("10");
        PlanBookController.PlanDraft onlyFive = (PlanBookController.PlanDraft) open(List.of(running(null, 310))).get("draft");
        assertThat(onlyFive.paceMin()).isNull();
        assertThat(onlyFive.paceFiveMin()).isEqualTo("5");
    }

    @Test
    @DisplayName("scritto solo il passo sui 5 km, il piano parte dal km secco che ne viene; i due passi vanno nel profilo")
    void aFiveKmPaceIsEnough() {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@example.com", "Ada", Role.USER));
        PlanBookService book = mock(PlanBookService.class);
        when(book.create(any(), any())).thenReturn(new PlanBookService.Outcome(UUID.randomUUID(), null, null, 8, 0, 0));
        PlanBookController controller = new PlanBookController(book, mock(ProgrammeService.class),
                mock(AthleteEventService.class), mock(PlannedSessionService.class, org.mockito.Mockito.RETURNS_DEEP_STUBS),
                currentUser, mock(CurrentAthlete.class), new RateLimiter(), 30, mock(app.myono.service.OnboardingService.class),
                mock(GymBuilder.class), mock(app.myono.service.WeekAvailabilityService.class),
                mock(app.myono.service.PlanNoteReader.class));
        UserService users = mock(UserService.class);
        controller.setUsers(users);

        controller.save("IMPROVE_SPORT", null, "RUNNING", null, "settimane", "8", null, null, null, null, null, null,
                (short) 3, null, null, null, null, null, List.of(), null, null, null,
                List.of("", "MONDAY", "WEDNESDAY", "FRIDAY"), null,
                java.util.Map.of("paceFiveMin", "5", "paceFiveSec", "10"), Locale.ITALIAN,
                new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap());

        org.mockito.ArgumentCaptor<PlanBookService.Request> request = org.mockito.ArgumentCaptor.forClass(PlanBookService.Request.class);
        org.mockito.Mockito.verify(book).create(any(), request.capture());
        // 5:10 sui 5 km vale circa 4:40 sul km secco, con la regola dei test (Riegel).
        assertThat(request.getValue().pace()).isBetween((short) 275, (short) 285);
        org.mockito.Mockito.verify(users).rememberRunPaces(ATHLETE, null, 310);
    }

    @Test
    @DisplayName("il passo detto alla registrazione è nelle caselle, con la frase per cambiarlo")
    void thePaceIsAlreadyThere() {
        ExtendedModelMap model = open(List.of(running(285)));
        PlanBookController.PlanDraft draft = (PlanBookController.PlanDraft) model.get("draft");
        assertThat(draft.paceMin()).isEqualTo("4");
        assertThat(draft.paceSec()).isEqualTo("45");
        assertThat(model.get("paceFromProfile")).isEqualTo(true);
    }

    @Test
    @DisplayName("senza un passo detto, le caselle restano vuote e la frase non c'è")
    void noPaceNoSentence() {
        ExtendedModelMap model = open(List.of(running(null)));
        assertThat(((PlanBookController.PlanDraft) model.get("draft")).paceMin()).isNull();
        assertThat(model.containsAttribute("paceFromProfile")).isFalse();
    }
}
