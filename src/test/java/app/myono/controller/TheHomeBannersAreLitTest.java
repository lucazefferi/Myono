package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;

import app.myono.dto.AthleteNow;
import app.myono.dto.DailyEnergy;
import app.myono.dto.DashboardSummary;
import app.myono.dto.SetupBanner;
import app.myono.dto.WeekAtAGlance;
import app.myono.model.AthleteGoal;
import app.myono.model.Role;
import app.myono.model.SessionKind;
import app.myono.security.CurrentUser;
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
import app.myono.service.PlannedSessionService;
import app.myono.service.RacesWaitingForAResult;
import app.myono.service.TrainingPlanService;
import app.myono.service.UserService;
import app.myono.service.WeightLogService;
import app.myono.service.WorkoutSessionService;

/**
 * Gli avvisi in cima alla home si accendono davvero: promemoria del peso, nessun obiettivo (e fino al
 * 09/10 la settimana da programmare, andata con la settimana proposta, L7).
 *
 * <p><b>Spenti per errore il 22/09</b> da {@code 373c280}, che aveva tolto dal controller i tre
 * attributi di modello che li accendono, come «calcolati a ogni caricamento e letti da nessuno». Li
 * cercava nei template, e a leggerli era il Java: {@code gatherBanners} li prende dal modello con
 * {@code getAttribute}. Nessuna prova e' andata rossa, perche' quelle che c'erano leggevano il
 * sorgente (la prova dell'invito della domenica, tolta con lui il 09/10) o chiamavano il servizio a mano
 * ({@code WeightReminderFlowTest}), e il servizio era sano: era il controller a non chiederlo piu'.
 *
 * <p>Quindi questa esegue il controller vero, con i servizi finti, e guarda gli avvisi che il
 * layout ricevera' in {@code setupBanners}: la proprieta' e' osservabile a runtime, e si verifica a
 * runtime.
 */
class TheHomeBannersAreLitTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate SUNDAY = LocalDate.of(2026, 9, 20);

    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final CurrentAthlete athlete = mock(CurrentAthlete.class);
    private final DashboardService dashboard = mock(DashboardService.class);
    private final PlannedSessionService planned = mock(PlannedSessionService.class);
    private final WeightLogService weights = mock(WeightLogService.class);
    private final UserService users = mock(UserService.class);
    private final DailyEnergyService dailyEnergy = mock(DailyEnergyService.class);
    private final HeavyLegs heavyLegs = mock(HeavyLegs.class);
    private final app.myono.service.PainFollowUp painFollowUp = mock(app.myono.service.PainFollowUp.class);
    private final WorkoutSessionService workouts = mock(WorkoutSessionService.class);
    private final HealthConsentService consents = mock(HealthConsentService.class);

    private DashboardController controller;

    @BeforeEach
    void aQuietAthlete() {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@example.com", "Luca", Role.USER));
        when(athlete.now()).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), SUNDAY, LocalTime.of(10, 0)));
        when(dashboard.summaryFor(ATHLETE)).thenReturn(mock(DashboardSummary.class));
        when(dailyEnergy.today(any(), any()))
                .thenReturn(new DailyEnergy(0, false));
        // Tre settimane da una colonna: il controller legge il primo e l'ultimo giorno della finestra.
        when(planned.weeksAround(any(), anyInt(), anyInt())).thenReturn(List.of(
                new WeekAtAGlance(List.of(new WeekAtAGlance.Day(SUNDAY, List.of(), WeekAtAGlance.State.DONE)), null)));
        // Di base nessun avviso: un obiettivo scelto, nessun promemoria.
        when(users.getGoals(ATHLETE)).thenReturn(List.of(AthleteGoal.MARATHON));
        when(weights.reminderDue(ATHLETE)).thenReturn(false);

        controller = new DashboardController(dashboard, mock(MemoryService.class),
                mock(NutritionCardModel.class), mock(NextWorkoutService.class), planned, dailyEnergy,
                mock(HealthStepsService.class), consents,
                mock(HealthSleepService.class), mock(DailyCheckInService.class),
                mock(LastSessionsService.class), mock(DashboardCommentService.class), weights, users,
                mock(TrainingPlanService.class), workouts,
                currentUser, athlete, mock(RacesWaitingForAResult.class),
                mock(AthleteEventService.class), mock(MacroCycleService.class), heavyLegs, painFollowUp,
                mock(app.myono.service.SchedulePlanService.class), org.mockito.Mockito.mock(app.myono.service.WeekAvailabilityService.class), mock(app.myono.service.AdaptedWeekService.class),
                mock(app.myono.service.PlanNudge.class));
    }

    @Test
    @DisplayName("nessun avviso quando non c'e' niente da dire")
    void nothingToSay() {
        assertThat(bannersOnTheHome()).isEmpty();
    }

    @Test
    @DisplayName("il giorno scelto per pesarsi, finche' il peso di oggi non c'e', la home lo ricorda")
    void theWeightReminder() {
        when(weights.reminderDue(ATHLETE)).thenReturn(true);

        List<SetupBanner> banners = bannersOnTheHome();
        assertThat(banners).extracting(SetupBanner::messageKey).containsExactly("dashboard.weightReminder");
        assertThat(banners.get(0).href()).as("il foglio della pesata, aperto").isEqualTo("/weight?pesa=true#pesa");
    }

    @Test
    @DisplayName("senza un obiettivo scelto, la home dice perche' il coach risponde in modo generico")
    void noGoalsYet() {
        when(users.getGoals(ATHLETE)).thenReturn(List.of());

        List<SetupBanner> banners = bannersOnTheHome();
        assertThat(banners).extracting(SetupBanner::messageKey).containsExactly("dashboard.noGoals");
        // Dritto agli obiettivi (02/11): «Cosa alleni?», dove stanno, aperta dal server (TheGoalsPageTest).
        assertThat(banners.get(0).href()).isEqualTo("/goals#disciplines");
    }

    @Test
    @DisplayName("gambe pesanti oggi e ripetute domani: la home avvisa, con la scheda e gli esercizi")
    void heavyLegsBeforeTheIntervals() {
        UUID plan = UUID.randomUUID();
        when(heavyLegs.forToday(ATHLETE, SUNDAY)).thenReturn(java.util.Optional.of(
                new HeavyLegs.Warning(plan, "Gambe A", SessionKind.QUALITY, false, List.of(
                        new HeavyLegs.Exercise(UUID.randomUUID(), "Squat", "Goblet squat"),
                        new HeavyLegs.Exercise(UUID.randomUUID(), "Stacco", "Glute bridge")))));

        // Dal 20/11 non è più un avviso di questa fila: è una carta sua con «Va bene» (TheHeavyLegsNoticeIsOnTheHomeTest).
        assertThat(bannersOnTheHome()).as("non nella fila degli avvisi").isEmpty();
    }

    private static app.myono.dto.PlannedSessionView gymOn(UUID plan, app.myono.model.PlannedStatus status) {
        return new app.myono.dto.PlannedSessionView(UUID.randomUUID(), app.myono.model.SportType.STRENGTH, SUNDAY,
                null, null, (short) 60, plan, "Gambe A", null, status, null, null, SessionKind.STRENGTH, null);
    }

    /**
     * Il dolore e la scheda di oggi (lotto 2, 06/10): la home lo diceva in una riga sua fino al 09/12, e lo dice ora solo la
     * carta «Attenzione alla scheda di oggi» (Luca: «Elimina questo messaggio che è di troppo ora»). La home non rilegge la
     * scheda per quella riga, e i dolori li legge una volta, per «Come va?».
     */
    @Test
    @DisplayName("un dolore e una scheda di oggi che lo carica: la home non rilegge la scheda per una riga in più")
    void aPainAndTodaysPlan() {
        UUID plan = UUID.randomUUID();
        when(planned.gymToday(ATHLETE)).thenReturn(java.util.Optional.of(gymOn(plan,
                app.myono.model.PlannedStatus.PLANNED)));
        List<app.myono.repository.PainReportRepository.PainReport> open = List.of(
                new app.myono.repository.PainReportRepository.PainReport(app.myono.model.BodyArea.KNEE,
                        app.myono.model.BodyArea.Side.RIGHT, 5, java.time.LocalDate.of(2026, 10, 5),
                        java.time.Instant.parse("2026-10-05T18:00:00Z")));
        when(painFollowUp.open(ATHLETE)).thenReturn(open);

        ExtendedModelMap model = homeModel();
        assertThat(model.getAttribute("painGymToday")).isNull();
        assertThat(model.getAttribute("setupBanners")).asList().isEmpty();
        // Per nome e non per firma: fino al 09/12 la home chiamava un'altra forma di painOfPlan, e un never() su una sola
        // firma era verde anche allora.
        assertThat(org.mockito.Mockito.mockingDetails(workouts).getInvocations())
                .noneMatch(call -> call.getMethod().getName().equals("painOfPlan"));
        org.mockito.Mockito.verify(painFollowUp).open(ATHLETE);
    }

    private ExtendedModelMap homeModel() {
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(controller.dashboard(model, new MockHttpServletRequest(), null)).isEqualTo("dashboard/index");
        return model;
    }

    /**
     * Il consenso dato al testo di prima: la home non dice niente (Luca, 20/10, dopo un avviso e poi una carta: «Deve sparire
     * il messaggio»). Il consenso si chiede in Sincronizzazioni, e i dati con i popup del telefono, uno per dato.
     */
    @Test
    @DisplayName("con il consenso dato al testo di prima la home non chiede niente, nemmeno nell'app")
    void theHomeSaysNothingAboutTheConsent() {
        when(consents.state(ATHLETE)).thenReturn(new app.myono.repository.HealthConsentRepository.State(
                java.util.Set.of(), java.util.Map.of("steps", java.time.Instant.parse("2026-10-20T14:00:00Z")),
                java.util.Set.of("steps", "workouts", "sleep")));

        assertThat(bannersOnTheHome(true)).isEmpty();
    }

    /** «Il tuo 2026» is for the admins alone for now (27/12, Luca), and nobody else costs its count of the workouts. */
    @Test
    @DisplayName("la carta del riepilogo dell'anno c'è per un admin e per nessun altro")
    void theYearRecapIsForTheAdmins() {
        app.myono.service.YearRecapService recaps = mock(app.myono.service.YearRecapService.class);
        controller.setYearRecaps(recaps);
        when(athlete.now()).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.of(2026, 12, 28), LocalTime.of(10, 0)));
        when(recaps.enough(any(), anyInt(), any())).thenReturn(true);

        assertThat(yearOnTheHome(false)).as("un atleta").isNull();
        org.mockito.Mockito.verifyNoInteractions(recaps);
        assertThat(yearOnTheHome(true)).as("un admin").isEqualTo(2026);
    }

    private Object yearOnTheHome(boolean admin) {
        ExtendedModelMap model = new ExtendedModelMap();
        model.addAttribute("adminPages", admin);
        controller.dashboard(model, new MockHttpServletRequest(), null);
        return model.getAttribute("yearRecap");
    }

    private List<SetupBanner> bannersOnTheHome() {
        return bannersOnTheHome(false);
    }

    @SuppressWarnings("unchecked")
    private List<SetupBanner> bannersOnTheHome(boolean insideTheApp) {
        ExtendedModelMap model = new ExtendedModelMap();
        model.addAttribute("nativeApp", insideTheApp);
        String view = controller.dashboard(model, new MockHttpServletRequest(), null);
        assertThat(view).isEqualTo("dashboard/index");
        return (List<SetupBanner>) model.getAttribute("setupBanners");
    }
}
