package app.hybrx.view;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;

import app.hybrx.controller.CurrentAthlete;
import app.hybrx.controller.DashboardController;
import app.hybrx.controller.NutritionCardModel;
import app.hybrx.dto.DailyEnergy;
import app.hybrx.dto.DashboardSummary;
import app.hybrx.dto.MacroTargetForm;
import app.hybrx.dto.NextWorkout;
import app.hybrx.dto.NutritionDay;
import app.hybrx.dto.WeekAtAGlance;
import app.hybrx.model.AthleteGoal;
import app.hybrx.model.NutritionSource;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.DailyCheckInService;
import app.hybrx.service.DailyEnergyService;
import app.hybrx.service.DashboardCommentService;
import app.hybrx.service.DashboardService;
import app.hybrx.service.HealthConsentService;
import app.hybrx.service.HealthSleepService;
import app.hybrx.service.HealthStepsService;
import app.hybrx.service.HeavyLegs;
import app.hybrx.service.LastSessionsService;
import app.hybrx.service.MacroCycleService;
import app.hybrx.service.MemoryService;
import app.hybrx.service.NextWorkoutService;
import app.hybrx.service.NutritionService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.RacesWaitingForAResult;
import app.hybrx.service.TrainingPlanService;
import app.hybrx.service.UserService;
import app.hybrx.service.WeightLogService;
import app.hybrx.service.WorkoutSessionService;

/**
 * La home resa davvero, per le prove del taglio 6 (26/09): il controller vero, con i servizi finti, e la
 * giornata del cibo di Giulia - due pasti, 1.060 kcal su 2.200, il modello configurato. Lo stesso banco di
 * {@link TheHomeRendersWholeTest}, con le mani sui servizi che il monitor del cibo legge (sulla home dal 27/09).
 */
final class HomePages {

    final CurrentUserProvider currentUser = BodyPages.signedIn();
    /** I messaggi del coach in chat: finti, e senza il permesso di fare il giro non fanno niente. */
    final app.hybrx.service.CoachNudges nudges = org.mockito.Mockito.mock(app.hybrx.service.CoachNudges.class);
    /** «Quanto hai spinto?»: senza allenamenti che aspettano, finché una prova non ne mette uno. */
    final app.hybrx.service.EffortAsk efforts = org.mockito.Mockito.mock(app.hybrx.service.EffortAsk.class);
    /** Il percorso del test: nessun testo cambiato, finché una prova non ne cambia uno. */
    final app.hybrx.service.TesterAgreements agreements = org.mockito.Mockito.mock(app.hybrx.service.TesterAgreements.class);
    final CurrentAthlete athlete = BodyPages.athlete();
    final DashboardService dashboard = mock(DashboardService.class);
    final PlannedSessionService planned = mock(PlannedSessionService.class);
    final DailyEnergyService dailyEnergy = mock(DailyEnergyService.class);
    final NutritionService nutrition = mock(NutritionService.class);
    final UserService users = mock(UserService.class);
    final WeightLogService weights = mock(WeightLogService.class);
    final DashboardCommentService comments = mock(DashboardCommentService.class);
    final app.hybrx.service.DietPlanStore dietPlans = mock(app.hybrx.service.DietPlanStore.class);
    final WorkoutSessionService workouts = mock(WorkoutSessionService.class);
    final app.hybrx.service.PainFollowUp painFollowUp = mock(app.hybrx.service.PainFollowUp.class);
    final TrainingPlanService plans = mock(TrainingPlanService.class);
    /** «Imposta il tuo piano»: spenta, come per chi ha un piano, finché una prova non la accende. */
    final app.hybrx.service.PlanNudge planNudge = mock(app.hybrx.service.PlanNudge.class);
    final DashboardController controller;

