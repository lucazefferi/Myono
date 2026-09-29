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
 * <b>I comandi nuovi della home prendono un dito, e il «?» della condizione non sposta niente.</b>
 *
 * <p>Misurato con un dito vero nelle verifiche del 26/09 ({@code elementFromPoint} sugli assi, a
 * 360 punti): la X di una data 34×30, la pastiglia «Check-up» 100×32, le righe di «Oggi» alte 67 con
 * un collegamento di 41 - i 12 punti sopra e sotto non rispondevano. E aprendo il «?» accanto allo
 * stato, la parola e il «?» saltavano 16 punti a destra con un filo dell'accento accanto (il binario
 * generico delle pieghe aperte), e a 360 il «?» usciva dalla carta.
 *
 * <p>Sono proprietà del disegno, e il numero giusto lo decide il browser: lo misura il controllo a
 * occhio (skill {@code controllo-ui}). Qui si tengono le dichiarazioni che le fanno vere, perché
 * una regola spostata o sovrascritta in un altro punto del foglio non va rossa da nessuna parte.
 */
class TheHomeTakesAFingerTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path CHECKIN = Path.of("src/main/resources/static/css/checkin.css");

    @Test
    @DisplayName("sulle righe di «Oggi», delle date, dell'agenda e delle schede il margine sta sul collegamento, non sulla tessera")
    void theWholeTileIsTheTarget() throws IOException {
        String css = read(CSS);
        // Dal taglio 4a (26/09) anche le righe della libreria delle schede e «Me la scrive Hybrx»:
        // la riga di una scheda ha il suo margine accanto alla presa (TheLibraryTakesAFingerTest).
        // Dal taglio 5 lo storico allenamenti e gli import, nella stessa regola (TheHistoryTakesAFingerTest).
        // Dal taglio 6 le righe del corpo e del cibo: le impostazioni del peso, la porta della home e i
        // pasti (TheFoodPageTakesAFingerTest). Dal taglio 7 le conversazioni precedenti e le note
        // (CoachAndChatTakeAFingerTest).
        assertThat(body(css, ".home-today .record-tile,\n.record-tile.event-row,\n.record-tile.agenda-row,"
                + "\n.record-tile.plan-row,\n.record-tile.plan-way,\n.record-tile.history-tile,"
                + "\n.record-tile.job-row,\n.record-tile.body-row,\n.record-tile.meal-row,"
                + "\n.record-tile.conversation-row,\n.record-tile.memory-row,\n.record-tile.injury-row,"
                + "\n.record-tile.pr-row"))
                .containsPattern("(?<![-\\w])padding:\\s*0\\s*;");
        assertThat(body(css, ".home-today .record-tile > .record-open,\n.record-tile.event-row > .record-open,"
                + "\n.record-tile.agenda-row > .record-open,\n.record-tile.plan-way > .record-open,"
                + "\n.record-tile.history-tile > .record-open,\n.record-tile.job-row > .record-open,"
                + "\n.record-tile.body-row > .record-open,\n.record-tile.meal-row > .record-open,"
                + "\n.record-tile.conversation-row > .record-open,\n.record-tile.memory-row > .record-open,"
                + "\n.record-tile.injury-row > .record-open,\n.record-tile.pr-row > .record-open"))
                .containsPattern("(?<![-\\w])padding:\\s*12px")
                .contains("align-self: stretch");
    }

    @Test
    @DisplayName("la X di una data, e di una riga dell'agenda, prende un dito da 44 punti, con l'ingombro di prima")
    void theCrossIsFingerSized() throws IOException {
        // Due regole per lo stesso selettore: la misura del dito e, scritta dopo, lo spostamento a sinistra (`translate`)
        // che tiene il segno dentro alla riga. Il dito e' la prima; lo spostamento non cambia il bersaglio.
        String x = allBodies(read(CSS), ".record-tile.event-row .orb-x,\n.record-tile.agenda-row > .record-erase .orb-x");
        assertThat(x).contains("width: 44px").contains("height: 44px").contains("margin: -7px -6px");
    }

    @Test
    @DisplayName("la pastiglia del check-up prende un dito da 44 punti: 32 di disegno e 7 sopra e sotto il bordo")
    void theDoorIsFingerSized() throws IOException {
        String checkin = read(CHECKIN);
        assertThat(body(checkin, ".checkin-state")).contains("min-height: 32px");
        assertThat(body(checkin, ".checkin-door > .checkin-state::after"))
                .contains("top: -8px")
                .contains("bottom: -8px");
        assertThat(body(checkin, ".checkin-door > .checkin-state")).contains("position: relative");
    }

    @Test
    @DisplayName("aperto il «?», lo stato non si sposta e non prende il binario delle pieghe")
    void theStateWordStaysPut() throws IOException {
        String css = read(CSS);
        assertThat(body(css, "details.explain.readiness-state[open]"))
                .contains("padding-left: 0")
                .contains("border-left: 0");
        assertThat(body(css, "details.explain.readiness-state[open] > summary"))
                .contains("margin-left: 0")
                .contains("padding-left: 0");
    }

    /** Il foglio senza commenti. */
    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /** Il corpo della regola il cui selettore e' esattamente questo; una e una sola. */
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

    /** I corpi di tutte le regole con questo selettore, uno dietro l'altro: per un selettore scritto due volte. */
    private static String allBodies(String css, String selector) {
        StringBuilder found = new StringBuilder();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            if (rule.group(1).strip().equals(selector)) {
                found.append(rule.group(2));
            }
        }
        assertThat(found.toString()).as("almeno una regola per " + selector).isNotBlank();
        return found.toString();
    }
}
