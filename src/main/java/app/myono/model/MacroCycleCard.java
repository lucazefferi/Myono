package app.myono.model;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Una scheda di palestra dentro un piano scritto da Myono (V193, `docs/lavoro/DA-FARE.md` §65 passo 3): il piano la usa al
 * posto di una delle sue sedute di palestra. L'ordine è quello in cui l'atleta le ha spuntate, e decide la rotazione quando
 * sono più delle palestre a settimana ({@code MixedWeeks}).
 */
@Entity
@Table(name = "macro_cycle_cards")
public class MacroCycleCard {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "cycle_id", nullable = false, updatable = false)
    private UUID cycleId;

    @Column(name = "plan_id", nullable = false, updatable = false)
    private UUID planId;

    /** Da 0, nell'ordine in cui l'atleta le ha spuntate. */
    @Column(name = "position", nullable = false, updatable = false)
    private short position;

    /** Vero per una scheda che Myono ha scritto per questo piano: la pagina del piano la dice «Scritta da Myono». */
    @Column(name = "myono_wrote", nullable = false, updatable = false)
    private boolean myonoWrote;

    /** The weekday it is always on, 1 to 7, or null: Myono chooses (29/12, V310). */
    @Column(name = "weekday", updatable = false)
    private Short weekday;

    protected MacroCycleCard() {
        // for JPA
    }

    public MacroCycleCard(UUID userId, UUID cycleId, UUID planId, int position, boolean myonoWrote) {
        this(userId, cycleId, planId, position, myonoWrote, null);
    }

    /** @param on the weekday the athlete gave it, or null */
    public MacroCycleCard(UUID userId, UUID cycleId, UUID planId, int position, boolean myonoWrote, java.time.DayOfWeek on) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.cycleId = cycleId;
        this.planId = planId;
        this.position = (short) position;
        this.myonoWrote = myonoWrote;
        this.weekday = on == null ? null : (short) on.getValue();
    }

    public UUID getPlanId() {
        return planId;
    }

    /** The weekday the athlete gave it, or null. */
    public java.time.DayOfWeek getWeekday() {
        return weekday == null ? null : java.time.DayOfWeek.of(weekday);
    }

    public boolean isMyonoWrote() {
        return myonoWrote;
    }
}
