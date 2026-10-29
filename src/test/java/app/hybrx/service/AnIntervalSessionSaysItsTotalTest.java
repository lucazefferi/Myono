package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;
import app.hybrx.repository.DashboardCommentRepository;
import app.hybrx.repository.UserGoalRepository;

/**
 * Una seduta di ripetute dice che i suoi chilometri sono il totale, e di cosa.
 *
 * <p>Riportato con tre schermate: <i>«Continua a parlare di 8 km di corsa oggi ma in realtà ho
 * previsto 4 km di ripetute»</i>. Il programma scrive le ripetute come {@code 4 + ripetute} km -
 * 4×1000 diventa una seduta da 8, con riscaldamento e defaticamento dentro - e sulla tessera c'era
 * «Corsa 8 km» sopra «Ripetute · 4×1.000 m». Il coach ha letto le due righe e ha scritto <i>«ripetute
 * di 8 km»</i>, che è falso: le ripetute sono 4 km, gli altri 4 sono andare e tornare.
 *
 * <p>Eseguito e non letto: la riga del prompt e la divisione della vista si provano chiamandole.
 */
class AnIntervalSessionSaysItsTotalTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 23);

    private static PlannedSessionView run(String km, String note) {
        return new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null,
                new BigDecimal(km), null, null, null, note, PlannedStatus.PLANNED, null, null);
    }

    @Test
    @DisplayName("4×1000 in una seduta da 8 km: 2 di riscaldamento, 4 di ripetute, 2 di defaticamento")
    void theTotalIsSplit() {
        PlannedSessionView it = run("8.0", "Ripetute · 4×1.000 m @ 4:38 · rec 90\"");
        assertThat(it.hasSplit()).isTrue();
        assertThat(it.intervalKmLabel(Locale.ITALIAN)).isEqualTo("4");
        assertThat(it.warmUpKmLabel(Locale.ITALIAN)).isEqualTo("2");

        PlannedSessionView en = run("9.0", "Intervals · 5×1,000 m @ 4:15 · rec 90\"");
        assertThat(en.intervalKmLabel(Locale.ENGLISH)).isEqualTo("5");
        assertThat(en.warmUpKmLabel(Locale.ENGLISH)).isEqualTo("2");

        PlannedSessionView short400 = run("7.2", "Ripetute · 8×400 m @ 3:50 · rec 60\"");
        assertThat(short400.intervalKmLabel(Locale.ITALIAN)).isEqualTo("3,2");
        assertThat(short400.warmUpKmLabel(Locale.ITALIAN)).isEqualTo("2");
    }

    @Test
    @DisplayName("una corsa senza ripetute, o con ripetute che sono gia' tutta la seduta, non si divide")
    void onlyARealSplitIsShown() {
        assertThat(run("5.0", "Fondo lento · 5 km @ 5:55").hasSplit()).isFalse();
        assertThat(run("4.0", "4x1000 m in pista").hasSplit()).isFalse();
        assertThat(run("8.0", null).hasSplit()).isFalse();
        PlannedSessionView gym = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, TODAY,
                null, null, (short) 45, null, null, "4×1000 m", PlannedStatus.PLANNED, null, null);
        assertThat(gym.hasSplit()).isFalse();
    }

    @Test
    @DisplayName("il coach legge 8 km IN TUTTO e 4 km di ripetute, e il divieto di chiamarle ripetute da 8")
    void theCoachIsToldWhatTheKilometresAre() {
        StringBuilder text = new StringBuilder();
        service().appendPlannedLine(text, run("8.0", "Ripetute · 4×1.000 m @ 4:38 · rec 90\""),
                TODAY, Map.of());
        assertThat(text.toString())
                .contains("8 km IN TOTAL")
                .contains("2 km warm-up")
                .contains("4 km of intervals")
                .contains("2 km cool-down")
                .contains("never \"8 km of intervals\"");
    }

    /**
     * <b>Fatta, con piu' km del previsto, la seduta e' quella corsa</b> (Luca, 10/10: <i>«ho fatto più km del previsto
     * e deve considerarlo, non continuare a parlare di 1+4+1»</i>). La riga diceva il programma («Say it that way») e i
     * 7,2 km registrati in coda; ora la divisione e' detta come il programma, e quale dei due numeri e' la seduta lo scrive Java.
     */
    @Test
    @DisplayName("una seduta fatta con piu' km: il programma e' il programma, si parla dei km corsi")
    void aDoneSessionTalksAboutWhatWasRun() {
        PlannedSessionView done = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null,
                new BigDecimal("6.0"), null, null, null, "Ripetute · 4×1.000 m @ 4:38 · rec 90\"", PlannedStatus.DONE,
                new BigDecimal("7.2"), 38);
        StringBuilder text = new StringBuilder();
        service().appendPlannedLine(text, done, TODAY, Map.of());
        assertThat(text.toString())
                .as("la divisione e' il programma, non l'ordine di dirla cosi'")
                .contains("that is the PLAN, not what they ran").doesNotContain("Say it that way")
                .contains("they ran 7.2 km, not the 6 km planned: talk about the 7.2 km they ran");

        PlannedSessionView same = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null,
                new BigDecimal("6.0"), null, null, null, "Ripetute · 4×1.000 m @ 4:38 · rec 90\"", PlannedStatus.DONE,
                new BigDecimal("6.1"), 32);
        StringBuilder close = new StringBuilder();
        service().appendPlannedLine(close, same, TODAY, Map.of());
        assertThat(close.toString()).as("6,1 contro 6 e' la stessa seduta").doesNotContain("km planned:");
    }

    private static DashboardCommentService service() {
        return new DashboardCommentService(
                mock(DashboardCommentRepository.class),
                mock(OneShotCoach.class),
                mock(DashboardService.class, RETURNS_DEEP_STUBS),
                mock(NutritionService.class, RETURNS_DEEP_STUBS),
                mock(DailyEnergyService.class, RETURNS_DEEP_STUBS),
                mock(TrainingPlanService.class),
                mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(UserGoalRepository.class),
                mock(MemoryService.class, RETURNS_DEEP_STUBS),
                mock(AthleteClock.class, RETURNS_DEEP_STUBS),
                mock(UserService.class, RETURNS_DEEP_STUBS),
                mock(TrainingHistoryService.class, RETURNS_DEEP_STUBS),
                mock(NextWorkoutService.class, RETURNS_DEEP_STUBS),
                mock(PlannedSessionService.class, RETURNS_DEEP_STUBS),
                mock(WeightLogService.class, RETURNS_DEEP_STUBS),
                mock(HealthSleepService.class),
                mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.hybrx.repository.PainReportRepository.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new LifestyleHours(new app.hybrx.service.WeekAvailabilityService(mock(app.hybrx.repository.WeekAvailabilityRepository.class))));
    }
}
