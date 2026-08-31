package app.hybrx.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * One address, and what the closed beta has decided about it.
 *
 * <p>The row exists from the moment somebody asks, which is before there is any account to attach it
 * to — so the key is the address and there is no foreign key to {@code users}. That is the one thing
 * this table cannot inherit: deleting an account does not delete this row on its own, and
 * {@code UserService.deleteAccount} removes it explicitly. A row left behind would be an address
 * still written down after its owner asked to be forgotten.
 *
 * <p>The address is stored normalised — trimmed and lowercased — because that is how it is compared,
 * and two spellings of the same address would otherwise be two decisions about the same person.
 */
@Entity
@Table(name = "beta_access")
public class BetaAccess {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "email", nullable = false, updatable = false, length = 255)
    private String email;

    @Column(name = "status", nullable = false, length = 16)
    private String status = BetaAccessStatus.REQUESTED.name();

    @Column(name = "name", length = 120)
    private String name;

    @Column(name = "heard_about", nullable = false, length = 24)
    private String heardAbout = HeardAbout.UNSPECIFIED.name();

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt = Instant.now();

    @Column(name = "decided_at")
    private Instant decidedAt;

    protected BetaAccess() {
        // JPA
    }

    private BetaAccess(UUID id, String email, BetaAccessStatus status) {
        this.id = id;
        this.email = normalise(email);
        this.status = status.name();
        this.decidedAt = status == BetaAccessStatus.REQUESTED ? null : Instant.now();
    }

    /** Somebody asking to be let in. */
    public static BetaAccess requestedBy(UUID id, String email, String name,
            HeardAbout heardAbout, String note) {

        BetaAccess asking = new BetaAccess(id, email, BetaAccessStatus.REQUESTED);
        asking.name = name;
        asking.heardAbout = heardAbout.name();
        asking.note = note;
        return asking;
    }

    /** Somebody let in without asking: the beta testers we already know. */
    public static BetaAccess allowed(UUID id, String email) {
        return new BetaAccess(id, email, BetaAccessStatus.ALLOWED);
    }

    /**
     * Trimmed and lowercased, exactly as {@code users.email} is.
     *
     * <p>The whole gate rests on these two strings meeting. A capital letter in one of them and the
     * beta tester is told to ask for access to a door that is already open for them.
     */
    public static String normalise(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    /**
     * The decision as an enum, or empty when the stored string is not one.
     *
     * <p>Empty means "not allowed" to every caller. The safe direction: a column edited by hand into
     * something unexpected must not open the door.
     */
    public java.util.Optional<BetaAccessStatus> getStatus() {
        return BetaAccessStatus.fromId(status);
    }

    public boolean isAllowed() {
        return getStatus().filter(BetaAccessStatus.ALLOWED::equals).isPresent();
    }

    public void allow() {
        this.status = BetaAccessStatus.ALLOWED.name();
        this.decidedAt = Instant.now();
    }

    public String getName() {
        return name;
    }

    public HeardAbout getHeardAbout() {
        return HeardAbout.fromIdOrUnspecified(heardAbout);
    }

    public String getNote() {
        return note;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }
}
