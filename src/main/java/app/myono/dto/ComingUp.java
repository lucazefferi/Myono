package app.myono.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Le carte che la home mette sotto la testata «In programma», dette come fatti: il check-up da fare, i risultati da
 * scrivere, la gara della settimana, il giorno programmato piu' vicino e le sue discipline.
 *
 * <p>Luca, 02/11, dal mock B: sopra il check-up, i «Risultati», la gara e le sedute del giorno una carta-testata con
 * l'occhiello «Settimana», il titolo «In programma» e una riga scritta dal server che dice cosa c'e' sotto («Oggi la corsa
 * · la gara fra 3 giorni»). La testata c'e' solo quando sotto c'e' almeno una carta, e la riga la scrive
 * {@code app.myono.service.ComingUpLine} da questi fatti.
 *
 * <p><b>Gli stessi dati delle carte, e le stesse condizioni.</b> Il check-up quando oggi non c'e' ({@code dailyCheckIn ==
 * null}, come {@code daily-check-in :: programCard}); una carta per gara che aspetta il risultato ({@code racesWaiting});
 * la gara di {@link AthleteEventView#raceCardOf}; le carte di {@code week-strip :: today}, cioe' il giorno {@code openDay}
 * se la finestra delle tre settimane lo contiene, senza le sedute gia' fatte. Una seconda lettura che decidesse da sola
 * quando c'e' qualcosa sarebbe una testata sopra al vuoto il giorno che le due non coincidono.
 *
 * @param today         il giorno dell'atleta
 * @param checkUpToDo   la carta del check-up c'e'
 * @param resultsToWrite quante carte «Risultati»
 * @param race          la gara con la sua carta, o null
 * @param day           il giorno delle carte delle sedute, o null quando non ce ne sono
 * @param dayCards      le carte di quel giorno ci sono (anche quella «Niente in programma»)
 * @param sports        le discipline delle sedute da fare di quel giorno, in ordine, come suffissi delle chiavi
 */
public record ComingUp(LocalDate today, boolean checkUpToDo, int resultsToWrite, AthleteEventView race, LocalDate day,
        boolean dayCards, List<String> sports, AthleteEventView test, List<AthleteEventView> laterTests) {

    /** Senza il test (la forma di prima del 03/11, che ogni prova costruisce). */
    public ComingUp(LocalDate today, boolean checkUpToDo, int resultsToWrite, AthleteEventView race, LocalDate day,
            boolean dayCards, List<String> sports) {
        this(today, checkUpToDo, resultsToWrite, race, day, dayCards, sports, null, List.of());
    }

    /** Con un test solo (la forma di prima del 06/11). */
    public ComingUp(LocalDate today, boolean checkUpToDo, int resultsToWrite, AthleteEventView race, LocalDate day,
            boolean dayCards, List<String> sports, AthleteEventView test) {
        this(today, checkUpToDo, resultsToWrite, race, day, dayCards, sports, test, List.of());
    }

    /** laterTests: i test dopo il primo, con la loro carta anche loro (06/11). */
    public ComingUp {
        sports = sports == null ? List.of() : List.copyOf(sports);
        laterTests = laterTests == null ? List.of() : List.copyOf(laterTests);
    }

    /**
     * I fatti dalla home, con le condizioni dei suoi frammenti.
     *
     * @param waiting   le gare finite che aspettano il risultato
     * @param race      la gara della carta ({@link AthleteEventView#raceCardOf}), o null
     * @param openDay   il giorno programmato piu' vicino, o null
     * @param weekPlans i ventuno giorni della finestra
     */
    public static ComingUp of(LocalDate today, boolean checkUpToDo, List<ResultPrompt> waiting, AthleteEventView race,
            LocalDate openDay, List<DayPlan> weekPlans) {
        return of(today, checkUpToDo, waiting, race, (AthleteEventView) null, openDay, weekPlans);
    }

    /** Con la carta del test (03/11): conta come una carta, e la riga lo dice. */
    public static ComingUp of(LocalDate today, boolean checkUpToDo, List<ResultPrompt> waiting, AthleteEventView race,
            AthleteEventView test, LocalDate openDay, List<DayPlan> weekPlans) {
        return ofTests(today, checkUpToDo, waiting, race, test == null ? List.of() : List.of(test), openDay, weekPlans);
    }

    /** Con le carte di tutti i test della settimana (06/11): la prima e' {@link #test}, le altre {@link #laterTests}. */
    public static ComingUp ofTests(LocalDate today, boolean checkUpToDo, List<ResultPrompt> waiting, AthleteEventView race,
            List<AthleteEventView> tests, LocalDate openDay, List<DayPlan> weekPlans) {
        AthleteEventView test = tests == null || tests.isEmpty() ? null : tests.get(0);
        List<AthleteEventView> later = tests == null || tests.size() < 2 ? List.of() : tests.subList(1, tests.size());
        DayPlan plan = openDay == null || weekPlans == null ? null
                : weekPlans.stream().filter(one -> openDay.equals(one.day())).findFirst().orElse(null);
        // In alto una seduta fatta non ha la carta (week-strip :: dayCards con lead): non la conta nemmeno la riga.
        List<String> sports = plan == null ? List.of()
                : plan.sessions().stream().filter(session -> !session.isDone())
                        .map(PlannedSessionView::sportSuffix).toList();
        boolean cards = plan != null && (plan.isEmpty() || !sports.isEmpty());
        return new ComingUp(today, checkUpToDo, waiting == null ? 0 : waiting.size(), race,
                cards ? openDay : null, cards, sports, test, later);
    }

    /**
     * La fila di «In programma»: la cosa più vicina e quella dopo, e niente altro (Luca, 07/11: <i>«i test devono valere come un
     * allenamento normale [...] Se oggi c'è un test, mi dice oggi c'è il test, prossima seduta, o l'allenamento che c'è dopo, o
     * l'eventuale test che c'è dopo»</i>). Un test e un giorno di sedute sono due cose della stessa fila, ordinate per data:
     * fino ad allora i test avevano una carta ciascuno, e oggi c'erano il test, la palestra di lunedì, «Seduta successiva» con la
     * corsa di mercoledì, e poi altri due test.
     *
     * @param leadTest il test in cima, o null; con {@code leadDay} quando cadono nello stesso giorno
     * @param leadDay  il giorno delle sedute in cima, o null
     * @param nextTest il test sotto «Seduta successiva», o null
     * @param nextDay  il giorno delle sedute sotto «Seduta successiva», o null
     */
    public record Order(AthleteEventView leadTest, LocalDate leadDay, AthleteEventView nextTest, LocalDate nextDay) {

        /** I test da mostrare, in ordine: al più due. */
        public List<AthleteEventView> tests() {
            List<AthleteEventView> shown = new java.util.ArrayList<>();
            if (leadTest != null) {
                shown.add(leadTest);
            }
            if (nextTest != null) {
                shown.add(nextTest);
            }
            return shown;
        }

        /** Il giorno delle sedute che la riga in testa nomina: quello in cima, o quello dopo un test. */
        public LocalDate dayForTheLine() {
            return leadDay != null ? leadDay : nextDay;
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

    /** Almeno una carta sotto la testata: senza, la testata non c'e'. */
    public boolean shows() {
        return checkUpToDo || resultsToWrite > 0 || race != null || test != null || dayCards;
    }
}
