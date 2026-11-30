package app.myono.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AvailableWeek;
import app.myono.dto.DayAvailability;
import app.myono.repository.WeekAvailabilityRepository;

/**
 * In quali giorni di una settimana l'atleta si allena (13/11, Luca: <i>«Togliamo la gestione degli orari [...] la
 * riorganizzazione settimanale passa solo dalla pagina riorganizza e le regole sui giorni in cui non mettere allenamenti li
 * prende dalla fase di creazione allenamenti»</i>).
 *
 * <p>Un giorno lo decidono i giorni «no» dei piani in corso (fino al 30/11 prima ancora un giorno toccato in «Riorganizza la
 * settimana» per quella settimana, che dalla revisione del 30/11 non si legge più: i giorni in cui non si può si dicono a
 * parole), detti alla loro creazione ({@code macro_cycles.unavailable_days}). Fino al 13/11 c'era anche una
 * settimana tipo, scritta in «Stile di vita e orari» con le ore di ogni giorno e copiata in avanti di settimana in settimana:
 * la pagina era una copia di «Riorganizza» (Luca: <i>«non ha più senso di esistere se l'utente può fare tutto tramite la
 * funzione riorganizza la settimana»</i>), e le ore non le legge più nessuno.
 */
@Service
public class WeekAvailabilityService {

    private final WeekAvailabilityRepository weeks;

    public WeekAvailabilityService(WeekAvailabilityRepository weeks) {
        this.weeks = weeks;
    }

    /** La settimana del lunedì {@code monday}: i giorni scritti per lei, e per gli altri i giorni «no» dei piani. */
    @Transactional(readOnly = true)
    public AvailableWeek week(UUID userId, LocalDate monday) {
        return week(monday, weeks.read(userId, monday), planDaysOff(userId, monday));
    }

    /**
     * La stessa settimana, letta da quello che la pagina ha già letto (20/11, {@link OnePageReads}); senza, da sé.
     *
     * @param reads le letture di questa pagina, o null
     */
    @Transactional(readOnly = true)
    public AvailableWeek week(UUID userId, LocalDate monday, OnePageReads reads) {
        OnePageReads page = OnePageReads.forThe(reads, userId);
        return page == null ? week(userId, monday) : page.week(monday);
    }

    /** La riga di «Riorganizza» della settimana, per {@link OnePageReads}. */
    Optional<WeekAvailabilityRepository.Stored> stored(UUID userId, LocalDate monday) {
        return weeks.read(userId, monday);
    }

    static AvailableWeek week(LocalDate monday, Optional<WeekAvailabilityRepository.Stored> stored,
            Set<DayOfWeek> planDaysOff) {
        // I giorni toccati in «Riorganizza» non si leggono più (revisione del 30/11): i bottoni non ci sono più, e un giorno tolto
        // prima restava tolto per la sua settimana senza che niente potesse riaprirlo - «martedì posso» non lo rimetteva.
        // Decidono i giorni «no» dei piani; un giorno in cui non si può si dice a parole. La tabella resta (DA-FARE §71).
        List<DayAvailability> days = new ArrayList<>(7);
        for (DayOfWeek day : DayOfWeek.values()) {
            days.add(new DayAvailability(day, !planDaysOff.contains(day), false));
        }
        return new AvailableWeek(monday, days, stored.map(WeekAvailabilityRepository.Stored::confirmed).orElse(false));
    }

    /** I giorni «no» di tutti i piani in corso in quella settimana: un giorno detto da uno vale per tutti. */
    Set<DayOfWeek> planDaysOff(UUID userId, LocalDate monday) {
        Set<DayOfWeek> off = EnumSet.noneOf(DayOfWeek.class);
        weeks.planDaysOff(userId, monday).forEach(column -> off.addAll(ProgrammeService.readDays(column)));
        return off;
    }

    /**
     * Se un lunedì si può riorganizzare: questa settimana o la prossima, le due del foglio «Riorganizza» (Luca, 30/10:
     * <i>«ripianifica anche settimana dopo»</i>). Fino al 13/11 la pagina degli orari arrivava a quattro settimane avanti.
     */
    public static boolean settable(LocalDate monday, LocalDate today) {
        LocalDate thisMonday = TrainingWeek.containing(today).monday();
        return monday != null && (monday.equals(thisMonday) || monday.equals(thisMonday.plusWeeks(1)));
    }

    /** La settimana sistemata con «Applica» in «Riorganizza»: la carta della Home non la chiede più. */
    @Transactional
    public void confirm(UUID userId, LocalDate today, LocalDate monday) {
        if (settable(monday, today)) {
            weeks.confirm(userId, monday);
        }
    }

    /** La settimana che la carta della Home chiede di sistemare: la prossima la domenica, questa negli altri giorni. */
    public static LocalDate weekToSet(LocalDate today) {
        LocalDate monday = TrainingWeek.containing(today).monday();
        return today.getDayOfWeek() == DayOfWeek.SUNDAY ? monday.plusWeeks(1) : monday;
    }

    /**
     * Il lunedì della settimana che la carta «Sistema la settimana» della Home chiede, o vuoto: la domenica la prossima, il
     * lunedì questa, finché l'atleta non l'ha sistemata in «Riorganizza». Gli altri giorni niente: la settimana è partita, e
     * chi vuole cambiarla ha «Riorganizza». Se c'è un piano da smistare lo dice chi disegna la carta.
     */
    @Transactional(readOnly = true)
    public Optional<LocalDate> toAskOnTheHome(UUID userId, LocalDate today) {
        return toAskOnTheHome(userId, today, null);
    }

    /**
     * La stessa domanda, con la riga letta una volta per la pagina (20/11, {@link OnePageReads}): la Home la rileggeva per la
     * settimana del piano e per i giorni di riposo dei riquadri.
     *
     * @param reads le letture di questa pagina, o null per leggere qui
     */
    @Transactional(readOnly = true)
    public Optional<LocalDate> toAskOnTheHome(UUID userId, LocalDate today, OnePageReads reads) {
        DayOfWeek day = today.getDayOfWeek();
        if (day != DayOfWeek.SUNDAY && day != DayOfWeek.MONDAY) {
            return Optional.empty();
        }
        LocalDate monday = weekToSet(today);
        OnePageReads page = OnePageReads.forThe(reads, userId);
        Optional<WeekAvailabilityRepository.Stored> stored = page == null ? weeks.read(userId, monday) : page.stored(monday);
        boolean done = stored.map(WeekAvailabilityRepository.Stored::confirmed).orElse(false);
        return done ? Optional.empty() : Optional.of(monday);
    }
}
