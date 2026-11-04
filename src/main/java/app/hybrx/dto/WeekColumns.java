package app.hybrx.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import app.hybrx.model.PlannedStatus;

/**
 * Le pillole di «Questa settimana»: una per giorno, da lunedì a domenica (Luca, 04/11, con il mock A: «deve mostrare 7 pillole
 * grigie corrispondenti a ogni giorno della settimana. Evidenziare color accento le pillole con sedute completate e in dettaglio
 * la pillola del giorno corrispondente», e poi «i giorni con allenamento completato e giorno attuale devono essere più alti dei
 * grigi (1.5x) e larghi uguali»). Dal 02/11 al 04/11 erano una colonnina per seduta programmata, larghe otto punti, a sinistra:
 * non dicevano quale giorno era quale, e non riempivano la tessera.
 *
 * <p>Lo stato lo decide Java, dalle sedute che la home legge già e dagli ultimi sette giorni del riepilogo: la pagina mette solo
 * una classe.
 *
 * @param states lo stato di ogni giorno, «done», «today» o «todo», sempre sette quando la settimana c'è
 */
public record WeekColumns(List<String> states) {

    /** Un giorno con un allenamento fatto: una seduta fatta, o un allenamento registrato. Anche oggi, quando è fatto. */
    public static final String DONE = "done";
    /** Oggi, ancora senza un allenamento fatto. */
    public static final String TODAY = "today";
    /** Un altro giorno senza un allenamento fatto: da fare, di riposo o passato. */
    public static final String TODO = "todo";

    public WeekColumns {
        states = List.copyOf(states);
    }

    /**
     * I sette giorni della settimana del lunedì {@code monday}.
     *
     * @param sessions le sedute lette dalla home (contano quelle fatte di questa settimana)
     * @param trained  i giorni con un allenamento registrato (gli ultimi sette del riepilogo)
     */
    public static WeekColumns of(List<PlannedSessionView> sessions, Collection<LocalDate> trained, LocalDate monday,
            LocalDate today) {
        List<String> states = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            LocalDate day = monday.plusDays(i);
            boolean done = trained.contains(day)
                    || sessions.stream().anyMatch(s -> day.equals(s.plannedOn()) && s.status() == PlannedStatus.DONE);
            states.add(done ? DONE : day.equals(today) ? TODAY : TODO);
        }
        return new WeekColumns(states);
    }

    /** Se c'è una settimana da disegnare. */
    public boolean any() {
        return !states.isEmpty();
    }
}
