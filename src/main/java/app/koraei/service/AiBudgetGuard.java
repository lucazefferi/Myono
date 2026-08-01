package app.koraei.service;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Semaphore;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import app.koraei.model.AiCall;
import app.koraei.repository.AiCallRepository;
import app.koraei.util.IdGenerator;
import app.koraei.util.RateLimiter;

/**
 * Keeps AI spending predictable (spec §9.9), across every feature that calls the model.
 *
 * <p>The expected cost of this application is a few euros a month. These limits do not exist for
 * the average case — they exist for the two situations that actually empty a budget: someone
 * abusing a feature, and a bug that loops. Four independent limits, so no single mistake removes
 * them all:
 *
 * <ol>
 *   <li><b>10 calls a minute per athlete</b> — stops a script hammering an endpoint.
 *   <li><b>25 interactions a day per athlete</b> — counted from {@link AiCallRepository}, so a
 *       restart does not hand anyone a fresh allowance. One interaction is one completion, whatever
 *       it produced: a question, a note, a meal read from a photograph, a schedule read from ten of
 *       them. The photo cases count once and not once per image, because every picture in an upload
 *       travels in the same request — which is both what the athlete means by "an upload" and what
 *       the provider bills.
 *   <li><b>20 concurrent calls across the process</b> — bounds what the provider can bill at any
 *       one instant, and stops a traffic spike turning into a queue of paid requests.
 *   <li><b>A daily cap for the whole platform</b> — the same ledger, counted across every athlete.
 *       This one bounds the deployment rather than the person: the per-athlete cap does nothing
 *       about a hundred accounts, or about a bug that walks a list of athletes calling the model for
 *       each, which is the shape of every nightly job here. It used to say "handled by the caller
 *       reading token totals", and no caller did.
 * </ol>
 *
 * <p>The chat used to be the only caller, so the daily cap was counted from stored chat messages —
 * which meant a second feature calling the model without writing one, the gym coach's deviation
 * feedback and session summary, spent budget that count never saw. It is now counted from
 * {@link AiCall}, one shared ledger every caller writes to via {@link #recordCall}, so the limit
 * protects the athlete's total spend rather than one feature's.
 *
 * <p>Refusing a request is always preferable to an unbounded bill: the athlete sees a polite
 * message and can try again shortly.
 */
@Service
public class AiBudgetGuard {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final AiCallRepository calls;
    private final RateLimiter rateLimiter;
    private final IdGenerator ids;
    private final AiMetrics metrics;
    private final long callsPerMinute;
    private final long callsPerDay;
    private final long platformCallsPerDay;
    private final Semaphore concurrentCalls;

    public AiBudgetGuard(
            AiCallRepository calls,
            RateLimiter rateLimiter,
            IdGenerator ids,
            AiMetrics metrics,
            @Value("${app.ratelimit.ai-per-minute:10}") long callsPerMinute,
            @Value("${app.ai.daily-user-call-cap:25}") long callsPerDay,
            @Value("${app.ai.daily-platform-call-cap:2000}") long platformCallsPerDay,
            @Value("${app.ai.max-concurrent-calls:20}") int maxConcurrentCalls) {
        this.calls = calls;
        this.rateLimiter = rateLimiter;
        this.ids = ids;
        this.metrics = metrics;
        this.callsPerMinute = callsPerMinute;
        this.callsPerDay = callsPerDay;
        this.platformCallsPerDay = platformCallsPerDay;
        this.concurrentCalls = new Semaphore(maxConcurrentCalls);
    }

    /**
     * Prefix marking a call that is billed but does not consume the athlete's daily allowance.
     *
     * <p>Only embeddings. One costs about a five-hundredth of a completion and is part of a single
     * interaction rather than an interaction of its own — an athlete asking one question makes one
     * completion and one embedding to recall their notes. Counting the embedding against the cap
     * would halve the questions they can ask in order to control 0.2% of the bill.
     *
     * <p>They are still written to the ledger. "Not capped" is not "not measured": the total in
     * {@link AiCallRepository#countByUserIdAndCreatedAtAfter} is the real spend, and the day
     * embeddings stop being negligible, the number is already there to see it.
     *
     * <p>Uncapped in both directions, which is the part that is easy to get wrong. An embedding is
     * neither counted against the cap nor refused by it: every one of them happens inside a
     * completion that has already passed the gate, so refusing one would mean paying for that
     * completion and then throwing away the notes it needed — the ledger poorer and the answer
     * worse. Nothing unbounded follows, because a completion is what the cap counts and every
     * embedding hangs off one.
     */
    public static final String UNCAPPED_PREFIX = "embed:";

    /** Why a request was refused, so the caller can show the right message. */
    public enum Refusal {
        /** Too many calls in the last minute. */
        TOO_FAST,
        /** Daily allowance used up. */
        DAILY_CAP_REACHED,
        /** The process is already handling as many model calls as it will. */
        SYSTEM_BUSY
    }

