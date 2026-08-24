package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The two daily allowances, shown as two numbers on the home page.
 *
 * <p>"Metti un contatore delle interazioni rimanenti giornaliero, sia commenti automatici che
 * domande, in generale i due contatori per i due tetti." Asked for the day after a red banner said
 * "hai esaurito le interazioni AI di oggi" while the chat carried on answering — which it was right
 * to do, because the ceiling that had been reached was the other one.
 *
 * <p>Two numbers is the requirement, not a detail of the layout: one number would have to pick
 * which of the two ceilings it meant, and would be wrong about the other half the time. That is the
 * confusion this replaces, so it is what the test holds.
 */
class AiAllowanceTest {

    private static final Path FRAGMENT =
            Path.of("src/main/resources/templates/fragments/ai-allowance.html");
    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path ADVICE =
            Path.of("src/main/java/app/koraei/controller/AiAllowanceAdvice.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("both ceilings are on the page, each as its own meter")
    void theHomeShowsBothCounters() throws IOException {
        String fragment = read(FRAGMENT);

        assertThat(fragment)
                .as("the athlete's own allowance")
                .contains("#{ai.left.used(${aiAllowance.usedPercent()})}")
                .as("and the one the coach spends on comments nobody asked for")
                .contains("#{ai.left.used(${aiAllowance.adviceUsedPercent()})}");
        assertThat(fragment.split("class=\"ai-left-track\"", -1).length - 1)
                .as("una barra per riserva, e due riserve")
                .isEqualTo(2);
        // Niente conteggio da zero qui: si accende quando entra nello schermo, e questo vive in
        // un pannello che si apre gia' sul proprio contenuto - ripartirebbe da zero a ogni apertura,
        // che si legge come un caricamento e non come un residuo.
        assertThat(fragment).doesNotContain("data-countup");

        // Un conto che non scende non e' un conto: all'account senza tetto non si mostra niente.
        assertThat(fragment).contains("!aiAllowance.unlimited()");
        // E niente esplode sulle schermate che non lo mettono nel modello.
        assertThat(fragment).contains("aiAllowance != null");

        // In cima al menu, che sta nel layout: sulla home lo si e' provato come blocco e come riga,
        // e tutte e due le volte spingeva in basso le cifre di cui l'anello e' fatto.
        String layout = read(LAYOUT);
        int testataDelMenu = layout.indexOf("<div class=\"menu-head\">");
        int contatori = layout.indexOf("~{fragments/ai-allowance :: counters}");
        int primaVoce = layout.indexOf("th:href=\"@{/dashboard}\"", testataDelMenu);
        assertThat(contatori).as("the drawer draws it").isGreaterThan(0);
        assertThat(contatori)
                .as("in the drawer, above the eleven destinations rather than buried under them")
                .isGreaterThan(testataDelMenu)
                .isLessThan(primaVoce);

        // Il menu sta nel layout, quindi la lettura vale per ogni pagina e non per la sola home:
        // e' un'advice e non una riga in un controller.
        assertThat(read(ADVICE))
                .contains("@ModelAttribute(\"aiAllowance\")")
                .contains("budget.allowance(user.id())");
    }

    /**
     * The "?" is not decoration here: it is the reason the row is worth showing at all.
     *
     * <p>"Bella, ma metti il punto interrogativo per fare capire a cosa servono." Two bare numbers
     * under a score out of a hundred explain nothing on their own — "why two?" is the whole
     * question, and it is the one the red banner never answered. The disclosure is the same one the
     * readiness state above it uses, so the page has one way of explaining itself rather than two.
     */
    @Test
    @DisplayName("the row opens onto why there are two numbers, in both languages")
    void theExplanationIsThere() throws IOException {
        String fragment = read(FRAGMENT);

        assertThat(fragment)
                .as("a <details> with the page's own disclosure mark, not a bare row of figures")
                .contains("<details class=\"explain ai-left\"")
                .contains("<span class=\"explain-mark\" aria-hidden=\"true\">?</span>");

        // Le cifre stanno nel <summary>: aprire il menu le mostra, il "?" le spiega. Nel corpo
        // comparirebbero solo dopo una pressione, e un contatore che si nasconde non conta.
        int sommario = fragment.indexOf("<summary>");
        int corpo = fragment.indexOf("</summary>");
        assertThat(fragment.indexOf("${aiAllowance.usedPercent()}")).isBetween(sommario, corpo);
        assertThat(fragment.indexOf("${aiAllowance.adviceUsedPercent()}")).isBetween(sommario, corpo);

        // E nessun conteggio assoluto: erano "25 domande tue", e rivelavano il tetto in corpo piu'
        // grande della frase che lo stava nascondendo.
        assertThat(fragment)
                .as("solo percentuali: un conteggio direbbe quante ne hai in un giorno")
                .doesNotContain("${aiAllowance.left()}")
                .doesNotContain("${aiAllowance.adviceLeft()}");

        // Una barra per cifra, e la larghezza arriva come classe: la Content-Security-Policy non
        // ammette stili in linea, quindi senza la classe la barra resterebbe a zero per tutti.
        assertThat(fragment)
                .as("due barre, una per riserva, e il colore che avvisa quando si riempiono")
                .contains("'fill-' + ${aiAllowance.usedPercent()}")
                .contains("'fill-' + ${aiAllowance.adviceUsedPercent()}")
                .contains("${aiAllowance.usedLevel()}")
                .contains("${aiAllowance.adviceUsedLevel()}");

        // I due tetti NON si dicono piu'. Li diceva - arrivavano dal server come parametri, cosi'
        // una frase non poteva diventare falsa quando la configurazione cambiava - e sono stati
        // tolti per una ragione diversa e dichiarata: "nel ? non specificare quante interazioni puoi
        // fare, questo ci permette di tenere sulle spine lo user e di invogliare a comprare il
        // premium". Quello che resta e' perche' le riserve sono due e quando si riazzerano.
        assertThat(fragment)
                .as("nessun parametro nella frase: il totale non si dichiara piu'")
                .contains("th:text=\"#{ai.left.body}\"")
                .doesNotContain("aiAllowance.cap()")
                .doesNotContain("aiAllowance.adviceCap()");

        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            String testo = read(Path.of("src/main/resources/" + bundle));
            assertThat(testo)
                    .as(bundle + " carries every key the fragment asks for")
                    .contains("ai.left.questions=")
                    .contains("ai.left.advice=")
                    .contains("ai.left.body=");

            String frase = testo.lines()
                    .filter(l -> l.startsWith("ai.left.body="))
                    .findFirst()
                    .orElseThrow();
            assertThat(frase)
                    .as(bundle + " non dice quante ne restano in un giorno, ne' a mano ne' da un "
                            + "segnaposto: e' la richiesta, ed e' anche il motivo per cui le due "
                            + "barre esistono - dicono a che punto si e' senza dire di quanto")
                    .doesNotContain("{0}")
                    .doesNotContain("{1}")
                    .doesNotContain("25")
                    .doesNotContain("16");
        }
    }
}
