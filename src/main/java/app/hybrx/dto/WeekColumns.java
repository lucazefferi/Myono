package app.hybrx.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Le pillole di «Questa settimana»: una per giorno, da lunedì a domenica, e dicono quando (Luca, 05/11, sul mock: «tutti i
 * giorni passati color dettaglio, giorno attuale color accento», «Togli i pallini che sono brutti», «I giorni passati tutti alti
 * uguali solo il giorno attuale più alto»). Dal 04/11 al 05/11 l'accento era dei giorni con un allenamento fatto e oggi era nel
 * dettaglio; dal 02/11 al 04/11 erano una colonnina per seduta programmata. Quanto della settimana è fatto lo dice la
 * percentuale del programma, sopra.
 *
 * @param states lo stato di ogni giorno, «past», «today» o «future», sempre sette quando la settimana c'è
 */
public record WeekColumns(List<String> states) {

    /** Un giorno prima di oggi. */
    public static final String PAST = "past";
    /** Oggi. */
    public static final String TODAY = "today";
    /** Un giorno dopo oggi. */
    public static final String FUTURE = "future";

    public WeekColumns {
        states = List.copyOf(states);
    }

    /** I sette giorni della settimana del lunedì {@code monday}, visti da {@code today}. */
    public static WeekColumns of(LocalDate monday, LocalDate today) {
        List<String> states = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            LocalDate day = monday.plusDays(i);
            states.add(day.isBefore(today) ? PAST : day.equals(today) ? TODAY : FUTURE);
        }
        return new WeekColumns(states);
    }

    /** Se c'è una settimana da disegnare. */
    public boolean any() {
        return !states.isEmpty();
    }
}
