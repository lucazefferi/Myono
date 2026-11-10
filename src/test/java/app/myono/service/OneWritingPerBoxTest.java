package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.GymCoachReply;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * Una scrittura per riquadro alla volta (10/11, Luca sulla Home di Davide: «Che cazzo vuol dire che è occupato??»). La Home
 * ridisegnata chiedeva di nuovo i riquadri ancora in attesa mentre quelli di prima scrivevano: quindici chiamate in tre
 * minuti per cinque riquadri, i posti dell'atleta pieni, e «occupato». Due thread veri, non un mock dell'ordine.
 */
class OneWritingPerBoxTest {

    private static DashboardCommentService service() {
        return new DashboardCommentService(mock(DashboardCommentRepository.class), mock(OneShotCoach.class),
                mock(DashboardService.class), mock(NutritionService.class), mock(DailyEnergyService.class),
                mock(TrainingPlanService.class), mock(WorkoutSessionService.class), mock(UserGoalRepository.class),
                mock(MemoryService.class), mock(AthleteClock.class), mock(UserService.class),
                mock(TrainingHistoryService.class), mock(NextWorkoutService.class), mock(PlannedSessionService.class),
                mock(WeightLogService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS),
                new OpenInjuries(mock(HistoryAndRecordsService.class), mock(app.myono.repository.PainReportRepository.class)),
                new CoachTopicPolicy(), mock(ActivityQueryService.class),
                new LifestyleHours(new WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))));
    }

    @Test
    @DisplayName("la seconda richiesta dello stesso riquadro aspetta la prima e ne prende la risposta: una chiamata sola")
    void theSecondWaitsForTheFirst() throws Exception {
        DashboardCommentService service = service();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        GymCoachReply written = GymCoachReply.answered("<p>Oggi la forza è fatta.</p>");

        CompletableFuture<GymCoachReply> first = CompletableFuture.supplyAsync(() -> service.once("davide:today", () -> {
            calls.incrementAndGet();
            started.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return written;
        }));
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<GymCoachReply> second = CompletableFuture.supplyAsync(() -> service.once("davide:today", () -> {
            calls.incrementAndGet();
            return GymCoachReply.answered("<p>Un'altra.</p>");
        }));
        Thread.sleep(200);
        release.countDown();

        assertThat(first.get(10, TimeUnit.SECONDS)).isSameAs(written);
        assertThat(second.get(10, TimeUnit.SECONDS)).as("la stessa risposta, non una seconda chiamata").isSameAs(written);
        assertThat(calls).hasValue(1);

        assertThat(service.once("davide:today", () -> {
            calls.incrementAndGet();
            return written;
        })).as("finita la prima, una richiesta nuova scrive di nuovo").isSameAs(written);
        assertThat(calls).hasValue(2);
        assertThat(service.once("davide:plans", () -> written)).as("un altro riquadro non aspetta").isSameAs(written);
    }

    @Test
    @DisplayName("«occupato» il riquadro non lo dice: lo riconosce il controller")
    void busyIsRecognised() {
        assertThat(DashboardCommentService.isBusy(GymCoachReply.unavailable("dashboard.comment.error.busy"))).isTrue();
        assertThat(DashboardCommentService.isBusy(GymCoachReply.unavailable("dashboard.comment.error.dailyCap"))).isFalse();
    }
}
