package app.hybrx.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Cosa l'atleta ha detto di una settimana del programma.
 *
 * <p>La correzione strutturata ha già cambiato i numeri sul ciclo quando questa riga viene scritta:
 * qui resta il <em>perché</em>, che è la parte che nessun calcolo sa usare e che il coach deve
 * leggere.
 *
 * <p>Legata alla settimana e non solo al blocco: <i>"questa settimana è troppo"</i> e <i>"questo
 * programma è troppo"</i> sono due frasi diverse, e la seconda si riconosce solo vedendo che la prima
 * è stata scritta quattro volte.
 */
@Entity
@Table(name = "macro_cycle_feedback")
public class ProgrammeFeedback {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "cycle_id", nullable = false, updatable = false)
    private UUID cycleId;

    @Column(name = "week_number", nullable = false, updatable = false)
    private short weekNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "adjustment", nullable = false, length = 20, updatable = false)
    private ProgrammeAdjustment adjustment;

    @Column(name = "note", length = 600, updatable = false)
    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected ProgrammeFeedback() {
    }

    public ProgrammeFeedback(UUID cycleId, short weekNumber, ProgrammeAdjustment adjustment,
            String note) {
        this.id = UUID.randomUUID();
        this.cycleId = cycleId;
        this.weekNumber = weekNumber;
        this.adjustment = adjustment;
        this.note = note;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCycleId() {
        return cycleId;
    }

    public short getWeekNumber() {
        return weekNumber;
    }

    public ProgrammeAdjustment getAdjustment() {
        return adjustment;
    }

    public String getNote() {
        return note;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
