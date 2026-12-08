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
import java.time.LocalTime;
import java.util.UUID;

/**
 * A session the athlete intends to do, on a day.
 *
 * <p>The third kind of training this application stores, and it needed its own table. An
 * {@link Activity} is a session that happened and was measured. A {@link TrainingPlan} is a gym
 * routine with no date at all — "Push Day", done whenever. This is dated intent: Thursday, easy
 * 8 km. It can point at a routine without being one.
 *
 * <p>Until this existed, every part of the application that wanted to talk about the future had to
 * infer it from a weekly target, and the coach was explicitly forbidden from naming a day — a
 * sentence about "your session at six" assembled out of a weekly subtraction is the coach telling
 * the athlete something nobody told it. A row here is somebody actually saying it.
 *
 * <p><b>A local day, not an instant.</b> {@code plannedOn} is a {@link LocalDate} and
 * {@code plannedAt} an optional {@link LocalTime}, both in the athlete's own calendar. A plan for
 * Thursday is Thursday wherever they are; an instant would land on Wednesday or Friday depending on
 * the zone it was read in. This is the exact opposite of an activity, where the instant is the fact
 * and the calendar day is derived from it.
 *
 * <p><b>The time is optional</b> because "Thursday, long run" is how people plan. A required time
 * would put an hour nobody chose into the row, and then onto the athlete's screen and into the
 * coach's mouth.
 */
@Entity
@Table(name = "planned_sessions")
public class PlannedSession implements org.springframework.data.domain.Persistable<UUID> {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    /**
     * Whether this row has never been written. The id is assigned in the constructor, and to Spring
     * Data an id present means "it exists": {@code save} did a {@code merge}, and Hibernate read the
     * row before inserting it - one {@code SELECT} per session, some eighty opening a programme
     * (scan, giro 3, S-174). True for a session built here, false once loaded or written.
     */
    @jakarta.persistence.Transient
    private boolean fresh = true;

    @jakarta.persistence.PostLoad
    @jakarta.persistence.PostPersist
    void written() {
        this.fresh = false;
    }

    @Override
    public boolean isNew() {
        return fresh;
    }

