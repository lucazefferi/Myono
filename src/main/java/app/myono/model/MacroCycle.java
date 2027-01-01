package app.myono.model;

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
 * <p><i>"L'utente definisce la destinazione, Myono calcola il percorso."</i> Questa riga è la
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
// Due gesti della stessa pagina sulla stessa riga (30/11): l'interruttore «Accanto agli altri allenamenti» e «Chiudi», o
// il titolo, scrivono ognuno le sue colonne, e la riga intera dell'uno non rimette quello che l'altro ha appena scritto.
@org.hibernate.annotations.DynamicUpdate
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
     * La disciplina del piano, quando e' una di Myono: quella da migliorare, da riprendere, o quella della
     * gara che il generatore di maratona, mezza e Hyrox non conta. {@code PlanWriter} ne scrive le sedute.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "discipline", length = 20)
    private SportType discipline;

    /** Lo sport del piano quando non e' una disciplina di Myono: scritto dall'atleta, e solo senza {@link #discipline}. */
    @Column(name = "sport_name", length = 60)
    private String sportName;

    @Column(name = "race_on", nullable = false)
    private LocalDate raceOn;

    /**
     * Chi scrive le settimane: il generatore di Myono, o la settimana tipo dell'atleta fatta di schede (V150, DA-FARE
     * §37 L2). Si decide alla nascita e non cambia.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 10, updatable = false)
    private PlanKind kind = PlanKind.GENERATED;

    /**
     * Se il carico cresce di settimana in settimana, in un piano di schede (V151, DA-FARE §37 L3): la scelta
     * dell'atleta, i numeri in {@code LoadGrowth}. Sempre falso per i piani di Myono, che hanno la loro progressione.
     */
    @Column(name = "grows", nullable = false)
    private boolean grows;

    /**
     * «Sempre» (V152, decisione 6 dell'08/10): un piano di schede senza fine. Il suo {@code raceOn} segue
     * {@link #writtenThrough}, cosi' resta un giorno vero e ogni conto fino alla fine funziona.
     */
    @Column(name = "open_ended", nullable = false)
    private boolean openEnded;

    /** L'ultimo giorno che la finestra mobile ha scritto in calendario, o null prima della prima scrittura (V152). */
    @Column(name = "written_through")
    private LocalDate writtenThrough;

    /** Il giorno in cui l'atleta l'ha messo in pausa, mentre e' {@link CycleStatus#PAUSED}. */
    @Column(name = "paused_on")
    private LocalDate pausedOn;

    /** Le settimane rimaste ferme finora: la settimana di carico e' quella del calendario meno queste. */
    @Column(name = "paused_weeks", nullable = false)
    private short pausedWeeks;

    @Column(name = "started_on", nullable = false, updatable = false)
    private LocalDate startedOn;

    /**
     * Il lunedì da cui il generatore conta le fasi del blocco dopo «Ripianificare il resto del blocco» (V184, fase B2 della
     * settimana adattiva), o null: allora conta da {@link #startedOn}, che resta il giorno in cui il piano è nato.
     */
    @Column(name = "replanned_from")
    private LocalDate replannedFrom;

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

    /**
     * Le discipline di un piano di più discipline, con quante volte a settimana ciascuna (V189, 31/10): la forma la
     * scrive e la legge {@link app.myono.dto.DisciplineMix}. Null per un piano di una disciplina.
     */
    @Column(name = "discipline_mix", length = 160)
    private String disciplineMix;

    /**
     * Quello che l'atleta ha scritto sotto la proposta del piano, letto in un elenco chiuso (V205, 05/11): una disciplina in
     * un giorno, i giorni senza sedute dure. La forma la scrive e la legge {@link app.myono.dto.PlanWishes}; le parole no, non
     * si tengono. Null quando non ha scritto niente, o niente che si sia letto.
     */
    @Column(name = "athlete_wishes", length = app.myono.dto.PlanWishes.COLUMN)
    private String athleteWishes;

    /** What the coach changed after reading the plan (V307), as {@link app.myono.dto.PlanReview#column} writes it. */
    @Column(name = "coach_review", length = app.myono.dto.PlanReview.COLUMN)
    private String coachReview;

    /** How the gym cards of the plan were asked for (V313), as {@link app.myono.dto.GymBrief#column} writes it; null before then. */
    @Column(name = "gym_asked", length = app.myono.dto.GymBrief.COLUMN)
    private String gymAsked;

    /**
     * Le sedute del piano vanno anche nei giorni che hanno già altri allenamenti (V264, 30/11): l'atleta l'ha scelto con
     * «Mettile lo stesso» sotto la proposta. Falso, come per ogni piano fino ad allora, il giorno con una seduta d'altro resta
     * fuori; vero, quelle sedute pesano sulle regole di carico del piano e non chiudono il giorno (PlanCalendar).
     */
    @Column(name = "beside_others", nullable = false)
    private boolean besideOthers;

    /**
     * Accanto agli altri, due sedute dure nello stesso giorno si mettono dove il piano non trova un'altra disposizione, e la
     * proposta le elenca perché l'atleta le approvi (V264, 30/11, Luca: «le chiede all'atleta»); falso, quelle sedute saltano.
     */
    @Column(name = "hard_beside_ok", nullable = false)
    private boolean hardBesideOk;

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
    public static MacroCycle ofSchedules(UUID userId, LocalDate startedOn, LocalDate endsOn, boolean grows,
            boolean openEnded) {
        MacroCycle plan = new MacroCycle(userId, null, startedOn, endsOn);
        plan.kind = PlanKind.SCHEDULES;
        plan.grows = grows;
        plan.openEnded = openEnded;
        return plan;
    }

    /** Il nome e la crescita, da «Modifica il piano» (L4). Un nome vuoto lascia quello che c'era. */
    public void redescribe(String name, boolean grows) {
        if (name != null && !name.isBlank()) {
            this.title = name.strip();
        }
        this.grows = grows;
        touch();
    }

    /**
     * Dove e' arrivata la finestra mobile. Un piano «Sempre» finisce li', per ora: il suo {@code raceOn} lo segue.
     */
    public void writtenThrough(LocalDate day) {
        this.writtenThrough = day;
        if (openEnded && day != null) {
            this.raceOn = day.isBefore(startedOn) ? startedOn : day;
        }
        touch();
    }

    /**
     * La durata o la gara nuove, da «Modifica il piano»: la fine, «Sempre» o no, e lo scopo (la gara, o migliorare).
     * L'inizio resta: e' il giorno da cui le settimane si contano.
     */
    public void reshape(LocalDate end, boolean openEnded, PlanPurpose purpose) {
        this.raceOn = end.isBefore(startedOn) ? startedOn : end;
        this.openEnded = openEnded;
        this.purposes = PlanPurpose.toColumn(java.util.Set.of(purpose));
        touch();
    }

    /** In pausa da oggi (decisione 8): chi chiama toglie prima le sedute da fare. */
    public void pause(LocalDate today) {
        this.status = CycleStatus.PAUSED;
        this.pausedOn = today;
        touch();
    }

    /**
     * Riprende: le settimane ferme si contano da lunedi' a lunedi', e si sommano a quelle di prima, cosi' la settimana
     * di carico riprende da dov'era. La fine si sposta di altrettanto, tranne con una gara: la gara e' quel giorno.
     *
     * @return le settimane rimaste ferme in questa pausa
     */
    public int resume(LocalDate today, boolean endIsARace) {
        LocalDate from = pausedOn == null ? today : pausedOn;
        int weeks = (int) Math.max(0, java.time.temporal.ChronoUnit.WEEKS.between(
                from.with(java.time.DayOfWeek.MONDAY), today.with(java.time.DayOfWeek.MONDAY)));
        this.pausedWeeks = (short) Math.min(520, pausedWeeks + weeks);
        if (!endIsARace && !openEnded) {
            this.raceOn = raceOn.plusWeeks(weeks);
        }
        this.status = CycleStatus.ACTIVE;
        this.pausedOn = null;
        touch();
        return weeks;
    }

    /**
     * Per cosa e' il piano, come si chiama, e cosa migliora.
     *
     * <p>Un metodo solo, come {@link #startFrom}: sono le risposte di un modulo solo. Gli scopi vuoti
     * non si scrivono - il {@code CHECK} di V130 li rifiuterebbe con un 500 - e restano quelli di
     * prima. La disciplina vale per ogni scopo dal 03/10 - un rientro rientra in qualcosa, e le sue
     * sedute le scrive {@code PlanWriter} - e lo sport scritto solo se la disciplina non c'e', o se e' una delle
     * discipline del mix (01/01, «Altro» accanto alle altre).
     */
    public void describe(java.util.Set<PlanPurpose> wanted, String name, SportType discipline,
            String sport) {
        if (wanted != null && !wanted.isEmpty()) {
            this.purposes = PlanPurpose.toColumn(wanted);
        }
        this.title = name == null || name.isBlank() ? null : name.strip();
        this.discipline = discipline;
        this.sportName = (discipline == null || disciplineMix().has(SportType.OTHER)) && sport != null && !sport.isBlank() ? sport.strip() : null;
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
     * Il chilometro secco che un test ha misurato, quando l'atleta dice «Applica» (03/11): le settimane riscritte da oggi
     * corrono con lui. Solo il passo: gli altri numeri di partenza restano quelli del modulo.
     */
    public void recalibratePace(short paceSecPerKm) {
        this.baselinePaceSecPerKm = paceSecPerKm;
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

    public boolean isOpenEnded() {
        return openEnded;
    }

    public LocalDate getWrittenThrough() {
        return writtenThrough;
    }

    public LocalDate getPausedOn() {
        return pausedOn;
    }

    public int getPausedWeeks() {
        return pausedWeeks;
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

    /** Da dove si contano le fasi del blocco: dalla ripianificazione, se c'è stata, se no dalla nascita del piano. */
    public LocalDate periodisedFrom() {
        return replannedFrom != null ? replannedFrom : startedOn;
    }

    /**
     * Le settimane si riscrivono da {@code monday} con la progressione che riparte da lì (fase B2): dopo più di una
     * settimana persa, il piano non chiede il carico della settimana in cui l'atleta sarebbe stato.
     */
    public void replanFrom(LocalDate monday) {
        if (monday == null || monday.isAfter(raceOn)) {
            throw new IllegalArgumentException("replan day outside the plan");
        }
        this.replannedFrom = monday.isBefore(startedOn) ? startedOn : monday;
        this.updatedAt = java.time.Instant.now();
    }

    public CycleStatus getStatus() {
        return status;
    }

    /** The time they want on the day of the race, in seconds, or null. */
    public Integer getTargetTimeSeconds() {
        return targetTimeSeconds;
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

    /** Le discipline del piano con le loro volte; vuoto per un piano di una disciplina. */
    public app.myono.dto.DisciplineMix disciplineMix() {
        return app.myono.dto.DisciplineMix.read(disciplineMix);
    }

    /** Quello che l'atleta ha chiesto alle settimane; vuoto quando niente. */
    public app.myono.dto.PlanWishes wishes() {
        return app.myono.dto.PlanWishes.read(athleteWishes);
    }

    public void setWishes(app.myono.dto.PlanWishes wishes) {
        this.athleteWishes = wishes == null ? null : wishes.withoutOff().column();
        touch();
    }

    /** How its gym cards were asked for, or null: the plan after this one starts from here. */
    public app.myono.dto.GymBrief gymAsked() {
        return app.myono.dto.GymBrief.read(gymAsked);
    }

    public void setGymAsked(app.myono.dto.GymBrief asked) {
        this.gymAsked = asked == null ? null : asked.column();
        touch();
    }

    /** What the coach changed after reading the plan (V307); nothing when it was right, or nobody read it. */
    public app.myono.dto.PlanReview review() {
        return app.myono.dto.PlanReview.read(coachReview);
    }

    public void setReview(app.myono.dto.PlanReview review) {
        this.coachReview = review == null ? null : review.column();
        touch();
    }

    /** Se le sedute del piano vanno anche nei giorni con altri allenamenti (V264). */
    public boolean isBesideOthers() {
        return besideOthers;
    }

    public void setBesideOthers(boolean besideOthers) {
        this.besideOthers = besideOthers;
        touch();
    }

    /** Quando il piano è nato: chi è arrivato dopo, fra due piani accanto (PlanCalendar.othersOf). */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** Se, accanto agli altri, due sedute dure nello stesso giorno sono approvate (V264). */
    public boolean isHardBesideOk() {
        return hardBesideOk;
    }

    public void setHardBesideOk(boolean hardBesideOk) {
        this.hardBesideOk = hardBesideOk;
        touch();
    }

    public void setDisciplineMix(app.myono.dto.DisciplineMix mix) {
        this.disciplineMix = mix == null || !mix.isMixed() ? null : mix.column();
        touch();
    }
}
