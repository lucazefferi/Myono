package app.koraei.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A week of training the coach suggests, before the athlete has agreed to any of it.
 *
 * <p>Deliberately not a set of {@link PlannedSession} rows with a flag on them. That table has one
 * property this whole feature rests on: a row in it is something the athlete <em>themselves</em>
 * said they would do. It is what allows the coach to name a day, and what makes "you planned three
 * and did none" an honest sentence. Machine-written rows hidden behind a status would mean every
 * read in the application had to remember to exclude them, and the first one that forgot would have
 * the coach discussing a session nobody agreed to as a commitment.
 *
 * <p>One per athlete at a time. Generating a second replaces the first: two competing weeks on
 * screen is a decision nobody asked to make.
 *
 * <p>Accepting copies the sessions the athlete kept into their plan and deletes this. The proposal
 * is not the plan; it becomes one, and afterwards there is nothing left here to go stale.
 */
@Entity
@Table(name = "plan_proposals")
public class PlanProposal {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    /** Tenant key, checked at the root and inherited by every session below it (spec §7.6). */
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    /**
     * Why this week looks the way it does, in one short paragraph.
     *
     * <p>Shown above the sessions rather than hidden: a list of sessions with no reasoning is
     * something to obey, and the athlete is being asked to agree to it. It is also the part they can
     * disagree with — "because you are three weeks from the race" is checkable in a way that a
     * Tuesday is not.
     */
    @Column(name = "rationale", length = 1000)
    private String rationale;

    /**
     * When it was proposed. Written and never read back by the application: there is no accessor
     * because nothing shows it — a proposal is answered or replaced within the same sitting, and its
     * age is not a fact anybody needs. It is here so a row can be dated when somebody is looking at
     * the table itself, which is worth one column.
     */
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    /**
     * The sessions, in the order they were proposed.
     *
     * <p>One aggregate with the tenant checked once at the root, exactly like a gym schedule and its
     * exercises: load the proposal by {@code (id, userId)} and everything reached from it is
     * necessarily the caller's. Eager because a proposal is never useful without its sessions and is
     * always rendered whole — lazy here would only produce a rendering error with
     * {@code open-in-view} off.
     */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "proposal_id", nullable = false)
    @OrderBy("position asc")
    private List<PlanProposalSession> sessions = new ArrayList<>();

    protected PlanProposal() {
        // JPA.
    }

    public PlanProposal(UUID userId, String rationale) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.rationale = rationale;
    }

    /** Adds a session at the end, numbering it so the order survives a round trip. */
    public void add(PlanProposalSession session) {
        session.placeAt((short) sessions.size());
        sessions.add(session);
    }

    /**
     * Moves one of this proposal's sessions to another day.
     *
     * <p>Reached through the proposal rather than by session id, and that is the whole security
     * story: the proposal was loaded by the athlete, so a session found inside it is necessarily
     * theirs. An id from somebody else's proposal is simply not in this list, and returns false.
     *
     * @return true when a session with that id was here and moved
     */
    public boolean moveSession(UUID sessionId, LocalDate day) {
        for (PlanProposalSession session : sessions) {
            if (session.getId().equals(sessionId)) {
                session.moveTo(day);
                return true;
            }
        }
        return false;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getRationale() {
        return rationale;
    }

    public List<PlanProposalSession> getSessions() {
        return List.copyOf(sessions);
    }
}
