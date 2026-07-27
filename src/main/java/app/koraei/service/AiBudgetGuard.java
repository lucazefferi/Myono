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
 *   <li><b>100 calls a day per athlete</b> — counted from {@link AiCallRepository}, so a restart
 *       does not hand anyone a fresh allowance.
 *   <li><b>20 concurrent calls across the process</b> — bounds what the provider can bill at any
 *       one instant, and stops a traffic spike turning into a queue of paid requests.
 *   <li><b>A daily cap for the whole platform</b>, handled by the caller reading token totals.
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
    private final long callsPerMinute;
    private final long callsPerDay;
    private final Semaphore concurrentCalls;

    public AiBudgetGuard(
            AiCallRepository calls,
            RateLimiter rateLimiter,
            IdGenerator ids,
            @Value("${app.ratelimit.ai-per-minute:10}") long callsPerMinute,
            @Value("${app.ai.daily-user-call-cap:100}") long callsPerDay,
            @Value("${app.ai.max-concurrent-calls:20}") int maxConcurrentCalls) {
        this.calls = calls;
        this.rateLimiter = rateLimiter;
        this.ids = ids;
        this.callsPerMinute = callsPerMinute;
        this.callsPerDay = callsPerDay;
        this.concurrentCalls = new Semaphore(maxConcurrentCalls);
    }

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
            return Refusal.TOO_FAST;
        }
        long today = calls.countByUserIdAndCreatedAtAfter(userId, Instant.now().minus(Duration.ofDays(1)));
        if (today >= callsPerDay) {
            securityLog.info("AI daily cap reached userId={} count={}", userId, today);
            return Refusal.DAILY_CAP_REACHED;
        }
        return null;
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
        return concurrentCalls.tryAcquire();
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
