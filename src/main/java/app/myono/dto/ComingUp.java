package app.myono.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * La fila delle carte sotto la settimana in «Piano di allenamento»: la cosa più vicina e quella dopo.
 *
 * <p>Fino al 06/12 le carte stavano in una scheda loro, «In programma», con una testata e una riga scritta dal server su
 * cosa c'era sotto («Oggi la corsa · il check-up da fare»). Dal 06/12 stanno dentro «Piano di allenamento», sotto
 * «Riorganizza la settimana» (Luca: <i>«Inglobiamo queste due box, in programma diventa "piano di allenamento"»</i>), e la
 * testata con la sua riga non c'è più: qui resta solo la fila.
 */
public final class ComingUp {

    private ComingUp() {
    }

    /**
     * La fila delle carte: la cosa più vicina e quella dopo, e niente altro (Luca, 07/11: <i>«i test devono valere come un
     * allenamento normale [...] Se oggi c'è un test, mi dice oggi c'è il test, prossima seduta, o l'allenamento che c'è dopo, o
     * l'eventuale test che c'è dopo»</i>). Un test e un giorno di sedute sono due cose della stessa fila, ordinate per data:
     * fino ad allora i test avevano una carta ciascuno, e oggi c'erano il test, la palestra di lunedì, «Seduta successiva» con la
     * corsa di mercoledì, e poi altri due test.
     *
     * @param leadTest il test in cima, o null; con {@code leadDay} quando cadono nello stesso giorno
     * @param leadDay  il giorno delle sedute in cima, o null
     * @param nextTest il test dopo, o null
     * @param nextDay  il giorno delle sedute dopo, o null
     */
    public record Order(AthleteEventView leadTest, LocalDate leadDay, AthleteEventView nextTest, LocalDate nextDay) {

        /**
         * Con il check-up da fare, solo la cosa in cima (Luca, 06/12: <i>«quella del check-up che prende il primo posto e sotto
         * rimane solo la prossima in programma finché non è fatto, appena fatto sparisce e tornano la prossima e quella
         * dopo»</i>): il check-up è la prima carta, e le carte restano due.
         */
        public Order behindTheCheckUp() {
            return new Order(leadTest, leadDay, null, null);
        }
    }

    /**
     * La fila dai test (in ordine di giorno) e dalle giornate senza le sedute di test.
     *
     * @param firstDay il primo giorno con sedute da fare, o null
     */
    public static Order order(List<AthleteEventView> tests, List<DayPlan> days, LocalDate firstDay) {
        List<AthleteEventView> sorted = tests == null ? List.of()
                : tests.stream().sorted(java.util.Comparator.comparing(AthleteEventView::eventOn)).toList();
        AthleteEventView first = sorted.isEmpty() ? null : sorted.get(0);
        // In cima: la cosa più vicina; un test e delle sedute nello stesso giorno stanno in cima tutti e due.
        LocalDate leadOn = first == null ? firstDay
                : firstDay == null || first.eventOn().isBefore(firstDay) ? first.eventOn() : firstDay;
        if (leadOn == null) {
            return new Order(null, null, null, null);
        }
        AthleteEventView leadTest = first != null && first.eventOn().equals(leadOn) ? first : null;
        LocalDate leadDay = firstDay != null && firstDay.equals(leadOn) ? firstDay : null;
        // Sotto «Seduta successiva»: la cosa dopo, test o sedute, e se cadono nello stesso giorno tutte e due.
        AthleteEventView laterTest = sorted.stream().filter(one -> one.eventOn().isAfter(leadOn)).findFirst().orElse(null);
        LocalDate laterDay = leadDay != null ? DayPlan.after(days, leadDay)
                : firstDay != null && firstDay.isAfter(leadOn) ? firstDay : DayPlan.after(days, leadOn);
        LocalDate nextOn = laterTest == null ? laterDay
                : laterDay == null || laterTest.eventOn().isBefore(laterDay) ? laterTest.eventOn() : laterDay;
        AthleteEventView nextTest = laterTest != null && laterTest.eventOn().equals(nextOn) ? laterTest : null;
        LocalDate nextDay = laterDay != null && laterDay.equals(nextOn) ? laterDay : null;
        return new Order(leadTest, leadDay, nextTest, nextDay);
    }
}
