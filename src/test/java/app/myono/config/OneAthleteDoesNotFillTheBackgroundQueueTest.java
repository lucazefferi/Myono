package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Un atleta non riempie la coda del lavoro di sfondo (14/11): al più
 * {@link ImportExecutorConfig#ASYNC_QUEUED_PER_ATHLETE} lavori in attesa per atleta e per tipo, nel decoratore che vale
 * per ogni {@code @Async}. Prima la coda da cento era di tutti, e cento note salvate di fila da un atleta facevano
 * scartare le note degli altri. Lo stesso banco di {@code TheBackgroundWorkHasABoundedExecutorTest}: l'esecutore vero e
 * un {@code @Async} vero, dietro al suo proxy.
 */
class OneAthleteDoesNotFillTheBackgroundQueueTest {

    @Configuration
    @EnableAsync
    static class AsyncOn {

        @Bean
        Probe probe() {
            return new Probe();
        }
    }

    /** Tre lavori di sfondo: uno che tiene occupati i lettori, e due tipi di lavoro di un atleta. */
    static class Probe {

        @Async
        public void hold(CountDownLatch gate) {
            waitFor(gate);
        }

        @Async
        public void read(CountDownLatch gate, AtomicInteger ran) {
            waitFor(gate);
            ran.incrementAndGet();
        }

        @Async
        public void write(CountDownLatch gate, AtomicInteger ran) {
            waitFor(gate);
            ran.incrementAndGet();
        }

        private static void waitFor(CountDownLatch gate) {
            try {
                gate.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @AfterEach
    void clearTheLogContext() {
        MDC.clear();
    }

    /** I quattro lettori occupati da lavori senza atleta: quello che arriva dopo resta in coda. */
    private static void busy(Probe probe, ThreadPoolTaskExecutor executor, CountDownLatch gate) {
        MDC.clear();
        for (int i = 0; i < ImportExecutorConfig.ASYNC_WORKERS; i++) {
            probe.hold(gate);
        }
        await().atMost(Duration.ofSeconds(5)).until(() -> executor.getActiveCount() == ImportExecutorConfig.ASYNC_WORKERS);
    }

    @Test
    @DisplayName("tre in attesa per atleta e per tipo; oltre si scarta, e gli altri tipi e gli altri atleti passano")
    void threeWaitingPerAthleteAndKind() {
        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext(ImportExecutorConfig.class, AsyncOn.class)) {
            Probe probe = context.getBean(Probe.class);
            ThreadPoolTaskExecutor executor =
                    context.getBean(ImportExecutorConfig.ASYNC_EXECUTOR_BEAN, ThreadPoolTaskExecutor.class);
            CountDownLatch gate = new CountDownLatch(1);
            AtomicInteger ran = new AtomicInteger();
            try {
                busy(probe, executor, gate);
                MDC.put(CorrelationIdFilter.MDC_USER_ID, UUID.randomUUID().toString());
                for (int i = 0; i < ImportExecutorConfig.ASYNC_QUEUED_PER_ATHLETE + 2; i++) {
                    probe.read(gate, ran);
                }
                probe.write(gate, ran);
                MDC.put(CorrelationIdFilter.MDC_USER_ID, UUID.randomUUID().toString());
                probe.read(gate, ran);

                assertThat(executor.getThreadPoolExecutor().getQueue())
                        .as("tre letture del primo atleta, una scrittura sua, una lettura del secondo")
                        .hasSize(ImportExecutorConfig.ASYNC_QUEUED_PER_ATHLETE + 2);
            } finally {
                gate.countDown();
            }
            await().atMost(Duration.ofSeconds(5)).until(() -> ran.get() == ImportExecutorConfig.ASYNC_QUEUED_PER_ATHLETE + 2);
        }
    }

    @Test
    @DisplayName("un lavoro partito lascia il suo posto: dopo, l'atleta ne mette di nuovo tre in coda")
    void aStartedTaskGivesItsPlaceBack() {
        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext(ImportExecutorConfig.class, AsyncOn.class)) {
            Probe probe = context.getBean(Probe.class);
            ThreadPoolTaskExecutor executor =
                    context.getBean(ImportExecutorConfig.ASYNC_EXECUTOR_BEAN, ThreadPoolTaskExecutor.class);
            String athlete = UUID.randomUUID().toString();
            AtomicInteger ran = new AtomicInteger();
            for (int round = 1; round <= 2; round++) {
                CountDownLatch gate = new CountDownLatch(1);
                try {
                    busy(probe, executor, gate);
                    MDC.put(CorrelationIdFilter.MDC_USER_ID, athlete);
                    for (int i = 0; i < ImportExecutorConfig.ASYNC_QUEUED_PER_ATHLETE; i++) {
                        probe.read(gate, ran);
                    }
                    assertThat(executor.getThreadPoolExecutor().getQueue()).as("giro %s", round)
                            .hasSize(ImportExecutorConfig.ASYNC_QUEUED_PER_ATHLETE);
                } finally {
                    gate.countDown();
                }
                int expected = round * ImportExecutorConfig.ASYNC_QUEUED_PER_ATHLETE;
                await().atMost(Duration.ofSeconds(5)).until(() -> ran.get() == expected);
                await().atMost(Duration.ofSeconds(5)).until(() -> executor.getActiveCount() == 0);
            }
        }
    }
}
