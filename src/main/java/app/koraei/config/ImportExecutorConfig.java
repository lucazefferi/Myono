package app.koraei.config;

import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Bounded executors for FIT imports and manual Strava syncs (spec §8.2).
 *
 * <p>FIT has exactly two workers and deliberately <b>no in-memory backlog</b>. The durable
 * {@code import_jobs} table is the queue: a burst must remain PENDING there until a worker is free,
 * not be marked RUNNING and then wait invisibly inside an executor. The poller therefore asks this
 * executor how many workers are idle before it claims rows.
 *
 * <p>Manual Strava sync has its own small executor. It used to share the FIT pool, so two slow syncs
 * could occupy both import workers and make the database queue look stuck even though nothing was
 * wrong with FIT parsing. Keeping the workloads separate makes each limit mean what its name says.
 */
@Configuration
public class ImportExecutorConfig {

    public static final String FIT_EXECUTOR_BEAN = "fitImportExecutor";
    public static final String STRAVA_SYNC_EXECUTOR_BEAN = "stravaSyncExecutor";

    /** Number of FIT jobs the process can genuinely execute at one time. */
    public static final int FIT_WORKERS = 2;

    @Bean(FIT_EXECUTOR_BEAN)
    ThreadPoolTaskExecutor fitImportExecutor() {
        ThreadPoolTaskExecutor executor = baseExecutor("fit-import-");
        executor.setCorePoolSize(FIT_WORKERS);
        executor.setMaxPoolSize(FIT_WORKERS);
        // The database is the queue. Zero means execute now or reject, never hide work in RAM.
        executor.setQueueCapacity(0);
        executor.initialize();
        return executor;
    }

    @Bean(STRAVA_SYNC_EXECUTOR_BEAN)
    ThreadPoolTaskExecutor stravaSyncExecutor() {
        ThreadPoolTaskExecutor executor = baseExecutor("strava-sync-");
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        // Manual sync is already explicitly rejectable in StravaSyncService; a small queue preserves
        // the old user-facing behaviour without stealing capacity from FIT imports.
        executor.setQueueCapacity(8);
        executor.initialize();
        return executor;
    }

    private ThreadPoolTaskExecutor baseExecutor(String prefix) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix(prefix);
        executor.setTaskDecorator(new MdcPropagatingDecorator());
        // On shutdown, let in-flight work finish so a deploy does not unnecessarily strand durable
        // jobs or interrupt a manual sync halfway through a provider page.
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(60);
        return executor;
    }

    /**
     * Carries the logging context onto worker threads.
     *
     * <p>Without this, background log lines lose the correlation id and user id that the request
     * chain carries, and diagnosing "why did this job fail?" means guessing (spec §12.2).
     */
    private static class MdcPropagatingDecorator implements TaskDecorator {

        @Override
        public Runnable decorate(Runnable task) {
            var context = MDC.getCopyOfContextMap();
            return () -> {
                var previous = MDC.getCopyOfContextMap();
                if (context != null) {
                    MDC.setContextMap(context);
                }
                try {
                    task.run();
                } finally {
                    // Threads are pooled and reused, so the context must never leak into the next
                    // task that happens to land on this thread.
                    MDC.clear();
                    if (previous != null) {
                        MDC.setContextMap(previous);
                    }
                }
            };
        }
    }
}
