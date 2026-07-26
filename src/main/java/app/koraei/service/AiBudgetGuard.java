package app.koraei.service;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Semaphore;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import app.koraei.model.ChatMessage;
import app.koraei.repository.ChatMessageRepository;
import app.koraei.util.RateLimiter;

/**
 * Keeps AI spending predictable (spec §9.9).
 *
 * <p>The expected cost of this feature is a few euros a month. These limits do not exist for the
 * average case — they exist for the two situations that actually empty a budget: someone abusing
 * the chat, and a bug that loops. Four independent limits, so no single mistake removes them all:
 *
 * <ol>
 *   <li><b>10 messages a minute per athlete</b> — stops a script hammering the endpoint.
 *   <li><b>100 messages a day per athlete</b> — counted from the database, so a restart does not
 *       hand anyone a fresh allowance.
 *   <li><b>20 concurrent calls across the process</b> — bounds what the provider can bill at any
 *       one instant, and stops a traffic spike turning into a queue of paid requests.
 *   <li><b>A daily cap for the whole platform</b>, handled by the caller reading token totals.
 * </ol>
 *
 * <p>Refusing a request is always preferable to an unbounded bill: the athlete sees a polite
 * message and can try again shortly.
 */
@Service
public class AiBudgetGuard {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final ChatMessageRepository messages;
    private final RateLimiter rateLimiter;
    private final long messagesPerMinute;
    private final long messagesPerDay;
    private final Semaphore concurrentCalls;

    public AiBudgetGuard(
            ChatMessageRepository messages,
            RateLimiter rateLimiter,
            @Value("${app.ratelimit.chat-per-minute:10}") long messagesPerMinute,
            @Value("${app.ai.daily-user-message-cap:100}") long messagesPerDay,
            @Value("${app.ai.max-concurrent-calls:20}") int maxConcurrentCalls) {
        this.messages = messages;
        this.rateLimiter = rateLimiter;
        this.messagesPerMinute = messagesPerMinute;
        this.messagesPerDay = messagesPerDay;
        this.concurrentCalls = new Semaphore(maxConcurrentCalls);
    }

    /** Why a request was refused, so the caller can show the right message. */
    public enum Refusal {
        /** Too many messages in the last minute. */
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
        if (!rateLimiter.tryConsume("chat:minute:" + userId, messagesPerMinute, Duration.ofMinutes(1))) {
            securityLog.info("Chat rate limit hit userId={}", userId);
            return Refusal.TOO_FAST;
        }
        long today = messages.countUserMessagesSince(
                userId, ChatMessage.Role.USER, Instant.now().minus(Duration.ofDays(1)));
        if (today >= messagesPerDay) {
            securityLog.info("Chat daily cap reached userId={} count={}", userId, today);
            return Refusal.DAILY_CAP_REACHED;
        }
        return null;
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
