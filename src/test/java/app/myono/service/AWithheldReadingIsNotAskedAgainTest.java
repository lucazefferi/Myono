package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ConcurrentModel;

import app.myono.controller.DashboardCommentController;
import app.myono.dto.AthleteNow;
import app.myono.dto.BoxAdvice;
import app.myono.dto.CoachTones;
import app.myono.dto.DashboardSummary;
import app.myono.dto.GymCoachReply;
import app.myono.model.CoachTone;
import app.myono.model.DashboardBox;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;
import app.myono.security.CurrentUserProvider;

/**
 * Un consiglio della home che il server trattiene non si richiede, e non si paga, a ogni visita; e
 * sotto l'avviso non resta la lettura di prima.
 *
 * <p>Scan S-105: il riquadro scriveva solo una risposta arrivata, quindi dopo una trattenuta restava
 * «da scrivere», e la visita dopo chiedeva di nuovo gli stessi fatti al modello - pagando di nuovo,
 * fino al tetto del giorno. Sul banco del giro 2, tre visite, tre chiamate, nessuna scrittura. Il
 * motivo stabile c'era: una nota con un farmaco, che il modello ripeteva a ogni lettura.
 *
 * <p>Scan S-106: con la riscrittura trattenuta la pagina mostrava l'avviso «non la mostro» e subito
 * sotto la lettura vecchia, scritta prima che ogni risposta passasse dal controllo - «prendi un
 * Oki». L'archivio qui è in memoria: quello che {@code write} mette è quello che {@code advice}
 * legge alla visita dopo, che è la cosa da provare.
 */
class AWithheldReadingIsNotAskedAgainTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 23);

    private final Map<DashboardBox, BoxAdvice> onFile = new EnumMap<>(DashboardBox.class);

    /** The store in memory: what {@code write} puts is what {@code advice} reads next. */
    private final DashboardCommentRepository comments = new DashboardCommentRepository(null) {
        @Override
        public Map<DashboardBox, BoxAdvice> advice(UUID userId) {
            return new EnumMap<>(onFile);
        }

        @Override
        public void write(UUID userId, DashboardBox box, LocalDate day, String comment,
                String factsFingerprint) {
            BoxAdvice before = onFile.get(box);
            int writes = before != null && day.equals(before.day()) ? before.writesToday() + 1 : 1;
            // Scritto alle 9 di Roma (01/12): il consiglio in testa si riscrive per un fatto mosso alla finestra delle 13 o delle
            // 20, e con l'orologio vero la prova dipendeva dall'ora in cui girava.
            onFile.put(box, new BoxAdvice(comment, TODAY.atTime(9, 0).atZone(ZoneId.of("Europe/Rome")).toInstant(), day,
                    false, writes, factsFingerprint));
        }
    };

    private final OneShotCoach oneShot = mock(OneShotCoach.class);
    private final PlannedSessionService planned = mock(PlannedSessionService.class);
    private final DashboardService dashboard = mock(DashboardService.class);
    private DashboardCommentService service;

    @BeforeEach
    void setUp() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.now(ATHLETE)).thenReturn(
                new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(18, 30)));
        UserService users = mock(UserService.class);
        when(users.getCoachTones(ATHLETE))
                .thenReturn(new CoachTones(CoachTone.BALANCED, CoachTone.BALANCED));
        when(users.getProfile(ATHLETE)).thenThrow(new IllegalStateException("no profile yet"));
        when(planned.agenda(ATHLETE)).thenReturn(new app.myono.service.PlannedSessionService.Agenda("planned", java.util.List.of()));
        when(dashboard.summaryFor(ATHLETE)).thenReturn(mock(DashboardSummary.class));
        service = new DashboardCommentService(comments, oneShot, dashboard,
                mock(NutritionService.class), mock(DailyEnergyService.class),
                mock(TrainingPlanService.class), mock(WorkoutSessionService.class),
                mock(UserGoalRepository.class), mock(MemoryService.class), clock, users,
                mock(TrainingHistoryService.class), mock(NextWorkoutService.class), planned,
                mock(WeightLogService.class), mock(HealthSleepService.class),
                mock(HealthStepsService.class), mock(AthleteEventService.class, RETURNS_DEEP_STUBS),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new DaysOff(new app.myono.service.WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))));
    }

    private void theModelsReadingIsWithheld() {
        when(oneShot.askForAdvice(any(), anyString(), anyString(), org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any()))
                .thenReturn(GymCoachReply.unavailable(CoachTopicPolicy.WITHHELD_KEY));
    }

    /** One visit to the home, for the load card: fetched when, and only when, the page would. */
    private void visit() {
        if (service.needingAdvice(ATHLETE, dashboard.summaryFor(ATHLETE))
                .contains(DashboardBox.LOAD)) {
            service.generate(ATHLETE, DashboardBox.LOAD, true);
        }
    }

    @Test
    @DisplayName("tre visite con gli stessi fatti: il modello è chiamato una volta")
    void theSameFactsAreAskedOnce() {
        theModelsReadingIsWithheld();

        visit();
        visit();
        visit();

        verify(oneShot, times(1))
                .askForAdvice(eq(ATHLETE), eq("box-load"), anyString(), org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());
        assertThat(onFile.get(DashboardBox.LOAD).isWithheld()).isTrue();
        assertThat(service.needingAdvice(ATHLETE, dashboard.summaryFor(ATHLETE)))
                .doesNotContain(DashboardBox.LOAD);
    }

    @Test
    @DisplayName("quando i fatti cambiano, alla finestra dopo il riquadro si riscrive: la trattenuta non è per sempre")
    void newFactsAreAskedAgain() {
        theModelsReadingIsWithheld();
        visit();

        when(planned.agenda(ATHLETE)).thenReturn(new app.myono.service.PlannedSessionService.Agenda("a session moved", java.util.List.of()));
        visit();

        verify(oneShot, times(2))
                .askForAdvice(eq(ATHLETE), eq("box-load"), anyString(), org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());
    }

    @Test
    @DisplayName("la pagina non mostra il segno della trattenuta, né una lettura vecchia che nomina un farmaco")
    void theStoreShowsOnlyWhatPasses() {
        onFile.put(DashboardBox.LOAD, new BoxAdvice(BoxAdvice.WITHHELD, Instant.now(), TODAY,
                false, 1, "f"));
        onFile.put(DashboardBox.LAST_SESSION, new BoxAdvice(
                "<p>Per il ginocchio prendi un Oki prima del lungo.</p>", Instant.now(), TODAY,
                false, 1, "f"));
        onFile.put(DashboardBox.NUTRITION, new BoxAdvice("<p>Settimana regolare: continua così.</p>",
                Instant.now(), TODAY, false, 1, "f"));

        Map<DashboardBox, BoxAdvice> shown = service.stored(ATHLETE);

        assertThat(shown).doesNotContainKeys(DashboardBox.LOAD, DashboardBox.LAST_SESSION)
                .containsKey(DashboardBox.NUTRITION);
    }

    /** Asked again with the same facts - a reload that races the first fetch - it says why, free. */
    @Test
    @DisplayName("chiesto di nuovo con gli stessi fatti, dice perché non c'è e non chiama il modello")
    void askedAgainItSaysWhyForFree() {
        theModelsReadingIsWithheld();
        visit();

        GymCoachReply again = service.generate(ATHLETE, DashboardBox.LOAD, true);

        assertThat(again.isAnswered()).isFalse();
        assertThat(again.messageKey()).isEqualTo(CoachTopicPolicy.WITHHELD_KEY);
        verify(oneShot, times(1))
                .askForAdvice(eq(ATHLETE), eq("box-load"), anyString(), org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());
    }

    /**
     * The reported page: the notice, and nothing under it (S-106). Since 06/10 not the notice either - Davide's
     * home said «Questa risposta toccava diete…», and Luca: «MAI un messaggio del genere» - so the box is empty,
     * and still without the old reading.
     */
    @Test
    @DisplayName("con la riscrittura trattenuta il riquadro resta vuoto: niente avviso, e non la lettura di prima")
    void theOldReadingDoesNotStayWhenWithheld() {
        onFile.put(DashboardBox.LOAD, new BoxAdvice(
                "<p>Per il ginocchio prendi un Oki prima del lungo.</p>",
                Instant.parse("2026-09-22T07:00:00Z"), TODAY.minusDays(1), false, 1, "p0000-old"));
        theModelsReadingIsWithheld();
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class, RETURNS_DEEP_STUBS);
        when(currentUser.get().id()).thenReturn(ATHLETE);
        ConcurrentModel model = new ConcurrentModel();

        new DashboardCommentController(service, currentUser, org.mockito.Mockito.mock(PainFollowUp.class), org.mockito.Mockito.mock(AthleteClock.class), new app.myono.service.AthleteTouches(), org.mockito.Mockito.mock(app.myono.service.AiBudgetGuard.class)).comment("load", true, true, model);

        assertThat(model.getAttribute("boxCommentError")).isNull();
        assertThat(model.getAttribute("boxAdvice")).isNull();
    }
}
