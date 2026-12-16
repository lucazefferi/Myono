package app.myono.service;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Function;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.i18n.SimpleLocaleContext;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

/**
 * A proposal written by the model as a job on the server, which the page polls (05/12, DA-FARE §123: a request that stayed
 * open for the whole design lost a paid proposal when the app went to the background). One job per athlete: asking again
 * while it runs finds the same job and pays nothing. A finished proposal waits at most {@link #KEPT} to be taken.
 *
 * <p>Shared by the gym cards ({@link GymProposals}) and, since 12/12, the run and trail cards ({@link RunProposals}): one
 * place for the language snapshot, the full queue and the expiry.
 *
 * @param <B> what the page asked, handed back with the proposal
 * @param <D> the proposal, or its failure
 */
public abstract class ProposalJobs<B, D> {

    private static final Logger log = LoggerFactory.getLogger(ProposalJobs.class);

    /** How long a proposal nobody takes is kept: longer than the model's wait. */
    static final Duration KEPT = Duration.ofMinutes(15);

    /** Athletes with a proposal running or waiting, at most: the cap every cache here has. */
    static final int MOST_ATHLETES = 2_000;

    /** A proposal: the brief, and the answer once there. A class and not a record, so the future stays inside. */
    public static final class Job<B, D> {

        private final B brief;
        private final CompletableFuture<D> answer;
        private final GymProgress progress;
        private final Function<String, D> problem;

        Job(B brief, CompletableFuture<D> answer, GymProgress progress, Function<String, D> problem) {
            this.brief = brief;
            this.answer = answer;
            this.progress = progress;
            this.problem = problem;
        }

        /** Where the work is, for the waiting screen's bar ({@link GymProgress}). */
        public GymProgress.Shown progress() {
            return progress.shown();
        }

        /** What the page asked, to put back with the proposal. */
        public B brief() {
            return brief;
        }

        public boolean done() {
            return answer.isDone();
        }

        /** The answer of a finished job; a job that fell over is an answer with its sentence. */
        public D draft() {
            return answer.getNow(problem.apply("plan.write.error.providerDown"));
        }
    }

    private final Executor executor;
    private final Function<String, D> problem;
    private final String what;
    private final Cache<UUID, Job<B, D>> jobs = Caffeine.newBuilder()
            .maximumSize(MOST_ATHLETES)
            .expireAfterWrite(KEPT)
            .build();

    /**
     * @param problem a failed proposal with its message key
     * @param what    the kind of proposal, for the log
     */
    protected ProposalJobs(Executor executor, Function<String, D> problem, String what) {
        this.executor = executor;
        this.problem = problem;
        this.what = what;
    }

    /**
     * Starts the athlete's proposal, or leaves the one already running: a second tap does not pay a second proposal. A
     * finished proposal not yet taken is replaced.
     */
    protected Job<B, D> start(UUID userId, B brief, Supplier<D> design, Supplier<GymProgress> newProgress) {
        return jobs.asMap().compute(userId, (id, running) -> {
            if (running != null && !running.done()) {
                return running;
            }
            GymProgress progress = newProgress.get();
            // The page's language travels with the job, snapshotted HERE: the request's own context reads the request when
            // asked, and the job asked after the request was over - «The request object has been recycled» (05/12).
            LocaleContext language = new SimpleLocaleContext(LocaleContextHolder.getLocale());
            Supplier<D> inTheLanguage = () -> {
                LocaleContextHolder.setLocaleContext(language);
                try {
                    return GymProgress.during(progress, design);
                } finally {
                    LocaleContextHolder.resetLocaleContext();
                }
            };
            CompletableFuture<D> answer;
            try {
                answer = CompletableFuture.supplyAsync(inTheLanguage, executor).exceptionally(failed -> {
                    log.warn("A {} proposal failed for user {}: {}", what, id, failed.toString());
                    return problem.apply("plan.write.error.providerDown");
                });
            } catch (RejectedExecutionException full) {
                log.warn("A {} proposal was refused for user {}: the queue is full", what, id);
                answer = CompletableFuture.completedFuture(problem.apply("plan.write.error.busy"));
            }
            return new Job<>(brief, answer, progress, problem);
        });
    }

    /** The athlete's proposal, running or finished; a finished one is handed over and removed, so it is taken once. */
    public Optional<Job<B, D>> take(UUID userId) {
        Job<B, D> job = jobs.getIfPresent(userId);
        if (job != null && job.done()) {
            jobs.asMap().remove(userId, job);
        }
        return Optional.ofNullable(job);
    }

    /** Where the athlete's proposal is, without taking it: a reopened page shows the bar where it was. */
    public Optional<GymProgress.Shown> progressOf(UUID userId) {
        return Optional.ofNullable(jobs.getIfPresent(userId)).map(Job::progress);
    }

    /** The athlete's proposal, running or finished, without taking it. */
    public Optional<Job<B, D>> peek(UUID userId) {
        return Optional.ofNullable(jobs.getIfPresent(userId));
    }

    /** Whether the athlete has a proposal running or waiting: a reopened page waits for it. */
    public boolean has(UUID userId) {
        return jobs.getIfPresent(userId) != null;
    }
}
