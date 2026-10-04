package app.hybrx.service;

import java.util.List;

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

    private MarkedDates() {
    }

    /**
     * Le righe già datate, con le istruzioni su cosa farne.
     *
     * @param marked da {@link AthleteEventService#forThePrompt}, già con i giorni contati. Vuota
     *     quando non c'è niente segnato, e allora non si scrive nulla: un titolo senza righe sotto
     *     è un invito a inventarne una
     */
    static void appendTo(StringBuilder text, List<String> marked) {
        if (marked == null || marked.isEmpty()) {
            return;
        }
        text.append("\nTHE DATES THIS ATHLETE HAS MARKED - races, tests, a return to training, an")
                .append(" operation. The days are counted for you and the direction of time is")
                .append(" written out: NEVER call something in the past \"coming up\", and never")
                .append(" plan towards a day that has already been.\n");
        marked.forEach(line -> text.append(line).append('\n'));
        text.append("- THE DAY COUNT ABOVE IS THE ONLY ONE THERE IS. Do not say \"tomorrow\",")
                .append(" \"this Sunday\" or any other day-word unless it agrees with it: \"in 7")
                .append(" day(s)\" is not tomorrow. If you name a day, name it from the date on the")
                .append(" line.\n")
                .append("- A RACE OR TEST ALREADY RUN says how it went: THE RESULT THEY WROTE is the")
                .append(" race's own figure, and THE WORKOUT THEIR WATCH RECORDED FOR IT carries the rest -")
                .append(" heart rate, cadence, power, climb. Quote both as that race's, the written one first")
                .append(" where they differ. The same workout can also be among their last sessions: it is")
                .append(" the race, not another run. Where neither is there, you do not know how it went:")
                .append(" ask, do not guess.\n")
                .append("- THESE ARE ALREADY IN THEIR CALENDAR. Never ask them to add one that is")
                .append(" listed above, and never offer to save it again - they have done it, and")
                .append(" being asked twice reads as an application that is not keeping up.\n")
                .append("- WHAT THEY CHANGE depends on which they are. The days before a race are")
                .append(" for arriving fresh, so load comes OUT of them; the days after are for")
                .append(" recovering, and soreness then is that race and not a trait of theirs. A")
                .append(" return to training starts the load low whatever the weekly target says. An")
                .append(" operation is not a training decision at all: say what you can advise")
                .append(" around it and leave the rest to the people treating them.\n")
                .append("- AND ANYTHING OLDER OR FURTHER OFF THAN THESE IS NOT HERE, so do not")
                .append(" invent one. If the athlete mentions a race in a note and there is no line")
                .append(" above for it, you do not know when it is - say so rather than guessing,")
                .append(" and tell them to mark the day with \"add a race or an event\" on the home")
                .append(" page, so you can count the days to it instead of reading a sentence that")
                .append(" stopped being true.\n");
    }
}
