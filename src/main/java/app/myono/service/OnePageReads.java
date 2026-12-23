package app.myono.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

import app.myono.dto.AvailableWeek;
import app.myono.repository.WeekAvailabilityRepository;

/**
 * Quello che più parti della stessa apertura della Home leggono dell'atleta, letto una volta (20/11, DA-FARE §83): la
 * settimana di un lunedì - la riga di «Riorganizza» e i giorni «no» dei piani - e l'ultimo check-up.
 *
 * <p>La domenica e il lunedì la Home leggeva la settimana della carta «Sistema la settimana» tre volte (la carta, la settimana
 * del piano per la stessa carta, i giorni di riposo nell'impronta dei riquadri), i giorni «no» dei piani di quella settimana
 * due e l'ultimo check-up due (la settimana del piano e la riga dei DOMS): 63 istruzioni la domenica e 64 il lunedì, quattro
 * di troppo. Ogni pezzo si legge alla prima domanda, così un giorno in cui nessuno lo chiede non lo legge affatto.
 *
 * <p>Vive quanto una pagina, e la crea chi la disegna: non è una cache. Una scrittura dopo non la vede, e non serve, perché
 * la pagina è già resa. I servizi la ricevono come argomento, con un sovraccarico che senza ({@code null}) legge da sé: così
 * restano gli stessi per la notte, la chat e le altre pagine. Una classe a sé perché le due letture appartengono a due servizi
 * diversi ({@link WeekAvailabilityService}, {@link DailyCheckInService}) e chi le usa è un terzo. Tiene le tre letture come
 * funzioni e non i servizi: un servizio in un campo di un oggetto che non è un bean SpotBugs lo legge come stato condiviso
 * ({@code EI_EXPOSE_REP2}, revisione del 20/11).
 */
public final class OnePageReads {

    private final UUID userId;
    private final Function<LocalDate, Optional<WeekAvailabilityRepository.Stored>> readStored;
    private final Function<LocalDate, Set<DayOfWeek>> readPlanDaysOff;
    private final Supplier<java.util.List<app.myono.repository.DomsRepository.Doms>> readDoms;
    private final Map<LocalDate, Optional<WeekAvailabilityRepository.Stored>> stored = new HashMap<>();
    private final Map<LocalDate, Set<DayOfWeek>> planDaysOff = new HashMap<>();
    private java.util.List<app.myono.repository.DomsRepository.Doms> doms;
    private List<app.myono.dto.MemoryEntry> allNotes;
    private Boolean checkedInToday;
    private List<app.myono.model.AthleteInjury> openInjuries;

    private OnePageReads(UUID userId, Function<LocalDate, Optional<WeekAvailabilityRepository.Stored>> readStored,
            Function<LocalDate, Set<DayOfWeek>> readPlanDaysOff,
            Supplier<java.util.List<app.myono.repository.DomsRepository.Doms>> readDoms) {
        this.userId = userId;
        this.readStored = readStored;
        this.readPlanDaysOff = readPlanDaysOff;
        this.readDoms = readDoms;
    }

    /** Le letture di una pagina di questo atleta, che leggono da {@code weeks} e da {@code checkIns} alla prima domanda. */
    public static OnePageReads of(UUID userId, WeekAvailabilityService weeks, DailyCheckInService checkIns) {
        return new OnePageReads(userId, monday -> weeks.stored(userId, monday), monday -> weeks.planDaysOff(userId, monday),
                () -> checkIns.doms(userId));
    }

    /**
     * Le letture se sono di questo atleta, o null - e allora chi chiama legge da sé. Di un altro atleta sono un errore di chi
     * chiama, e si dice: una settimana o un check-up di un altro non entrano in una pagina.
     */
    static OnePageReads forThe(OnePageReads reads, UUID userId) {
        if (reads != null && !reads.userId.equals(userId)) {
            throw new IllegalArgumentException("one page's reads belong to one athlete");
        }
        return reads;
    }

    /** La riga di «Riorganizza» del lunedì {@code monday}, com'è in {@link WeekAvailabilityRepository#read}. */
    Optional<WeekAvailabilityRepository.Stored> stored(LocalDate monday) {
        return stored.computeIfAbsent(monday, readStored);
    }

    /** La settimana del lunedì {@code monday}, com'è in {@link WeekAvailabilityService#week(UUID, LocalDate)}. */
    AvailableWeek week(LocalDate monday) {
        Set<DayOfWeek> off = planDaysOff.computeIfAbsent(monday, readPlanDaysOff);
        return WeekAvailabilityService.week(monday, stored(monday), off);
    }

    /**
     * Le note del coach che la pagina ha già letto tutte ({@link MemoryService#listAll}), per chi ne chiede le aperte
     * (30/11). Dette dalla pagina, non lette qui: la Home le legge comunque per le note in fondo.
     */
    public void notesRead(List<app.myono.dto.MemoryEntry> all) {
        this.allNotes = all == null ? null : List.copyOf(all);
    }

    /**
     * Se il check-up di oggi c'è, detto dalla pagina che l'ha già letto (01/12): il commento in testa lo aspetta al mattino
     * ({@link DashboardCommentService#awaitsTheCheckUp}), e la Home lo legge comunque per la sua porta.
     */
    public void checkUpRead(boolean done) {
        this.checkedInToday = done;
    }

    /** Se il check-up di oggi c'è, o null se la pagina non l'ha detto. */
    Boolean checkedInToday() {
        return checkedInToday;
    }

    /** Le note aperte da quelle già lette, o null se la pagina non le ha lette o l'elenco potrebbe essere tagliato. */
    List<app.myono.dto.MemoryEntry> openNotes() {
        return MemoryService.openOf(allNotes);
    }

    /** The open injuries: read by the first part of the page that asks, and handed to the others (23/12). */
    List<app.myono.model.AthleteInjury> openInjuries(Supplier<List<app.myono.model.AthleteInjury>> read) {
        if (openInjuries == null) {
            openInjuries = List.copyOf(read.get());
        }
        return openInjuries;
    }

    /** I DOMS detti, com'è in {@link DailyCheckInService#doms} (dal 30/11 al posto dell'ultimo check-up, V267). */
    java.util.List<app.myono.repository.DomsRepository.Doms> doms() {
        if (doms == null) {
            doms = readDoms.get();
        }
        return doms;
    }
}
