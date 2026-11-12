package app.myono.dto;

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
 * <p>E l'archetto (07/11, Luca: «nei pallini equivalente a giorni in cui è stato fatto o sarà previsto un allenamento, voglio che
 * fai un piccolo archetto sotto», poi sul mock «color accento e devono essere sovrapposti al bordo inferiore della pastiglia»): un
 * giorno con un allenamento fatto o ancora in programma lo porta; un giorno di riposo e una seduta saltata no.
 *
 * @param states lo stato di ogni giorno, «past», «today» o «future», sempre sette quando la settimana c'è
 * @param training per ogni giorno, se ha un allenamento fatto o in programma: lo stesso numero di {@code states}
 */
public record WeekColumns(List<String> states, List<Boolean> training) {

    /** Un giorno prima di oggi. */
    public static final String PAST = "past";
    /** Oggi. */
    public static final String TODAY = "today";
    /** Un giorno dopo oggi. */
    public static final String FUTURE = "future";

    public WeekColumns {
        states = List.copyOf(states);
        training = List.copyOf(training);
        if (training.size() != states.size()) {
            throw new IllegalArgumentException("un giorno di allenamento per ogni pillola");
        }
    }

    /** Le pillole senza nessun archetto. */
    public WeekColumns(List<String> states) {
        this(states, java.util.Collections.nCopies(states.size(), Boolean.FALSE));
    }

    /**
     * I sette giorni della settimana del lunedì {@code monday}, visti da {@code today}, con l'archetto sui giorni di
     * {@code trainingDays}.
     */
    public static WeekColumns of(LocalDate monday, LocalDate today, java.util.Set<LocalDate> trainingDays) {
        List<String> states = new ArrayList<>(7);
        List<Boolean> training = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            LocalDate day = monday.plusDays(i);
            states.add(day.isBefore(today) ? PAST : day.equals(today) ? TODAY : FUTURE);
            training.add(trainingDays.contains(day));
        }
        return new WeekColumns(states, training);
    }

    /**
     * I giorni di una settimana della striscia che portano l'archetto: un allenamento fatto, o in programma e non ancora
     * passato senza essere fatto (WeekAtAGlance.State: DONE e AHEAD; MISSED e REST no).
     */
    public static java.util.Set<LocalDate> trainingDaysOf(WeekAtAGlance week) {
        java.util.Set<LocalDate> days = new java.util.HashSet<>();
        if (week != null) {
            for (WeekAtAGlance.Day day : week.days()) {
                if (day.state() == WeekAtAGlance.State.DONE || day.state() == WeekAtAGlance.State.AHEAD) {
                    days.add(day.day());
                }
            }
        }
        return days;
    }

    /** Se la pillola di posto {@code index} porta l'archetto. */
    public boolean trainedOn(int index) {
        return index >= 0 && index < training.size() && training.get(index);
    }

    /** Se c'è una settimana da disegnare. */
    public boolean any() {
        return !states.isEmpty();
    }
}
