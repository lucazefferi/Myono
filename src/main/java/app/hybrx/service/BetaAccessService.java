package app.hybrx.service;

import app.hybrx.model.BetaAccess;
import app.hybrx.model.HeardAbout;
import app.hybrx.repository.BetaAccessRepository;
import app.hybrx.util.IdGenerator;

import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The door of the closed beta.
 *
 * <p>Two questions and nothing else: may this address open an account, and somebody would like to.
 * Everything about who decides lives outside — for now a line of SQL and a reply written by hand,
 * which for a handful of testers is less machinery than a screen nobody would open twice.
 */
@Service
public class BetaAccessService {

    /**
     * Refusals and requests are security events, so they go where the sign-in failures go.
     *
     * <p>Never with the address in them. An address is personal data and a log is the place it is
     * most easily forgotten: it survives the deletion of the row, it is read by whoever can read
     * logs, and it goes wherever the logs are shipped. The event is what is worth recording; who it
     * was is in the table, where it can be deleted.
     */
    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final BetaAccessRepository requests;
    private final IdGenerator ids;
    private final List<String> seeded;

    public BetaAccessService(BetaAccessRepository requests, IdGenerator ids,
            @Value("${app.beta.allowed:}") String allowed) {

        this.requests = requests;
        this.ids = ids;
        this.seeded = List.of(allowed.split(",")).stream()
                .map(BetaAccess::normalise)
                .filter(email -> !email.isBlank())
                .distinct()
                .toList();
    }

    /**
     * The testers we already know, read from the environment and written in at startup.
     *
     * <p>Not seeded by the migration, and not from the accounts that already exist. An address is
     * personal data: in a migration it is in the repository's history for good, and seeding "whoever
     * already has an account" would quietly re-open the door for every account ever created, which is
     * the opposite of the point.
     *
     * <p>Idempotent, because it runs on every boot: an address already known keeps whatever status it
     * has, so removing somebody is done in the table and cannot be undone by a redeploy. Adding is
     * editing one variable; that is the whole administration surface, and it is enough for a beta.
     */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seedAllowedAddresses() {
        int added = 0;
        for (String email : seeded) {
            if (requests.findByEmail(email).isEmpty()) {
                requests.save(BetaAccess.allowed(ids.newId(), email));
                added++;
            }
        }
        securityLog.info("Closed beta: {} address(es) configured, {} added at startup",
                seeded.size(), added);
    }

    /**
     * Whether this address may open an account.
     *
     * <p>The only question the registration asks, and the answer is no unless a row says otherwise.
     * An address nobody has written down, one still waiting, one turned down and one whose status is
     * a string this application does not recognise all get the same answer — which is what makes
     * "not allowed" the outcome of every path that is not an explicit yes.
     */
    @Transactional(readOnly = true)
    public boolean isAllowed(String email) {
        return requests.findByEmail(BetaAccess.normalise(email))
                .filter(BetaAccess::isAllowed)
                .isPresent();
    }

    /**
     * Records somebody asking to be let in.
     *
     * <p>Always the same outcome from outside, whatever was already known about the address: a new
     * request, a second request from the same person, and an address already refused all end here
     * quietly. That is deliberate — a form that answered differently would be a way to ask the
     * application which addresses it knows, one guess at a time, and the answer to that question is
     * nobody's business (OWASP A01, and the same reasoning that makes a failed sign-in say only that
     * it failed).
     *
     * <p>An address that is already allowed is left exactly as it is: a beta tester who fills in the
     * form by mistake must not demote themselves back to "waiting".
     */
    @Transactional
    public void request(String email, String name, HeardAbout heardAbout, String note) {
        String address = BetaAccess.normalise(email);
        Optional<BetaAccess> known = requests.findByEmail(address);
        if (known.isPresent()) {
            securityLog.info("Closed beta: a repeated access request was received");
            return;
        }
        try {
            requests.save(BetaAccess.requestedBy(ids.newId(), address, blankToNull(name),
                    heardAbout, blankToNull(note)));
            securityLog.info("Closed beta: an access request was received");
        } catch (DataIntegrityViolationException raced) {
            // Two submissions for the same address at once. The unique index is the only thing that
            // can decide, and a violation means the same as "already known".
            securityLog.info("Closed beta: an access request lost a race against another");
        }
    }

    /**
     * Forgets an address entirely.
     *
     * <p>Called when an account is deleted. Without it the address would stay written down after its
     * owner asked for everything about them to be removed — and it would also silently keep the door
     * open for whoever registers with it next.
     */
    @Transactional
    public void forget(String email) {
        requests.deleteByEmail(BetaAccess.normalise(email));
    }

    /** Empty is the same as absent for the optional answers, and null keeps the column honest. */
    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