    HomePages() {
        LocalDate saturday = BodyPages.NOW.today();
        when(dashboard.summaryFor(BodyPages.ATHLETE)).thenReturn(new DashboardSummary(0, null, List.of(),
                List.of(), List.of(), DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none()));
        when(dailyEnergy.today(any(), any())).thenReturn(new DailyEnergy(0, false));
        NextWorkoutService nextWorkout = mock(NextWorkoutService.class);
        when(nextWorkout.forAthlete(any(), any())).thenReturn(new NextWorkout(List.of(), false, null, false));
        LocalDate monday = saturday.minusDays(5);
        when(planned.weeksAround(any(), anyInt(), anyInt())).thenReturn(List.of(new WeekAtAGlance(
                java.util.stream.IntStream.range(0, 7)
                        .mapToObj(day -> new WeekAtAGlance.Day(monday.plusDays(day), List.of(),
                                WeekAtAGlance.State.AHEAD))
                        .toList(), null)));
        when(users.getGoals(BodyPages.ATHLETE)).thenReturn(List.of(AthleteGoal.MARATHON));
        when(users.getMacroTargets(BodyPages.ATHLETE)).thenReturn(new MacroTargetForm(null, null, null, null));
        NutritionDay.Targets targets = new NutritionDay.Targets(2200, 280, 120, 65, false, false);
        when(nutrition.today(BodyPages.ATHLETE)).thenReturn(new NutritionDay(saturday, List.of(
                new NutritionDay.Entry(BodyPages.Food.RISO, "Riso, pollo e zucchine", 640, new BigDecimal("50"),
                        new BigDecimal("30"), new BigDecimal("10"), NutritionSource.TEXT, false,
                        Instant.parse("2026-09-26T11:10:00Z")),
                new NutritionDay.Entry(BodyPages.Food.YOGURT, "Yogurt greco, avena e mirtilli", 420,
                        new BigDecimal("50"), new BigDecimal("30"), new BigDecimal("10"), NutritionSource.TEXT,
                        false, Instant.parse("2026-09-26T06:01:00Z"))), targets));
        when(nutrition.card(BodyPages.ATHLETE)).thenAnswer(ask -> new app.hybrx.service.NutritionService.Card(nutrition.today(BodyPages.ATHLETE), targets));
        when(nutrition.isEstimateAvailable()).thenReturn(true);
        when(nutrition.recentDays(BodyPages.ATHLETE)).thenReturn(List.of());
        controller = new DashboardController(dashboard, mock(MemoryService.class),
                new NutritionCardModel(nutrition, users, dailyEnergy, athlete, comments, dietPlans,
                        mock(app.hybrx.service.NutritionTrendService.class)), nextWorkout, planned,
                dailyEnergy, mock(HealthStepsService.class), mock(HealthConsentService.class),
                mock(HealthSleepService.class), mock(DailyCheckInService.class), mock(LastSessionsService.class),
                comments, weights, users, plans, workouts,
                currentUser, athlete,
                mock(RacesWaitingForAResult.class), mock(AthleteEventService.class), mock(MacroCycleService.class),
                mock(HeavyLegs.class), painFollowUp, mock(app.hybrx.service.SchedulePlanService.class), org.mockito.Mockito.mock(app.hybrx.service.WeekAvailabilityService.class), mock(app.hybrx.service.AdaptedWeekService.class),
                planNudge,
                app.hybrx.view.TheHomeRendersWholeTest.comingUpLine(), nudges, efforts, agreements);
        when(athlete.profile()).thenReturn(Optional.empty());
    }

    /** Il {@code <main>} della home, con questo flash e questi parametri dati a coppie. */
    String render(Map<String, Object> flash, String... params) throws Exception {
        ExtendedModelMap model = model(flash, params);
        String view = "dashboard/index";
        model.addAttribute("today", BodyPages.NOW.today());
        model.addAttribute("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        model.addAttribute("nativeApp", false);
        return TheHomeRendersWholeTest.renderMain(view, model);
    }

    /**
     * Il modello che il controller vero riempie: gli avvisi della home si disegnano nel telaio, fuori dal
     * {@code <main>}, quindi chi li guarda li legge da qui ({@code setupBanners}).
     */
    ExtendedModelMap model(Map<String, Object> flash, String... params) {
        ExtendedModelMap model = new ExtendedModelMap();
        model.addAllAttributes(flash);
        MockHttpServletRequest request = new MockHttpServletRequest();
        for (int i = 0; i + 1 < params.length; i += 2) {
            request.addParameter(params[i], params[i + 1]);
        }
        org.assertj.core.api.Assertions.assertThat(controller.dashboard(model, request, null))
                .isEqualTo("dashboard/index");
        return model;
    }
}
