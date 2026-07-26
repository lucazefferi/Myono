package app.koraei.importer.config;

import java.util.concurrent.Executor;

import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * The thread pool that processes import jobs (spec §8.2).
 *
 * <p>Only two threads, which is deliberate. Importing is bound by database write throughput, not by
 * CPU: adding workers past that point buys nothing and increases lock contention on the same
 * hypertable chunk. The in-memory queue is small for the same reason — the real queue is the
 * {@code import_jobs} table, so a burst of uploads becomes rows in the database rather than tasks
 * held in RAM that a restart would lose.
 */
@Configuration
public class ImportExecutorConfig {

    public static final String EXECUTOR_BEAN = "fitImportExecutor";

    @Bean(EXECUTOR_BEAN)
    Executor fitImportExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(8);
        executor.setThreadNamePrefix("fit-import-");
        executor.setTaskDecorator(new MdcPropagatingDecorator());
        // On shutdown, let in-flight imports finish so a deploy does not leave jobs stranded in
        // RUNNING waiting for the watchdog.
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(60);
        executor.initialize();
        return executor;
    }

    /**
     * Carries the logging context onto worker threads.
     *
     * <p>Without this, an import's log lines lose the correlation id and user id that the rest of
     * the request chain carries, and diagnosing "why did this file fail?" means guessing (spec
     * §12.2).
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
