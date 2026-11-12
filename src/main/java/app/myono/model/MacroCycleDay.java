package app.myono.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.DayOfWeek;
import java.util.UUID;

/**
 * Un posto della settimana tipo di un piano di schede: il giorno, il primo o il secondo posto di quel giorno, e la
 * scheda (V150, DA-FARE §37 L2, decisione 5: «ogni giorno zero, una o due schede»).
 *
 * <p>Porta l'atleta del suo piano e della sua scheda: le due chiavi esterne composte fanno rifiutare al database la
 * scheda di un altro. Le schede per id e non per legame JPA: chi scrive le settimane le legge tutte insieme dalla
 * libreria, con i loro blocchi, in una lettura sola.
 *
 * <p>Si scrive alla nascita del piano e non si cambia: «Modifica il piano» (L4) riscrive i posti.
 */
@Entity
@Table(name = "macro_cycle_days")
public class MacroCycleDay {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "cycle_id", nullable = false, updatable = false)
    private UUID cycleId;

    /** Il giorno della settimana, da 1 (lunedi') a 7 (domenica), come {@link DayOfWeek#getValue}. */
    @Column(name = "weekday", nullable = false, updatable = false)
    private short weekday;

    /** Il primo o il secondo posto del giorno: l'ordine in cui l'atleta li ha messi. */
    @Column(name = "slot", nullable = false, updatable = false)
    private short slot;

    @Column(name = "plan_id", nullable = false, updatable = false)
    private UUID planId;

    protected MacroCycleDay() {
        // for JPA
    }

    public MacroCycleDay(UUID userId, UUID cycleId, DayOfWeek day, int slot, UUID planId) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.cycleId = cycleId;
        this.weekday = (short) day.getValue();
        this.slot = (short) slot;
        this.planId = planId;
    }

    public DayOfWeek getDay() {
        return DayOfWeek.of(weekday);
    }

    public int getSlot() {
        return slot;
    }

    public UUID getPlanId() {
        return planId;
    }

    public UUID getCycleId() {
        return cycleId;
    }
}
