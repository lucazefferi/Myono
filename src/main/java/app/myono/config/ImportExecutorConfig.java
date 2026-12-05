package app.myono.config;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Bounded executors for FIT imports (spec §8.2) and the work behind {@code @Async}.
 *
 * <p>FIT has exactly two workers and deliberately <b>no in-memory backlog</b>. The durable
 * {@code import_jobs} table is the queue: a burst must remain PENDING there until a worker is free,
 * not be marked RUNNING and then wait invisibly inside an executor. The poller therefore asks this
 * executor how many workers are idle before it claims rows.
 */
@Configuration
public class ImportExecutorConfig {

    private static final Logger log = LoggerFactory.getLogger(ImportExecutorConfig.class);

    public static final String FIT_EXECUTOR_BEAN = "fitImportExecutor";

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

    /**
     * Lavori in attesa per atleta e per tipo, al più (14/11). La coda di {@value #ASYNC_BACKLOG} è di tutti: un atleta
     * che salva cento note di fila - ognuna un {@code @Async} che legge le parole per il coach - la riempiva da solo, e
     * le note degli altri si scartavano. Tre in attesa dello stesso lavoro sono già più di quanti ne serva: ognuno di
     * questi lavori rilegge tutto quello che c'è da leggere per l'atleta, o una nota sola che arriva comunque con la
     * prossima. Oltre si scarta, con la riga di sempre; chi l'ha chiesto non riceve un errore.
     */
    static final int ASYNC_QUEUED_PER_ATHLETE = 3;

    /** Number of FIT jobs the process can genuinely execute at one time. */
    public static final int FIT_WORKERS = 2;

    @Bean(FIT_EXECUTOR_BEAN)
    ThreadPoolTaskExecutor fitImportExecutor() {
        ThreadPoolTaskExecutor executor = baseExecutor("fit-import-", new MdcPropagatingDecorator(null));
        executor.setCorePoolSize(FIT_WORKERS);
        executor.setMaxPoolSize(FIT_WORKERS);
        // The database is the queue. Zero means execute now or reject, never hide work in RAM.
        executor.setQueueCapacity(0);
        executor.initialize();
        return executor;
    }

