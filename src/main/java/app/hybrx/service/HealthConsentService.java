package app.hybrx.service;

import app.hybrx.repository.HealthConsentRepository;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The consent the one button on the card asks for, which covers both readings at once.
 *
 * <p>Its own class because it belongs to neither of the two services that read: steps and workouts
 * each record and withdraw their own scope, but *agreeing* is a single act by the athlete — one
 * dialogue naming both readings, answered once. Hanging it off whichever service happened to be
 * nearby is how a rule ends up in two places, and there is a note in {@code CLAUDE.md} about that.
 *
 * <p>The pilot flag is read here, not by the callers: two pages draw this state and a switch
 * consulted in two places is a switch that ends up meaning two things. With the pilot off the
 * answer is {@code NONE}, which is also what a page with nothing to offer looks like.
 */
@Service
public class HealthConsentService {

    private final HealthConsentRepository consents;
    private final boolean enabled;

    public HealthConsentService(HealthConsentRepository consents,
            @Value("${app.health.enabled:false}") boolean enabled) {
        this.consents = consents;
        this.enabled = enabled;
    }

    /**
     * What the athlete has agreed to, and when each reading last landed.
     *
     * <p>One query, drawn by the card and by the home: the card to decide whether the next tap
     * needs the dialogue, the home to decide whether opening the app may read again yet.
     */
    @Transactional(readOnly = true)
    public HealthConsentRepository.State state(UUID userId) {
        return enabled ? consents.state(userId) : HealthConsentRepository.State.NONE;
    }

    /**
     * Se la home deve chiedere di nuovo il consenso: dato a un testo di prima e non a questo, la lettura all'apertura è
     * ferma (20/10, il testo 3 delle calorie). Qui e non nel controller, che non legge le classi dei repository.
     */
    public static boolean asksAgain(HealthConsentRepository.State state) {
        return state != null && state.asksAgain();
    }

    /**
     * Whether the phone may be read now: every reading agreed to, to the text of today. Asked by the
     * start of a read ({@code POST /api/health/context}), which a page drawn before a withdrawal on
     * another device can still call (taglio 9, D6).
     */
    @Transactional(readOnly = true)
    public boolean mayRead(UUID userId) {
        return state(userId).complete();
    }

    /**
     * The athlete said yes, to every reading, in the dialogue that names them all.
     *
     * <p>Written at the moment of the answer rather than at the first upload. An agreement that is
     * only recorded when data happens to arrive is an agreement that cannot be produced for the
     * athlete whose phone returned nothing — and the reading happened all the same.
     */
    @Transactional
    public void grantAll(UUID userId, Instant when) {
        consents.grant(userId, HealthConsentRepository.STEPS, when);
        consents.grant(userId, HealthConsentRepository.WORKOUTS, when);
        consents.grant(userId, HealthConsentRepository.SLEEP, when);
    }
}
