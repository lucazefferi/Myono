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
 * <p>E la sagoma (03/12, Luca: «Quelle dove ci sono allenamenti in programma, anziché esserci il bagliore sotto, c'è dentro
 * l'icona dell'attività programmata. E quelle saltate diventano icone grigie barrate»): un giorno con una disciplina, fatta, in
 * programma o saltata, porta dentro la sagoma della prima (la stessa del cerchio della striscia, {@link WeekAtAGlance.Day#primary()}),
 * e allora l'archetto non c'è; un giorno saltato ha la pillola grigia con la sagoma barrata. Un giorno senza disciplina resta la
 * pillola di prima.
 *
 * @param states lo stato di ogni giorno, «past», «today» o «future», sempre sette quando la settimana c'è
 * @param training per ogni giorno, se ha un allenamento fatto o in programma: lo stesso numero di {@code states}
 * @param icons per ogni giorno, il nome dell'icona della sua disciplina ({@link app.myono.model.SportType#iconFor}), o la
 *     stringa vuota dove il giorno non ne ha
 * @param missed per ogni giorno, se la seduta in programma è saltata
 */
public record WeekColumns(List<String> states, List<Boolean> training, List<String> icons, List<Boolean> missed) {

    /** Un giorno prima di oggi. */
    public static final String PAST = "past";
    /** Oggi. */
    public static final String TODAY = "today";
    /** Un giorno dopo oggi. */
    public static final String FUTURE = "future";

    public WeekColumns {
        states = List.copyOf(states);
        training = List.copyOf(training);
        icons = List.copyOf(icons);
        missed = List.copyOf(missed);
        if (training.size() != states.size() || icons.size() != states.size() || missed.size() != states.size()) {
            throw new IllegalArgumentException("un giorno di allenamento, una sagoma e un saltato per ogni pillola");
        }
    }

    /** Le pillole senza sagome, con l'archetto sui giorni di {@code training}. */
    public WeekColumns(List<String> states, List<Boolean> training) {
        this(states, training, java.util.Collections.nCopies(states.size(), ""),
                java.util.Collections.nCopies(states.size(), Boolean.FALSE));
    }

    /** Le pillole senza nessun archetto e nessuna sagoma. */
    public WeekColumns(List<String> states) {
        this(states, java.util.Collections.nCopies(states.size(), Boolean.FALSE));
    }

    /**
     * I sette giorni della settimana del lunedì {@code monday}, visti da {@code today}, dalla settimana della striscia
     * {@code week} (nulla: le pillole sole). L'archetto va sui giorni con un allenamento fatto, o in programma e non ancora
     * passato senza essere fatto (DONE e AHEAD; MISSED e REST no); la sagoma sui giorni con una disciplina, saltati compresi.
     */
    public static WeekColumns of(LocalDate monday, LocalDate today, WeekAtAGlance week) {
        java.util.Map<LocalDate, WeekAtAGlance.Day> byDay = new java.util.HashMap<>();
        if (week != null && week.days() != null) {
            week.days().forEach(day -> byDay.put(day.day(), day));
        }
        List<String> states = new ArrayList<>(7);
        List<Boolean> training = new ArrayList<>(7);
        List<String> icons = new ArrayList<>(7);
        List<Boolean> missed = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            LocalDate date = monday.plusDays(i);
            states.add(date.isBefore(today) ? PAST : date.equals(today) ? TODAY : FUTURE);
            WeekAtAGlance.Day day = byDay.get(date);
            WeekAtAGlance.State state = day == null ? WeekAtAGlance.State.REST : day.state();
            training.add(state == WeekAtAGlance.State.DONE || state == WeekAtAGlance.State.AHEAD);
            missed.add(state == WeekAtAGlance.State.MISSED);
            WeekAtAGlance.Sport sport = day == null || state == WeekAtAGlance.State.REST ? null : day.primary();
            icons.add(sport == null ? "" : app.myono.model.SportType.iconFor(sport.name()));
        }
        return new WeekColumns(states, training, icons, missed);
    }

    /** Se la pillola di posto {@code index} porta l'archetto: un giorno di allenamento senza una sagoma da mettere dentro. */
    public boolean trainedOn(int index) {
        return index >= 0 && index < training.size() && training.get(index) && iconOn(index) == null;
    }

    /** L'icona della disciplina dentro la pillola di posto {@code index}, o {@code null} dove non ce n'è. */
    public String iconOn(int index) {
        return index >= 0 && index < icons.size() && !icons.get(index).isEmpty() ? icons.get(index) : null;
    }

    /** Se la pillola di posto {@code index} è una seduta saltata: grigia, con la sagoma barrata. */
    public boolean missedOn(int index) {
        return index >= 0 && index < missed.size() && missed.get(index);
    }

    /** Se c'è una settimana da disegnare. */
    public boolean any() {
        return !states.isEmpty();
    }
}
