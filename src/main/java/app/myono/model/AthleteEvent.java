package app.myono.model;

import app.myono.dto.RaceCourse;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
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

    /**
     * La disciplina, dove il tipo ne ha una: vedi {@link EventKind#hasDiscipline()}.
     *
     * <p>Nulla per un intervento o per "altro", e nulla anche per le date segnate prima che questa
     * colonna esistesse - nessuno puo' indovinare per loro, e si correggono dal modulo.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "sport", length = 20)
    private SportType sport;

    /** Where it is, in the athlete's words (29/12, V309); null for a date that has no race to run. */
    @Column(name = "place", length = 120)
    private String place;

    @Column(name = "distance_km", precision = 7, scale = 3)
    private BigDecimal distanceKm;

    /** The metres uphill. */
    @Column(name = "climb_m")
    private Integer climbMetres;

    /**
     * La corsa che l'atleta ha scelto per questa gara nel foglio del risultato, o null (04/10, V133).
     *
     * <p>In sola lettura per Hibernate: la scrive soltanto {@code AthleteEventRepository.chooseRun}, con una
     * {@code UPDATE} sua. Correggere il titolo della gara nello stesso istante riscriverebbe la riga intera con
     * la corsa letta prima, e la scelta appena fatta sparirebbe (due gesti, una riga).
     */
    @Column(name = "activity_id", insertable = false, updatable = false)
    private UUID activityId;

    /**
     * Vero quando la corsa l'ha scelta l'atleta, anche «nessuna»; falso quando vale la regola automatica
     * ({@code RaceRuns.pick}). In sola lettura come la colonna sopra.
     */
    @Column(name = "activity_chosen", insertable = false, updatable = false)
    private boolean activityChosen;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AthleteEvent() {
        // JPA.
    }

    public AthleteEvent(UUID userId, LocalDate eventOn, EventKind kind, String title, String note,
            SportType sport) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.eventOn = eventOn;
        this.kind = kind;
        this.title = title;
        this.note = note;
        this.sport = kind.hasDiscipline() ? sport : null;
        this.createdAt = Instant.now();
    }

    /** Where it is and how long: only for a race or a test, and after {@link #correct}, which may have changed the kind. */
    public void describeCourse(RaceCourse course) {
        RaceCourse said = course == null || !kind.canHaveAResult() ? RaceCourse.NONE : course;
        this.place = said.place();
        this.distanceKm = said.km();
        this.climbMetres = said.climb();
    }

    public RaceCourse course() {
        return new RaceCourse(distanceKm, climbMetres, place);
    }

    /**
     * La corregge: il giorno, il tipo, il nome, la nota, la disciplina.
     *
     * <p>Tutto tranne di chi e' e quando e' stata scritta. Un metodo solo e non cinque setter: una
     * data segnata si corregge come una cosa sola - chi apre il modulo ha davanti tutti i campi - e
     * cinque setter sarebbero cinque modi di lasciarla a meta'.
     */
    public void correct(LocalDate when, EventKind what, String name, String extra,
            SportType discipline) {
        this.eventOn = when;
        this.kind = what;
        this.title = name;
        this.note = extra;
        // Il tipo comanda sulla disciplina: cambiare una gara in un intervento la deve togliere, se
        // no resta li' una corsa attaccata a un'operazione e la striscia la disegna.
        this.sport = what.hasDiscipline() ? discipline : null;
    }

    public UUID getId() {
        return id;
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

    public SportType getSport() {
        return sport;
    }

    public UUID getActivityId() {
        return activityId;
    }

    public boolean isActivityChosen() {
        return activityChosen;
    }
}
