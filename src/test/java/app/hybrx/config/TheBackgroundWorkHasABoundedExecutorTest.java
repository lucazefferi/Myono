package app.hybrx.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * Il lavoro di sfondo gira su un esecutore con un tetto, non su un thread nuovo per ogni lavoro.
 *
 * <p><b>Scan S-096.</b> Con i due esecutori dell'import e lo scheduler, Spring trovava tre
 * {@code TaskExecutor}, nessuno con il nome {@code taskExecutor}, e ripiegava su un
 * {@code SimpleAsyncTaskExecutor} nuovo: un thread di piattaforma per ogni {@code @Async}, senza
 * tetto. Centocinquanta date segnate in tre secondi e mezzo facevano centodue embedding
 * contemporanei. Qui la stessa situazione - i due esecutori veri e uno scheduler - e si guarda su
 * che thread gira un {@code @Async}.
 */
class TheBackgroundWorkHasABoundedExecutorTest {

    @Configuration
    @EnableAsync
    static class AsyncOn {

        /** Like the one Boot makes for {@code @Scheduled}: the third executor in the context. */
        @Bean
        ThreadPoolTaskScheduler taskScheduler() {
            return new ThreadPoolTaskScheduler();
        }

        @Bean
        Probe probe() {
            return new Probe();
        }
    }

    static class Probe {
        @Async
        public CompletableFuture<String> thread() {
            return CompletableFuture.completedFuture(Thread.currentThread().getName());
        }
    }

    @Test
    @DisplayName("un @Async gira sull'esecutore con il tetto, e il tetto c'è")
    void asyncWorkRunsOnTheBoundedExecutor() throws Exception {
        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext(ImportExecutorConfig.class, AsyncOn.class)) {
            String thread = context.getBean(Probe.class).thread().get(5, TimeUnit.SECONDS);

            assertThat(thread).startsWith(ImportExecutorConfig.ASYNC_THREAD_PREFIX);
            ThreadPoolTaskExecutor executor =
                    context.getBean(ImportExecutorConfig.ASYNC_EXECUTOR_BEAN, ThreadPoolTaskExecutor.class);
            assertThat(executor.getMaxPoolSize()).isEqualTo(ImportExecutorConfig.ASYNC_WORKERS);
            assertThat(executor.getQueueCapacity()).isEqualTo(ImportExecutorConfig.ASYNC_BACKLOG);
        }
    }

    @Test
    @DisplayName("oltre la coda il lavoro si scarta con una riga di log, e chi l'ha chiesto non riceve un errore")
    void pastTheBacklogWorkIsDropped() throws Exception {
        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext(ImportExecutorConfig.class)) {
            ThreadPoolTaskExecutor executor =
                    context.getBean(ImportExecutorConfig.ASYNC_EXECUTOR_BEAN, ThreadPoolTaskExecutor.class);
            java.util.concurrent.CountDownLatch hold = new java.util.concurrent.CountDownLatch(1);
            try {
                for (int i = 0; i < ImportExecutorConfig.ASYNC_WORKERS + ImportExecutorConfig.ASYNC_BACKLOG + 5; i++) {
                    executor.execute(() -> {
                        try {
                            hold.await();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    });
                }
                assertThat(executor.getThreadPoolExecutor().getQueue()).hasSize(ImportExecutorConfig.ASYNC_BACKLOG);
            } finally {
                hold.countDown();
            }
        }
    }
}
