package app.koraei.service.strava;

import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;

/**
 * The id of the push subscription Strava is delivering to, once we know it.
 *
 * <p>Everything to receive a workout the moment Strava records it was already built: the public
 * callback, the handshake, the deduplication, the queue, the import. One link was missing, and it
 * was not code — <b>nobody had ever registered the subscription with Strava</b>. Without it Strava
 * calls nothing, and even if it did the callback would refuse every event, because the id it checks
 * against was the configured default of zero.
 *
 * <p>That default was the trap. A subscription can only be created once the application is deployed
 * and answering, so the id does not exist at the time the environment is written — which meant the
 * feature shipped switched off, silently, and looked exactly like a feature that did not work. So
 * the application now registers itself and remembers what it was given, and the environment
 * variable becomes an override for an operator who registered by hand rather than a prerequisite.
 *
 * <p>Held here rather than in {@link StravaProperties} because that is a record bound to
 * configuration: a value discovered at runtime does not belong in the type that means "what the
 * operator set". One small mutable thing, in one place, so nothing else has to know it can change.
 */
@Component
public class StravaSubscription {

    /** Zero means "none registered", which is what the callback refuses everything against. */
    private final AtomicLong id = new AtomicLong();

    public StravaSubscription(StravaProperties properties) {
        // A pinned value wins and is never overwritten: an operator who set it did so on purpose.
        id.set(Math.max(0, properties.subscriptionId()));
    }

    /** The subscription Strava is delivering to, or 0 when there is none. */
    public long id() {
        return id.get();
    }

    /** Whether push notifications can be accepted at all. */
    public boolean registered() {
        return id.get() > 0;
    }

    /**
     * Records the id Strava gave us, or that we found already registered.
     *
     * @return true when this changed anything, so the caller can log it once rather than per boot
     */
    public boolean remember(long subscriptionId) {
        return subscriptionId > 0 && id.getAndSet(subscriptionId) != subscriptionId;
    }
}
