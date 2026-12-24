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
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.DynamicUpdate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * One exercise as it was trained in one session — "Panca piana", today — and the sets logged
 * under it.
 *
 * <p>Holds the athlete's free-text note for this exercise, and is the parent of its
 * {@link WorkoutSetLog}s: a session's sets are always read
 * grouped by exercise, and grouping them through a foreign key nobody joins on would be the same
 * tree with an extra table.
 *
 * <p>{@code planExerciseId} and {@code exerciseName} are kept even though the template it came from
 * may later be renamed or removed (the column is {@code ON DELETE SET NULL}): the name is a
 * snapshot, taken once, precisely so this session keeps saying what was actually trained that day.
 *
 * <p><b>{@code @DynamicUpdate}</b> (05/10, scan del ramo del catalogo): la riga la scrivono il salvataggio del
 * tracker, che porta l'esercizio intero, e gesti che ne scrivono una colonna sola - la spunta «Memorizza per prossime
 * sedute», e fino al 05/10 «Collega al catalogo». Un salvataggio cominciato prima di uno di loro e finito dopo lo
 * cancellava; ora ognuno scrive le colonne che cambia ({@code TwoGesturesOnAWorkoutRowIT}).
 */
@Entity
@DynamicUpdate
@Table(name = "workout_exercise_notes")
public class WorkoutExerciseLog {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false, updatable = false)
    private WorkoutSession session;

    /**
     * Which schedule entry this came from, or null for an exercise added during the workout.
     *
     * <p>Writable, and it was not: {@code updatable = false} was right while the only way to set it
     * was the copy at start, and it silently defeats keeping an added exercise — Hibernate leaves the
     * column out of every UPDATE, so the schedule entry would be created and never linked, and the
     * workout would not know it had already given it to the schedule.
     */
    @Column(name = "plan_exercise_id")
    private UUID planExerciseId;

    /**
     * Com'è nata questa riga: aggiunta in palestra, o copiata dalla scheda quando la seduta è
     * partita.
     *
     * <p><b>Un fatto suo e non più una deduzione.</b> Si leggeva da {@code planExerciseId == null},
     * e le due cose coincidono solo finché l'atleta non decide di tenere l'esercizio anche nella
     * scheda: lì la riga viene collegata alla voce nuova del piano — è così che non le viene
     * richiesto una seconda volta — e da quel momento lo storico la rileggeva come un esercizio
     * previsto. Il segno che si voleva vedere spariva proprio rispondendo «sì».
     */
    @Column(name = "added_during_session", nullable = false)
    private boolean addedDuringSession;

    @Column(name = "position", nullable = false)
    private short position;

    @Column(name = "exercise_name", nullable = false, length = 120)
    private String exerciseName;

    /**
     * L'esercizio del catalogo che è, o null per un nome libero (V139, 04/10): copiato dalla scheda, o scritto da
     * {@code CatalogLink} per un esercizio aggiunto in palestra. I record lo raggruppano: «Panca piana» e
     * «Bench press» sono un esercizio solo. <b>Vale solo finché non è sostituito</b>: dopo una sostituzione con
     * uno più leggero resta quello della scheda, e chi lo legge guarda {@code replaced_from IS NULL}, come
     * {@link #countsForThePlan}.
     */
    @Column(name = "catalog_id", length = 80)
    private String catalogId;

    /**
     * Tolto per questa seduta, di proposito: gambe pesanti il giorno prima di una corsa dura.
     *
     * <p>Non cancellato: un esercizio della scheda resta nella seduta anche quando non si fa, perché
     * il coach legge che è stato saltato (vedi {@link #isAddedDuringSession}). Qui legge anche perché.
     */
    @Column(name = "left_out", nullable = false)
    private boolean leftOut;

    /** Il nome della scheda, quando in questa seduta l'esercizio è stato sostituito con uno più leggero. */
    @Column(name = "replaced_from", length = 120)
    private String replacedFrom;

    /**
     * La scelta davanti all'avviso del dolore (V144, 06/10): null non ha scelto, FALSE ha tenuto il carico, TRUE l'ha
     * alleggerito in questo allenamento, con «Abbassa» o, a «Termina», facendolo più leggero a mano ({@link #closeUnderPain}).
     * Una volta scelto non si torna indietro dall'avviso, che non c'è più (06/11): l'esercizio resta fuori dalla scheda
     * ({@link #countsForThePlan}).
     */
    @Column(name = "pain_eased")
    private Boolean painEased;

    /** «Braccio singolo» / «Gamba singola» ticked (V280, 10/12): every set is ticked once per side, reps are per side. */
    @Column(name = "single_limb", nullable = false)
    private boolean singleLimb;

    /** «Memorizza appunto» ticked (V280, 10/12): the note is kept on the exercise of the schedule for next times. */
    @Column(name = "note_kept", nullable = false)
    private boolean noteKept;

    /** The variant it is done in today (V302, 23/12), or null: a history of its own ({@code ExerciseKey}). */
    @Column(name = "variant", length = ExerciseVariant.MAX)
    private String variant;

    public String getVariant() {
        return variant;
    }

    /** Sets the variant as {@link ExerciseVariant#clean} stores it; empty is no variant. */
    public void variant(String typed) {
        this.variant = ExerciseVariant.clean(typed);
    }

    /** Which exercise it is for the history: the key of the records. */
    public app.myono.dto.ExerciseKey key() {
        return app.myono.dto.ExerciseKey.ofLine(catalogId, exerciseName, variant);
    }

    /** The muscle group the athlete chose for an exercise the catalogue does not know (V281, 10/12); null until then. */
    @Column(name = "muscle", length = 20)
    private String muscle;

    /**
     * La nota dell'atleta su questo esercizio. <b>Si legge e non si scrive più.</b>
     *
     * <p>Il campo per scriverla è stato tolto dalla schermata dell'allenamento — <i>"togli la
     * possibilità di aggiungere una serie mentre la scheda è in esecuzione e la nota"</i> — e con
     * lui l'endpoint e il metodo che ci scriveva. La colonna resta, e resta piena: quello che era
     * già stato scritto si continua a leggere nello storico e lo legge il coach
     * ({@code GymCoachPrompt}, e il riassunto della seduta). Cancellarla perché non se ne scrivono
     * di nuove vorrebbe dire far sparire quello che l'atleta aveva detto.
     */
    @Column(name = "note", length = 500)
    private String note;

    // La colonna ai_feedback (V12) non è più mappata: era il commento di «Chiedi al coach» sotto l'esercizio, tolto il
    // 02/11 («lascia solo commento alla fine»). I commenti già scritti restano nel database finché Luca non decide.

    /**
     * How much the coach raised this exercise's load when the workout started, or null when it did
     * not. Non-null is what draws the "sali di carico" badge — la freccia accanto al nome; {@link #coachRaiseConfirmed} says whether the
     * athlete has answered the confirmation yet.
     */
    @Column(name = "coach_raise_step_kg", precision = 4, scale = 1)
    private BigDecimal coachRaiseStepKg;

    /** Null while the raise is still awaiting the athlete's confirmation; true once accepted. */
    @Column(name = "coach_raise_confirmed")
    private Boolean coachRaiseConfirmed;

    /**
     * «Memorizza per prossime sedute», spuntata (V125, 29/09). Quello che l'allenamento finito ne fa lo
     * decide {@code WorkoutSessionService}: le serie aggiunte e fatte entrano in fondo alla voce della
     * scheda, o l'esercizio aggiunto entra nella scheda con le sue serie - come gli incrementi di carico,
     * alla fine e non subito.
     */
    @Column(name = "keep_in_plan", nullable = false)
    private boolean keepInPlan;

    /**
     * Quando l'esercizio si è concluso (V169, 21/10; dal 24/10 con la spunta dell'ultima serie), o null. Da lì si legge e
     * non si scrive: il servizio non lo trova più fra quelli aperti ({@code WorkoutSessionService.openExercise}).
     */
    @Column(name = "concluded_at")
    private java.time.Instant concludedAt;

    /**
     * La risposta alla domanda «L'ultima volta l'hai fatto con …: lo rifai?» (V166, 19/10): null senza risposta, poi
     * {@link PastSwapAnswer}. Serve solo a non rifare la domanda: con cosa e con quali chili lo dicono le sedute di prima.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "past_swap_answer", length = 8)
    private PastSwapAnswer pastSwapAnswer;

    /** Le risposte alla sostituzione dell'ultima volta, nell'ordine in cui si danno. */
    public enum PastSwapAnswer {
        /** Lo fa com'è nella scheda. */
        NO,
        /** L'ha sostituito di nuovo; la domanda «per sempre nella scheda?» aspetta. */
        TAKEN,
        /** Sostituito solo per oggi. */
        TODAY,
        /** Sostituito anche nella scheda: da qui la riga conta per la scheda. */
        FOREVER
    }

    /**
     * Loaded in batches, which is the difference between a page that opens and one that crawls.
     *
     * <p>An eager collection with no batching is fetched with its own query per parent: the workout
     * history, showing twelve sessions of six exercises, issued 88 queries - one for the sessions,
     * twelve for their exercise lists, and seventy-two for the sets. On a laptop with the database
     * on localhost that is 0.2 s and invisible; on a platform where the application and the database
     * are separate services, every one of those is a network round trip, and the page takes the best
     * part of a second doing nothing but waiting.
     *
     * <p>@BatchSize collapses them into an IN clause per level, so the same page costs three queries
     * instead of 88, and it keeps working as the athlete's history grows. Chosen over a join fetch
     * because it needs no query rewritten and applies to every path that loads this object - the
     * dashboard card as much as the list page.
     */
    @OneToMany(mappedBy = "exerciseLog", cascade = CascadeType.ALL, orphanRemoval = true,
            fetch = FetchType.EAGER)
    @OrderBy("position ASC")
    @BatchSize(size = 50)
    private List<WorkoutSetLog> sets = new ArrayList<>();

    protected WorkoutExerciseLog() {
        // for JPA
    }

    WorkoutExerciseLog(UUID id, WorkoutSession session, UUID planExerciseId, short position,
            String exerciseName) {
        this.id = id;
        this.session = session;
        this.planExerciseId = planExerciseId;
        // Nasce dal piano o nasce in palestra, e non cambia piu': quello che cambia e' il
        // collegamento, il giorno che l'atleta decide di tenerla.
        this.addedDuringSession = planExerciseId == null;
        this.position = position;
        this.exerciseName = exerciseName;
    }

    /**
     * Il nome di un esercizio aggiunto in palestra, che nasce «Nuovo esercizio».
     *
     * <p>Solo per quelli: un esercizio della scheda si chiama come nella scheda, e si rinomina lì.
     * Senza, un esercizio aggiunto restava «Nuovo esercizio» per sempre - nello storico, nelle
     * note che il coach legge e nei massimali, dove tutti gli esercizi aggiunti diventavano un record
     * solo (scan, giro 3, M-5).
     */
    public void rename(String name) {
        if (addedDuringSession) {
            this.exerciseName = name;
        }
    }

    /** Appends one logged set, copied from the matching template set. */
    public WorkoutSetLog addSet(UUID id, String reps, BigDecimal weightKg, Short restSeconds) {
        WorkoutSetLog set = new WorkoutSetLog(id, this, nextPosition(), reps, weightKg, restSeconds);
        sets.add(set);
        return set;
    }

    /**
     * Appends one logged set copied from a template set whose rest is a range, «90/120»: the timer starts from the
     * shorter, and the tracker says the range above the box (01/11).
     */
    public WorkoutSetLog addSet(UUID id, String reps, BigDecimal weightKg, Short restSeconds, Short restUpToSeconds) {
        WorkoutSetLog set = addSet(id, reps, weightKg, restSeconds);
        set.planUpTo(restUpToSeconds);
        return set;
    }

    /**
     * Appends an empty set the schedule never asked for, for the athlete to fill in.
     *
     * <p>Its planned columns stay empty, which is the whole difference: a set nobody planned has
     * nothing to deviate from, and the tracker draws no "PIANO" beside it. Empty because the only
     * callers are an exercise added during the session, which starts with one blank row, and its
     * «+ Aggiungi serie», which appends the next; the repetitions, the load and the rest are what
     * the athlete types.
     */
    public WorkoutSetLog addEmptySet(UUID id) {
        WorkoutSetLog set = new WorkoutSetLog(id, this, nextPosition(), null, null, null, false);
        sets.add(set);
        return set;
    }

    /**
     * «Copia serie precedente» (21/12, Luca): a set added during the workout with the last set's repetitions, load and rest,
     * not ticked. Like {@link #addEmptySet} it has no plan, so it never reads as performed to plan.
     */
    public WorkoutSetLog copyLastSet(UUID id) {
        if (sets.isEmpty()) {
            return addEmptySet(id);
        }
        WorkoutSetLog last = sets.get(sets.size() - 1);
        WorkoutSetLog set = new WorkoutSetLog(id, this, nextPosition(), last.getReps(), last.getWeightKg(),
                last.getRestSeconds(), false);
        sets.add(set);
        return set;
    }

    /**
     * Toglie una serie aggiunta in seduta e non ancora spuntata, e non l'ultima rimasta. Le serie che restano tengono la loro
     * posizione: il numero che si legge è il posto nell'elenco, e la serie nuova prende il massimo più uno.
     *
     * @return whether the set was taken away
     */
    public boolean removeAddedSet(UUID setId) {
        if (sets.size() <= 1) {
            return false;
        }
        return sets.removeIf(set -> set.getId().equals(setId) && set.isAddedDuringSession() && !set.isCompleted());
    }

    /**
     * Concluso: da qui l'esercizio non si modifica più (Luca, 21/10: <i>«tutti i valori dell'esercizio chiuso diventano non
     * modificabili»</i>). Dal 24/10 succede quando si spunta l'ultima serie ({@link #everySetTicked}): <i>«Concludi e salva
     * esercizio è superfluo, l'esercizio è considerato terminato quando ha spuntato tutte le serie»</i>. Il bottone non
     * c'è più, e con lui la pulizia delle righe aggiunte rimaste vuote: con tutte le serie spuntate non ce n'è nessuna, e
     * una riga vuota ma spuntata - un corpo libero senza numeri - è fatta, e resta.
     */
    public void conclude(java.time.Instant at) {
        this.concludedAt = at;
    }

    /**
     * Di nuovo aperto: una spunta tolta su un esercizio concluso lo riapre (Luca, 24/10: «Se tolgo una spunta si
     * riapre»). Con la chiusura alla spunta dell'ultima serie, una spunta sbagliata chiudeva l'esercizio con i numeri da
     * correggere; la spunta di nuovo su tutte lo richiude.
     */
    public void reopen() {
        this.concludedAt = null;
    }

    /** Tutte le serie spuntate: l'esercizio è terminato (24/10). Un esercizio senza serie no. */
    public boolean everySetTicked() {
        return !sets.isEmpty() && sets.stream().allMatch(WorkoutSetLog::isCompleted);
    }

    /** Concluso: si legge e non si scrive. */
    public boolean isConcluded() {
        return concludedAt != null;
    }

    /**
     * Se sotto questo esercizio c'e' qualcosa da tenere per le prossime sedute: e' un esercizio
     * aggiunto in palestra, o uno della scheda con almeno una serie aggiunta. Su uno della scheda senza
     * serie in piu' non c'e' niente di nuovo, e la riga «Memorizza» non compare.
     */
    public boolean offersToKeep() {
        // Un esercizio sostituito per oggi non si tiene: i suoi numeri sono di un giorno solo (Luca, 08/10).
        return replacedFrom == null
                && (addedDuringSession || sets.stream().anyMatch(WorkoutSetLog::isAddedDuringSession));
    }

    /** La spunta «Memorizza per prossime sedute», messa o tolta. */
    public void keepInPlan(boolean keep) {
        this.keepInPlan = keep;
    }

    public boolean isKeptInPlan() {
        return keepInPlan;
    }

    public String getMuscle() {
        return muscle;
    }

    public void muscle(String muscle) {
        this.muscle = muscle;
    }

    public boolean isNoteKept() {
        return noteKept;
    }

    public void noteKept(boolean kept) {
        this.noteKept = kept;
    }

    public boolean isSingleLimb() {
        return singleLimb;
    }

    /**
     * Ticks or unticks «Braccio singolo» / «Gamba singola». Each set keeps whether it is done: a done set has both sides
     * done, an undone one neither, so switching never turns a set done or undone behind the athlete's back.
     */
    public void singleLimb(boolean single) {
        if (single == singleLimb) {
            return;
        }
        this.singleLimb = single;
        sets.forEach(WorkoutSetLog::sidesFollowTheTick);
    }

    private short nextPosition() {
        return (short) (sets.stream().mapToInt(WorkoutSetLog::getPosition).max().orElse(0) + 1);
    }

    /** The set logged at this id, or empty when it belongs to a different exercise. */
    public Optional<WorkoutSetLog> set(UUID setLogId) {
        return sets.stream().filter(s -> s.getId().equals(setLogId)).findFirst();
    }

    /**
     * Scrive la nota dell'atleta su questo esercizio.
     *
     * <p>Il campo che la scriveva era stato tolto dalla schermata dell'allenamento, e la colonna
     * era rimasta perché quello che c'era scritto si legge ancora — nello storico e in due prompt
     * del coach. Una colonna che si legge e non si scrive è metà di una funzione: <i>"se adibisce
     * la colonna per le note esercizio ci deve essere anche il campo a front-end"</i>.
     */
    public void updateNote(String note) {
        this.note = note;
    }

    /** Whether any set of this exercise was actually done differently from what was planned. */
    public boolean hasDeviation() {
        return sets.stream().anyMatch(WorkoutSetLog::isDeviated);
    }

    /** Tolto per oggi. Si rimette con {@link #putBack}. */
    public void leaveOut() {
        this.leftOut = true;
    }

    public void putBack() {
        this.leftOut = false;
    }

    /**
     * Lo stesso posto nella seduta, un esercizio più leggero.
     *
     * <p>I pesi della scheda erano per l'esercizio di prima - venti chili di squat non sono venti chili
     * di goblet squat - quindi si svuotano; ripetizioni e recuperi restano, sono il ritmo della seduta.
     */
    public void replaceWith(String lighter) {
        if (lighter == null || lighter.isBlank()) {
            return;
        }
        if (replacedFrom == null) {
            this.replacedFrom = exerciseName;
        }
        this.exerciseName = lighter.strip().length() > 120 ? lighter.strip().substring(0, 120)
                : lighter.strip();
        this.leftOut = false;
        sets.forEach(WorkoutSetLog::forgetWeight);
    }

    /**
     * Le serie di oggi per un esercizio messo al posto di un altro (Luca, 08/10: <i>«inserisce i nuovi rep, carichi e rest»</i>):
     * quante, e le ripetizioni, il carico e il recupero di quelle ancora da fare.
     *
     * <p>Le serie già spuntate non si toccano, né si tolgono: sono state fatte. Quelle in più si aggiungono vuote e segnate come
     * aggiunte in seduta (nessuna scheda le ha chieste); quelle in meno si tolgono dalla fine, solo se non spuntate. Ripetizioni
     * e recupero nulli lasciano quello che c'era; il carico nullo lo svuota, perché quello di prima era di un altro esercizio.
     * Nulla di tutto questo entra nella scheda né nei trend: la riga è sostituita ({@link #countsForThePlan}).
     *
     * @param count quante serie in tutto, o null per lasciare quante sono
     */
    public void shapeSets(java.util.function.Supplier<UUID> newId, Integer count, String reps, BigDecimal weightKg,
            Short restSeconds) {
        int target = count == null ? sets.size() : count;
        while (sets.size() < target) {
            addEmptySet(newId.get());
        }
        while (sets.size() > target && !sets.get(sets.size() - 1).isCompleted()) {
            sets.remove(sets.size() - 1);
        }
        for (WorkoutSetLog set : sets) {
            if (!set.isCompleted()) {
                set.update(reps != null ? reps : set.getReps(), weightKg,
                        restSeconds != null ? restSeconds : set.getRestSeconds());
            }
        }
    }

    /** Torna all'esercizio della scheda, con i pesi della scheda sulle serie non ancora fatte. */
    public void undoReplace() {
        if (replacedFrom != null) {
            this.exerciseName = replacedFrom;
            this.replacedFrom = null;
            if (planExerciseId != null) {
                // Le serie scritte per l'esercizio di oggi se ne vanno, e quelle della scheda tornano com'erano.
                sets.removeIf(set -> set.isAddedDuringSession() && !set.isCompleted());
                sets.forEach(WorkoutSetLog::restorePlannedFigures);
            } else {
                sets.forEach(WorkoutSetLog::restorePlannedWeight);
            }
        }
    }

    /**
     * Se quello che si è fatto qui vale per la voce della scheda.
     *
     * <p>Un esercizio sostituito no: sedici chili di goblet squat riscritti sulla voce «Squat»
     * dimezzerebbero la scheda alla seduta dopo, e il grafico del carico mostrerebbe un crollo che
     * non c'è stato. La riga resta nella seduta, con il suo nome, e il piano non la vede.
     */
    public boolean countsForThePlan() {
        return planExerciseId != null && replacedFrom == null && !Boolean.TRUE.equals(painEased);
    }

    /**
     * «Abbassa» (lotto 2 del dolore; «Usa 50 kg» fino al 06/11): le serie non spuntate e non toccate dall'atleta passano al carico più leggero,
     * arrotondato in giù al mezzo chilo. Una serie già fatta è successa, e un carico scritto a mano è una scelta sua.
     *
     * @param keeps quanto resta del carico previsto: 0,8 o 0,5, da {@code PainAdaptation}
     */
    public void easeForPain(BigDecimal keeps) {
        easeForPain(keeps, null, false);
    }

    /** Lo scarico accettato (01/12): ogni serie da fare al carico leggero che {@code lighter} dà per il suo previsto. */
    public void lightenForTheDeload(java.util.function.UnaryOperator<BigDecimal> lighter) {
        sets.forEach(set -> set.lightenTo(set.getPlannedWeightKg() == null ? null : lighter.apply(set.getPlannedWeightKg())));
    }

    /**
     * «Abbassa» (06/11): come sopra, e dove la scheda non ha chili le serie da fare prendono il carico alleggerito
     * dell'ultima volta ({@code lastLoad}, se c'è); a corpo libero scendono le ripetizioni invece dei chili.
     */
    public void easeForPain(BigDecimal keeps, BigDecimal lastLoad, boolean bodyweight) {
        if (bodyweight) {
            sets.forEach(set -> set.easeRepsTo(keeps));
        } else {
            sets.forEach(set -> set.easeTo(keeps));
            BigDecimal fromLast = WorkoutSetLog.easedLoad(lastLoad, keeps);
            if (fromLast != null) {
                sets.forEach(set -> set.fillEased(fromLast));
            }
        }
        this.painEased = Boolean.TRUE;
    }

    /**
     * Alla fine di un allenamento, un esercizio che carica una zona che fa male ed è stato fatto più leggero senza premere
     * «Abbassa» (06/11, Davide: «se una scheda viene alleggerita non deve venire salvata così per le prossime volte ma solo per
     * quella»): un carico scritto a mano sotto quello previsto, o una serie fatta dove la scheda non aveva chili (la scheda
     * del test, che non ha bottoni con i chili). Si segna alleggerito come con «Abbassa», e {@link #countsForThePlan} lo tiene
     * fuori dalla scheda e dagli andamenti. Una scelta già fatta («Abbassa», «Decido io») resta quella.
     */
    public void closeUnderPain() {
        if (painEased != null) {
            return;
        }
        boolean lighter = sets.stream().anyMatch(set -> set.isCompleted() && (set.getPlannedWeightKg() == null
                || set.getWeightKg() != null && set.getWeightKg().compareTo(set.getPlannedWeightKg()) < 0));
        if (lighter) {
            this.painEased = Boolean.TRUE;
        }
    }

    /** «Decido io» (era «Tieni 62,5 kg»): niente cambia, e l'avviso non chiede più. Non cancella un «Abbassa» di prima. */
    public void keepForPain() {
        if (painEased == null) {
            this.painEased = Boolean.FALSE;
        }
    }

    /** La scelta davanti all'avviso del dolore: null, FALSE (tenuto), TRUE (alleggerito). */
    public Boolean getPainEased() {
        return painEased;
    }

    public boolean isLeftOut() {
        return leftOut;
    }

    public String getReplacedFrom() {
        return replacedFrom;
    }

    public PastSwapAnswer getPastSwapAnswer() {
        return pastSwapAnswer;
    }

    /** La risposta dell'atleta alla sostituzione dell'ultima volta: chi la scrive controlla prima a che punto è. */
    public void answerPastSwap(PastSwapAnswer answer) {
        this.pastSwapAnswer = answer;
    }

    /**
     * Le serie di oggi come quelle dell'ultima volta che questo esercizio ha preso il posto di quello della scheda (19/10,
     * Luca: «precaricarlo coi carichi che avevi usato»): quante, e ripetizioni, carico e recupero serie per serie. Una serie
     * già spuntata non si tocca; quelle in più si aggiungono, quelle in meno si tolgono dalla fine se non spuntate. Oltre
     * l'ultima serie di allora vale l'ultima; un valore che allora mancava lascia quello di oggi, tranne il carico, che era
     * di un altro esercizio.
     */
    public void shapeSetsLike(java.util.function.Supplier<UUID> newId, List<SetFigures> past) {
        if (past == null || past.isEmpty()) {
            return;
        }
        while (sets.size() < past.size()) {
            addEmptySet(newId.get());
        }
        while (sets.size() > past.size() && !sets.get(sets.size() - 1).isCompleted()) {
            sets.remove(sets.size() - 1);
        }
        for (int i = 0; i < sets.size(); i++) {
            WorkoutSetLog set = sets.get(i);
            if (set.isCompleted()) {
                continue;
            }
            SetFigures then = past.get(Math.min(i, past.size() - 1));
            set.update(then.reps() != null ? then.reps() : set.getReps(), then.weightKg(),
                    then.restSeconds() != null ? then.restSeconds() : set.getRestSeconds());
        }
    }

    /** Ripetizioni, carico e recupero di una serie, come si scrivono su una riga. */
    public record SetFigures(String reps, BigDecimal weightKg, Short restSeconds) {
    }

    /**
     * L'esercizio messo al suo posto diventa quello della scheda («per sempre», 19/10): la riga non è più una sostituzione,
     * e da qui conta per la voce ({@link #countsForThePlan}) - a «Termina» i suoi chili vanno nella scheda.
     */
    public void becomesThePlanEntry() {
        this.replacedFrom = null;
    }

    /**
     * Se questo esercizio è stato aggiunto durante l'allenamento invece che copiato dalla scheda.
     *
     * <p>È come si è nati, e non cambia più: lo storico lo dice anche su un esercizio che poi è
     * stato tenuto nella scheda — <i>"ovviamente nello storico devo vedere che era un esercizio
     * aggiunto durante l'allenamento"</i>.
     *
     * <p>Da non confondere con {@link #getPlanExerciseId()}, che è l'altra domanda: <b>questa riga
     * è collegata a una voce della scheda?</b> Quella decide chi viene offerto per essere tenuto
     * alla fine e di chi si riscrivono i valori nel piano; questa decide solo cosa si legge.
     */
    public boolean isAddedDuringSession() {
        return addedDuringSession;
    }

    /** The workout this exercise belongs to: its schedule and its day tell the coach what "last time" was. */
    public WorkoutSession getSession() {
        return session;
    }

    public UUID getPlanExerciseId() {
        return planExerciseId;
    }

    /**
     * Attaches an added exercise to the schedule entry just created for it.
     *
     * <p>Called once, when the workout closes with «Memorizza per prossime sedute» ticked. It is what
     * stops the same exercise being added to the schedule a second time, and it is what lets the next
     * workout's write-back find it.
     *
     * <p>Guarded so it only ever goes from null to a value, never between two values: nothing should
     * be able to re-point a planned exercise at a different schedule entry. Keeping it is the one
     * legitimate transition, and it happens once.
     */
    public void linkToPlanExercise(UUID planExerciseId) {
        if (this.planExerciseId == null) {
            this.planExerciseId = planExerciseId;
        }
    }

    /**
     * Applies the coach's suggested increase to this exercise at the start of a workout: every set's
     * load goes up by {@code stepKg}, and the exercise is marked as raised and awaiting the athlete's
     * confirmation. Does nothing for a null or non-positive step.
     */
    public void suggestRaise(BigDecimal stepKg) {
        if (stepKg == null || stepKg.signum() <= 0) {
            return;
        }
        this.coachRaiseStepKg = stepKg;
        this.coachRaiseConfirmed = null;
        sets.forEach(set -> set.shiftLoad(stepKg));
    }

    /**
     * I carichi nuovi dal test di forza, applicati con «Applica» (03/11): ogni serie sposta il suo carico di {@code delta},
     * con quello fatto finché l'atleta non l'ha cambiato. Le ripetizioni e le serie restano.
     */
    public void shiftForTest(BigDecimal delta) {
        if (delta != null && delta.signum() != 0) {
            sets.forEach(set -> set.shiftLoad(delta));
        }
    }

    /** Il carico del test di forza sulle serie che non ne avevano (26/11, proposta A): le altre restano. */
    public void loadFromTest(BigDecimal kg) {
        sets.forEach(set -> set.loadFromTest(kg));
    }

    /** The athlete keeps the heavier load: the badge stays, the prompt goes. */
    public void confirmRaise() {
        if (coachRaiseStepKg != null) {
            this.coachRaiseConfirmed = Boolean.TRUE;
        }
    }

    /**
     * The athlete keeps the previous load: every set drops back by the step, and the raise is erased
     * so no badge remains for an increase that did not happen.
     */
    public void declineRaise() {
        if (coachRaiseStepKg == null) {
            return;
        }
        BigDecimal step = coachRaiseStepKg;
        sets.forEach(set -> set.shiftLoad(step.negate()));
        this.coachRaiseStepKg = null;
        this.coachRaiseConfirmed = null;
    }

    /** True when the coach raised this exercise's load — draws the badge, whether confirmed or not. */
    public boolean wasRaisedByCoach() {
        return coachRaiseStepKg != null;
    }

    /** True while a raise is still waiting for the athlete to confirm or decline it. */
    public boolean isRaisePending() {
        return coachRaiseStepKg != null && coachRaiseConfirmed == null;
    }

    /** The increment the coach added, for the confirmation prompt; null when none. */
    public BigDecimal getCoachRaiseStepKg() {
        return coachRaiseStepKg;
    }

    public UUID getId() {
        return id;
    }

    public short getPosition() {
        return position;
    }

    public String getExerciseName() {
        return exerciseName;
    }

    /** L'esercizio del catalogo che è, o null: vedi il campo. */
    public String getCatalogId() {
        return catalogId;
    }

    /** Collega l'esercizio al catalogo, o lo scollega con null. Chi decide è {@code CatalogLink}. */
    public void linkToCatalog(String catalogId) {
        this.catalogId = catalogId;
    }

    public String getNote() {
        return note;
    }

    /**
     * Le serie, in sola lettura: la lista è mappata con {@code orphanRemoval}, e una riga tolta da fuori sarebbe una riga
     * cancellata al commit. La cambiano solo i metodi di questa classe ({@code AChildListIsReadOnlyOutsideItsEntityTest}).
     */
    public List<WorkoutSetLog> getSets() {
        return java.util.Collections.unmodifiableList(sets);
    }
}
