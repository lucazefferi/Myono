package app.myono.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.DynamicUpdate;

import app.myono.model.TrainingPlanBlock.Kind;

/**
 * Un blocco di una seduta a blocchi, com'era nella scheda e com'e' andato (V154, 09/10): il gemello di
 * {@link WorkoutExerciseLog} per corsa, nuoto, Hyrox e gli altri sport.
 *
 * <p>Il piano - la misura, il bersaglio, il recupero, la stazione - e' copiato dalla scheda a «Esegui» e non cambia piu':
 * la scheda puo' cambiare dopo, e la seduta deve dire cosa c'era quel giorno. Le ripetute ({@link WorkoutBlockRep}) sono
 * quello che e' stato fatto, una riga per serie del blocco, ognuna con il piano della sua serie (V157); qui resta quello
 * della prima, che dice la misura del blocco (metri o tempo) e serve le ripetute che non hanno un piano loro.
 *
 * <p>{@code @DynamicUpdate}, come l'esercizio: la nota e le ripetute si salvano da gesti diversi della stessa carta.
 */
@Entity
@DynamicUpdate
@Table(name = "workout_blocks")
public class WorkoutBlockLog {

    /** Al piu' tante ripetute per blocco, come la scheda ({@code chk_workout_block_reps_position}). */
    public static final int MOST_REPS = 50;

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false, updatable = false)
    private WorkoutSession session;

    @Column(name = "position", nullable = false, updatable = false)
    private short position;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 8, updatable = false)
    private Kind kind;

    @Column(name = "distance_m", updatable = false)
    private Integer distanceM;

    @Column(name = "duration_s", updatable = false)
    private Integer durationS;

    @Column(name = "target", length = 40, updatable = false)
    private String target;

    @Column(name = "recovery_s", updatable = false)
    private Integer recoveryS;

    /** Come si recupera, copiato dalla scheda a «Esegui» (V178): il tracker lo dice accanto al recupero. */
    @Enumerated(EnumType.STRING)
    @Column(name = "recovery_mode", length = 8, updatable = false)
    private TrainingPlanBlock.Recovery recoveryMode;

    /** I metri del recupero, quando la scheda lo misura a distanza (V179): «recupero 200 m · corsa lenta». */
    @Column(name = "recovery_m", updatable = false)
    private Integer recoveryM;

    @Enumerated(EnumType.STRING)
    @Column(name = "station", length = 17, updatable = false)
    private HyroxStation station;

    /** L'esercizio del catalogo che il blocco nomina, copiato dalla scheda a «Esegui» (V251), o null. */
    @Column(name = "catalog_id", length = 80, updatable = false)
    private String catalogId;

    /** The block's name and how it is done, copied from a card of another sport (V285). */
    @Column(name = "title", length = 60, updatable = false)
    private String title;

    @Column(name = "how", length = 400, updatable = false)
    private String how;

    @Column(name = "added_during_session", nullable = false, updatable = false)
    private boolean addedDuringSession;

    @Column(name = "note", length = 500)
    private String note;

    // La colonna ai_feedback (V155) non è più mappata: era il commento di «Chiedi al coach» sotto il blocco, tolto il
    // 02/11 con quello sotto l'esercizio. I commenti già scritti restano nel database finché Luca non decide.

    @OneToMany(mappedBy = "block", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("position ASC")
    @BatchSize(size = 50)
    private List<WorkoutBlockRep> reps = new ArrayList<>();

    protected WorkoutBlockLog() {
        // for JPA
    }

    WorkoutBlockLog(UUID id, WorkoutSession session, short position, Kind kind, Integer distanceM, Integer durationS,
            String target, Integer recoveryS, HyroxStation station, boolean addedDuringSession) {
        this.id = id;
        this.session = session;
        this.position = position;
        this.kind = kind;
        this.distanceM = distanceM;
        this.durationS = durationS;
        this.target = target;
        this.recoveryS = recoveryS;
        this.station = station;
        this.addedDuringSession = addedDuringSession;
    }

    /**
     * Il recupero a distanza e come si fa, dalla scheda: si scrivono alla nascita del blocco e non cambiano, come il resto
     * del piano.
     */
    void recoverBy(Integer metres, TrainingPlanBlock.Recovery mode) {
        this.recoveryM = metres;
        this.recoveryMode = mode;
    }

    /** L'esercizio del catalogo della scheda (V251): si scrive alla nascita del blocco, come il resto del piano. */
    void tell(String title, String how) {
        this.title = title;
        this.how = how;
    }

    public String getTitle() {
        return title;
    }

    public String getHow() {
        return how;
    }

    void name(String catalogId) {
        this.catalogId = station == null ? catalogId : null;
    }

    public String getCatalogId() {
        return catalogId;
    }

    public TrainingPlanBlock.Recovery getRecoveryMode() {
        return recoveryMode;
    }

    public Integer getRecoveryM() {
        return recoveryM;
    }

    /** Una ripetuta in piu', in fondo: della scheda all'inizio, o aggiunta in seduta. */
    public WorkoutBlockRep addRep(UUID id, boolean fromPlan) {
        WorkoutBlockRep rep = new WorkoutBlockRep(id, this, (short) (reps.size() + 1), !fromPlan);
        reps.add(rep);
        return rep;
    }

    /** Una ripetuta della scheda, in fondo, con il piano della sua serie (V157). */
    public WorkoutBlockRep addRep(UUID id, TrainingPlanBlock.SetPlan plan) {
        WorkoutBlockRep rep = addRep(id, true);
        rep.planned(plan);
        return rep;
    }

    /** La ripetuta con questo id, o niente quando e' di un altro blocco. */
    public Optional<WorkoutBlockRep> rep(UUID repId) {
        return reps.stream().filter(rep -> rep.getId().equals(repId)).findFirst();
    }

    public void updateNote(String note) {
        this.note = note;
    }

    /** Quando e' stata spuntata l'ultima ripetuta, o null. */
    Instant lastTicked() {
        return reps.stream().filter(WorkoutBlockRep::isCompleted).map(WorkoutBlockRep::getCompletedAt)
                .filter(java.util.Objects::nonNull).max(Instant::compareTo).orElse(null);
    }

    public UUID getId() {
        return id;
    }

    public WorkoutSession getSession() {
        return session;
    }

    public short getPosition() {
        return position;
    }

    public Kind getKind() {
        return kind;
    }

    public Integer getDistanceM() {
        return distanceM;
    }

    public Integer getDurationS() {
        return durationS;
    }

    public String getTarget() {
        return target;
    }

    public Integer getRecoveryS() {
        return recoveryS;
    }

    public HyroxStation getStation() {
        return station;
    }

    public boolean isAddedDuringSession() {
        return addedDuringSession;
    }

    public String getNote() {
        return note;
    }

    /**
     * Le ripetizioni, in sola lettura: la lista è mappata con {@code orphanRemoval}, e una riga tolta da fuori sarebbe una riga
     * cancellata al commit. La cambiano solo i metodi di questa classe ({@code AChildListIsReadOnlyOutsideItsEntityTest}).
     */
    public List<WorkoutBlockRep> getReps() {
        return java.util.Collections.unmodifiableList(reps);
    }
}
