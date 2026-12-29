package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un modulo che chiama il modello dice che sta lavorando, altrimenti viene premuto due volte.
 *
 * <p>Riferito come <i>«Onboarding schede palestra non va bottone per creazione»</i>, e il bottone
 * c'era e funzionava: è un {@code <form>} normale che atterra su un redirect, e fra la pressione e
 * il redirect ci sono <b>venti secondi</b> in cui non cambia niente — nessuna animazione, il
 * bottone non cambia parola, la pagina resta identica. Da fuori è indistinguibile da un bottone
 * rotto.
 *
 * <p>E la seconda pressione non è innocua: nessuno di questi endpoint è idempotente, quindi il
 * secondo invio <b>scrive di nuovo</b> e <b>spende una seconda interazione</b> della giornata
 * dell'atleta. Chi crede che non abbia funzionato paga due volte.
 *
 * <p>Il rimedio esisteva già — {@code data-waiting} su HTMX-meno-moduli, che {@code app.js} scopre
 * all'invio e che disabilita i submit — ed era applicato alle due letture di foto lunghe. Le due
 * attese della procedura guidata non ce l'avevano. Dal 06/10 le due letture di foto partono con HTMX,
 * perché l'invio si veda (DA-FARE §35): la loro attesa è l'{@code hx-indicator}, che vale lo stesso.
 *
 * <p>È una scansione del sorgente, cioè lo strumento giusto per un fatto sul sorgente: quali
 * moduli portano l'attributo. Che l'elemento nominato esista è la metà che di solito manca — un
 * {@code data-waiting} che punta a un id inesistente non fa niente e non rompe niente.
 */
class ASlowPressSaysSoTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /**
     * I moduli che aspettano il modello, e quindi devono dirlo.
     *
     * <p>Scritto a mano e non dedotto: "questo endpoint chiama il modello" non si legge dal
     * markup. Una riga nuova qui è il prezzo di una funzione nuova che fa aspettare l'atleta.
     */
    private static final List<String> SLOW = List.of(
            "/plans/import",     // legge la foto di una scheda
            "/diet/scan");       // legge la foto di un piano alimentare

    @Test
    @DisplayName("ogni modulo che fa aspettare l'atleta porta data-waiting, o con HTMX il suo hx-indicator")
    void everySlowFormSaysItIsWorking() throws IOException {
        List<String> silent = new ArrayList<>();
        for (String action : SLOW) {
            String form = formPostingTo(action);
            if (form == null) {
                silent.add(action + " (nessun modulo lo invia: la riga in SLOW è vecchia)");
            } else if (!form.contains("data-waiting=") && !form.contains("hx-indicator=")) {
                silent.add(action);
            }
        }

        assertThat(silent)
                .as("venti secondi senza un segno sono un bottone rotto per chi lo preme, e la"
                        + " seconda pressione scrive di nuovo e spende una seconda interazione")
                .isEmpty();
    }

    @Test
    @DisplayName("e l'elemento che data-waiting nomina esiste davvero nella stessa pagina")
    void thenamedElementExists() throws IOException {
        Pattern declares = Pattern.compile("data-waiting=\"([^\"]+)\"");
        List<String> dangling = new ArrayList<>();

        for (Path file : pages()) {
            String source = Files.readString(file);
            for (Matcher m = declares.matcher(source); m.find(); ) {
                if (!source.contains("id=\"" + m.group(1) + "\"")
                        && !everyPageOf(file, source.substring(0, m.start()), "id=\"" + m.group(1) + "\"")) {
                    dangling.add(file.getFileName() + " → " + m.group(1));
                }
            }
        }

        assertThat(dangling)
                .as("un data-waiting che punta a un id che non c'è non scopre niente, non solleva"
                        + " niente e lascia la pressione muta esattamente come prima")
                .isEmpty();
    }

    /** A form in a fragment (29/12): the element is in every page that includes that fragment, and there is one at least. */
    private static boolean everyPageOf(Path file, String before, String element) throws IOException {
        Matcher named = Pattern.compile("th:fragment=\"(\\w+)").matcher(before);
        String fragment = null;
        while (named.find()) {
            fragment = named.group(1);
        }
        String included = file.getFileName().toString().replace(".html", "") + " :: " + fragment + "}";
        int pages = 0;
        for (Path page : pages()) {
            String source = Files.readString(page);
            if (source.contains(included)) {
                pages++;
                if (!source.contains(element)) {
                    return false;
                }
            }
        }
        return pages > 0;
    }

    /** Il testo del {@code <form>} che invia a quell'indirizzo, o null se non ce n'è nessuno. */
    private static String formPostingTo(String action) throws IOException {
        for (Path file : pages()) {
            String source = stripComments(Files.readString(file));
            int at = source.indexOf("@{" + action + "}");
            if (at < 0) {
                continue;
            }
            int opens = source.lastIndexOf("<form", at);
            int closes = source.indexOf(">", at);
            if (opens >= 0 && closes > opens) {
                return source.substring(opens, closes);
            }
        }
        return null;
    }

    /**
     * Via i commenti prima di cercare: questi sono i commenti che <b>spiegano</b> l'attributo, e
     * contengono la parola che il test cerca. È la trappola che questo progetto ha già incontrato
     * dieci volte.
     */
    private static String stripComments(String html) {
        return html.replaceAll("(?s)<!--.*?-->", "");
    }

    private static List<Path> pages() throws IOException {
        try (var files = Files.walk(TEMPLATES)) {
            return files.filter(file -> file.toString().endsWith(".html")).sorted().toList();
        }
    }
}
