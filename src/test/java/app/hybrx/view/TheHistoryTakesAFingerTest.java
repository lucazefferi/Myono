package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Lo storico prende il dito</b> (taglio 5, 26/09): il bersaglio è la tessera intera, e ogni comando
 * piccolo prende 44 punti. Misurato il 26/09 prima del taglio: collegamento alto 41 su una riga di 67
 * (i dodici punti sopra e sotto erano della tessera e non aprivano niente), condividi e la X 34×30, il
 * «+» in fondo a tutta riga, «Più vecchi» 56×20.
 *
 * <p>Sono fatti del foglio di stile, e si leggono lì, <b>stretti sul selettore e larghi sulle regole
 * scritte dopo</b> (la lezione dei tagli prima): una regola aggiunta più giù con un altro selettore che
 * rimette il margine sulla tessera, o la misura sulla X, va rossa anche lei. Che a schermo sia così lo
 * misura il controllo col dito (skill {@code controllo-ui}).
 */
class TheHistoryTakesAFingerTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /** Una regola: i selettori, uno per uno, e il corpo; e se sta dentro a un {@code @media}. */
    record Rule(List<String> selectors, String body, String media) {
    }

    static List<Rule> rules() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        List<Rule> rules = new ArrayList<>();
        collect(css, "", rules);
        return rules;
    }

    private static void collect(String css, String media, List<Rule> rules) {
        int i = 0;
        while (i < css.length()) {
            int open = css.indexOf('{', i);
            if (open < 0) {
                return;
            }
            String head = css.substring(i, open).trim();
            int depth = 0;
            int close = open;
            for (; close < css.length(); close++) {
                if (css.charAt(close) == '{') {
                    depth++;
                } else if (css.charAt(close) == '}' && --depth == 0) {
                    break;
                }
            }
            String body = css.substring(open + 1, Math.min(close, css.length()));
            if (head.startsWith("@")) {
                collect(body, head, rules);
            } else {
                List<String> selectors = new ArrayList<>();
                for (String one : head.split(",")) {
                    selectors.add(one.strip().replaceAll("\\s+", " "));
                }
                rules.add(new Rule(selectors, body, media));
            }
            i = close + 1;
        }
    }

    /** L'ultimo pezzo di un selettore, quello che dice a chi si applica la regola. */
    private static String subject(String selector) {
        String[] parts = selector.split("\\s*[ >+~]\\s*");
        return parts[parts.length - 1];
    }

    private static boolean names(String compound, String cls) {
        return Pattern.compile("\\." + Pattern.quote(cls) + "(?![-\\w])").matcher(compound).find();
    }

    @Test
    @DisplayName("il margine sta sul collegamento e non sulla tessera, anche con una regola scritta dopo")
    void theMarginIsOnTheLink() throws IOException {
        boolean linkHasIt = false;
        for (Rule rule : rules()) {
            for (String selector : rule.selectors()) {
                String subject = subject(selector);
                if (names(subject, "history-tile") && rule.body().matches("(?s).*\\bpadding(-[a-z]+)?\\s*:.*")) {
                    assertThat(rule.body().replaceAll("\\s+", " "))
                            .as("«%s» rimette un margine sulla tessera: i punti sopra e sotto non aprirebbero niente", selector)
                            .containsPattern("padding\\s*:\\s*0\\s*;");
                }
                if (selector.contains("history-tile") && names(subject, "record-open")
                        && rule.body().contains("padding:") && !rule.body().matches("(?s).*padding\\s*:\\s*0\\s*;.*")) {
                    linkHasIt = true;
                }
            }
        }
        assertThat(linkHasIt).as("il margine lo ha il collegamento della riga dello storico").isTrue();
    }

    @Test
    @DisplayName("condividi e la X prendono 44 punti, e nessuna regola dopo li rimpicciolisce")
    void theCommandsTake44() throws IOException {
        boolean sized = false;
        for (Rule rule : rules()) {
            for (String selector : rule.selectors()) {
                if (!selector.contains("history-t") || !names(subject(selector), "orb-x")) {
                    continue;
                }
                Matcher width = Pattern.compile("(?<![-\\w])(min-)?(width|height)\\s*:\\s*(\\d+)px").matcher(rule.body());
                while (width.find()) {
                    assertThat(Integer.parseInt(width.group(3)))
                            .as("«%s» %s", selector, width.group()).isGreaterThanOrEqualTo(44);
                    sized = true;
                }
            }
        }
        assertThat(sized).as("una regola da' la misura ai comandi della riga dello storico").isTrue();
    }

    /**
     * La cartolina è uno script: senza, «condividi» è un bottone che non fa niente, e non si disegna.
     * Il gancio sta nel selettore di una regola con {@code display: none} dentro al {@code @media}.
     */
    @Test
    @DisplayName("senza script condividi non si disegna")
    void shareIsNotDrawnWithoutAScript() throws IOException {
        boolean hidden = false;
        for (Rule rule : rules()) {
            if (!rule.media().contains("scripting: none")) {
                continue;
            }
            for (String selector : rule.selectors()) {
                if (names(subject(selector), "history-share") && rule.body().matches("(?s).*display\\s*:\\s*none.*")) {
                    hidden = true;
                }
            }
        }
        assertThat(hidden).isTrue();
    }

    @Test
    @DisplayName("il «+» dello storico e «Più vecchi» prendono 44 punti d'altezza")
    void thePlusAndThePagerTake44() throws IOException {
        boolean plus = false;
        boolean pager = false;
        for (Rule rule : rules()) {
            for (String selector : rule.selectors()) {
                if (selector.contains(".history-commands") && names(subject(selector), "manual-entry-open")
                        && rule.body().matches("(?s).*min-height\\s*:\\s*44px.*")) {
                    plus = true;
                }
                if (selector.matches(".*\\.history-pager a::after")
                        && rule.body().contains("position: absolute")
                        && rule.body().matches("(?s).*inset\\s*:\\s*-12px.*")) {
                    pager = true;
                }
            }
        }
        assertThat(plus).as("il «+» sotto la testata, alto 44").isTrue();
        assertThat(pager).as("un bersaglio trasparente attorno a «Più recenti» e «Più vecchi»").isTrue();
    }

    /**
     * La riga piccola in due pezzi: il giorno e l'ora non cedono, il record c'è intero o non c'è. Con i
     * puntini se ne andavano i minuti, l'unica cosa che distingue due sedute dello stesso giorno.
     */
    @Test
    @DisplayName("nella riga piccola il giorno e l'ora non cedono, e la riga resta alta una riga")
    void theDayAndTheHourDoNotGiveWay() throws IOException {
        boolean pieces = false;
        boolean oneLine = false;
        for (Rule rule : rules()) {
            for (String selector : rule.selectors()) {
                if (selector.equals(".record-sub.history-sub > *") && rule.body().matches("(?s).*flex\\s*:\\s*none.*")) {
                    pieces = true;
                }
                if (selector.equals(".record-sub.history-sub") && rule.body().contains("flex-wrap: wrap")
                        && rule.body().contains("height: 1.4em")) {
                    oneLine = true;
                }
            }
        }
        assertThat(pieces).as("i pezzi non cedono").isTrue();
        assertThat(oneLine).as("e quello che non ci sta va a capo dove non si vede").isTrue();
    }
}
