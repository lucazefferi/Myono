package app.myono.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Un infortunio: cosa, da quando, e da quando è passato.
 *
 * <p><b>Un intervallo e non una data</b>, che è la ragione per cui non sta in
 * {@code athlete_events}: una gara è un punto — il 12 ottobre — un infortunio comincia, dura e
 * finisce.
 *
 * <p><b>Risolto è una data, non una spunta.</b> Una spunta direbbe «adesso sta bene» e perderebbe
 * quando è guarito, che è esattamente il numero che serve per sapere quanto è durato. Il flag si
 * ricava dalla data e non si tiene due volte: due verità sulla stessa cosa divergono sempre.
 */
@Entity
@Table(name = "athlete_injuries")
public class AthleteInjury {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "started_on", nullable = false)
    private LocalDate startedOn;

    @Column(name = "resolved_on")
    private LocalDate resolvedOn;

    @Column(name = "note", length = 1000)
    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * La zona di un infortunio nato da un dolore (V145, lotto 3 del dolore, 06/10), o null per uno scritto a parole. Con
     * la zona il consiglio in palestra continua finché non è guarito (Luca, L1); per uno scritto a parole la zona la legge
     * {@link #zones()} dal nome, e qui non si scrive.
     */
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "body_area", length = 16)
    private BodyArea bodyArea;

    /** Il lato della stessa zona, o null con lei. */
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "body_side", length = 5)
    private BodyArea.Side bodySide;

    /**
     * Ogni quanti giorni ha senso chiedere com'è adesso (16/11, V236), letto dal coach dal nome e dalla nota
     * ({@code InjuryCadenceReader}), o null: non ancora letto, o la risposta non stava nell'intervallo. Lo scrive solo la
     * lettura, con una sua query: il salvataggio dell'infortunio non lo tocca.
     */
    @Column(name = "check_every_days", insertable = false, updatable = false)
    private Short checkEveryDays;

    /**
     * Che cosa è (30/11, V266, DA-FARE §115 C): letta dal coach insieme alla cadenza, con la stessa impronta; null finché non è
     * letta. Decide per quanti giorni limita ({@link #limitsOn}).
     */
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "nature", length = 32, insertable = false, updatable = false)
    private InjuryNature nature;

    /**
     * Se l'atleta ci convive e si allena normalmente (30/11, V268, DA-FARE §115 F): da lì non alleggerisce e non porta cautele,
     * resta solo il divieto del carico pesante sulla sua zona. Lo scrive una query sua, quando l'atleta lo dice in chat.
     */
    @Column(name = "lives_with", insertable = false, updatable = false)
    private boolean livesWith;

    /**
     * Where it is on the body, for the silhouette (23/12, V300): read by the coach with the cadence and the nature, on the same
     * fingerprint; null until it is read. Not {@link #bodyArea}, which says «born from a pain» and decides the sessions.
     */
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "read_place", length = 16, insertable = false, updatable = false)
    private BodyPlace readPlace;

    /** The side the same reading gave, or null with it. */
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "read_side", length = 5, insertable = false, updatable = false)
    private BodyArea.Side readSide;

    /** L'impronta del nome e della nota su cui è stata fatta la lettura ({@link #fingerprintOf}), o null. */
    @Column(name = "check_read_of", length = 64, insertable = false, updatable = false)
    private String checkReadOf;

    protected AthleteInjury() {
        // JPA.
    }

    public AthleteInjury(UUID userId, String name, LocalDate startedOn, String note) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.name = name;
        this.startedOn = startedOn;
        this.note = note;
        this.createdAt = Instant.now();
    }

    /** Dove: la zona e il lato del dolore da cui è nato. Insieme, come vuole il CHECK di V145. */
    public void locate(BodyArea area, BodyArea.Side side) {
        this.bodyArea = area == null || side == null ? null : area;
        this.bodySide = area == null || side == null ? null : side;
    }

    public BodyArea getBodyArea() {
        return bodyArea;
    }

    /**
     * L'impronta di quello che la lettura dell'intervallo guarda: il nome e la nota, puliti. Cambia quando l'atleta li
     * cambia, e allora la lettura si rifà; uguale, non si paga di nuovo. Un'impronta e non il testo: la riga ce l'ha già.
     */
    public static String fingerprintOf(String name, String note) {
        String text = (name == null ? "" : name.strip().toLowerCase(java.util.Locale.ROOT)) + "\n"
                + (note == null ? "" : note.strip().toLowerCase(java.util.Locale.ROOT));
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is part of every JVM", impossible);
        }
    }

    /**
     * Se la lettura dell'intervallo è stata fatta sul nome e sulla nota di adesso, natura e posto sul corpo compresi: una lettura
     * di prima del 30/11, senza la natura, o di prima del 23/12, senza il posto, si rifà una volta.
     */
    public boolean checkIntervalIsCurrent() {
        return natureIsRead() && readPlace != null;
    }

    /**
     * Where the coach read it is, when the reading is of the name and the note of now and it is a place on the body; null
     * otherwise, and the silhouette falls back to the closed words ({@link #zones()}).
     */
    public BodyPlace placeRead() {
        return readPlace != null && readPlace != BodyPlace.NOWHERE && readOfNow() ? readPlace : null;
    }

    /** The side for the silhouette: the one read with the place, or the one the name says when the reading gave none. */
    public BodyArea.Side sideRead() {
        return readSide != null && readSide != BodyArea.Side.NONE ? readSide : side();
    }

    /** La natura letta, o la più prudente quando non lo è ancora ({@link InjuryNature#NEUROLOGICAL_OR_OTHER}). */
    public InjuryNature nature() {
        return natureIsRead() ? nature : InjuryNature.NEUROLOGICAL_OR_OTHER;
    }

    /**
     * Se oggi l'infortunio limita ancora la scheda e le sedute (30/11, DA-FARE §115 C): fino ai giorni della sua natura dal più
     * recente fra il suo inizio, il giorno in cui l'atleta l'ha registrato e il giorno di un dolore nuovo nella sua zona
     * ({@code painSince}, null senza). Dopo è «da allenare con attenzione». Un infortunio senza giorno d'inizio limita sempre.
     *
     * <p>Il giorno della registrazione dalla revisione del 30/11 (Luca: <i>«se io registro che ho avuto un infortunio grave al
     * gomito e non posso fare certi esercizi, il modello dovrebbe capirlo»</i>): un'ernia iniziata nel 2023 e scritta oggi era
     * già oltre i suoi giorni al primo prompt, e non toglieva niente. Il giorno è quello di UTC: su finestre da 7 a 90 giorni
     * un giorno in più o in meno a mezzanotte non cambia niente.
     */
    public boolean limitsOn(LocalDate today, LocalDate painSince) {
        if (startedOn == null || today == null) {
            return true;
        }
        LocalDate from = startedOn;
        if (createdAt != null) {
            LocalDate recorded = LocalDate.ofInstant(createdAt, java.time.ZoneOffset.UTC);
            if (recorded.isAfter(from)) {
                from = recorded;
            }
        }
        if (painSince != null && painSince.isAfter(from)) {
            from = painSince;
        }
        return today.isBefore(from.plusDays(nature().days()));
    }

    /** Ogni quanti giorni chiedere com'è adesso: la lettura, se è di adesso e ha un numero; altrimenti {@code fallback}. */
    public int checkEvery(int fallback) {
        // Sull'impronta sola, non sulla natura: una lettura di prima del 30/11 ha i suoi giorni ma non la natura, e finché non
        // si rilegge la sua cadenza resta quella (dalla revisione del 30/11: tornava a sette, e una frattura si richiedeva).
        return readOfNow() && checkEveryDays != null ? checkEveryDays : fallback;
    }

    /** Se la lettura è stata fatta sul nome e sulla nota di adesso. */
    private boolean readOfNow() {
        return checkReadOf != null && checkReadOf.equals(fingerprintOf(name, note));
    }

    /** Se la natura è stata letta sul nome e sulla nota di adesso: senza, il coach non la dice. */
    public boolean natureIsRead() {
        return nature != null && readOfNow();
    }

    /** Quando l'atleta l'ha registrato: da lì il coach l'ha spiegato. */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** Il momento in cui è stato registrato, per le prove che non passano dal database: l'orologio vero no. */
    public void recordedAt(Instant at) {
        this.createdAt = at;
    }

    /** La lettura, per le prove che non passano dal database. */
    public void readCheckInterval(Short days, String readOf) {
        this.checkEveryDays = days;
        this.checkReadOf = readOf;
    }

    /** Se l'atleta ci convive e si allena normalmente ({@link #livesWith}). */
    public boolean livesWith() {
        return livesWith;
    }

    /** «Ci convivo», per le prove che non passano dal database. */
    public void liveWith() {
        this.livesWith = true;
    }

    /** La lettura con la natura, per le prove che non passano dal database. */
    public void readCheckInterval(Short days, InjuryNature nature, String readOf) {
        readCheckInterval(days, readOf);
        this.nature = nature;
    }

    /** Where the coach read it is, for the tests that do not go through the database. */
    public void readWhere(BodyPlace place, BodyArea.Side side) {
        this.readPlace = place;
        this.readSide = side;
    }

    public BodyArea.Side getBodySide() {
        return bodySide;
    }

    /**
     * Le zone che l'infortunio tocca: la sua, quando è nato da un dolore (V145), se no quelle che il nome dice con le
     * parole chiuse di {@link BodyArea#namedIn} - «dolore al ginocchio destro» è il ginocchio. Vuoto quando il nome non ne
     * dice nessuna: non si indovina.
     *
     * <p>Letta dal nome e non scritta nella colonna (02/11): la colonna dice «nato da un dolore con la sua zona», e V145
     * lascia nulli di proposito quelli scritti per nome. Prima di qui Java non li vedeva affatto: un infortunio al
     * ginocchio aperto da 33 giorni non toglieva un chilo allo squat (Luca: <i>«nonostante sappia che ho male alla gamba
     * dx»</i>).
     */
    public java.util.Set<BodyArea> zones() {
        return bodyArea != null ? java.util.EnumSet.of(bodyArea) : BodyArea.namedIn(name);
    }

    /** Il lato: il suo, quando è nato da un dolore, se no quello che il nome dice ({@link BodyArea.Side#namedIn}). */
    public BodyArea.Side side() {
        return bodySide != null ? bodySide : BodyArea.Side.namedIn(name);
    }

    /**
     * Lo segna guarito, o lo riapre.
     *
     * <p>Riaprirlo deve essere possibile: una spunta messa per sbaglio su un infortunio che non è
     * passato è il genere di errore che si fa con il pollice, e un'applicazione che non lo lascia
     * disfare costringe a cancellare e riscrivere tutto.
     *
     * <p>Una data di guarigione precedente all'inizio non si scrive: non si guarisce prima di
     * essersi fatti male. Lo tiene anche un {@code CHECK} sulla colonna, perché una regola che vive
     * solo in Java è una regola che un giorno qualcuno aggira.
     */
    public void resolvedOn(LocalDate when) {
        this.resolvedOn = when == null || when.isBefore(startedOn) ? null : when;
    }

    /**
     * I giorni da contare sulla riga (taglio 8): per un infortunio aperto da quanti giorni è cominciato,
     * per uno guarito quanto è durato. Il conto in Java, come ogni numero derivato, con il giorno
     * dell'atleta che arriva da fuori.
     *
     * <p>Un inizio nel futuro - accettato di proposito, S8-D6 - conta zero e non un numero sotto zero: un
     * conto negativo sulla riga direbbe una cosa che non vuol dire niente (critica al piano, R2).
     */
    public long days(LocalDate today) {
        LocalDate end = resolvedOn != null ? resolvedOn : today;
        return Math.max(0, java.time.temporal.ChronoUnit.DAYS.between(startedOn, end));
    }

    public boolean isResolved() {
        return resolvedOn != null;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public LocalDate getStartedOn() {
        return startedOn;
    }

    public LocalDate getResolvedOn() {
        return resolvedOn;
    }

    public String getNote() {
        return note;
    }
}
