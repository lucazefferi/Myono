package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.service.CoachNudgeRound;
import app.myono.service.DayBookends;
import app.myono.service.NotesSpeakToYou;

/**
 * The rounds that call the model have their own threads, and every other job keeps Boot's.
 *
 * <p>Found by the audit of 25/12: nine {@code fixedDelay} jobs on one thread, three of them waiting for the model.
 */
@SpringBootTest
@RequiresDocker
class ASlowModelDoesNotStopTheOtherJobsIT extends DatabaseIntegrationTestBase {

    @Autowired private TaskScheduler everyOtherJob;
    @Autowired @Qualifier(CoachRoundsConfig.COACH_ROUNDS) private ThreadPoolTaskScheduler rounds;

    @Test
    @DisplayName("i tre giri che chiamano il modello stanno sui loro thread, uno per giro")
    void theRoundsAreApart() {
        Set<String> apart = new HashSet<>();
        for (Class<?> type : List.of(CoachNudgeRound.class, NotesSpeakToYou.class, DayBookends.class)) {
            for (var method : type.getDeclaredMethods()) {
                Scheduled scheduled = AnnotatedElementUtils.findMergedAnnotation(method, Scheduled.class);
                if (scheduled != null && !scheduled.fixedDelayString().isEmpty()) {
                    assertThat(scheduled.scheduler()).as(type.getSimpleName()).isEqualTo(CoachRoundsConfig.COACH_ROUNDS);
                    apart.add(type.getSimpleName());
                }
            }
        }
        assertThat(apart).hasSize(CoachRoundsConfig.ROUNDS);
        assertThat(rounds.getScheduledThreadPoolExecutor().getCorePoolSize()).isEqualTo(CoachRoundsConfig.ROUNDS);
    }

    @Test
    @DisplayName("lo scheduler degli altri lavori è quello di Boot, e gira con i tre giri fermi")
    void theOthersGoOn() throws Exception {
        assertThat(everyOtherJob).isNotSameAs(rounds);
        CompletableFuture<Void> held = new CompletableFuture<>();
        CompletableFuture<String> ran = new CompletableFuture<>();
        try {
            for (int i = 0; i < CoachRoundsConfig.ROUNDS; i++) {
                rounds.execute(held::join);
            }
            var job = everyOtherJob.scheduleWithFixedDelay(() -> ran.complete(Thread.currentThread().getName()),
                    java.time.Duration.ofHours(1));
            assertThat(ran.get(20, TimeUnit.SECONDS)).doesNotStartWith("coach-round-");
            job.cancel(false);
        } finally {
            held.complete(null);
        }
    }
}
