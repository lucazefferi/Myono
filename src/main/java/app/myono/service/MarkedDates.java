package app.myono.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

import app.myono.model.EventKind;
import app.myono.model.SportType;

/**
 * Le date che l'atleta ha segnato, scritte per il coach — in un posto solo.
 *
 * <p><b>Il difetto originale.</b> Il giorno <em>dopo</em> una gara di 5 km il coach ha scritto
 * <i>"con la gara di 5 km in arrivo, è fondamentale accumulare più chilometri per arrivare in ottime
 * condizioni"</i>. Riferito con due parole: <i>"la gara era ieri!"</i> Non aveva sbagliato a
 * leggere: leggeva una nota dell'atleta — <i>"oggi ho una gara da 5 km"</i> — scritta due giorni
 * prima. Una frase con dentro "oggi" è vera un giorno solo, e le note non scadono.
 *
 * <p>La correzione non è un divieto nel prompt, è un dato al posto di una frase. Una data si può
 * sottrarre, e la sottrazione la fa {@link AthleteEventService}: <i>"ALREADY HAPPENED, 1 day(s)
 * ago"</i> oppure <i>"UPCOMING, in 23 day(s)"</i>. Il verso del tempo è scritto <b>in lettere prima
 * della data</b>, perché dare "12/09" e lasciare che sia il modello a stabilire se è passato è
 * esattamente il passaggio in cui la gara di ieri diventa quella in arrivo.
 *
 * <p><b>Perché è una classe sua, e non un metodo privato del servizio della home.</b> Lo era, e
 * quindi il blocco arrivava ai cinque riquadri della dashboard e <b>a nessun altro coach</b>. La
 * chat non l'ha mai visto. Riferito con due schermate della stessa sera: nel riquadro <i>"domani la
 * priorità è arrivare fresco per la gara"</i>, in chat <i>"hai in programma un'altra corsa prima
 * della gara di domenica?"</i> — con la gara segnata a calendario per sette giorni dopo. Due coach,
 * due date, la stessa ora. Un blocco che vive dentro una superficie è un blocco che le altre
 * superfici non hanno, e nessuno se ne accorge finché un atleta non legge tutte e due.
 */
final class MarkedDates {

    /**
     * Il titolo del blocco. Una costante, come le regole sotto, perché entra nell'impronta del prompt
     * ({@code DashboardCommentService.PROMPT_FINGERPRINT}): riscriverla ritira i commenti scritti contro la frase di prima.
     */
    static final String HEADER = "\nTHE DATES THIS ATHLETE HAS MARKED - races, tests, a return to training, an"
            + " operation. The days are counted for you and the direction of time is"
            + " written out: NEVER call something in the past \"coming up\", and never"
            + " plan towards a day that has already been.\n";

    /**
     * In coda alla riga di una gara o di un test già corsi: l'obiettivo scritto per quel giorno è chiuso.
     *
     * <p>Luca, 02/11, sul commento della home del giorno dopo la sua 10 km: <i>«Questo non ha senso, si riferisce a un
     * obiettivo che io avevo per una gara che ho fatto ieri e non oggi. Quindi non ha senso che ne parli oggi come se fosse
     * un obiettivo futuro.»</i> Il commento apriva con <i>«Il 47:41 sotto il tuo obiettivo arriva dopo carichi ravvicinati»</i>:
     * la riga diceva già ALREADY HAPPENED e il risultato, ma il «sotto i 48» stava in una nota e negli obiettivi senza una
     * data, e niente diceva che la gara se l'era portato via. Lo dice Java, accanto al risultato, e non il modello per
     * deduzione.
     */
    static final String SETTLED = " — DONE: any target written for this race (in its note, in their notes or in their"
            + " goals) was for this day and is settled by how it went; it is not a goal they still have. Speak of it in the"
            + " past tense.";

