package app.koraei.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * An athlete's gym routine: the plan, its days, and the exercises in each.
 *
 * <p>Modelled as one aggregate rather than three independent tables with three repositories. Days
 * and exercises have no meaning apart from the plan they belong to, and treating them as one thing
 * has a security consequence worth more than the tidiness: <b>the tenant is checked once, at the
 * root</b>. Load the plan by {@code (id, userId)} and every day and exercise reached from it is
 * necessarily the caller's. Separate repositories would have meant a {@code findById} per level,
 * each one an opportunity to forget the check and hand back somebody else's routine.
 *
 * <p>Not an {@code Activity}: that table is for sessions that happened and were measured. A routine
 * is what the athlete intends to do — no date, no heart rate, no place in the training load.
 */
@Entity
@Table(name = "training_plans")
public class TrainingPlan {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    /** Tenant key, checked once here and inherited by everything below (spec §7.6). */
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    /**
     * Cascade and orphan removal, so deleting a day takes its exercises with it without a second
     * statement anyone could forget. Eager because a plan is never useful without its days and is
     * always rendered whole — a lazy list here would only produce a lazy-loading error the moment
     * the template touched it, {@code open-in-view} being off.
     */
    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true,
            fetch = FetchType.EAGER)
    @OrderBy("position ASC")
    private List<TrainingPlanDay> days = new ArrayList<>();

    protected TrainingPlan() {
        // for JPA
    }

    public TrainingPlan(UUID id, UUID userId, String name) {
        this.id = id;
        this.userId = userId;
        this.name = name;
    }

    /** Appends a day at the end, numbering it so the order never depends on the database. */
    public TrainingPlanDay addDay(UUID id, String name) {
        TrainingPlanDay day = new TrainingPlanDay(id, this, nextPosition(), name);
        days.add(day);
        touch();
        return day;
    }

    /**
     * Removes a day of this plan.
     *
     * <p>Takes the id rather than the object because that is what arrives from a form, and matching
     * it against this plan's own list is the ownership check: a day id belonging to someone else is
     * simply not found here.
     *
     * @return whether anything was removed
     */
    public boolean removeDay(UUID dayId) {
        boolean removed = days.removeIf(day -> day.getId().equals(dayId));
        if (removed) {
            touch();
        }
        return removed;
    }

    /** The day with this id, or empty when it is not part of this plan — which is the tenant check. */
    public java.util.Optional<TrainingPlanDay> day(UUID dayId) {
        return days.stream().filter(day -> day.getId().equals(dayId)).findFirst();
    }

    public void rename(String name) {
        this.name = name;
        touch();
    }

    /** Records that something below changed, so the aggregate has one honest modification time. */
    public void touch() {
        this.updatedAt = Instant.now();
    }

    private short nextPosition() {
        // Parenthesised: the cast binds tighter than the addition, so without them the result is
        // an int again and the compiler rejects it.
        return (short) (days.stream()
                .mapToInt(TrainingPlanDay::getPosition)
                .max().orElse(0) + 1);
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public List<TrainingPlanDay> getDays() {
        return days;
    }
}
