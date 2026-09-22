package app.hybrx.model;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Un record calcolato che l'atleta ha tolto.
 *
 * <p><b>Non c'è una riga da cancellare.</b> Un record di corsa o di palestra è il risultato di una
 * query sulle attività e sulle serie spuntate: cancellarlo vorrebbe dire buttare l'allenamento per
 * togliere un numero sbagliato. Quello che si può registrare è la decisione — <i>«questo non
 * contarlo»</i> — ed è questa.
 *
 * <p>La chiave è <b>area più nome</b>, senza maiuscole e senza spazi ai bordi: la stessa con cui la
 * query raggruppa i massimali, quindi combaciano per costruzione. Un id non servirebbe a niente,
 * perché quello di un record calcolato non esiste — cambia a ogni lettura.
 */
@Entity
@Table(name = "athlete_hidden_records")
public class HiddenRecord {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RecordArea area;

    @Column(nullable = false, length = 120)
    private String label;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected HiddenRecord() {
        // JPA.
    }

    public HiddenRecord(UUID userId, RecordArea area, String label) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.area = area;
        this.label = label;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public RecordArea getArea() {
        return area;
    }

    public String getLabel() {
        return label;
    }
}
