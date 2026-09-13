package app.hybrx.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Una data che conta: una gara, un test, un rientro, un intervento.
 *
 * <p>Vedi {@link EventKind} per perché esiste: una data scritta dentro una nota è giusta il giorno in
 * cui si scrive e sbagliata il giorno dopo, e il coach l'ha letta come ancora vera.
 *
 * <p>Nessuna ora, di proposito. <i>"La gara è il 12 ottobre"</i> è come la gente scrive una data
 * importante, e un'ora predefinita sarebbe un orario che nessuno ha scelto — la stessa ragione per
 * cui una seduta programmata può non averne.
 */
@Entity
@Table(name = "athlete_events")
public class AthleteEvent {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "event_on", nullable = false)
    private LocalDate eventOn;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 20)
    private EventKind kind;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    @Column(name = "note", length = 300)
    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AthleteEvent() {
        // JPA.
    }

    public AthleteEvent(UUID userId, LocalDate eventOn, EventKind kind, String title, String note) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.eventOn = eventOn;
        this.kind = kind;
        this.title = title;
        this.note = note;
        this.createdAt = Instant.now();
    }

    /**
     * La corregge: il giorno, il tipo, il nome, la nota.
     *
     * <p>Tutto tranne di chi e' e quando e' stata scritta. Un metodo solo e non quattro setter: una
     * data segnata si corregge come una cosa sola - chi apre il modulo ha davanti tutti e quattro i
     * campi - e quattro setter sarebbero quattro modi di lasciarla a meta'.
     */
    public void correct(LocalDate when, EventKind what, String name, String extra) {
        this.eventOn = when;
        this.kind = what;
        this.title = name;
        this.note = extra;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public LocalDate getEventOn() {
        return eventOn;
    }

    public EventKind getKind() {
        return kind;
    }

    public String getTitle() {
        return title;
    }

    public String getNote() {
        return note;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
