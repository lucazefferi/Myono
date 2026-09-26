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
 * <b>I comandi piccoli dell'agenda prendono un dito da 44 punti, senza cambiare il disegno.</b>
 *
 * <p>La lezione del taglio 2 (verifiche del 26/09, misurate con {@code elementFromPoint}): le frecce
 * della settimana erano 32×32, il {@code +} di un giorno 26×26, la X delle righe 34×30. Il disegno
 * resta quello — un margine negativo o un figlio trasparente allargano il bersaglio e lasciano
 * l'ingombro com'era, così a 360 punti la pastiglia «Settimana prossima» non torna a capo. Il numero
 * vero lo misura il controllo a occhio; qui si tengono le dichiarazioni che lo fanno vero, perché una
 * regola spostata o sovrascritta non va rossa da nessuna parte.
 *
 * <p>Il cerchio di una seduta resta 30×30 di proposito (decisioni del 26/09): è la presa del
 * trascinamento e porta {@code touch-action: none}, e un bersaglio più grande allargherebbe la zona in
 * cui la pagina non scorre — l'allargamento che il commento di {@code .agenda-disc} ha già rifiutato.
 */
class TheAgendaTakesAFingerTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    @Test
    @DisplayName("le frecce della settimana e del mese: 44 di bersaglio, 32 di ingombro")
    void theArrowsAreFingerSized() throws IOException {
        String arrows = body(read(), ".agenda-week-nav .week-nav,\n.agenda-month-nav .week-nav");
        assertThat(arrows).contains("width: 44px").contains("height: 44px").contains("margin: -6px");
    }

    @Test
    @DisplayName("il + di un giorno: il suo segno resta 26, un figlio trasparente lo porta a 44")
    void thePlusIsFingerSized() throws IOException {
        String css = read();
        assertThat(body(css, ".agenda-add > span")).contains("position: absolute").contains("inset: -9px");
        assertThat(body(css, ".agenda-add")).contains("width: 26px").contains("height: 26px");
    }

    @Test
    @DisplayName("le righe dell'agenda: il margine sul collegamento, e la X da 44")
    void theRowsTakeAFinger() throws IOException {
        String css = read();
        assertThat(selectorOf(css, "padding: 0; gap: 0;")).contains(".record-tile.agenda-row");
        assertThat(selectorOf(css, "margin: -7px -6px;")).contains(".record-tile.agenda-row > .record-erase .orb-x");
    }

    /** Il foglio senza commenti. */
    private static String read() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /** Il corpo della regola il cui selettore è esattamente questo; una e una sola. */
    private static String body(String css, String selector) {
        List<String> found = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            if (rule.group(1).strip().equals(selector)) {
                found.add(rule.group(2));
            }
        }
        assertThat(found).as("una regola per " + selector).hasSize(1);
        return found.get(0);
    }

    /** Il selettore della regola che contiene questa dichiarazione, con gli spazi ridotti. */
    private static String selectorOf(String css, String declaration) {
        StringBuilder all = new StringBuilder();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            if (rule.group(2).replaceAll("\\s+", " ").contains(declaration)) {
                all.append(rule.group(1).strip()).append('\n');
            }
        }
        return all.toString();
    }
}
