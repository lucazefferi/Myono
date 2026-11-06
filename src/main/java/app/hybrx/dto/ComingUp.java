package app.hybrx.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Le carte che la home mette sotto la testata «In programma», dette come fatti: il check-up da fare, i risultati da
 * scrivere, la gara della settimana, il giorno programmato piu' vicino e le sue discipline.
 *
 * <p>Luca, 02/11, dal mock B: sopra il check-up, i «Risultati», la gara e le sedute del giorno una carta-testata con
 * l'occhiello «Settimana», il titolo «In programma» e una riga scritta dal server che dice cosa c'e' sotto («Oggi la corsa
 * · la gara fra 3 giorni»). La testata c'e' solo quando sotto c'e' almeno una carta, e la riga la scrive
 * {@code app.hybrx.service.ComingUpLine} da questi fatti.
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

    /** Almeno una carta sotto la testata: senza, la testata non c'e'. */
    public boolean shows() {
        return checkUpToDo || resultsToWrite > 0 || race != null || test != null || dayCards;
    }
}
