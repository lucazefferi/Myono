package app.hybrx.dto;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import app.hybrx.model.PlannedStatus;

/**
 * Le colonnine di «Questa settimana» (Luca, 02/11, con il mock approvato: «metti una stanghetta verticale per ogni seduta
 * programmata»), al posto del carico totale: una per seduta della settimana, nell'ordine dei giorni. Fatta nel colore di
 * dettaglio e alta tre quarti, quella di oggi nell'accento e alta tutta, le altre grigie e alte metà - da fare o mancate.
 *
 * <p>Lo stato lo decide Java, dalle sedute che la home legge già per i riquadri dei giorni: la pagina mette solo una classe.
 *
 * @param states lo stato di ogni colonnina, «done», «today» o «todo»
 */
public record WeekColumns(List<String> states) {

    /** Una seduta fatta. */
    public static final String DONE = "done";
    /** Una seduta di oggi ancora da fare. */
    public static final String TODAY = "today";
    /** Una seduta da fare in un altro giorno, o una mancata. */
    public static final String TODO = "todo";

    public WeekColumns {
        states = List.copyOf(states);
    }

    /** Le colonnine delle sedute di una settimana, da lunedì a domenica. */
    public static WeekColumns of(List<PlannedSessionView> sessions, LocalDate monday, LocalDate today) {
        LocalDate sunday = monday.plusDays(6);
        return new WeekColumns(sessions.stream()
                .filter(s -> !s.plannedOn().isBefore(monday) && !s.plannedOn().isAfter(sunday))
                .sorted(Comparator.comparing(PlannedSessionView::plannedOn))
                .map(s -> s.status() == PlannedStatus.DONE ? DONE : s.plannedOn().equals(today) ? TODAY : TODO)
                .toList());
    }

    /** Se c'è almeno una seduta da disegnare. */
    public boolean any() {
        return !states.isEmpty();
    }
}