    /**
     * The executor behind every {@code @Async} in the application.
     *
     * <p>Dropping and not refusing, past the backlog: every one of these tasks is best effort - a
     * note that is not remembered, a load read tomorrow - and a refusal would be thrown back into
     * whoever published the event, which is somebody's request that has already done its job.
     *
     * <p>E per atleta (14/11): il decoratore di tutti gli {@code @Async} tiene al più {@value #ASYNC_QUEUED_PER_ATHLETE}
     * lavori dello stesso tipo in attesa per atleta ({@link QueuedPerAthlete}). Un posto solo per ogni {@code @Async}
     * dell'applicazione, anche quelli che verranno.
     */
    @Bean(ASYNC_EXECUTOR_BEAN)
    ThreadPoolTaskExecutor taskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor() {
            private static final long serialVersionUID = 1L;

            /**
             * La coda che non prende un lavoro scartato dal decoratore ({@link Dropped}): il decoratore non puo' rifiutare,
             * solo restituire un altro lavoro, e un lavoro vuoto messo in coda avrebbe preso lo stesso un posto fra i
             * cento di tutti. Rifiutato qui, finisce nel gestore dei rifiuti, che lo lascia andare in silenzio: la riga
             * nel registro l'ha gia' scritta il decoratore.
             */
            @Override
            protected java.util.concurrent.BlockingQueue<Runnable> createQueue(int queueCapacity) {
                return new java.util.concurrent.LinkedBlockingQueue<>(queueCapacity) {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public boolean offer(Runnable task) {
                        return !(task instanceof Dropped) && super.offer(task);
                    }
                };
            }
        };
        configure(executor, ASYNC_THREAD_PREFIX, new MdcPropagatingDecorator(new QueuedPerAthlete(ASYNC_QUEUED_PER_ATHLETE)));
        executor.setCorePoolSize(ASYNC_WORKERS);
        executor.setMaxPoolSize(ASYNC_WORKERS);
        executor.setQueueCapacity(ASYNC_BACKLOG);
        executor.setRejectedExecutionHandler((task, pool) -> {
            if (task instanceof Dropped) {
                return;
            }
            // Scartato dalla coda di tutti: il posto che teneva fra quelli dell'atleta torna libero.
            if (task instanceof Counted counted) {
                counted.release();
            }
            log.warn("Background task dropped: {} already waiting", pool.getQueue().size());
        });
        executor.initialize();
        return executor;
    }

    /** Le notifiche dei messaggi del coach (27/11), in quanti al più, e quante in attesa. */
    static final int PUSH_WORKERS = 4;
    static final int PUSH_BACKLOG = 2000;

    /**
     * L'esecutore delle notifiche ({@code CoachPush}): suo, non quello di {@code @Async}, che tiene al più tre lavori per
     * atleta e scarterebbe la seconda notifica di una risposta arrivata subito dopo il buongiorno. Ognuno aspetta Apple o
     * Google al più dieci secondi; duemila in attesa reggono il buongiorno di mille atleti. Oltre, si scarta con una riga.
     */
    @Bean("pushExecutor")
    ThreadPoolTaskExecutor pushExecutor() {
        ThreadPoolTaskExecutor executor = baseExecutor("push-", new MdcPropagatingDecorator(null));
        executor.setCorePoolSize(PUSH_WORKERS);
        executor.setMaxPoolSize(PUSH_WORKERS);
        executor.setQueueCapacity(PUSH_BACKLOG);
        executor.initialize();
        return executor;
    }

    /** Le proposte di scheda in progettazione insieme (05/12), e quante in attesa. */
    public static final String GYM_PROPOSAL_EXECUTOR_BEAN = "gymProposalExecutor";
    static final int GYM_PROPOSAL_WORKERS = 8;
    static final int GYM_PROPOSAL_BACKLOG = 40;

    /**
     * L'esecutore delle proposte di scheda ({@code GymProposals}, 05/12): una proposta chiede al modello fino a un minuto e
     * mezzo, e la richiesta della pagina non la aspetta più, quindi gira qui. Suo, non quello di {@code @Async}: quello
     * scarta in silenzio, e una proposta scartata è una pagina che aspetta per sempre. Otto insieme stanno sotto i venti
     * posti del guardiano per tutto il processo; oltre le quaranta in attesa la proposta risponde «occupato».
     */
    @Bean(GYM_PROPOSAL_EXECUTOR_BEAN)
    ThreadPoolTaskExecutor gymProposalExecutor() {
        ThreadPoolTaskExecutor executor = baseExecutor("gym-proposal-", new MdcPropagatingDecorator(null));
        executor.setCorePoolSize(GYM_PROPOSAL_WORKERS);
        executor.setMaxPoolSize(GYM_PROPOSAL_WORKERS);
        executor.setQueueCapacity(GYM_PROPOSAL_BACKLOG);
        executor.initialize();
        return executor;
    }

    private ThreadPoolTaskExecutor baseExecutor(String prefix, TaskDecorator decorator) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        configure(executor, prefix, decorator);
        return executor;
    }

    private static void configure(ThreadPoolTaskExecutor executor, String prefix, TaskDecorator decorator) {
        executor.setThreadNamePrefix(prefix);
        executor.setTaskDecorator(decorator);
        // On shutdown, let in-flight work finish so a deploy does not unnecessarily strand durable
        // jobs or interrupt a manual sync halfway through a provider page.
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(60);
    }

    /** Un lavoro che il decoratore ha scartato: la coda non lo prende, e non gira mai al posto di nessuno. */
    static final class Dropped implements Runnable {

        @Override
        public void run() {
            // Niente: se un lettore libero lo prende direttamente, finisce subito.
        }
    }

    /**
     * Quanti lavori aspettano, per atleta e per tipo. Una mappa di contatori che si svuota da sola: una chiave se ne va
     * quando il suo ultimo lavoro parte, quindi tiene al più le chiavi dei lavori in coda, cioè {@value #ASYNC_BACKLOG}.
     */
    static final class QueuedPerAthlete {

        private final int most;
        private final Map<String, Integer> waiting = new ConcurrentHashMap<>();

        QueuedPerAthlete(int most) {
            this.most = most;
        }

        /** Prende un posto per la chiave, o risponde no quando sono già tutti presi. */
        boolean take(String key) {
            boolean[] taken = {false};
            waiting.compute(key, (k, now) -> {
                int count = now == null ? 0 : now;
                if (count >= most) {
                    return now;
                }
                taken[0] = true;
                return count + 1;
            });
            return taken[0];
        }

        void release(String key) {
            waiting.computeIfPresent(key, (k, now) -> now <= 1 ? null : now - 1);
        }

        int waiting(String key) {
            return waiting.getOrDefault(key, 0);
        }
    }

    /**
     * Un lavoro che tiene un posto fra quelli del suo atleta finché aspetta: lo lascia quando parte, o quando la coda di
     * tutti lo scarta. Una volta sola, in tutti e due i casi.
     */
    static final class Counted implements Runnable {

        private final Runnable task;
        private final QueuedPerAthlete queue;
        private final String key;
        private final AtomicBoolean held = new AtomicBoolean(true);

        Counted(Runnable task, QueuedPerAthlete queue, String key) {
            this.task = task;
            this.queue = queue;
            this.key = key;
        }

        void release() {
            if (held.compareAndSet(true, false)) {
                queue.release(key);
            }
        }

        @Override
        public void run() {
            release();
            task.run();
        }
    }

    /**
     * Carries the logging context onto worker threads.
     *
     * <p>Without this, background log lines lose the correlation id and user id that the request
     * chain carries, and diagnosing "why did this job fail?" means guessing (spec §12.2).
     *
     * <p>Con {@code perAthlete}, anche il tetto dei lavori in attesa per atleta e per tipo (14/11). L'atleta è quello del
     * registro ({@link CorrelationIdFilter#MDC_USER_ID}, scritto per ogni richiesta di chi è entrato); un lavoro senza
     * atleta - un giro notturno - conta solo nella coda di tutti. Il tipo è il metodo {@code @Async} chiamato
     * ({@link #taskType}).
     */
    private static class MdcPropagatingDecorator implements TaskDecorator {

        private final QueuedPerAthlete perAthlete;

        MdcPropagatingDecorator(QueuedPerAthlete perAthlete) {
            this.perAthlete = perAthlete;
        }

        @Override
        public Runnable decorate(Runnable task) {
            var context = MDC.getCopyOfContextMap();
            Runnable carried = () -> {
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
            String athlete = context == null ? null : context.get(CorrelationIdFilter.MDC_USER_ID);
            if (perAthlete == null || athlete == null) {
                return carried;
            }
            String key = athlete + "|" + taskType();
            if (!perAthlete.take(key)) {
                log.warn("Background task dropped: {} already waiting", perAthlete.most);
                // Un lavoro che non partirà non lascia appeso chi aspetta il suo Future.
                if (task instanceof Future<?> future) {
                    future.cancel(false);
                }
                return new Dropped();
            }
            return new Counted(carried, perAthlete, key);
        }
    }

    /**
     * Il metodo {@code @Async} che ha chiesto il lavoro, letto dalla pila del chiamante: il decoratore gira nel thread
     * di chi chiama, dentro al proxy di Spring, e il proxy porta il nome del metodo ({@code SelfReportNotes$$SpringCGLIB$$0
     * .readAndRemember}). Il lavoro che arriva qui è un {@code FutureTask} senza nome. Senza un proxy nella pila (un
     * {@code execute} chiamato a mano: oggi nessuno) il tipo è {@code direct}, uno per tutti.
     */
    static String taskType() {
        return StackWalker.getInstance().walk(frames -> frames
                .filter(frame -> frame.getClassName().contains("$$SpringCGLIB$$")
                        || frame.getClassName().startsWith("jdk.proxy"))
                .findFirst()
                .map(frame -> {
                    String type = frame.getClassName();
                    int cut = type.indexOf("$$");
                    return (cut < 0 ? "proxy" : type.substring(0, cut)) + "." + frame.getMethodName();
                })
                .orElse("direct"));
    }
}
