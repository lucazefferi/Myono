package app.koraei.service.strava;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;

import app.koraei.repository.StravaSubscriptionRepository;

/**
 * The id of the push subscription Strava is delivering to.
 *
 * <p>Everything needed to receive a workout the moment Strava records it was built long before this
 * class: the public callback, the handshake, the deduplication, the queue, the import. The link
 * that was missing was that nobody had ever registered the subscription, and the id it produces
 * cannot be configured in advance — a subscription is created against a deployment that is already
 * answering, so the value does not exist at the time the environment is written.
 *
 * <p><b>Now it is stored where a discovered value belongs: in the database.</b> It used to live only
 * in an {@link AtomicLong}, which is fine while the process is up and worth nothing the moment it is
 * not. Every deploy started at zero and had to ask Strava again before a single event could be
 * accepted, and if Strava happened to be unreachable during that one request the id stayed at zero
 * for the whole life of the process — the callback then refused every workout, silently, until
 * somebody restarted. The environment variable was the workaround for that, and a poor one: filled
 * in by hand after the first registration, and stale without a sound the day the public address
 * changes, because a new address means a new subscription and a new id.
 *
 * <p><b>How often it changes.</b> The reconciliation runs <em>once per boot</em>, from
 * {@link StravaWebhookRegistrar} — there is no polling and no schedule. What that reconciliation
 * does is ask Strava what is registered and agree with it, so the <em>stored value</em> only moves
 * when Strava's answer actually differs: the first registration, or a public address that has
 * changed and forced a new subscription. On every ordinary restart it is read back from the row,
 * confirmed, and left alone.
 *
 * <p>Three layers, in order of trust, and each covers the one below:
 *
 * <ol>
 *   <li>What Strava says right now, which is the truth and wins whenever we can reach it.
 *   <li>The stored row, which is what Strava said last time. It carries the value across restarts
 *       and is what keeps push notifications working through an outage at exactly the wrong moment.
 *   <li>{@code STRAVA_SUBSCRIPTION_ID}, now genuinely optional: an override for an operator who
 *       registered by hand and wants the value honoured without waiting for a boot to discover it.
 * </ol>
 *
 * <p>Read lazily rather than in the constructor, because this bean can be built before Flyway has
 * created the table and a query at construction time would then fail the whole context. First use
 * is late enough for the schema to exist and early enough to beat the first webhook.
 */
@Component
public class StravaSubscription {

    /** Zero means "none registered", which is what the callback refuses everything against. */
    private final AtomicLong id = new AtomicLong();

    /** Whether the stored row has been consulted. Once is enough; nothing changes it underneath us. */
    private final AtomicBoolean loaded = new AtomicBoolean();

    private final StravaSubscriptionRepository stored;

    public StravaSubscription(StravaProperties properties, StravaSubscriptionRepository stored) {
        this.stored = stored;
        // A configured value seeds the holder without a database read, so an operator who set it by
        // hand gets it honoured from the first request. Strava's own answer still overrides it at
        // boot, which is right: what is actually registered beats what somebody typed.
        id.set(Math.max(0, properties.subscriptionId()));
        loaded.set(id.get() > 0);
    }

    /** The subscription Strava is delivering to, or 0 when there is none. */
    public long id() {
        loadOnce();
        return id.get();
    }

    /** Whether push notifications can be accepted at all. */
    public boolean registered() {
        return id() > 0;
    }

    /**
     * Records the id Strava gave us, or that we found already registered, and stores it.
     *
     * <p>The write happens only when the value is new, so an ordinary restart that confirms what was
     * already on file does not touch the row.
     *
     * @param callbackUrl the address it was registered for, kept alongside so an operator can see
     *                    which deployment the row belongs to
     * @return true when this changed anything, so the caller can log it once rather than per boot
     */
    public boolean remember(long subscriptionId, String callbackUrl) {
        if (subscriptionId <= 0) {
            return false;
        }
        // Read the row before comparing, or "changed" means "differs from what this process happens
        // to have in memory" - which on a fresh boot is always zero. The registrar calls this before
        // anything else has asked for the id, so without this every restart rewrote the same value
        // and moved updated_at, the one column that is supposed to say when something last really
        // changed. A test caught it.
        loadOnce();
        boolean changed = id.getAndSet(subscriptionId) != subscriptionId;
        if (changed) {
            stored.save(subscriptionId, callbackUrl);
        }
        return changed;
    }

    /** The stored row, consulted at most once, and never allowed to break a request. */
    private void loadOnce() {
        if (loaded.compareAndSet(false, true)) {
            stored.find().ifPresent(id::set);
        }
    }
}
