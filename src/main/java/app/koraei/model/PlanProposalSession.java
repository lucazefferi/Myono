package app.koraei.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * One session inside a proposed week.
 *
 * <p>The same shape as a {@link PlannedSession} on purpose: accepting a proposal is a copy, and two
 * shapes that had to be mapped between would be two places for a field to be lost in translation.
 *
 * <p>No status and no fulfilment. Nothing here has happened or can happen — it is a suggestion, and
 * a suggestion that could be marked "done" would be a plan the athlete never made.
 */
@Entity
@Table(name = "plan_proposal_sessions")
public class PlanProposalSession {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    /**
     * Where it sits in the proposal.
     *
     * <p>Explicit rather than relying on insertion order, for the same reason a schedule's days
     * carry one: a list whose order depends on the database is a list that reshuffles itself between
     * two reads of the same page.
     */
    @Column(name = "position", nullable = false)
    private short position;

    @Enumerated(EnumType.STRING)
    @Column(name = "sport_type", nullable = false, length = 30)
    private SportType sport;

    @Column(name = "planned_on", nullable = false)
    private LocalDate plannedOn;

    /** Null unless the coach had a reason to name an hour, which it usually has not. */
    @Column(name = "planned_at")
    private LocalTime plannedAt;

    @Column(name = "distance_km", precision = 5, scale = 1)
    private BigDecimal distanceKm;

    @Column(name = "duration_min")
    private Short durationMin;

    /** What the session is for, in the athlete's language — "facile, per recuperare dal lungo". */
    @Column(name = "note", length = 300)
    private String note;

    protected PlanProposalSession() {
        // JPA.
    }

    public PlanProposalSession(SportType sport, LocalDate plannedOn, LocalTime plannedAt,
            BigDecimal distanceKm, Short durationMin, String note) {
        this.id = UUID.randomUUID();
        this.sport = sport;
        this.plannedOn = plannedOn;
        this.plannedAt = plannedAt;
        this.distanceKm = distanceKm;
        this.durationMin = durationMin;
        this.note = note;
    }

    void placeAt(short position) {
        this.position = position;
    }

    /**
     * Moves the session to another day, before it is anybody's plan.
     *
     * <p>Only the day. What the session is stays what the coach proposed — the athlete is
     * rearranging a week, not rewriting it, and a drag that also changed the distance would be a
     * gesture with a hidden second effect. Anything else they want different they can change after
     * accepting, on the session that is then theirs.
     */
    void moveTo(LocalDate day) {
        this.plannedOn = day;
    }

    public UUID getId() {
        return id;
    }

    public SportType getSport() {
        return sport;
    }

    public LocalDate getPlannedOn() {
        return plannedOn;
    }

    public LocalTime getPlannedAt() {
        return plannedAt;
    }

    public BigDecimal getDistanceKm() {
        return distanceKm;
    }

    public Short getDurationMin() {
        return durationMin;
    }

    public String getNote() {
        return note;
    }
}
