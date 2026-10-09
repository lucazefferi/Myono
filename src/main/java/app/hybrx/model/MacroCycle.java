package app.hybrx.model;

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
 * Un piano di allenamento: per cosa, da quando, fino a quando. Il blocco verso una gara e' un caso.
 *
 * <p><i>"L'utente definisce la destinazione, Hybrx calcola il percorso."</i> Questa riga è la
 * destinazione. Il percorso non è salvato da nessuna parte ed è deliberato: le settimane le calcola
 * {@code Periodisation} da {@code startedOn} e {@code raceOn} ogni volta che servono. Salvarle
 * vorrebbe dire avere due verità — la tabella e il conto — e la prima volta che una data cambia
 * sarebbero due verità diverse.
 *
 * <p><b>Da V128 un piano sta in piedi da solo</b> (Luca, 03/10): ha i suoi scopi ({@link
 * PlanPurpose}), e una gara solo se è il blocco che il generatore conta ({@link #isRaceBlock()}).
 * {@code raceOn} è il giorno in cui il piano finisce: la gara di un blocco, la fine delle settimane
 * scelte per gli altri. I piani aperti possono essere più d'uno; con una gara, uno solo.
 *
 * <p>L'ownership è dentro la query come ovunque qui: non c'è nessun {@code findById} su questa
 * tabella che non nomini anche l'atleta.
 *
 * <p>Nessun legame JPA verso {@link AthleteEvent}: le date che il piano prepara stanno in {@code
 * plan_events} ({@link PlanEvent}), per id. La gara sul calendario si può cancellare, e il piano deve
 * sopravviverle portandosi dietro {@code raceOn}, che è il dato da cui dipende tutto il resto. Un
 * {@code @ManyToOne} avrebbe reso questa sopravvivenza una cosa da ricordarsi invece che una
 * conseguenza della forma.
 */
@Entity
@Table(name = "macro_cycles")
public class MacroCycle {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    /**
     * La gara che il generatore sa contare, o null per un piano che non e' un blocco verso una gara.
     *
     * <p>Facoltativa da V128: un piano per rientrare o per migliorare non ha una gara, e le sue
     * settimane non le scrive {@code Periodisation}. Dopo la nascita la cambia solo {@link #retarget}.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "goal", length = 20)
    private RaceGoal goal;

    /** Il nome che l'atleta gli ha dato, o null: allora la pagina lo compone dagli scopi. */
    @Column(name = "title", length = 120)
    private String title;

    /** Per cosa e' il piano, come lo scrive {@link PlanPurpose#toColumn}. Mai vuoto. */
    @Column(name = "purposes", nullable = false, length = 160)
    private String purposes = PlanPurpose.RACE.name();

    /**
     * La disciplina del piano, quando e' una di Hybrx: quella da migliorare, da riprendere, o quella della
     * gara che il generatore di maratona, mezza e Hyrox non conta. {@code PlanWriter} ne scrive le sedute.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "discipline", length = 20)
    private SportType discipline;

    /** Lo sport del piano quando non e' una disciplina di Hybrx: scritto dall'atleta, e solo senza {@link #discipline}. */
    @Column(name = "sport_name", length = 60)
    private String sportName;

    @Column(name = "race_on", nullable = false)
    private LocalDate raceOn;

    /**
     * Chi scrive le settimane: il generatore di Hybrx, o la settimana tipo dell'atleta fatta di schede (V150, DA-FARE
     * §37 L2). Si decide alla nascita e non cambia.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 10, updatable = false)
    private PlanKind kind = PlanKind.GENERATED;

    /**
     * Se il carico cresce di settimana in settimana, in un piano di schede (V151, DA-FARE §37 L3): la scelta
     * dell'atleta, i numeri in {@code LoadGrowth}. Sempre falso per i piani di Hybrx, che hanno la loro progressione.
     */
    @Column(name = "grows", nullable = false)
    private boolean grows;

    @Column(name = "started_on", nullable = false, updatable = false)
    private LocalDate startedOn;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private CycleStatus status = CycleStatus.ACTIVE;

    @Column(name = "days_per_week")
    private Short daysPerWeek;

    @Column(name = "target_time_seconds")
    private Integer targetTimeSeconds;

    @Column(name = "baseline_km_per_week", precision = 5, scale = 1)
    private BigDecimal baselineKmPerWeek;

    @Column(name = "baseline_pace_sec_per_km")
    private Short baselinePaceSecPerKm;

    /**
     * Il fattore di volume, mosso dal feedback.
     *
     * <p>Un fattore e non dei chilometri: "troppo volume" vale per tutte e dodici le settimane nella
     * stessa proporzione, e sottrarre la stessa cifra alla settimana di scarico e a quella di picco
     * non è la stessa cosa.
     */
    @Column(name = "volume_factor", nullable = false, precision = 3, scale = 2)
    private BigDecimal volumeFactor = BigDecimal.ONE;

    /** I giorni in cui l'atleta ha detto che non può, separati da virgola. Vedi {@code restDays()}. */
    @Column(name = "unavailable_days", length = 70)
    private String unavailableDays;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected MacroCycle() {
    }

    public MacroCycle(UUID userId, RaceGoal goal, LocalDate startedOn, LocalDate raceOn) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.goal = goal;
        this.startedOn = startedOn;
        this.raceOn = raceOn;
    }

    /**
     * Un piano fatto di schede (V150): la settimana tipo dell'atleta da {@code startedOn} a {@code raceOn}. Mai un blocco
     * del generatore - niente {@code goal}, lo vieta anche il {@code CHECK} - cosi' che il programma e il vincolo di un
     * blocco solo non lo vedano.
     */
    public static MacroCycle ofSchedules(UUID userId, LocalDate startedOn, LocalDate endsOn, boolean grows) {
        MacroCycle plan = new MacroCycle(userId, null, startedOn, endsOn);
        plan.kind = PlanKind.SCHEDULES;
        plan.grows = grows;
        return plan;
    }

    /**
     * Per cosa e' il piano, come si chiama, e cosa migliora.
     *
     * <p>Un metodo solo, come {@link #startFrom}: sono le risposte di un modulo solo. Gli scopi vuoti
     * non si scrivono - il {@code CHECK} di V130 li rifiuterebbe con un 500 - e restano quelli di
     * prima. La disciplina vale per ogni scopo dal 03/10 - un rientro rientra in qualcosa, e le sue
     * sedute le scrive {@code PlanWriter} - e lo sport scritto solo se la disciplina non c'e': sono due
     * risposte alla stessa domanda, e il modulo ne chiede una.
     */
    public void describe(java.util.Set<PlanPurpose> wanted, String name, SportType discipline,
            String sport) {
        if (wanted != null && !wanted.isEmpty()) {
            this.purposes = PlanPurpose.toColumn(wanted);
        }
        this.title = name == null || name.isBlank() ? null : name.strip();
        this.discipline = discipline;
        this.sportName = discipline == null && sport != null && !sport.isBlank() ? sport.strip() : null;
        touch();
    }

    /**
     * Sposta il blocco verso una gara piu' lontana: la seconda gara di «collegali», quando arriva dopo
     * quella del blocco. La gara di prima resta una data del piano - la tappa - e le settimane si
     * ricontano da {@code startedOn} verso la nuova. Solo su un blocco, e solo in avanti: una gara piu'
     * vicina non sposta niente, entra come tappa.
     */
    public void retarget(RaceGoal newGoal, LocalDate newRaceOn) {
        if (!isRaceBlock() || newGoal == null || newRaceOn == null || !newRaceOn.isAfter(raceOn)) {
            return;
        }
        this.goal = newGoal;
        this.raceOn = newRaceOn;
        touch();
    }

    /**
     * Prende in se' un altro piano: «collegali», fra due piani.
     *
     * <p>Gli scopi si sommano e la fine e' la piu' lontana delle due - <b>tranne su un blocco verso una
     * gara</b>, che resta costruito verso la sua gara: allungarlo oltre sposterebbe lo scarico su un
     * giorno in cui non si corre niente. La gara non si prende mai dall'altro: chi chiama sceglie come
     * piano che resta il blocco, se uno dei due lo e' ({@code PlanBookService.merge}), e due blocchi
     * aperti non esistono (V128). L'inizio resta questo: e' il giorno da cui le settimane si contano, e
     * spostarlo indietro riscriverebbe settimane gia' fatte. Chi chiama chiude l'altro come {@link
     * CycleStatus#MERGED}.
     */
    public void absorb(MacroCycle other) {
        java.util.EnumSet<PlanPurpose> both = java.util.EnumSet.noneOf(PlanPurpose.class);
        both.addAll(getPurposes());
        both.addAll(other.getPurposes());
        this.purposes = PlanPurpose.toColumn(both);
        if (!isRaceBlock() && other.raceOn.isAfter(this.raceOn)) {
            this.raceOn = other.raceOn;
        }
        if (this.discipline == null) {
            this.discipline = other.discipline;
        }
        if (this.sportName == null) {
            this.sportName = other.sportName;
        }
        touch();
    }

    /**
     * I numeri di partenza, tutti insieme.
     *
     * <p>Un metodo solo e non quattro setter: sono le risposte di un modulo unico, e arrivano o non
     * arrivano insieme. Quattro setter sono quattro punti in cui il terzo può essere dimenticato.
     */
    public void startFrom(Short daysPerWeek, Integer targetTimeSeconds,
            BigDecimal baselineKmPerWeek, Short baselinePaceSecPerKm) {
        this.daysPerWeek = daysPerWeek;
        this.targetTimeSeconds = targetTimeSeconds;
        this.baselineKmPerWeek = baselineKmPerWeek;
        this.baselinePaceSecPerKm = baselinePaceSecPerKm;
        touch();
    }

    /**
     * Sposta il volume di un gradino, senza uscire dalla forbice che il vincolo consente.
     *
     * <p>Fermarsi al bordo invece di rifiutare: chi preme "meno volume" per la quarta volta ha già
     * capito che il programma non fa per lui, e un messaggio d'errore al quarto tocco è una porta in
     * faccia. La forbice è mezzo e mezzo — oltre non è una correzione, è un altro programma.
     *
     * @return se qualcosa si è mosso davvero
     */
    public boolean nudgeVolume(BigDecimal step) {
        BigDecimal moved = volumeFactor.add(step)
                .max(new BigDecimal("0.50"))
                .min(new BigDecimal("1.50"));
        if (moved.compareTo(volumeFactor) == 0) {
            return false;
        }
        volumeFactor = moved;
        touch();
        return true;
    }

    /** Un giorno in più o in meno a settimana, fra due e sette: la stessa forbice del modulo. */
    public boolean nudgeDays(int step) {
        short wanted = (short) Math.max(2, Math.min(7, (daysPerWeek == null ? 5 : daysPerWeek) + step));
        if (daysPerWeek != null && wanted == daysPerWeek) {
            return false;
        }
        daysPerWeek = wanted;
        touch();
        return true;
    }

    public void setUnavailableDays(String days) {
        this.unavailableDays = days;
        touch();
    }

    public void close(CycleStatus outcome) {
        this.status = outcome;
        touch();
    }

    private void touch() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public RaceGoal getGoal() {
        return goal;
    }

    public PlanKind getKind() {
        return kind;
    }

    /** Se il carico delle sue schede cresce di settimana in settimana (V151). */
    public boolean grows() {
        return grows;
    }

    /** Se le settimane sono le schede dell'atleta ({@link PlanKind#SCHEDULES}) e non il generatore. */
    public boolean isOfSchedules() {
        return kind == PlanKind.SCHEDULES;
    }

    /** Se e' il blocco verso una gara che {@code Periodisation} conta in Java. */
    public boolean isRaceBlock() {
        return goal != null;
    }

    public String getTitle() {
        return title;
    }

    public java.util.Set<PlanPurpose> getPurposes() {
        return PlanPurpose.fromColumn(purposes);
    }

    public SportType getDiscipline() {
        return discipline;
    }

    public String getSportName() {
        return sportName;
    }

    public UUID getUserId() {
        return userId;
    }

    public LocalDate getRaceOn() {
        return raceOn;
    }

    public LocalDate getStartedOn() {
        return startedOn;
    }

    public CycleStatus getStatus() {
        return status;
    }

    public Short getDaysPerWeek() {
        return daysPerWeek;
    }

    public BigDecimal getBaselineKmPerWeek() {
        return baselineKmPerWeek;
    }

    public Short getBaselinePaceSecPerKm() {
        return baselinePaceSecPerKm;
    }

    public BigDecimal getVolumeFactor() {
        return volumeFactor;
    }

    public String getUnavailableDays() {
        return unavailableDays;
    }
}
