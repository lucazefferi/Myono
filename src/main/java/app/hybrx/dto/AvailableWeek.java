package app.hybrx.dto;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

/**
 * Una settimana di «Stile di vita e orari», com'è in vigore: i sette giorni e da dove vengono.
 *
 * <p>Una settimana nuova parte copiata dall'ultima scritta prima, e <b>una settimana non confermata vale come quella
 * copiata</b> (Luca, 29/10): la settimana in vigore è sempre l'ultima scritta fino a quel lunedì ({@code athlete_weeks},
 * V180), e lo stato dice se è sua, confermata, copiata o mai impostata.
 *
 * @param monday il lunedì di questa settimana
 * @param days   i sette giorni, da lunedì; tutti di riposo quando non è mai stata impostata
 * @param state  da dove vengono i giorni
 * @param source il lunedì della settimana da cui sono copiati, per {@link State#COPIED}
 */
public record AvailableWeek(LocalDate monday, List<DayAvailability> days, State state, LocalDate source) {

    public enum State {
        /** Nessuna settimana scritta, né questa né prima: nessun limite, e la pagina lo chiede. */
        NEVER_SET,
        /** I giorni dell'ultima settimana scritta prima: vale come quella. */
        COPIED,
        /** Scritta per questa settimana, non ancora confermata. */
        OWN,
        /** Scritta e confermata con «Conferma e riformula la settimana». */
        CONFIRMED
    }

    public AvailableWeek {
        days = List.copyOf(days);
    }

    /** Una settimana mai impostata: sette giorni senza niente, che non limitano nessuno. */
    public static AvailableWeek neverSet(LocalDate monday) {
        return new AvailableWeek(monday, java.util.Arrays.stream(DayOfWeek.values()).map(DayAvailability::rest).toList(),
                State.NEVER_SET, null);
    }

    public DayAvailability day(DayOfWeek day) {
        return days.get(day.getValue() - 1);
    }

    public boolean isSet() {
        return state != State.NEVER_SET;
    }

    public boolean isConfirmed() {
        return state == State.CONFIRMED;
    }

    /** Copiata dalla settimana subito prima: «copiata dalla settimana scorsa». */
    public boolean copiedFromLastWeek() {
        return state == State.COPIED && monday.minusWeeks(1).equals(source);
    }

    /**
     * I minuti che quel giorno ha per allenarsi: null quando la settimana non è mai stata impostata (nessun limite), zero
     * quando l'atleta ha detto «Non mi alleno».
     */
    public Integer minutesOn(LocalDate date) {
        if (!isSet()) {
            return null;
        }
        DayAvailability day = day(date.getDayOfWeek());
        return day.trains() ? day.minutes() : 0;
    }

    /**
     * I giorni «Non mi alleno questo giorno», o nessuno quando la settimana non è mai stata impostata. Sono i giorni in cui
     * l'atleta non si allena per il riorganizzatore e per la chat: fino al 29/10 c'era anche una scelta fissa in «Come
     * organizzi la settimana», e Luca le ha volute una cosa sola (*«unifica i giorni in cui non mi alleno»*).
     */
    public java.util.Set<DayOfWeek> restDays() {
        java.util.Set<DayOfWeek> rest = java.util.EnumSet.noneOf(DayOfWeek.class);
        if (isSet()) {
            days.stream().filter(day -> !day.trains()).map(DayAvailability::day).forEach(rest::add);
        }
        return rest;
    }

    public int trainingDays() {
        return (int) days.stream().filter(DayAvailability::trains).count();
    }

    public int totalMinutes() {
        return days.stream().filter(DayAvailability::trains).mapToInt(DayAvailability::minutes).sum();
    }

    /** La stessa settimana con un giorno cambiato. */
    public List<DayAvailability> with(DayAvailability changed) {
        return days.stream().map(day -> day.day() == changed.day() ? changed : day).toList();
    }
}
