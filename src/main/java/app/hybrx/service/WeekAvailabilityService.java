package app.hybrx.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.AvailableWeek;
import app.hybrx.dto.DayAvailability;
import app.hybrx.repository.WeekAvailabilityRepository;

/**
 * «Stile di vita e orari», a sette giorni (Luca, 29/10; docs/lavoro/SETTIMANA-ADATTIVA.md §4): quanto tempo c'è per allenarsi
 * ogni giorno, quando, e la disciplina preferita, settimana per settimana.
 *
 * <p>Sostituisce la griglia a fasce di due ore (V126, 30/09). La settimana in vigore è l'ultima scritta fino a quel lunedì:
 * <b>una settimana nuova parte copiata dalla settimana prima, e una settimana non confermata vale come quella copiata</b>
 * (Luca, 29/10). Si conferma la domenica o il lunedì, e la carta della home lo chiede in quei due giorni.
 */
@Service
public class WeekAvailabilityService {

    /** Quante settimane avanti si possono impostare, oltre a questa: un mese. */
    public static final int WEEKS_AHEAD = 4;

    private final WeekAvailabilityRepository weeks;

    public WeekAvailabilityService(WeekAvailabilityRepository weeks) {
        this.weeks = weeks;
    }

    /** La settimana in vigore il lunedì {@code monday}, con il suo stato. */
    @Transactional(readOnly = true)
    public AvailableWeek week(UUID userId, LocalDate monday) {
        return weeks.inForce(userId, monday)
                .map(stored -> new AvailableWeek(monday, stored.days(),
                        !stored.monday().equals(monday) ? AvailableWeek.State.COPIED
                                : stored.confirmed() ? AvailableWeek.State.CONFIRMED : AvailableWeek.State.OWN,
                        stored.monday().equals(monday) ? null : stored.monday()))
                .orElseGet(() -> AvailableWeek.neverSet(monday));
    }

    /**
     * La settimana che la pagina apre: la prossima la domenica, quando la si imposta per il giorno dopo; questa negli altri
     * giorni, lunedì compreso.
     */
    public static LocalDate weekToSet(LocalDate today) {
        LocalDate monday = TrainingWeek.containing(today).monday();
        return today.getDayOfWeek() == DayOfWeek.SUNDAY ? monday.plusWeeks(1) : monday;
    }

    /** Se un lunedì si può impostare: da questa settimana a {@link #WEEKS_AHEAD} avanti. */
    public static boolean settable(LocalDate monday, LocalDate today) {
        LocalDate thisMonday = TrainingWeek.containing(today).monday();
        return monday != null && monday.getDayOfWeek() == DayOfWeek.MONDAY && !monday.isBefore(thisMonday)
                && !monday.isAfter(thisMonday.plusWeeks(WEEKS_AHEAD));
    }

    /**
     * Cambia un giorno di una settimana: la settimana in vigore con quel giorno nuovo diventa la sua, da confermare.
     *
     * @return falso se la settimana non si può impostare (passata, o troppo avanti)
     */
    @Transactional
    public boolean saveDay(UUID userId, LocalDate today, LocalDate monday, DayAvailability day) {
        if (!settable(monday, today)) {
            return false;
        }
        AvailableWeek now = week(userId, monday);
        weeks.save(userId, monday, now.with(day), false);
        return true;
    }

    /**
     * Conferma una settimana com'è in vigore: copiata o sua, diventa sua e confermata. Una settimana mai impostata non si
     * conferma: sette giorni di riposo non sono quello che l'atleta ha detto.
     */
    @Transactional
    public Optional<AvailableWeek> confirm(UUID userId, LocalDate today, LocalDate monday) {
        if (!settable(monday, today)) {
            return Optional.empty();
        }
        AvailableWeek now = week(userId, monday);
        if (!now.isSet()) {
            return Optional.empty();
        }
        weeks.save(userId, monday, now.days(), true);
        return Optional.of(week(userId, monday));
    }

    /**
     * La settimana che la carta della home chiede di impostare, o vuoto: la domenica la prossima, il lunedì questa, finché
     * non è confermata. Gli altri giorni niente: la settimana è partita, e chi vuole cambiarla va alla pagina.
     */
    @Transactional(readOnly = true)
    public Optional<AvailableWeek> toAskOnTheHome(UUID userId, LocalDate today) {
        DayOfWeek day = today.getDayOfWeek();
        if (day != DayOfWeek.SUNDAY && day != DayOfWeek.MONDAY) {
            return Optional.empty();
        }
        AvailableWeek week = week(userId, weekToSet(today));
        return week.isConfirmed() ? Optional.empty() : Optional.of(week);
    }
}