    /**
     * Checks the per-athlete limits before any work is done.
     *
     * @return the reason to refuse, or null when the request may proceed
     */
    public Refusal checkAllowance(UUID userId) {
        if (!rateLimiter.tryConsume("ai:minute:" + userId, callsPerMinute, Duration.ofMinutes(1))) {
            securityLog.info("AI rate limit hit userId={}", userId);
            metrics.recordRefusal("too_fast");
            return Refusal.TOO_FAST;
        }
        return dailyCap(userId);
    }

    /**
     * The daily cap alone, without spending a token of the per-minute limit.
     *
     * <p>For calls the athlete did not initiate one at a time: a nightly insight, a compaction at
     * 03:30, an embedding that belongs to a request already counted. A per-minute limit is a
     * defence against someone hammering an endpoint, and a batch job walking a list of athletes is
     * not that — subjecting it to the same limit would make it refuse work for no reason. The daily
     * cap still applies, which is the limit that actually bounds the bill.
     *
     * <p>Private: batch callers reach it through {@link #reserve}, which checks and records in one
     * step, and interactive ones through {@link #checkAllowance}. Nothing outside this class called
     * it, and leaving it public advertised a way to consult the cap without ever recording the call
     * that followed — the exact shape of the hole this class was written to close.
     */
    private Refusal dailyCap(UUID userId) {
        Instant since = Instant.now().minus(Duration.ofDays(1));
        long today = calls.countCappedFor(userId, since, UNCAPPED_PREFIX + "%");
        if (today >= callsPerDay) {
            securityLog.info("AI daily cap reached userId={} count={}", userId, today);
            metrics.recordRefusal("daily_cap");
            return Refusal.DAILY_CAP_REACHED;
        }

        // The platform ceiling, which the list at the top of this class has always claimed and
        // nothing implemented. The per-athlete cap bounds one person; it does nothing about a
        // hundred people, or about a bug that walks a list of athletes calling the model for each -
        // and the nightly jobs are exactly that shape. This is the number that cannot be exceeded
        // however many accounts exist.
        //
        // The athlete sees the same message as their own cap, deliberately. "The platform is out of
        // budget" tells them something they cannot act on and that is nobody's business but the
        // operator's; the experience is identical either way, no AI until it resets. The log line
        // and the metric tag are distinct, so whoever runs this can tell the two apart in the one
        // place where the difference matters.
        if (platformCallsPerDay > 0) {
            long platformToday = calls.countCappedAcrossAllUsers(since, UNCAPPED_PREFIX + "%");
            if (platformToday >= platformCallsPerDay) {
                securityLog.warn("AI platform daily cap reached: {} calls in 24h, limit {}",
                        platformToday, platformCallsPerDay);
                metrics.recordRefusal("platform_cap");
                return Refusal.DAILY_CAP_REACHED;
            }
        }
        return null;
    }

    /**
     * Checks the daily cap and, when there is room, records the call in one step.
     *
     * <p>For the callers that make exactly one model call and have nothing to do between deciding
     * and doing. Three of them used to make that call without touching this class at all — the
     * nightly insight, the nightly compaction, and every embedding — so an athlete's real daily
     * total could exceed the cap that was supposed to bound it, silently, because nothing was
     * counting.
     *
     * @return the reason to refuse, or null when the call may proceed and has been recorded
     */
    public Refusal reserve(UUID userId, String feature) {
        Refusal refusal = dailyCap(userId);
        if (refusal == null) {
            recordCall(userId, feature);
        }
        return refusal;
    }

    /**
     * Records that a call is being made, against the shared daily ledger.
     *
     * <p>Written once the call is attempted (a slot has been acquired), not only once it succeeds:
     * a provider that fails on every attempt is still spending the athlete's allowance of attempts,
     * and a bug that retries in a loop is exactly the case this cap exists to catch.
     *
     * @param feature a short tag identifying the caller, for the metric breakdown — "chat",
     *                "gym-feedback", "gym-summary"
     */
    public void recordCall(UUID userId, String feature) {
        calls.save(new AiCall(ids.newId(), userId, feature));
    }

    /**
     * Reserves one of the process-wide call slots.
     *
     * <p>Does not wait: if every slot is taken the request is refused immediately. Queueing would
     * hold a thread and a database connection while the athlete stares at a spinner, and would
     * still end in a timeout.
     *
     * @return true when a slot was taken and must later be released
     */
    public boolean tryAcquireCallSlot() {
        boolean acquired = concurrentCalls.tryAcquire();
        if (!acquired) {
            // Counted here rather than at each caller: this is the one place the answer is "no",
            // and every SYSTEM_BUSY refusal in the application starts with it.
            metrics.recordRefusal("system_busy");
        }
        return acquired;
    }

    /** Releases a slot taken by {@link #tryAcquireCallSlot}. Always call this in a finally block. */
    public void releaseCallSlot() {
        concurrentCalls.release();
    }

    /** Slots currently free, exposed for metrics and tests. */
    public int availableCallSlots() {
        return concurrentCalls.availablePermits();
    }
}
