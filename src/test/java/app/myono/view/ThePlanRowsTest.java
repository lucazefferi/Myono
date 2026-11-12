package app.myono.view;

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
 * <b>Le righe di una scheda in «Riordina» sono righe di elenco, con la presa a sinistra</b>: nate con la libreria delle
 * schede (mock 06, taglio 4a, 26/09), che non c'e' piu' dal 24/10 (Luca: «Toglierla, senza riordino»). Le regole della
 * riga ({@code .plan-row}, {@code .plan-grip}, {@code .plan-move}) le usano ancora le voci di una scheda e i blocchi; qui
 * le guardie sul foglio di stile, che prima stavano accanto alle prove della pagina della libreria.
 *
 * <p>Prima ogni riga era una carta a sé, con il collegamento esteso a velo ({@code ::after} con {@code inset: 0}). Adesso
 * è una riga di elenco come quelle della home e dell'agenda ({@code li.record-tile}): <b>la presa a sinistra</b>
 * (<i>«l'icona per spostare le schede deve stare a sinistra»</i>), il collegamento con il nome e la riga piccola.
 */
class ThePlanRowsTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /**
     * <b>La presa sta a sinistra sullo schermo, non solo nel markup</b> (critiche P E1, S E13): la
     * regola di tutte le prese la mandava in fondo alla riga ({@code order: 9}), e in una riga flex
     * una prova sull'ordine del markup resta verde con la presa a destra. Nessuna regola che raggiunge
     * la presa della libreria le dà un {@code order} positivo; la misura vera è nel browser.
     */
    @Test
    @DisplayName("nessuna regola manda in fondo la presa della libreria")
    void theGripStaysOnTheLeft() throws IOException {
        assertThat(orderedGrips(css())).isEmpty();
    }

    @Test
    @DisplayName("la guardia vede la presa mandata in fondo, e lascia stare un order che non la sposta")
    void theGuardSeesAGripSentRight() {
        String sheet = String.join("\n",
                ".plan-grip { flex: 0 0 auto; order: 9; }",
                ".plan-row > .plan-grip { order: 2 }",
                ".plan-row > .plan-grip { order: -1; }",
                ".plan-row > .plan-grip { margin-left: 4px; }");
        assertThat(orderedGrips(sheet)).hasSize(2);
    }

    /**
     * <b>Niente velo, e la riga non torna la carta di prima</b> (critica P E2): con le regole di
     * {@code .plan-library-cards} ancora nel foglio la riga restava una griglia alta 92 con
     * {@code overflow: hidden}, cioè un contenitore che scorre nella catena della presa; con il
     * blocco a 520 punti si impilava, alta 189. Nessuna regola fuori da {@code .plan-row} dà alla
     * riga un {@code display} o una direzione, e nessuna stende il collegamento con un
     * {@code ::after}.
     */
    @Test
    @DisplayName("nessun velo sul collegamento, e nessuna regola vecchia sulla forma della riga")
    void noVeilAndNoOldCard() throws IOException {
        String css = css();
        assertThat(css).doesNotContain("plan-library-card");
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            String selector = rule.group(1).strip();
            for (String one : selector.split(",")) {
                String part = one.strip();
                // ::after e ::before: il velo rimesso come ::before restava verde (V30). La presa
                // disegna i suoi punti con un ::before, ed e' la sola eccezione.
                if ((part.contains(".plan-row") || part.contains(".plan-cards")) && part.matches(".*::(?:after|before).*")
                        && !part.endsWith(".plan-grip::before")) {
                    throw new AssertionError("un velo sulla riga della libreria: " + selector);
                }
                // Le pseudo-classi con l'argomento tolte prima: «.plan-card-row:not(.plan-way)», la
                // forma del blocco vecchio a 520 punti, sfuggiva alla forma senza parentesi (V13b).
                String bare = part.replaceAll(":(?:not|is|where|has)\\([^()]*\\)", "");
                if (bare.matches(".*\\.plan-card-row(?:[.:][\\w-]+)*$") && !part.contains(".plan-row")
                        && rule.group(2).matches("(?s).*(?:^|[;\\s])(?:display|flex-direction|grid-template-columns)\\s*:.*")) {
                    throw new AssertionError("una regola che ridisegna la riga fuori da .plan-row: " + selector);
                }
            }
        }
    }

    /**
     * <b>La riga presa col dito è piena</b> (critica P E14): una tessera d'elenco non ha fondo, e la
     * riga in aria mostrava attraverso quella che stava scavalcando - «due nomi sovrapposti nello
     * stesso rettangolo». In aria e trasparente ai puntatori, perché {@code elementFromPoint} veda la
     * riga sotto.
     */
    @Test
    @DisplayName("la riga trascinata ha un fondo pieno, un'ombra e non prende il puntatore")
    void theLiftedRowIsOpaque() throws IOException {
        String css = css();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        String body = null;
        while (rule.find()) {
            if (rule.group(1).strip().equals(".plan-row.is-dragging")) {
                body = rule.group(2);
            }
        }
        assertThat(body).as("la regola della riga in aria").isNotNull()
                .contains("background: var(--surface-2)")
                .contains("pointer-events: none")
                .contains("box-shadow:");
        // E nessun'altra regola sulla riga in aria le toglie il fondo o le ridà il puntatore: una
        // regola dopo con un altro selettore restava verde (V23).
        Matcher later = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (later.find()) {
            for (String one : later.group(1).split(",")) {
                String part = one.strip();
                if (part.contains(".plan-row") && part.matches(".*\\.is-dragging$") && !part.equals(".plan-row.is-dragging")) {
                    assertThat(later.group(2)).as(part)
                            .doesNotContainPattern("(?:^|[;\\s])background(?:-color)?\\s*:")
                            .doesNotContainPattern("pointer-events\\s*:");
                }
            }
        }
    }

    /**
     * <b>La presa a sinistra, anche contro un fratello mandato davanti</b> (V31): un {@code order}
     * negativo sul collegamento o su «Esegui» li porta prima della presa. Solo le frecce di chi non
     * ha lo script ne hanno uno, perché prendono il posto della presa, che allora è nascosta.
     */
    @Test
    @DisplayName("nessun fratello della presa passa davanti a lei")
    void nothingGoesBeforeTheGrip() throws IOException {
        assertThat(siblingsBeforeTheGrip(css())).isEmpty();
        assertThat(siblingsBeforeTheGrip(".record-tile.plan-row > .record-open { order: -1; align-self: stretch; }"))
                .as("la guardia lo vede").hasSize(1);
    }

    private static List<String> siblingsBeforeTheGrip(String css) {
        List<String> found = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            if (!rule.group(2).matches("(?s).*(?:^|[;\\s])order\\s*:\\s*-.*")) {
                continue;
            }
            for (String one : rule.group(1).split(",")) {
                String part = one.strip();
                if (part.contains(".plan-row") && !part.matches(".*\\.plan-(?:grip|move)$")) {
                    found.add(part);
                }
            }
        }
        return found;
    }

    /** I selettori che raggiungono la presa della libreria con un order positivo. */
    private static List<String> orderedGrips(String css) {
        List<String> found = new ArrayList<>();
        Pattern positive = Pattern.compile("(?:^|[;\\s])order\\s*:\\s*[1-9]");
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            for (String one : rule.group(1).split(",")) {
                String part = one.strip();
                if (part.matches(".*\\.plan-grip(?:[.:][\\w-]+)*$") && positive.matcher(rule.group(2)).find()) {
                    found.add(part);
                }
            }
        }
        return found;
    }
}