    /** Tenant key, never updatable: a session cannot change whose week it is in. */
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "sport_type", nullable = false, length = 30)
    private SportType sport;

    @Column(name = "planned_on", nullable = false)
    private LocalDate plannedOn;

    /** The athlete's own local time, or null when they only committed to a day. */
    @Column(name = "planned_at")
    private LocalTime plannedAt;

    /**
     * What the session is meant to be. Both optional, and at most one is the point of any one
     * session: kilometres for a run, minutes for an hour in the gym. Neither is still a plan —
     * "Thursday, legs" is a useful thing to have written down.
     */
    @Column(name = "distance_km", precision = 5, scale = 1)
    private BigDecimal distanceKm;

    @Column(name = "duration_min")
    private Short durationMin;

    /**
     * Le stazioni di una seduta di Hyrox, da 1 a 8 (V141, Luca, 05/10: <i>«Hyrox numero di stazioni»</i>). Nulla per
     * ogni altra disciplina: la tiene solo chi descrive una seduta di Hyrox dal foglio.
     */
    @Column(name = "stations")
    private Short stations;

    /**
     * I chilometri di corsa dentro una seduta di Hyrox presa dal catalogo (V254): {@code distanceKm} conta anche i metri
     * delle stazioni, questi solo la corsa. Fatta la seduta, contano nei chilometri di corsa della settimana (Luca, 25/11:
     * <i>«Allenamento hyrox se ci sono km di corsa deve contarli»</i>). Nulli per ogni altra seduta.
     */
    @Column(name = "run_km", precision = 5, scale = 1)
    private BigDecimal runKm;

    /**
     * Il blocco di preparazione da cui questa seduta è stata scritta, quando viene da uno.
     *
     * <p>Nulla per la maggioranza: una seduta scritta a mano o accettata dalla proposta del coach non
     * viene da nessun blocco. Esiste per poter <b>risalvare</b> un programma senza raddoppiare
     * l'agenda — con l'origine sulla riga, salvare di nuovo vuol dire sostituire invece di
     * aggiungere.
     */
    @Column(name = "macro_cycle_id")
    private UUID macroCycleId;

    /**
     * The gym routine to follow, when the session is one.
     *
     * <p>The id rather than a {@code @ManyToOne}: the only thing ever wanted from it is the name, one
     * per row, and an association here would either be lazy — a rendering error with
     * {@code open-in-view} off — or eager, fetching a whole routine with its exercises and sets to
     * print a heading.
     */
    @Column(name = "plan_id")
    private UUID planId;

    /**
     * Il giorno per cui un piano di schede ha scritto la seduta (V150), o null per ogni altra. La seduta si sposta, questo
     * no: e' cosi' che la pagina del piano sa quale posto della settimana tipo e' rimasto fuori, e che riscrivendo il
     * piano non rimette una seduta che l'atleta ha gia' spostato.
     */
    @Column(name = "plan_day", updatable = false)
    private LocalDate planDay;

    /**
     * Se l'atleta l'ha spostata, cambiata o riaperta (V152). «Modifica il piano» e una scheda cambiata riscrivono solo
     * le sedute da fare che nessuno ha toccato: una seduta spostata a giovedi' resta a giovedi'.
     */
    @Column(name = "touched", nullable = false)
    private boolean touched;

    /**
     * Se l'atleta l'ha spostata su un altro giorno dopo la nascita (V171): trascinata, cambiata dal foglio o spostata dal
     * coach. {@link #touched} non basta, perche' lo dice anche una nota cambiata. La notte le conta per disciplina, e
     * «sposta spesso le sedute» diventa un'abitudine (Luca, 22/10).
     */
    @Column(name = "moved", nullable = false)
    private boolean moved;

    /**
     * Se l'ultimo giorno l'ha scelto l'atleta nell'agenda (V185): trascinata, «Sposta», «l'ho spostata». Il coach e la
     * settimana riorganizzata lo spengono, perché il giorno nuovo è il loro. «Applica» di «Ripianifica» chiede prima di
     * spostarla (Luca, 30/10: «hai spostato manualmente delle sedute, vuoi spostarle o preferisci lasciarle così?»):
     * {@link #moved} non basta, lo accende anche chi la sposta per lui.
     */
    @Column(name = "moved_by_hand", nullable = false)
    private boolean movedByHand;

    /**
     * Se il piano che l'ha scritta la conta dura (V265, 30/11): una palestra senza scheda ha il tipo {@code STRENGTH},
     * pesante o leggera, e dalla riga sola non si capiva. Nullo per le sedute scritte a mano e per quelle di prima.
     */
    @Column(name = "hard")
    private Boolean hard;

    /**
     * Il giorno da cui l'atleta l'ha spostata a mano la prima volta (V265, 30/11): una riscrittura del piano la tiene, e la
     * conta nella settimana da cui è partita. Nullo per le altre.
     */
    @Column(name = "moved_from")
    private LocalDate movedFrom;

    /**
     * Se i km di questa seduta saltata sono già stati ripresi su un'altra (V187, M1 del 30/10): la riconciliazione li conta una
     * volta sola, o ogni anteprima dopo allungherebbe di nuovo gli stessi lenti.
     */
    @Column(name = "volume_recovered", nullable = false)
    private boolean volumeRecovered;

    /**
     * Una seduta di una scheda dell'atleta in una settimana di scarico di un piano (V195, 03/11): «Esegui» di quella scheda,
     * quel giorno, propone i carichi più leggeri ({@code WorkoutSessionService.start}). Lo scrive il piano alla nascita
     * della riga; spostata, la seduta se lo porta dietro.
     */
    @Column(name = "lighter", nullable = false)
    private boolean lighter;

    @Column(name = "note", length = 300)
    private String note;

    /**
     * Il nome di uno sport che l'app non ha, scritto dall'atleta («Motocross»): solo per {@link SportType#OTHER}, null per gli
     * altri (08/11, V222). Le carte, il calendario e il coach lo dicono al posto di «Altro».
     */
    @Column(name = "sport_name", length = 40)
    private String sportName;

    /**
     * Che seduta e': ripetute, lungo, lento, forza.
     *
     * <p>Scritto dal generatore del programma, che lo sa; nullo per le sedute scritte a mano e per
     * quelle nate prima di V106, per le quali lo ricava {@code WeekRearranger.kindOf}. Serve a
     * riorganizzare la settimana: un lento si accorcia, le ripetute non si mettono il giorno dopo
     * un lungo, e dalla sola disciplina non si distinguono.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "session_kind", length = 16)
    private SessionKind sessionKind;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private PlannedStatus status = PlannedStatus.PLANNED;

    /** The workout that fulfilled it, set by matching rather than by the athlete ticking a box. */
    @Column(name = "done_activity_id")
    private UUID doneActivityId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected PlannedSession() {
        // JPA.
    }

    /**
     * A new session belonging to an athlete, described immediately afterwards.
     *
     * <p>Only the tenant here, because that is the one field that can never change; everything else
     * arrives from a form and is set by {@link #describe} — the same method an edit goes through, so
     * creating and correcting cannot drift into two different sets of rules.
     */
    public PlannedSession(UUID userId) {
        this.id = UUID.randomUUID();
        this.userId = userId;
    }

    /**
     * Moves or re-describes the session.
     *
     * <p>One method rather than a setter each, because the update always arrives as a whole form and
     * a half-applied change — the new day with the old distance — is not a state the athlete asked
     * for.
     */
    public void describe(SportType sport, LocalDate plannedOn, LocalTime plannedAt,
            BigDecimal distanceKm, Short durationMin, UUID planId, String note) {
        describe(sport, plannedOn, plannedAt, distanceKm, durationMin, planId, note, null);
    }

    /** Lo stesso, con le stazioni di una seduta di Hyrox: solo il foglio dell'atleta le scrive. */
    public void describe(SportType sport, LocalDate plannedOn, LocalTime plannedAt,
            BigDecimal distanceKm, Short durationMin, UUID planId, String note, Short stations) {

        // Riscritta da un modulo dopo la nascita: e' dell'atleta, e il piano che l'ha scritta non la rifa' (V152).
        if (!fresh) {
            this.touched = true;
            this.moved |= plannedOn != null && !plannedOn.equals(this.plannedOn);
        }
        this.stations = stations;
        this.sport = sport;
        this.plannedOn = plannedOn;
        this.plannedAt = plannedAt;
        this.distanceKm = distanceKm;
        this.durationMin = durationMin;
        this.planId = planId;
        this.note = note;
        this.updatedAt = Instant.now();
    }

    /** Il giorno da cui l'atleta l'ha spostata a mano la prima volta, o null (V265). */
    public LocalDate getMovedFrom() {
        return movedFrom;
    }

    /** Come il piano che la scrive la conta: dura o no (V265). */
    public void markHard(boolean hard) {
        this.hard = hard;
    }

    /** Se il piano che l'ha scritta la conta dura, o null: scritta a mano, o prima della V265. */
    public Boolean getHard() {
        return hard;
    }

    /** Che seduta e', detto da chi la scrive. Solo il generatore del programma lo sa. */
    public void classify(SessionKind kind) {
        this.sessionKind = kind;
    }

    public SessionKind getSessionKind() {
        return sessionKind;
    }

    /**
     * La stessa seduta, piu' corta (o di nuovo com'era, tornando indietro).
     *
     * <p>I chilometri, come {@link #moveTo} tocca solo il giorno: e' quello che fa una riorganizzazione della settimana
     * quando un lento finisce il giorno prima delle ripetute, o un dolore che la riduce. E la nota li segue (13/10): il
     * piano l'ha scritta con il numero di allora, e la carta diceva «Fondo lento · 5 km @ 5:48» sopra a «Chilometri 4
     * km», con il coach che rispondeva «4 km, non 5». Il primo numero seguito da «km» uguale ai chilometri di prima
     * diventa quello nuovo - il primo e' quello del titolo; «gli ultimi 2 km» di un lungo restano - e niente altro.
     *
     * @param locale la lingua della nota, per la virgola di un mezzo chilometro («3,5 km», «3.5 km»)
     */
    public void resize(BigDecimal km, java.util.Locale locale) {
        this.touched = true;
        this.note = kmInNote(note, distanceKm, km, locale);
        this.distanceKm = km;
        this.updatedAt = Instant.now();
    }

    /** La nota con {@code before} km scritti {@code after}, la prima volta che compaiono; com'era se non ci sono. */
    static String kmInNote(String note, BigDecimal before, BigDecimal after, java.util.Locale locale) {
        if (note == null || before == null || after == null || before.signum() <= 0) {
            return note;
        }
        String plain = before.stripTrailingZeros().toPlainString();
        // Il numero intero, non la coda di un altro (15 non e' 5) ne' un passo («5:48/km» non e' «48/km»).
        java.util.regex.Matcher found = java.util.regex.Pattern.compile("(?<![\\d.,:/])("
                + java.util.regex.Pattern.quote(plain) + "|" + java.util.regex.Pattern.quote(plain.replace('.', ','))
                + ")(?=\\s?km\\b)").matcher(note);
        if (!found.find()) {
            return note;
        }
        char separator = java.text.DecimalFormatSymbols.getInstance(locale == null ? java.util.Locale.ITALIAN : locale)
                .getDecimalSeparator();
        String written = after.stripTrailingZeros().toPlainString().replace('.', separator);
        return note.substring(0, found.start(1)) + written + note.substring(found.end(1));
    }

    /** La durata nuova, per una seduta che si accorcia senza km (un dolore, 05/10). */
    public void resizeMinutes(int minutes) {
        this.touched = true;
        this.durationMin = (short) minutes;
        this.updatedAt = Instant.now();
    }

    /** La segna come seduta della settimana di scarico: solo alla scrittura, dal piano. */
    public void lightenTheLoads() {
        this.lighter = true;
    }

    /** Se è la seduta di una scheda dell'atleta in una settimana di scarico (V195). */
    public boolean isLighter() {
        return lighter;
    }

    /**
     * La seduta si esegue con questa scheda (06/11): la seduta del test di forza di un piano, che nasce senza scheda dal
     * generatore, prende quella del test ({@code StrengthTestCard}); e dal 24/11 la seduta di Hyrox o di CrossFit presa dal
     * catalogo degli allenamenti prende la sua ({@code CatalogCards}). Solo su una riga nuova, prima di salvarla.
     */
    public void openWith(UUID cardId) {
        this.planId = cardId;
    }

    /** I chilometri di corsa dentro la seduta, vedi {@link #getRunKm}. Solo su una riga nuova, prima di salvarla. */
    public void runInside(BigDecimal km) {
        this.runKm = km;
    }

    /** I chilometri di corsa dentro una seduta di Hyrox presa dal catalogo, o null. */
    public BigDecimal getRunKm() {
        return runKm;
    }

    /** Segna da quale blocco viene. Solo alla scrittura: una seduta non cambia origine. */
    public void writtenBy(UUID cycleId) {
        this.macroCycleId = cycleId;
    }

    /** Segna il piano di schede che l'ha scritta, e per quale giorno della sua settimana tipo (V150). */
    public void writtenBy(UUID cycleId, LocalDate planDay) {
        this.macroCycleId = cycleId;
        this.planDay = planDay;
    }

    public LocalDate getPlanDay() {
        return planDay;
    }

    /** Se l'atleta l'ha spostata, cambiata o riaperta: una riscrittura del piano non la rifa'. */
    public boolean isTouched() {
        return touched;
    }

    public boolean isMoved() {
        return moved;
    }

    public boolean isMovedByHand() {
        return movedByHand;
    }

    public boolean isVolumeRecovered() {
        return volumeRecovered;
    }

    /** I km di questa seduta saltata ripresi altrove (il passo RECOVERED), o rimessi da contare (il suo inverso). */
    public void markVolumeRecovered(boolean recovered) {
        this.volumeRecovered = recovered;
    }

    /**
     * Dimentica il blocco, e resta.
     *
     * <p>L'unico caso in cui l'origine si perde, ed è l'eccezione che conferma la regola scritta
     * sopra: il piano viene <b>eliminato</b>, e questa seduta è una di quelle che l'atleta ha
     * davvero eseguito. Cancellare un piano non può disfare un allenamento fatto — la riga resta
     * nello storico e smette solo di appartenere a qualcosa che non esiste più.
     *
     * <p>Un metodo suo e non {@code writtenBy(null)} perché sono due fatti diversi, e il giorno in
     * cui qualcuno vieterà di cambiare origine dopo la scrittura questo deve restare possibile.
     */
    public void forgetTheCycle() {
        this.macroCycleId = null;
    }

    public UUID getMacroCycleId() {
        return macroCycleId;
    }

    /**
     * Records that a workout fulfilled this session.
     *
     * <p>Idempotent on purpose: the same activity can be announced twice — an import and its
     * webhook — and the second announcement must not overwrite the link with itself and bump the
     * timestamp, because that timestamp is part of what tells the coach's advice it has gone stale.
     */
    public void fulfilledBy(UUID activityId) {
        if (status == PlannedStatus.DONE && activityId != null && activityId.equals(doneActivityId)) {
            return;
        }
        this.status = PlannedStatus.DONE;
        this.doneActivityId = activityId;
        this.updatedAt = Instant.now();
    }

    /**
     * The same session, on another day.
     *
     * <p>Its own method rather than a setter, and it changes only the day: moving a session is what
     * dragging one does, and a drag has a day and nothing else to say. Everything the athlete wrote
     * about it - the distance, the routine, the note, the hour - is untouched, which is what makes a
     * mis-drag cost nothing but a second drag.
     */
    public void moveTo(LocalDate day) {
        boolean changes = day != null && !day.equals(this.plannedOn);
        this.touched = true;
        this.moved |= changes;
        // Il giorno nuovo l'ha scelto qualcun altro (il coach, la settimana riorganizzata): non è più quello delle sue mani,
        // e il giorno da cui l'atleta l'aveva spostata non dice più niente (revisione del 30/11).
        this.movedByHand &= !changes;
        if (changes) {
            this.movedFrom = null;
        }
        this.plannedOn = day;
        this.updatedAt = Instant.now();
    }

    /** Spostata dall'atleta nell'agenda: come {@link #moveTo}, e il giorno è suo ({@link #movedByHand}). */
    public void moveByHand(LocalDate day) {
        boolean changes = day != null && !day.equals(this.plannedOn);
        // Il giorno di partenza è quello del piano, o del coach: spostata a mano due volte, resta il primo.
        LocalDate from = movedByHand && movedFrom != null ? movedFrom : this.plannedOn;
        moveTo(day);
        this.movedByHand |= changes;
        if (changes) {
            this.movedFrom = from;
        }
    }

    /**
     * Rimessa al giorno di prima da un «annulla» del coach, con il segno «spostata» com'era prima della riorganizzazione.
     *
     * <p>Revisione del 22/10: l'annulla passava da {@link #moveTo}, e il segno acceso dalla riorganizzazione restava - tre
     * annullamenti in un mese scrivevano «sposta spesso le sedute» a chi non aveva spostato niente. Lo spostamento fatto
     * dall'atleta prima resta: è il valore che si rimette.
     */
    public void moveBack(LocalDate day, boolean wasMoved) {
        this.touched = true;
        this.moved = wasMoved;
        this.plannedOn = day;
        this.updatedAt = Instant.now();
    }

    /**
     * Perche' non e' stata fatta, quando l'atleta l'ha detto.
     *
     * <p>Null finche' nessuno lo chiede, e finche' nessuno risponde. Il testo libero non e' qui: va
     * nelle note, dove il coach gia' lo legge e dove invecchia con le altre.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "skip_reason", length = 20)
    private SkipReason skipReason;

    /**
     * Quello che l'atleta ha scritto saltandola, se l'ha scritto (V129).
     *
     * <p>Qui e non in una nota: la nota copiava il motivo e la data di questa riga, e invecchiava fra
     * le altre con il segno «da ricontrollare» su una seduta che era gia' passata (03/10). Il coach la
     * legge nella riga della settimana, dove la seduta saltata gia' compare.
     */
    @Column(name = "skip_note", length = 500)
    private String skipNote;

    public SkipReason getSkipReason() {
        return skipReason;
    }

    public String getSkipNote() {
        return skipNote;
    }

    /**
     * Per quanti giorni una seduta passata si cambia ancora (Luca, 04/11: «Sedute passate nel calendario possono essere
     * modificabili per 3 giorni, dopodiché diventano definitive»). Tre giorni fa si corregge, si salta, si rimette e si
     * toglie; quattro giorni fa è com'è andata. Vale per la pagina, che toglie i comandi, e per il servizio, che li rifiuta.
     */
    public static final int DAYS_STILL_CHANGEABLE = 3;

    /**
     * Se una seduta di quel giorno è definitiva: più vecchia di {@link #DAYS_STILL_CHANGEABLE} giorni. Una regola sola per
     * la pagina ({@code PlannedSessionView.isFinal}) e per il servizio ({@code PlannedSessionService}).
     *
     * @param today il giorno dell'atleta, nel suo fuso
     */
    public static boolean isFinal(java.time.LocalDate day, java.time.LocalDate today) {
        return day != null && today != null && day.isBefore(today.minusDays(DAYS_STILL_CHANGEABLE));
    }

    /** The athlete deciding not to do it, which is a decision worth keeping rather than a delete. */
    public void skip() {
        skip(null);
    }

    /**
     * Lo stesso, con il motivo che l'atleta ha scelto il giorno dopo.
     *
     * <p>Il motivo cambia cosa se ne puo' fare: una gamba dolorante non si recupera, un imprevisto
     * forse si'. Senza, l'unica cosa possibile con un buco e' sottrarlo dal bersaglio e chiederne il
     * recupero - ed e' il difetto riferito.
     *
     * <p>Non {@link SkipReason#MOVED}: una seduta spostata non e' saltata, si sposta con
     * {@link #moveTo}. Il {@code CHECK} della colonna non lo ammette, quindi salvarlo era un 500 al
     * commit, lontano da chi l'aveva chiamato; si ferma qui (scan, giro 3, S-191).
     */
    public void skip(app.myono.model.SkipReason why) {
        skip(why, null);
    }

    /** Lo stesso, con le parole dell'atleta; null o vuote valgono niente. */
    public void skip(app.myono.model.SkipReason why, String note) {
        if (why == SkipReason.MOVED) {
            throw new IllegalArgumentException("MOVED is not a skip: the session moves, with moveTo");
        }
        this.status = PlannedStatus.SKIPPED;
        this.doneActivityId = null;
        this.skipReason = why;
        this.skipNote = note == null || note.isBlank() ? null : note.strip();
        this.updatedAt = Instant.now();
    }

    /**
     * Com'era prima di un gesto del coach in chat (08/12): quello che spostare, saltare e rimettere in programma cambiano, e
     * che «Annulla» rimette ({@link #putBack}). Un record, perché si salva sul messaggio «Fatto» come JSON.
     */
    public record Before(UUID id, LocalDate day, PlannedStatus status, UUID doneActivityId, SkipReason skipReason,
            String skipNote, boolean touched, boolean moved, boolean movedByHand, LocalDate movedFrom) {
    }

    /** Questa seduta adesso, per poterla rimettere così ({@link #putBack}). */
    public Before before() {
        return new Before(id, plannedOn, status, doneActivityId, skipReason, skipNote, touched, moved, movedByHand,
                movedFrom);
    }

    /**
     * Rimessa com'era prima del gesto del coach (08/12, «Annulla»): il giorno, lo stato e i segni. Chi chiama ha già
     * controllato che sia ancora come il gesto l'aveva lasciata; qui si scrive e basta.
     */
    public void putBack(Before before) {
        this.plannedOn = before.day();
        this.status = before.status();
        this.doneActivityId = before.doneActivityId();
        this.skipReason = before.skipReason();
        this.skipNote = before.skipNote();
        this.touched = before.touched();
        this.moved = before.moved();
        this.movedByHand = before.movedByHand();
        this.movedFrom = before.movedFrom();
        this.updatedAt = Instant.now();
    }

    /** Back to planned: an athlete who skipped by mistake, or who did it after all. */
    public void reopen() {
        this.touched = true;
        this.status = PlannedStatus.PLANNED;
        this.doneActivityId = null;
        // Il motivo se ne va con il salto: una seduta riaperta non e' piu' saltata, e lasciare la
        // categoria addosso darebbe al coach una riga che dice "infortunato" su una seduta aperta.
        this.skipReason = null;
        this.skipNote = null;
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public SportType getSport() {
        return sport;
    }

    public LocalDate getPlannedOn() {
        return plannedOn;
    }

    public LocalTime getPlannedAt() {
        return plannedAt;
    }

    public BigDecimal getDistanceKm() {
        return distanceKm;
    }

    public Short getDurationMin() {
        return durationMin;
    }

    public Short getStations() {
        return stations;
    }

    public UUID getPlanId() {
        return planId;
    }

    public String getSportName() {
        return sportName;
    }

    /** Il nome dello sport, solo per una seduta {@link SportType#OTHER}: per le altre resta null. */
    public void nameTheSport(String name) {
        String clean = cleanSportName(name);
        this.sportName = sport == SportType.OTHER ? clean : null;
    }

    /**
     * Il nome di uno sport come lo tiene l'app (08/11): lettere di ogni alfabeto, cifre, spazi e {@code - ' . & / +},
     * gli spazi ripetuti in uno, al più {@link app.myono.dto.TextLimits#OTHER_SPORT_NAME} caratteri; null se non resta
     * niente. Il nome arriva al coach dentro i dati dell'atleta: virgolette, a capo e simboli lì non servono a nessuno
     * sport, e sono la forma di un testo che prova a parlare al modello.
     */
    public static String cleanSportName(String name) {
        if (name == null) {
            return null;
        }
        String kept = name.replaceAll("[^\\p{L}\\p{M}\\p{N} \\-'.&/+]", " ").replaceAll("\\s+", " ").strip();
        if (kept.length() > app.myono.dto.TextLimits.OTHER_SPORT_NAME) {
            kept = kept.substring(0, app.myono.dto.TextLimits.OTHER_SPORT_NAME).strip();
        }
        return kept.isEmpty() ? null : kept;
    }

    public String getNote() {
        return note;
    }

    public PlannedStatus getStatus() {
        return status;
    }

    public UUID getDoneActivityId() {
        return doneActivityId;
    }

    /** Quando è nata: una seduta aggiunta dopo l'ultimo numero di un dolore la home la propone (06/10). */
    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
