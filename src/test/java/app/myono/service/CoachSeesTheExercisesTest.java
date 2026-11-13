package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteProfile;
import app.myono.model.Accent;
import app.myono.model.Lifestyle;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionSummary;
import app.myono.dto.WorkoutSessionView;
import app.myono.dto.WorkoutSetLogView;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * Quello che il coach riceve deve contenere gli esercizi, e questo test lo esegue.
 *
 * <p>Segnalato tre volte con la stessa frase: <i>"parla sempre di corpo inferiore"</i>, su una scheda
 * full body. Sono state spedite <b>due</b> correzioni, tutte e due con i test verdi, e nessuna delle
 * due ha corretto niente — la prima perche' metteva gli esercizi nella scheda sbagliata, la seconda
 * perche' agganciava attivita' e seduta su un istante che non combaciava mai.
 *
 * <p><b>Il motivo per cui sono passate e' questo test che non c'era.</b> I controlli erano letture del
 * sorgente: verificavano che una certa riga fosse scritta nel file. La riga c'era, tutte e due le
 * volte, ed era sbagliata tutte e due le volte. Un test che legge il codice non puo' dire se il
 * codice funziona; questo lo esegue e guarda cosa esce.
 */
class CoachSeesTheExercisesTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 9);

    private WorkoutSessionService workouts;
    private DashboardCommentService service;

    @BeforeEach
    void setUp() {
        workouts = mock(WorkoutSessionService.class);
        // Un profilo vero e non un mock profondo: un enum simulato restituisce null da name(), e il
        // prompt lo mette in minuscolo appena lo tocca.
        UserService users = mock(UserService.class, RETURNS_DEEP_STUBS);
        when(users.getProfile(any())).thenReturn(new AthleteProfile(
                "Davide", "davide@example.com", null, null, null, null,
                SupportedLanguage.ITALIAN, Theme.DARK, Accent.ATOMIC,
                Sex.MALE, Lifestyle.ACTIVE, null, null, null, null, null, false, app.myono.model.LookStyle.BENTO));
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(any(UUID.class))).thenReturn(TODAY);
        when(clock.zoneOf(any(UUID.class))).thenReturn(ZoneId.from(ZoneOffset.UTC));

        service = new DashboardCommentService(
                mock(DashboardCommentRepository.class),
                mock(OneShotCoach.class),
                mock(DashboardService.class, RETURNS_DEEP_STUBS),
                mock(NutritionService.class, RETURNS_DEEP_STUBS),
                mock(DailyEnergyService.class, RETURNS_DEEP_STUBS),
                mock(TrainingPlanService.class, RETURNS_DEEP_STUBS),
                workouts,
                mock(UserGoalRepository.class),
                mock(MemoryService.class, RETURNS_DEEP_STUBS),
                clock,
                users,
                mock(TrainingHistoryService.class, RETURNS_DEEP_STUBS),
                mock(NextWorkoutService.class, RETURNS_DEEP_STUBS),
                mock(PlannedSessionService.class, RETURNS_DEEP_STUBS),
                mock(WeightLogService.class, RETURNS_DEEP_STUBS),
                mock(HealthSleepService.class),
                mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS), new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new LifestyleHours(new app.myono.service.WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))));
    }

    /**
     * La scheda che l'atleta ha davanti quando legge la frase sotto l'anello.
     *
     * <p>Full body per costruzione: uno squat, una panca e dei dorsali. Se il coach la puo' chiamare
     * "corpo inferiore" e' perche' non ha ricevuto queste tre righe.
     */
    private void aFullBodySessionOnFile() {
        UUID sessionId = UUID.randomUUID();
        Instant startedAt = Instant.parse("2026-09-09T11:30:00Z");
        when(workouts.recent(ATHLETE)).thenReturn(List.of(
                new WorkoutSessionSummary(sessionId, "A-Forza", startedAt,
                        startedAt.plusSeconds(4500), 25, 31, 0, false)));
        when(workouts.find(ATHLETE, sessionId)).thenReturn(Optional.of(
                new WorkoutSessionView(sessionId, "A-Forza", startedAt,
                        startedAt.plusSeconds(4500), null, null,
                        List.of(exercise("Squat", "80"), exercise("Panca piana", "60"),
                                exercise("Trazioni", null)), null)));
    }

    private static WorkoutExerciseLogView exercise(String name, String kg) {
        return new WorkoutExerciseLogView(UUID.randomUUID(), name, null, false, null, false,
                List.of(new WorkoutSetLogView(UUID.randomUUID(), "8", null, null,
                        "8", kg == null ? null : new BigDecimal(kg), null, true)));
    }

    /** La scheda sotto l'anello: e' quella delle due schermate, ed e' quella che sbagliava. */
    @Test
    @DisplayName("la scheda del carico riceve gli esercizi, non solo il nome della scheda")
    void theLoadCardIsToldWhatWasTrained() {
        aFullBodySessionOnFile();

        StringBuilder text = new StringBuilder();
        service.appendWhatWasTrained(text, ATHLETE, new app.myono.dto.AthleteNow(java.time.ZoneId.of("Europe/Rome"), java.time.LocalDate.now(), java.time.LocalTime.NOON));
        String context = text.toString();

        assertThat(context)
                .as("senza questi tre nomi il coach puo' solo indovinare dal nome della scheda")
                .contains("Squat")
                .contains("Panca piana")
                .contains("Trazioni");
        assertThat(context).contains("heaviest 80 kg");
        assertThat(context)
                .as("e la regola che gli vieta di dedurre il gruppo muscolare dal nome")
                .contains("NEVER call a session lower-body");
    }

    /**
     * E ci arrivano tutte le schede, perche' il blocco sta nel contesto condiviso.
     *
     * <p>Letto dal sorgente, e qui va bene che lo sia: l'oggetto della verifica e' <em>dove</em> la
     * chiamata sta, non cosa produce - quello lo esegue il test qui sopra. Il primo tentativo la
     * metteva dentro alla scheda dell'ultima seduta, e la frase sotto l'anello, che viene da un'altra
     * scheda, continuava a sbagliare.
     */
    @Test
    @DisplayName("il blocco sta nel contesto condiviso, quindi lo leggono tutte le schede")
    void everyCardGetsIt() throws java.io.IOException {
        String source = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/java/app/myono/service/DashboardCommentService.java"),
                java.nio.charset.StandardCharsets.UTF_8);
        int shared = source.indexOf("appendWhatWasTrained(text, userId, now);");
        int perBox = source.indexOf("switch (box) {");

        assertThat(shared).as("la chiamata esiste").isNotNegative();
        assertThat(shared).as("e sta prima dello switch per scheda, cioe' vale per tutte")
                .isLessThan(perBox);
    }

    /** Senza sedute di palestra non si dice niente, invece di dire un blocco vuoto. */
    @Test
    @DisplayName("chi non ha fatto palestra non riceve un elenco vuoto")
    void nothingToSayIsSaidWithSilence() {
        when(workouts.recent(ATHLETE)).thenReturn(List.of());

        StringBuilder text = new StringBuilder();
        service.appendWhatWasTrained(text, ATHLETE, new app.myono.dto.AthleteNow(java.time.ZoneId.of("Europe/Rome"), java.time.LocalDate.now(), java.time.LocalTime.NOON));

        assertThat(text.toString()).isEmpty();
    }
}
