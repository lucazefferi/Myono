package app.myono.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AvailableWeek;
import app.myono.dto.DayAvailability;
import app.myono.repository.WeekAvailabilityRepository;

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
     * Un tocco su un giorno nel foglio «Riorganizza» (Luca, 04/11: <i>«Tocco, seleziona, lo ritocco, lo deseleziono»</i>, al
     * posto di un tocco per aprirlo e uno per la spunta): un giorno con le ore diventa riposo e le ricorda, un riposo torna
     * con le ore che ricordava ({@link DayAvailability#touched}). Uno che non ne ricorda prende le ore più frequenti fra gli
     * altri giorni della settimana, o un'ora: si cambiano poi con le caselle sotto.
     *
     * @return false se la settimana non si può più impostare
     */
    @Transactional
    public boolean touch(UUID userId, LocalDate today, LocalDate monday, java.time.DayOfWeek day) {
        if (!settable(monday, today)) {
            return false;
        }
        AvailableWeek now = week(userId, monday);
        DayAvailability touched = now.days().stream().filter(one -> one.day() == day).findFirst()
                .orElse(DayAvailability.rest(day)).touched(usualMinutes(now));
        weeks.save(userId, monday, now.with(touched), false);
        return true;
    }

    /** Le ore più frequenti fra i giorni con le ore, le più lunghe a parità; un'ora se non ce n'è. */
    public static int usualMinutes(AvailableWeek week) {
        return week.days().stream().filter(DayAvailability::trains)
                .collect(java.util.stream.Collectors.groupingBy(DayAvailability::minutes,
                        java.util.stream.Collectors.counting()))
                .entrySet().stream()
                .max(java.util.Map.Entry.<Integer, Long>comparingByValue()
                        .thenComparing(java.util.Map.Entry.comparingByKey()))
                .map(java.util.Map.Entry::getKey).orElse(DayAvailability.FEWEST);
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
     * I giorni di riposo della settimana tipo, per lo scheletro di un piano (DA-FARE §49 F2, 31/10): l'ultima settimana
     * scritta negli orari, cioè quella in vigore all'ultimo lunedì che si può impostare. Il piano non sa gli impegni di fra
     * tre settimane (Luca: <i>«il piano crei lo scheletro a lungo termine e ogni settimana l'utente in base ai suoi impegni
     * e disponibilità faccia smistare gli allenamenti»</i>): questi sono i giorni di partenza, e il rituale della domenica
     * li sistema. Fino ad allora il piano scriveva sui giorni che non si potevano dire alla sua nascita
     * ({@code unavailable_days}), e la carta degli orari spostava le stesse sedute ogni lunedì.
     *
     * <p><b>I giorni «no» del piano valgono sempre</b>, e i riposi degli orari si aggiungono. Fino al 31/10 pomeriggio li
     * sostituivano: Luca aveva detto «no sabato e domenica» a un piano di palestra, gli orari avevano il fine settimana
     * libero, e il piano metteva le sedute la domenica (*«Ho detto no sabato e domenica e mette le domeniche!»*). Solo i
     * giorni del piano quando gli orari non ci sono, o quando con i loro riposi i giorni liberi sono meno delle sedute del
     * piano: lo scheletro tiene il suo numero di sedute, e una settimana stretta la sistema il rituale, non il piano.
     *
     * @param sessions quante sedute a settimana chiede il piano
     * @param planDays i giorni in cui il piano dice che l'atleta non può, il ripiego
     */
    @Transactional(readOnly = true)
    public Set<DayOfWeek> restForThePlan(UUID userId, LocalDate today, int sessions, Set<DayOfWeek> planDays) {
        LocalDate furthest = TrainingWeek.containing(today).monday().plusWeeks(WEEKS_AHEAD);
        Set<DayOfWeek> said = planDays == null ? Set.of() : planDays;
        return weeks.inForce(userId, furthest)
                .map(stored -> {
                    Set<DayOfWeek> both = java.util.EnumSet.noneOf(DayOfWeek.class);
                    both.addAll(said);
                    stored.days().stream().filter(day -> !day.trains()).map(DayAvailability::day).forEach(both::add);
                    return Set.copyOf(both);
                })
                .filter(rest -> 7 - rest.size() >= sessions)
                .orElse(said);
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
