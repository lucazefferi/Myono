package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.dto.BoxAdvice;
import app.myono.dto.CoachTones;
import app.myono.dto.DashboardSummary;
import app.myono.dto.GymCoachReply;
import app.myono.dto.NutritionDay;
import app.myono.model.CoachTone;
import app.myono.model.DashboardBox;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * <b>Il parere sul cibo si paga solo quando l'atleta lo chiede</b> (01/12, Davide: <i>«Alimentazione deve essere a zero.
 * Solo se l'utente clicca "come sto andando", a quel punto lì si conteggia, ma va conteggiato sul suo budget, non su quello
 * automatico»</i>), e il consiglio di «Oggi» segue i referti.
 *
 * <p><b>Prima.</b> Dal 26/09 la richiesta che la pagina mandava da sola alle 8 scriveva il parere del mattino, una volta
 * anche con due schede aperte (verifica del server, B1: la richiesta automatica lo diceva, {@code auto=true}, e il servizio
 * guardava se era ancora da scrivere). Dal 01/12 il parere del mattino non c'è: una richiesta automatica, da una pagina
 * aperta prima, riceve quello che c'è e non paga; il bottone paga ogni volta, come una domanda ({@code nutrition-asked}),
 * fuori dalla corsia dei commenti. L'archivio è in memoria: quello che {@code write} mette è quello che si rilegge dopo.
 */
class TheMorningAdviceIsPaidOnceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TUESDAY = LocalDate.of(2026, 8, 4);

    private final Map<DashboardBox, BoxAdvice> onFile = new EnumMap<>(DashboardBox.class);

    private final java.util.List<DashboardBox> markedStale = new java.util.ArrayList<>();

    private final DashboardCommentRepository comments = new DashboardCommentRepository(null) {
        @Override
        public Map<DashboardBox, BoxAdvice> advice(UUID userId) {
            return new EnumMap<>(onFile);
        }

        @Override
        public void markStale(UUID userId, java.util.Collection<DashboardBox> boxes) {
            markedStale.addAll(boxes);
        }

        @Override
        public void write(UUID userId, DashboardBox box, LocalDate day, String comment,
                String factsFingerprint) {
            BoxAdvice before = onFile.get(box);
            int writes = before != null && day.equals(before.day()) ? before.writesToday() + 1 : 1;
            onFile.put(box, new BoxAdvice(comment, Instant.parse("2026-08-04T06:30:00Z"), day, false, writes,
                    factsFingerprint));
        }
    };

    private final OneShotCoach oneShot = mock(OneShotCoach.class);
    private final DashboardSummary summary = mock(DashboardSummary.class);
    private final WorkoutSessionService workouts = mock(WorkoutSessionService.class);
    private DashboardCommentService service;
    /** L'orologio dell'atleta: il referto lo sposta alle 14 (01/12). */
    private final AthleteClock clock = mock(AthleteClock.class);

    @BeforeEach
    void setUp() {
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TUESDAY, LocalTime.of(8, 30)));
        UserService users = mock(UserService.class);
        when(users.getCoachTones(ATHLETE)).thenReturn(new CoachTones(CoachTone.BALANCED, CoachTone.BALANCED));
        when(users.getProfile(ATHLETE)).thenThrow(new IllegalStateException("no profile yet"));
        PlannedSessionService planned = mock(PlannedSessionService.class);
        when(planned.agenda(ATHLETE)).thenReturn(new app.myono.service.PlannedSessionService.Agenda("planned", java.util.List.of()));
        DashboardService dashboard = mock(DashboardService.class);
        when(dashboard.summaryFor(ATHLETE)).thenReturn(summary);
        NutritionService nutrition = mock(NutritionService.class, RETURNS_DEEP_STUBS);
        when(nutrition.today(ATHLETE)).thenReturn(new NutritionDay(TUESDAY, List.of(),
                new NutritionDay.Targets(2200, 280, 120, 65, false, false)));
        NextWorkoutService nextWorkout = mock(NextWorkoutService.class);
        when(nextWorkout.forAthlete(any(), any())).thenReturn(new app.myono.dto.NextWorkout(List.of(), false, null, false));
        service = new DashboardCommentService(comments, oneShot, dashboard, nutrition,
                mock(DailyEnergyService.class, RETURNS_DEEP_STUBS), mock(TrainingPlanService.class),
                workouts, mock(UserGoalRepository.class), mock(MemoryService.class),
                clock, users, mock(TrainingHistoryService.class), nextWorkout, planned,
                mock(WeightLogService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new DaysOff(new app.myono.service.WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))));
        when(oneShot.askForAdvice(any(), anyString(), anyString(), org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any()))
                .thenReturn(GymCoachReply.answered("<p>Colazione con le proteine, oggi.</p>"));
    }

    @Test
    @DisplayName("una richiesta automatica del cibo, da una pagina aperta prima, non paga e non scrive")
    void anAutomaticRequestPaysNothing() {
        service.generate(ATHLETE, DashboardBox.NUTRITION, true);
        GymCoachReply second = service.generate(ATHLETE, DashboardBox.NUTRITION, true);

        assertThat(second.isAnswered()).isTrue();
        verify(oneShot, never()).askForAdvice(any(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());
        verify(oneShot, never()).ask(any(), anyString(), anyString(), anyString(), any());
        assertThat(onFile.get(DashboardBox.NUTRITION)).as("niente scritto").isNull();
    }

    @Test
    @DisplayName("il bottone chiede uno sguardo nuovo ogni volta, e paga come una domanda dell'atleta")
    void theButtonAsksAgain() {
        when(oneShot.ask(eq(ATHLETE), eq("nutrition-asked"), anyString(), anyString(), any()))
                .thenReturn(GymCoachReply.answered("<p>A pranzo le proteine.</p>"));

        service.generate(ATHLETE, DashboardBox.NUTRITION, false);
        service.generate(ATHLETE, DashboardBox.NUTRITION, false);

        verify(oneShot, times(2)).ask(eq(ATHLETE), eq("nutrition-asked"), anyString(), anyString(), any());
        verify(oneShot, never()).askForAdvice(eq(ATHLETE), eq("box-nutrition"), anyString(),
                org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());
        assertThat(onFile.get(DashboardBox.NUTRITION).writesToday()).as("due delle sei").isEqualTo(2);
    }

    /**
     * Luca, 20/11: <i>«Ogni caricamento di un referto deve triggerare [...] una eventuale nuovo commento in home»</i>: salvato,
     * corretto o tolto un referto, il consiglio di «Oggi» e quello delle schede si segnano da riscrivere, e il primo si riscrive.
     */
    @Test
    @DisplayName("un referto salvato segna da riscrivere il consiglio di Oggi, e lo riscrive")
    void aSavedReportRewritesTheLoadAdvice() {
        // Alle 14 (01/12): prima delle 13 senza il check-up il primo consiglio del giorno aspetta, anche per un referto.
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TUESDAY, LocalTime.of(14, 0)));
        service.onAReportSaved(new ReportSaved(ATHLETE));

        assertThat(markedStale).containsExactly(DashboardBox.LOAD);
        verify(oneShot, times(1)).askForAdvice(eq(ATHLETE), eq("box-load"), anyString(), org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());
        assertThat(onFile).containsKey(DashboardBox.LOAD);
    }

    /**
     * L'ultimo allenamento si scrive solo con il bottone (Luca, 01/12: «si scrive solo quando l'utente clicca per avere una
     * valutazione sull'allenamento preciso»), nella spesa dell'atleta; la pagina da sola non lo scrive, e quando un
     * allenamento nuovo lo segna la valutazione di prima non si mostra più.
     */
    @Test
    @DisplayName("l'ultimo allenamento: la pagina non lo scrive, il bottone sì e nella spesa dell'atleta; segnato, non si mostra")
    void theLastSessionIsWrittenByItsButton() {
        service.generate(ATHLETE, DashboardBox.LAST_SESSION, true);
        verify(oneShot, times(0)).askForAdvice(any(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());

        service.generate(ATHLETE, DashboardBox.LAST_SESSION, false);
        verify(oneShot, times(1)).askForAdvice(eq(ATHLETE), eq("asked-box-last_session"), anyString(),
                org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());
        assertThat(service.stored(ATHLETE)).containsKey(DashboardBox.LAST_SESSION);

        BoxAdvice written = onFile.get(DashboardBox.LAST_SESSION);
        onFile.put(DashboardBox.LAST_SESSION, new BoxAdvice(written.html(), written.writtenAt(), written.day(), true,
                written.writesToday(), written.factsFingerprint()));
        assertThat(service.stored(ATHLETE)).as("un allenamento nuovo: la valutazione di prima non si mostra")
                .doesNotContainKey(DashboardBox.LAST_SESSION);
    }

    /**
     * Una palestra fatta nell'app ha già il suo commento, il riepilogo di fine seduta (02/12, DA-FARE §118 D: «il commento del
     * coach automatico, che poi si ritrova uguale in home»): «Valuta questo allenamento» mostra quello, senza una seconda
     * chiamata.
     */
    @Test
    @DisplayName("l'ultimo allenamento è una palestra dell'app: il bottone mostra il riepilogo della seduta, senza pagarlo due volte")
    void theGymSessionKeepsItsOwnSummary() {
        java.util.UUID session = java.util.UUID.randomUUID();
        app.myono.dto.ActivitySummary gym = mock(app.myono.dto.ActivitySummary.class);
        when(gym.inAppSessionId()).thenReturn(session);
        when(summary.recentActivities()).thenReturn(java.util.List.of(gym));
        when(workouts.summarise(ATHLETE, session)).thenReturn(java.util.Optional.of(GymCoachReply.answered("<p>Bene così.</p>")));

        GymCoachReply reply = service.generate(ATHLETE, DashboardBox.LAST_SESSION, false);

        assertThat(reply.safeHtml()).isEqualTo("<p>Bene così.</p>");
        verify(oneShot, times(0)).askForAdvice(any(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());
        assertThat(service.stored(ATHLETE)).containsKey(DashboardBox.LAST_SESSION);
    }

    /** Il consiglio in testa alle 8:30 senza check-up aspetta, e non si paga (01/12). */
    @Test
    @DisplayName("il consiglio in testa alle 8:30 senza check-up aspetta, senza chiamare il modello")
    void theHeadlineWaitsForTheCheckUp() {
        GymCoachReply reply = service.generate(ATHLETE, DashboardBox.LOAD, true);

        assertThat(DashboardCommentService.isWaitingForTheCheckUp(reply)).isTrue();
        verify(oneShot, times(0)).askForAdvice(any(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());
    }

    /** «Riprova» non dice di essere la pagina, e non scrive il consiglio in testa fuori dai suoi momenti (01/12). */
    @Test
    @DisplayName("il consiglio in testa chiesto due volte senza il segno della pagina si paga una volta")
    void theRetryButtonFollowsTheRule() {
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TUESDAY, LocalTime.of(14, 0)));
        service.generate(ATHLETE, DashboardBox.LOAD, false);
        service.generate(ATHLETE, DashboardBox.LOAD, false);

        verify(oneShot, times(1)).askForAdvice(eq(ATHLETE), eq("box-load"), anyString(),
                org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());
    }
}
