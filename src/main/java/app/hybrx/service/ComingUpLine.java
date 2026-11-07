package app.hybrx.service;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import app.hybrx.dto.AthleteEventView;
import app.hybrx.dto.ComingUp;

/**
 * La riga sotto «In programma» sulla home: cosa dicono le carte sotto, in una frase corta.
 *
 * <p>Luca, 02/11, fra le due varianti del mock: la B, la riga che riassume («Oggi la corsa · la gara fra 3 giorni»), e non
 * una frase fissa («Oggi, domani e le prossime gare»). La scrive Java e non il template: i nomi delle discipline entrano
 * nella frase, e un {@code #{...}} dentro agli argomenti di un altro ferma la pagina a meta'
 * ({@code src/main/resources/templates/CLAUDE.md}).
 *
 * <p><b>Le regole.</b> Al piu' {@link #MOST_PARTS} pezzi, separati da «·», nell'ordine di quanto contano:
 * <ol>
 *   <li>la gara di oggi: «oggi la gara» - e allora le sedute di oggi non si nominano, il giorno e' della gara;</li>
 *   <li>le sedute del giorno delle carte: quando («oggi», «domani», il nome del giorno fino a sei giorni, poi «fra 9
 *       giorni») e cosa - una seduta col suo articolo («la corsa»), due di discipline diverse unite da «e» («la corsa e la
 *       palestra»), altrimenti il numero («3 sedute»);</li>
 *   <li>la gara della settimana: «la gara domani», «la gara fra 3 giorni»;</li>
 *   <li>i risultati da scrivere: «il risultato da scrivere», «2 risultati da scrivere»;</li>
 *   <li>il check-up: «il check-up da fare».</li>
 * </ol>
 * La prima lettera maiuscola. Esempi: «Oggi la corsa · la gara fra 3 giorni», «Domani la palestra · il check-up da fare»,
 * «Il check-up da fare», «Oggi la gara · il check-up da fare», «Giovedì 3 sedute · la gara fra 5 giorni».
 */
@Component
public class ComingUpLine {

    /** Due pezzi e basta: e' il sottotitolo di una carta, e le carte sotto dicono il resto. */
    static final int MOST_PARTS = 2;

    /** Il separatore, lo stesso punto mediano delle righe piccole delle carte. */
    static final String BETWEEN = " · ";

    /** Fino a quanti giorni da oggi il giorno si chiama per nome: oltre, «giovedì» potrebbe essere due giovedì. */
    static final int BY_NAME = 6;

    private final MessageSource messages;

    public ComingUpLine(MessageSource messages) {
        this.messages = messages;
    }

    /**
     * La riga, o null quando sotto non c'e' nessuna carta (e allora non c'e' nemmeno la testata). Vuota quando c'e' solo la
     * carta «Niente in programma», che non ha niente da riassumere.
     */
    public String of(ComingUp up, Locale locale) {
        if (up == null || !up.shows()) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        boolean raceToday = up.race() != null && up.race().isToday();
        if (raceToday) {
            parts.add(say("home.comingUp.raceToday", locale));
        }
        boolean testToday = up.test() != null && up.test().isToday();
        String dayPart = null;
        if (!up.sports().isEmpty() && !(raceToday && up.day().equals(up.today()))) {
            // Con il test di oggi davanti, «oggi» una volta sola: «Oggi il test · la palestra».
            dayPart = testToday && up.day().equals(up.today()) ? what(up.sports(), locale)
                    : say("home.comingUp.day", locale, when(up.day(), up.today(), locale), what(up.sports(), locale));
        }
        // I test e le sedute nell'ordine dei giorni (07/11: un test vale come un allenamento): la corsa di oggi prima del test
        // di giovedì, il test di oggi prima della palestra di lunedì.
        boolean dayFirst = dayPart != null && up.test() != null && up.test().eventOn().isAfter(up.day());
        if (dayFirst) {
            parts.add(dayPart);
        }
        // Il test come la gara (03/11): «oggi il test», o «il test giovedì».
        if (up.test() != null) {
            parts.add(up.test().isToday() ? say("home.comingUp.testToday", locale)
                    : say("home.comingUp.test", locale, when(up.test().eventOn(), up.today(), locale)));
        }
        for (AthleteEventView later : up.laterTests()) {
            parts.add(say("home.comingUp.test", locale, when(later.eventOn(), up.today(), locale)));
        }
        if (dayPart != null && !dayFirst) {
            parts.add(dayPart);
        }
        if (up.race() != null && !raceToday) {
            long days = up.race().days();
            parts.add(say("home.comingUp.race", locale,
                    days == 1 ? say("planned.tomorrow", locale) : say("event.away.ahead", locale, days)));
        }
        if (up.resultsToWrite() > 0) {
            parts.add(say("home.comingUp.results", locale, up.resultsToWrite()));
        }
        if (up.checkUpToDo()) {
            parts.add(say("home.comingUp.checkUp", locale));
        }
        String line = String.join(BETWEEN, parts.subList(0, Math.min(MOST_PARTS, parts.size())));
        return line.isEmpty() ? line : line.substring(0, 1).toUpperCase(locale) + line.substring(1);
    }

    /** «oggi», «domani», «giovedì», «fra 9 giorni». */
    private String when(LocalDate day, LocalDate today, Locale locale) {
        long days = ChronoUnit.DAYS.between(today, day);
        if (days <= 0) {
            return say("planned.today", locale);
        }
        if (days == 1) {
            return say("planned.tomorrow", locale);
        }
        return days <= BY_NAME ? day.getDayOfWeek().getDisplayName(TextStyle.FULL, locale)
                : say("event.away.ahead", locale, days);
    }

    /** «la corsa», «la corsa e la palestra», «3 sedute». */
    private String what(List<String> sports, Locale locale) {
        if (sports.size() == 1) {
            return the(sports.get(0), locale);
        }
        if (sports.size() == 2 && !sports.get(0).equals(sports.get(1))) {
            return say("home.comingUp.two", locale, the(sports.get(0), locale), the(sports.get(1), locale));
        }
        return say("home.comingUp.sessions", locale, sports.size());
    }

    /** La disciplina col suo articolo: «la corsa», «il nuoto», «l'Hyrox». */
    private String the(String sport, Locale locale) {
        return say("home.comingUp.the." + sport, locale);
    }

    private String say(String key, Locale locale, Object... args) {
        return messages.getMessage(key, args.length == 0 ? null : args, locale);
    }
}
