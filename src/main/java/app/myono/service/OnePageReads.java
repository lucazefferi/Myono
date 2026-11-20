package app.myono.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import app.myono.dto.AvailableWeek;
import app.myono.model.DailyCheckIn;
import app.myono.repository.WeekAvailabilityRepository;

/**
 * Quello che più parti della stessa apertura della Home leggono dell'atleta, letto una volta (20/11, DA-FARE §83): la
 * settimana di un lunedì - la riga di «Riorganizza» e i giorni «no» dei piani - e l'ultimo check-up.
 *
 * <p>La domenica la Home leggeva la settimana dopo tre volte (la carta «Sistema la settimana», la settimana del piano per la
 * stessa carta, i giorni di riposo nell'impronta dei riquadri), i giorni «no» dei piani tre volte e l'ultimo check-up due
 * (la settimana del piano e la riga dei DOMS): 64 istruzioni, sette di troppo. Ogni pezzo si legge alla prima domanda, così
 * un giorno in cui nessuno lo chiede non lo legge affatto.
 *
 * <p>Vive quanto una pagina, e la crea chi la disegna: non è una cache. Una scrittura dopo non la vede, e non serve, perché
 * la pagina è già resa. I servizi la ricevono come argomento, con un sovraccarico che senza ({@code null}) legge da sé: così
 * restano gli stessi per la notte, la chat e le altre pagine. Una classe a sé perché le due letture appartengono a due servizi
 * diversi ({@link WeekAvailabilityService}, {@link DailyCheckInService}) e chi le usa è un terzo.
 */
public final class OnePageReads {

    private final UUID userId;
    private final WeekAvailabilityService weeks;
    private final DailyCheckInService checkIns;
    private final Map<LocalDate, Optional<WeekAvailabilityRepository.Stored>> stored = new HashMap<>();
    private final Map<LocalDate, Set<DayOfWeek>> planDaysOff = new HashMap<>();
    private Optional<DailyCheckIn> latestCheckIn;

    public OnePageReads(UUID userId, WeekAvailabilityService weeks, DailyCheckInService checkIns) {
        this.userId = userId;
        this.weeks = weeks;
        this.checkIns = checkIns;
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
        return stored.computeIfAbsent(monday, day -> weeks.stored(userId, day));
    }

    /** La settimana del lunedì {@code monday}, com'è in {@link WeekAvailabilityService#week(UUID, LocalDate)}. */
    AvailableWeek week(LocalDate monday) {
        Set<DayOfWeek> off = planDaysOff.computeIfAbsent(monday, day -> weeks.planDaysOff(userId, day));
        return WeekAvailabilityService.week(monday, stored(monday), off);
    }

    /** L'ultimo check-up, com'è in {@code DailyCheckInRepository.findLatestByUserId}. */
    Optional<DailyCheckIn> latestCheckIn() {
        if (latestCheckIn == null) {
            latestCheckIn = checkIns.latest(userId);
        }
        return latestCheckIn;
    }
}
