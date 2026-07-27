package app.koraei.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One exercise of a schedule — "Panca piana" — and the sets it is made of. */
@Entity
@Table(name = "training_plan_exercises")
public class TrainingPlanExercise {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false, updatable = false)
    private TrainingPlan plan;

    @Column(name = "position", nullable = false)
    private short position;

    /** Free text. No catalogue to pick from: an athlete's own wording is the wording they read. */
    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "notes", length = 300)
    private String notes;

    @OneToMany(mappedBy = "exercise", cascade = CascadeType.ALL, orphanRemoval = true,
            fetch = FetchType.EAGER)
    @OrderBy("position ASC")
    private List<TrainingPlanSet> sets = new ArrayList<>();

    protected TrainingPlanExercise() {
        // for JPA
    }

    TrainingPlanExercise(UUID id, TrainingPlan plan, short position, String name, String notes) {
        this.id = id;
        this.plan = plan;
        this.position = position;
        this.name = name;
        this.notes = notes;
    }

    /** Appends a set. Every field is optional: a plan half written down is still a plan. */
    public TrainingPlanSet addSet(UUID id, String reps, BigDecimal weightKg, Short restSeconds) {
        TrainingPlanSet set = new TrainingPlanSet(id, this, nextPosition(), reps, weightKg, restSeconds);
        sets.add(set);
        plan.touch();
        return set;
    }

    /**
     * Removes a set of this exercise.
     *
     * <p>Matching the id against this exercise's own list is the ownership check: an id from
     * somebody else's schedule is not in here, so nothing happens.
     */
    public boolean removeSet(UUID setId) {
        boolean removed = sets.removeIf(set -> set.getId().equals(setId));
        if (removed) {
            plan.touch();
        }
        return removed;
    }

    /** Ticks or unticks one set, if it belongs here. */
    public boolean toggleSet(UUID setId) {
        return sets.stream()
                .filter(set -> set.getId().equals(setId))
                .findFirst()
                .map(set -> {
                    set.toggle();
                    plan.touch();
                    return true;
                })
                .orElse(false);
    }

    void clearTicks() {
        sets.forEach(TrainingPlanSet::clear);
    }

    private short nextPosition() {
        // Parenthesised: the cast binds tighter than the addition.
        return (short) (sets.stream().mapToInt(TrainingPlanSet::getPosition).max().orElse(0) + 1);
    }

    public UUID getId() {
        return id;
    }

    public short getPosition() {
        return position;
    }

    public String getName() {
        return name;
    }

    public String getNotes() {
        return notes;
    }

    public List<TrainingPlanSet> getSets() {
        return sets;
    }
}