    /**
     * Una seduta che è il test del suo giorno (13/11, Luca, sul riquadro della Home: <i>«Vorrei capire da dove prende anche il
     * lungo domani che non risulta da nessuna altra parte»</i>). Sabato c'erano un «lungo da 7 km» nel piano e la data «Test
     * dei 5 km»: la Home mostra la carta del test al posto delle sedute della sua disciplina ({@code DayPlan#withoutTests}),
     * e il lungo non si vede da nessuna parte; il modello le leggeva tutte e due e scriveva <i>«nel piano di domani compaiono
     * sia il test dei 5 km sia il lungo da 7 km»</i>. In coda alla riga della seduta, al posto di quello che il piano diceva;
     * una scheda attaccata - il test di forza - resta, ed è quella del test.
     */
    static final String THE_TEST = "THIS SESSION IS THE TEST \"%s\". The athlete's page shows only the test on this day, so"
            + " it is not a second session: whatever the plan wrote for it (an easy run, a long run, its distance) is not what"
            + " they will do, and only a schedule attached to it, if there is one, is the test's own. Never mention it next to"
            + " the test, never add the two together.\n";

    /** Le gare e i test della finestra; nessuno senza finestra, come in {@code GoalsAndRaces}. */
    static List<Race> racesOf(Window marked) {
        return marked == null ? List.of() : marked.races();
    }

    /**
     * Il test di quel giorno, se una seduta di quella disciplina è lui: la stessa regola della Home
     * ({@code DayPlan#withoutTests}, e {@code TheTestTakesItsSessionsPlaceTest} le tiene uguali). Un test senza disciplina è
     * ogni seduta del suo giorno.
     */
    static java.util.Optional<Race> testOn(List<Race> races, LocalDate day, SportType sport) {
        if (races == null || day == null) {
            return java.util.Optional.empty();
        }
        return races.stream().filter(race -> race.kind() == EventKind.TEST && day.equals(race.on())
                && (race.sport() == null || race.sport() == sport)).findFirst();
    }

    /**
     * Un test annullato con la sua seduta (10/11, Luca: «Test annullato coach sa e chiede perché»): la data resta, e il coach
     * deve sapere che non si fa, e non chiederne il risultato.
     */
    static final String CALLED_OFF = " — CALLED OFF: the athlete skipped its session that day; it will not be done unless it"
            + " is rescheduled. Do not ask for its result; if you do not know why it was called off, ask once.";

    /** L'ultima riga del blocco, con la gara verso cui l'allenamento punta adesso: contata da Java, non cercata dal modello. */
    static final String NEXT_RACE = "- NEXT RACE AHEAD: ";

    /** Quando davanti non c'è nessuna gara né test: il «prossimo obiettivo» non esiste, e il modello non deve inventarlo. */
    static final String NO_RACE_AHEAD = NEXT_RACE + "none marked in the next " + AthleteEventService.DAYS_AHEAD
            + " days.";

