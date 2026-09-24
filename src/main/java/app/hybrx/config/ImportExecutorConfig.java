package app.hybrx.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Bounded executors for FIT imports, manual Strava syncs (spec §8.2) and the work behind
 * {@code @Async}.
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

    private static final Logger log = LoggerFactory.getLogger(ImportExecutorConfig.class);

    public static final String FIT_EXECUTOR_BEAN = "fitImportExecutor";
    public static final String STRAVA_SYNC_EXECUTOR_BEAN = "stravaSyncExecutor";

    /**
     * The name {@code @Async} looks for when a context has more than one executor. Without a bean
     * by this name Spring fell back to a new {@code SimpleAsyncTaskExecutor}: a platform thread for
     * every task, no ceiling, on exactly the work that waits for the model (scan S-096).
     */
    public static final String ASYNC_EXECUTOR_BEAN = "taskExecutor";
    static final String ASYNC_THREAD_PREFIX = "async-";

    /**
     * Background tasks running at once: the memory's embeddings, the reading of a message for
     * notes, the reading of exercise loads. Each may wait on the provider; four is plenty for the
     * work of a few athletes and a bound for the day somebody loops it.
     */
    static final int ASYNC_WORKERS = 4;

    /** Tasks waiting behind them; past this they are dropped, with a line in the log. */
    static final int ASYNC_BACKLOG = 100;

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

    /**
     * The executor behind every {@code @Async} in the application.
     *
     * <p>Dropping and not refusing, past the backlog: every one of these tasks is best effort - a
     * note that is not remembered, a load read tomorrow - and a refusal would be thrown back into
     * whoever published the event, which is somebody's request that has already done its job.
     */
    @Bean(ASYNC_EXECUTOR_BEAN)
    ThreadPoolTaskExecutor taskExecutor() {
        ThreadPoolTaskExecutor executor = baseExecutor(ASYNC_THREAD_PREFIX);
        executor.setCorePoolSize(ASYNC_WORKERS);
        executor.setMaxPoolSize(ASYNC_WORKERS);
        executor.setQueueCapacity(ASYNC_BACKLOG);
        executor.setRejectedExecutionHandler((task, pool) ->
                log.warn("Background task dropped: {} already waiting", pool.getQueue().size()));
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
