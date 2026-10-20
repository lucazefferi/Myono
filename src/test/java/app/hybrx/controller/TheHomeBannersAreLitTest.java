package app.hybrx.controller;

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

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.DailyEnergy;
import app.hybrx.dto.DashboardSummary;
import app.hybrx.dto.SetupBanner;
import app.hybrx.dto.WeekAtAGlance;
import app.hybrx.model.AthleteGoal;
import app.hybrx.model.Role;
import app.hybrx.model.SessionKind;
import app.hybrx.security.CurrentUser;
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
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.RacesWaitingForAResult;
import app.hybrx.service.TrainingPlanService;
import app.hybrx.service.UserService;
import app.hybrx.service.WeightLogService;
import app.hybrx.service.WorkoutSessionService;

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
    private final app.hybrx.service.PainFollowUp painFollowUp = mock(app.hybrx.service.PainFollowUp.class);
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
                mock(app.hybrx.service.SchedulePlanService.class));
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

        assertThat(bannersOnTheHome()).extracting(SetupBanner::messageKey)
                .containsExactly("dashboard.weightReminder");
    }

    @Test
    @DisplayName("senza un obiettivo scelto, la home dice perche' il coach risponde in modo generico")
    void noGoalsYet() {
        when(users.getGoals(ATHLETE)).thenReturn(List.of());

        assertThat(bannersOnTheHome()).extracting(SetupBanner::messageKey)
                .containsExactly("dashboard.noGoals");
    }

    @Test
    @DisplayName("gambe pesanti oggi e ripetute domani: la home avvisa, con la scheda e gli esercizi")
    void heavyLegsBeforeTheIntervals() {
        UUID plan = UUID.randomUUID();
        when(heavyLegs.forToday(ATHLETE, SUNDAY)).thenReturn(java.util.Optional.of(
                new HeavyLegs.Warning(plan, "Gambe A", SessionKind.QUALITY, false, List.of(
                        new HeavyLegs.Exercise(UUID.randomUUID(), "Squat", "Goblet squat"),
                        new HeavyLegs.Exercise(UUID.randomUUID(), "Stacco", "Glute bridge")))));

        List<SetupBanner> banners = bannersOnTheHome();
        assertThat(banners).extracting(SetupBanner::messageKey)
                .containsExactly("dashboard.heavyLegs.tomorrow.quality");
        assertThat(banners.get(0).href()).isEqualTo("/plans/" + plan);
        assertThat(banners.get(0).args()).containsExactly("Gambe A", "Squat, Stacco");
    }

    private static app.hybrx.dto.PlannedSessionView gymOn(UUID plan, app.hybrx.model.PlannedStatus status) {
        return new app.hybrx.dto.PlannedSessionView(UUID.randomUUID(), app.hybrx.model.SportType.STRENGTH, SUNDAY,
                null, null, (short) 60, plan, "Gambe A", null, status, null, null, SessionKind.STRENGTH, null);
    }

    /**
     * Il dolore, lotto 2 (06/10): la scheda di oggi carica dove fa male, e la home lo legge - ma non fra gli avvisi in
     * cima (Luca, sulle catture: «non mi piacciono molto gli avvisi lì in alto»). Lo disegna sopra «In programma»
     * ({@code ThePlanSaysWhereItHurtsTest}).
     */
    @Test
    @DisplayName("un dolore e una scheda di oggi che lo carica: la home lo legge, e non è un avviso in cima")
    void aPainAndTodaysPlan() {
        UUID plan = UUID.randomUUID();
        when(planned.gymToday(ATHLETE)).thenReturn(java.util.Optional.of(gymOn(plan,
                app.hybrx.model.PlannedStatus.PLANNED)));
        app.hybrx.service.GymPain.PlanUnderPain knee = new app.hybrx.service.GymPain.PlanUnderPain(
                "ginocchio, lato destro, 5 su 10", List.of("Squat", "Affondi"));
        List<app.hybrx.repository.PainReportRepository.PainReport> open = List.of(
                new app.hybrx.repository.PainReportRepository.PainReport(app.hybrx.model.BodyArea.KNEE,
                        app.hybrx.model.BodyArea.Side.RIGHT, 5, java.time.LocalDate.of(2026, 10, 5),
                        java.time.Instant.parse("2026-10-05T18:00:00Z")));
        when(painFollowUp.open(ATHLETE)).thenReturn(open);
        when(workouts.painOfPlan(eq(ATHLETE), eq(plan), org.mockito.ArgumentMatchers.same(open), any()))
                .thenReturn(java.util.Optional.of(knee));

        ExtendedModelMap model = homeModel();
        assertThat(model.getAttribute("painGymToday")).isEqualTo(knee);
        assertThat(model.getAttribute("setupBanners")).asList().isEmpty();
        // I dolori si leggono una volta, per «Come va?» e per questa riga: nei giorni di palestra erano due (06/10).
        org.mockito.Mockito.verify(painFollowUp).open(ATHLETE);
        org.mockito.Mockito.verify(painFollowUp).dueFor(org.mockito.ArgumentMatchers.same(open), any(), any());
    }

    @Test
    @DisplayName("una palestra già fatta non chiede del dolore: «quando apri l'allenamento» sarebbe tardi")
    void aDoneGymSaysNothingAboutThePain() {
        UUID plan = UUID.randomUUID();
        when(planned.gymToday(ATHLETE)).thenReturn(java.util.Optional.of(gymOn(plan,
                app.hybrx.model.PlannedStatus.DONE)));

        assertThat(homeModel().getAttribute("painGymToday")).isNull();
        org.mockito.Mockito.verify(workouts, org.mockito.Mockito.never()).painOfPlan(any(), any(), any(), any());
    }

    private ExtendedModelMap homeModel() {
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(controller.dashboard(model, new MockHttpServletRequest(), null)).isEqualTo("dashboard/index");
        return model;
    }

    /**
     * Il consenso dato al testo di prima non vale per quello nuovo, e finché non si risponde la lettura all'apertura non parte
     * (Luca, 20/10, con la home di Davide alle 17:37: i passi fermi a 4587 da un'ora). La home lo chiede lei, con una carta
     * sua (TheHomeRendersWholeTest), e non con un avviso che manda a Connessioni: *«Il consenso nuovo deve essere chiesto con
     * messaggio in home non da connessioni»*. Qui: il controller lo dice alla pagina, e nella pila degli avvisi non c'è.
     */
    @Test
    @DisplayName("con il consenso dato al testo di prima, il controller lo dice alla pagina e non come avviso")
    void theConsentToTheOldTextIsAskedOnTheHome() {
        when(consents.state(ATHLETE)).thenReturn(new app.hybrx.repository.HealthConsentRepository.State(
                java.util.Set.of(), java.util.Map.of("steps", java.time.Instant.parse("2026-10-20T14:00:00Z")),
                java.util.Set.of("steps", "workouts", "sleep")));

        ExtendedModelMap model = new ExtendedModelMap();
        model.addAttribute("nativeApp", true);
        controller.dashboard(model, new MockHttpServletRequest(), null);

        assertThat(model.getAttribute("healthConsentAsksAgain")).isEqualTo(true);
        assertThat(model.getAttribute("setupBanners")).asList().isEmpty();
    }

    @Test
    @DisplayName("con il consenso al testo di oggi, o senza nessun consenso, la home non chiede niente")
    void aCurrentConsentOrNoneSaysNothing() {
        when(consents.state(ATHLETE)).thenReturn(new app.hybrx.repository.HealthConsentRepository.State(
                java.util.Set.of("steps", "workouts", "sleep"), java.util.Map.of()));
        assertThat(asksAgain()).isFalse();

        when(consents.state(ATHLETE)).thenReturn(app.hybrx.repository.HealthConsentRepository.State.NONE);
        assertThat(asksAgain()).isFalse();
    }

    private boolean asksAgain() {
        ExtendedModelMap model = new ExtendedModelMap();
        controller.dashboard(model, new MockHttpServletRequest(), null);
        return Boolean.TRUE.equals(model.getAttribute("healthConsentAsksAgain"));
    }

    @SuppressWarnings("unchecked")
    private List<SetupBanner> bannersOnTheHome() {
        ExtendedModelMap model = new ExtendedModelMap();
        String view = controller.dashboard(model, new MockHttpServletRequest(), null);
        assertThat(view).isEqualTo("dashboard/index");
        return (List<SetupBanner>) model.getAttribute("setupBanners");
    }
}