    /** Le regole sotto le righe: cosa farne. In una costante per la stessa ragione di {@link #HEADER}. */
    static final String RULES = "- THE DAY COUNT ABOVE IS THE ONLY ONE THERE IS. Do not say \"tomorrow\","
            + " \"this Sunday\" or any other day-word unless it agrees with it: \"in 7"
            + " day(s)\" is not tomorrow. If you name a day, name it from the date on the"
            + " line.\n"
            + "- A RACE OR TEST ALREADY RUN says how it went: THE RESULT THEY WROTE is the"
            + " race's own figure, and THE WORKOUT THEIR WATCH RECORDED FOR IT carries the rest -"
            + " heart rate, cadence, power, climb. Quote both as that race's, the written one first"
            + " where they differ. The same workout can also be among their last sessions: it is"
            + " the race, not another run. Where neither is there, you do not know how it went:"
            + " ask, do not guess.\n"
            + "- A LINE MARKED DONE IS BEHIND THEM, and so is every target that was set for it. The race their"
            + " training points to now is the one on the NEXT RACE AHEAD line, and when that line says none, there"
            + " is no race to build towards: never present a race already run, or its target, as still to come.\n"
            + "- THESE ARE ALREADY IN THEIR CALENDAR. Never ask them to add one that is"
            + " listed above, and never offer to save it again - they have done it, and"
            + " being asked twice reads as an application that is not keeping up.\n"
            + "- WHAT THEY CHANGE depends on which they are. The days before a race are"
            + " for arriving fresh, so load comes OUT of them; the days after are for"
            + " recovering, and soreness then is that race and not a trait of theirs. A"
            + " return to training starts the load low whatever the weekly target says. An"
            + " operation is not a training decision at all: say what you can advise"
            + " around it and leave the rest to the people treating them.\n"
            + "- AND ANYTHING OLDER OR FURTHER OFF THAN THESE IS NOT HERE, so do not"
            + " invent one. If the athlete mentions a race in a note and there is no line"
            + " above for it, you do not know when it is - say so rather than guessing,"
            + " and tell them to mark the day with \"add a race or an event\" on the home"
            + " page, so you can count the days to it instead of reading a sentence that"
            + " stopped being true.\n";

    private MarkedDates() {
    }

    /**
     * Le date segnate per un prompt: le righe già scritte e, a parte, le gare e i test, per chi le confronta con gli
     * obiettivi ({@link GoalsAndRaces}).
     *
     * <p>Una lettura sola per richiesta, passata a tutti e due i blocchi: due letture della stessa finestra sarebbero
     * due risposte che di solito coincidono.
     *
     * @param lines le righe, con i giorni contati e, se ci sono date, l'ultima che dice la prossima gara
     * @param races le gare e i test della finestra, dal più vecchio
     * @param today il giorno da cui sono contati
     */
    record Window(List<String> lines, List<Race> races, LocalDate today) {
    }

    /**
     * Una gara o un test segnati.
     *
     * @param run vero quando è già stata corsa: un giorno passato, o oggi con il risultato già scritto
     */
    record Race(EventKind kind, SportType sport, String title, LocalDate on, boolean run) {
    }

    /**
     * La riga della prossima gara: la prima non ancora corsa, da oggi in avanti, o «nessuna».
     *
     * <p>Il commento del 02/11 parlava del «tuo obiettivo» come di una cosa davanti, il giorno dopo la gara: la riga
     * della gara diceva che era passata, ma nessuna riga diceva cosa ci fosse dopo, e il modello riempiva il vuoto con
     * l'ultima che aveva letto.
     */
    static String nextRace(List<Race> races, LocalDate today) {
        return races.stream()
                .filter(race -> !race.run() && !race.on().isBefore(today))
                .findFirst()
                .map(race -> NEXT_RACE + race.kind().name()
                        + (race.sport() == null ? "" : " (" + race.sport().name() + ")")
                        + " \"" + race.title() + "\" on " + race.on() + ", " + inDays(race.on(), today))
                .orElse(NO_RACE_AHEAD);
    }

    /** «TODAY» o «in N day(s)», per una data che non è passata. */
    static String inDays(LocalDate day, LocalDate today) {
        long days = ChronoUnit.DAYS.between(today, day);
        return days == 0 ? "TODAY" : "in " + days + " day(s)";
    }

    /**
     * Le righe già datate, con le istruzioni su cosa farne.
     *
     * @param marked da {@link AthleteEventService#forThePrompt}, già con i giorni contati. Nulla o senza righe
     *     quando non c'è niente segnato, e allora non si scrive nulla: un titolo senza righe sotto è un invito a
     *     inventarne una
     */
    static void appendTo(StringBuilder text, Window marked) {
        if (marked == null || marked.lines().isEmpty()) {
            return;
        }
        text.append(HEADER);
        marked.lines().forEach(line -> text.append(line).append('\n'));
        text.append(RULES);
    }
}
