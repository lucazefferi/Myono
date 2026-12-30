package app.myono.view;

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

import app.myono.controller.CurrentAthlete;
import app.myono.controller.DashboardController;
import app.myono.controller.NutritionCardModel;
import app.myono.dto.DailyEnergy;
import app.myono.dto.DashboardSummary;
import app.myono.dto.MacroTargetForm;
import app.myono.dto.NextWorkout;
import app.myono.dto.NutritionDay;
import app.myono.dto.WeekAtAGlance;
import app.myono.model.AthleteGoal;
import app.myono.model.NutritionSource;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.DailyCheckInService;
import app.myono.service.DailyEnergyService;
import app.myono.service.DashboardCommentService;
import app.myono.service.DashboardService;
import app.myono.service.HealthConsentService;
import app.myono.service.HealthSleepService;
import app.myono.service.HealthStepsService;
import app.myono.service.HeavyLegs;
import app.myono.service.LastSessionsService;
import app.myono.service.MacroCycleService;
import app.myono.service.MemoryService;
import app.myono.service.NextWorkoutService;
import app.myono.service.NutritionService;
import app.myono.service.PlannedSessionService;
import app.myono.service.RacesWaitingForAResult;
import app.myono.service.TrainingPlanService;
import app.myono.service.UserService;
import app.myono.service.WeightLogService;
import app.myono.service.WorkoutSessionService;

/**
 * La home resa davvero, per le prove del taglio 6 (26/09): il controller vero, con i servizi finti, e la
 * giornata del cibo di Giulia - due pasti, 1.060 kcal su 2.200, il modello configurato. Lo stesso banco di
 * {@link TheHomeRendersWholeTest}, con le mani sui servizi che il monitor del cibo legge (sulla home dal 27/09).
 */
final class HomePages {

    final CurrentUserProvider currentUser = BodyPages.signedIn();
    /** I messaggi del coach in chat: finti, e senza il permesso di fare il giro non fanno niente. */
    final app.myono.service.CoachNudges nudges = org.mockito.Mockito.mock(app.myono.service.CoachNudges.class);
    /** «Quanto hai spinto?»: senza allenamenti che aspettano, finché una prova non ne mette uno. */
    final app.myono.service.EffortAsk efforts = org.mockito.Mockito.mock(app.myono.service.EffortAsk.class);
    /** Il percorso del test: nessun testo cambiato, finché una prova non ne cambia uno. */
    final app.myono.service.TesterAgreements agreements = org.mockito.Mockito.mock(app.myono.service.TesterAgreements.class);
    final CurrentAthlete athlete = BodyPages.athlete();
    /** Le gambe pesanti di oggi, che una prova può accendere (20/11). */
    final HeavyLegs heavyLegs = mock(HeavyLegs.class);
    /** I referti (20/11): la carta «Novità» chiede a lui se è dovuta. */
    final app.myono.service.MedicalReportService medicalReports = mock(app.myono.service.MedicalReportService.class);
    final DashboardService dashboard = mock(DashboardService.class);
    final PlannedSessionService planned = mock(PlannedSessionService.class);
    final DailyEnergyService dailyEnergy = mock(DailyEnergyService.class);
    final NutritionService nutrition = mock(NutritionService.class);
    final UserService users = mock(UserService.class);
    final WeightLogService weights = mock(WeightLogService.class);
    final DashboardCommentService comments = mock(DashboardCommentService.class);
    final app.myono.service.DietPlanStore dietPlans = mock(app.myono.service.DietPlanStore.class);
    final WorkoutSessionService workouts = mock(WorkoutSessionService.class);
    final app.myono.service.PainFollowUp painFollowUp = mock(app.myono.service.PainFollowUp.class);
    final TrainingPlanService plans = mock(TrainingPlanService.class);
    /** «Imposta il tuo piano»: spenta, come per chi ha un piano, finché una prova non la accende. */
    final app.myono.service.PlanNudge planNudge = mock(app.myono.service.PlanNudge.class);
    final RacesWaitingForAResult racesWaiting = mock(RacesWaitingForAResult.class);
    final DailyCheckInService checkIns = mock(DailyCheckInService.class);
    /** Le note del coach: nessuna, finché una prova non ne mette. */
    final MemoryService memory = mock(MemoryService.class);
    final DashboardController controller;

    HomePages() {
        LocalDate saturday = BodyPages.NOW.today();
        when(dashboard.summaryFor(BodyPages.ATHLETE)).thenReturn(new DashboardSummary(0, null, List.of(),
                List.of(), List.of(), DashboardSummary.PlannedWeek.none(), app.myono.dto.ConditionToday.none()));
        when(dailyEnergy.today(any(), any())).thenReturn(new DailyEnergy(0, false));
        when(dailyEnergy.yesterday(any(), any())).thenReturn(new DailyEnergy(0, false));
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
        when(nutrition.card(BodyPages.ATHLETE)).thenAnswer(ask -> new app.myono.service.NutritionService.Card(nutrition.today(BodyPages.ATHLETE), targets));
        // La home passa gli obiettivi che ha già letto (15/11): la stessa carta.
        when(nutrition.card(org.mockito.ArgumentMatchers.eq(BodyPages.ATHLETE), org.mockito.ArgumentMatchers.anyList())).thenAnswer(ask -> new app.myono.service.NutritionService.Card(nutrition.today(BodyPages.ATHLETE), targets));
        when(nutrition.isEstimateAvailable()).thenReturn(true);
        when(nutrition.recentDays(BodyPages.ATHLETE)).thenReturn(List.of());
        controller = new DashboardController(dashboard, memory,
                new NutritionCardModel(nutrition, users, dailyEnergy, athlete, comments, dietPlans,
                        mock(app.myono.service.NutritionTrendService.class)), nextWorkout, planned,
                dailyEnergy, mock(HealthStepsService.class), mock(HealthConsentService.class),
                mock(HealthSleepService.class), checkIns, mock(LastSessionsService.class),
                comments, weights, users, plans, workouts,
                currentUser, athlete,
                racesWaiting, mock(AthleteEventService.class), mock(MacroCycleService.class),
                heavyLegs, painFollowUp, mock(app.myono.service.SchedulePlanService.class), org.mockito.Mockito.mock(app.myono.service.WeekAvailabilityService.class), mock(app.myono.service.AdaptedWeekService.class),
                planNudge,
                nudges, efforts, agreements, medicalReports);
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
     * Il modello che il controller vero riempie. Gli avvisi della home ({@code setupBanners}) dal 06/12 si disegnano nel
     * {@code <main>}, sotto «Oggi»; chi guarda solo quali sono li legge anche da qui.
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
