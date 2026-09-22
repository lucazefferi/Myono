package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.SportType;

/**
 * La sagoma della disciplina è accesa nel colore della disciplina.
 *
 * <p><b>Chiesto così:</b> <i>"anche qui devi usare icone in base alla disciplina e devono essere
 * colorate"</i>, con accanto lo storico e la carta dell'ultima sessione — le due schermate dove un
 * elenco di allenamenti diversi si legge tutto insieme.
 *
 * <p><b>Il colore è il terzo strato, e questo è ciò che lo rende lecito.</b> La sagoma dice quale
 * disciplina è, la parola accanto la nomina, e il colore arriva dopo: nessuno deve riconoscere una
 * disciplina dal colore, che è la condizione per poterlo usare su sei voci di cui due — camminata e
 * ciclismo — restano vicine a chi non distingue il rosso dal verde. Lo strumento di controllo delle
 * palette lo dice a chiare lettere e la scelta è stata fatta lo stesso, sapendolo.
 *
 * <p>La prova cammina sull'elenco delle discipline invece che su una lista scritta qui: il giorno
 * che ne entra una con una sagoma e senza colore, va in rosso chiedendo il colore — che è l'unico
 * momento in cui costa poco sceglierlo.
 */
class TheDisciplineWearsItsColourTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path STORICO =
            Path.of("src/main/resources/templates/fragments/workout-history.html");
    private static final Path ULTIMA =
            Path.of("src/main/resources/templates/fragments/last-session.html");

    private static String senzaCommenti(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?s)<!--.*?-->", "");
    }

    /**
     * Ogni disciplina che ha una sagoma ha anche un colore, e ce l'ha in tutti e due i temi: un
     * colore dichiarato solo sul buio lascia l'icona nel colore del testo sul chiaro, che non è una
     * rottura — è una riga che semplicemente non si accende, e nessuno se ne accorge dal diff.
     */
    @Test
    @DisplayName("ogni disciplina con una sagoma ha il suo colore, e in tutti e due i temi")
    void everySilhouetteHasAColour() throws IOException {
        String css = senzaCommenti(CSS);

        for (SportType sport : SportType.values()) {
            String suffisso = sport.name().toLowerCase(Locale.ROOT);
            if (!SportType.hasSilhouette(suffisso)) {
                continue;
            }
            String token = "--sport-" + suffisso + ":";
            assertThat(css.split(java.util.regex.Pattern.quote(token), -1).length - 1)
                    .as(sport + " ha un colore sul buio, uno sul chiaro e uno sul tema di sistema")
                    .isGreaterThanOrEqualTo(3);
            // Spostata, non cancellata: il colore distintivo adesso vive SOLO nel calendario del
            // mese - "le icone delle discipline devono avere il colore dell'accento ovunque, tranne
            // nel calendario mensile dove mantengono i loro colori distintivi per migliorare la
            // lettura". La garanzia e' la stessa - ogni disciplina con una sagoma ha il suo colore,
            // in tutti e due i temi - e cambia dove la si cerca.
            assertThat(css)
                    .as("e la casella del mese lo legge dalla disciplina scritta nella riga")
                    .contains(".agenda-month-sport[data-sport=\"" + suffisso + "\"]")
                    .contains("color: var(--sport-" + suffisso + ")");
        }
    }

    /**
     * <b>E fuori dal mese la sagoma prende l'accento.</b>
     *
     * <p>Il colore in questa applicazione marca ciò su cui si può agire, e sei colori diversi in un
     * elenco di allenamenti sono sei categorie che nessuno ha chiesto di distinguere — lì la
     * disciplina è già scritta accanto. Nel mese no: la sagoma è sola dentro a una casella da
     * quaranta pixel, senza una parola accanto, e sei caselle di seguito dello stesso colore non si
     * leggono.
     */
    @Test
    @DisplayName("fuori dal calendario del mese la sagoma e' nel colore dell'accento")
    void outsideTheMonthTheSilhouetteTakesTheAccent() throws IOException {
        String css = senzaCommenti(CSS);
        int regola = css.indexOf(".sport-ink {");

        assertThat(regola).as("la regola di base della sagoma").isGreaterThan(0);
        assertThat(css.substring(regola, css.indexOf('}', regola)))
                .as("l'accento, non un colore per disciplina")
                .contains("color: var(--accent-text)");
    }

    /**
     * <b>Le due schermate accendono l'icona nello stesso modo.</b> Sono due file, e una sola
     * ricordata sarebbe una carta che resta grigia accanto a un elenco colorato — la differenza si
     * vede solo aprendo la pagina giusta con la disciplina giusta.
     */
    @Test
    @DisplayName("storico e carta dell'ultima sessione accendono l'icona allo stesso modo")
    void bothScreensLightTheIcon() throws IOException {
        // Il nome DENTRO all'attributo e con uno spazio qualunque prima di th:attr: l'involucro
        // dello storico ha preso una seconda classe (la sagoma in testa alla tessera) e il template
        // va a capo dove ci sta. Un attributo confrontato intero va rosso su un markup giusto - e'
        // la trappola scritta in CLAUDE.md, e questa e' la terza volta che morde.
        assertThat(senzaCommenti(STORICO))
                .as("lo storico")
                .containsPattern("class=\"[^\"]*\\bsport-ink\\b[^\"]*\"\\s+"
                        + "th:attr=\"data-sport=\\$\\{workout\\.sportSuffix\\(\\)\\}")
                .contains("icon(${workout.iconName()})");

        assertThat(senzaCommenti(ULTIMA))
                .as("la carta dell'ultima sessione")
                .containsPattern("class=\"[^\"]*\\bsport-ink\\b[^\"]*\"\\s+"
                        + "th:attr=\"data-sport=\\$\\{block\\.sportSuffix\\(\\)\\}")
                .contains("icon(${block.iconName()})");
    }

    /**
     * <b>Un `th:replace` su uno {@code <span>} avrebbe portato via il contenitore.</b> È la regola
     * del frammento scritta in {@code CLAUDE.md} vista da vicino: l'elemento che porta
     * {@code th:replace} sparisce e al suo posto arriva il frammento, quindi la classe e il
     * {@code data-sport} sarebbero spariti con lui — l'icona si disegna, il colore no, e niente va
     * in rosso.
     */
    @Test
    @DisplayName("l'involucro resta: il replace sta su un th:block dentro, non sullo span")
    void theWrapperSurvivesTheInclusion() throws IOException {
        for (Path pagina : java.util.List.of(STORICO, ULTIMA)) {
            String markup = senzaCommenti(pagina);
            var dove = java.util.regex.Pattern
                    .compile("class=\"[^\"]*\\bsport-ink\\b").matcher(markup);
            assertThat(dove.find()).as(pagina + " ha l'involucro").isTrue();
            int apre = dove.start();
            assertThat(markup.substring(apre, markup.indexOf("</span>", apre)))
                    .as(pagina + ": il frammento arriva dentro l'involucro, non al suo posto")
                    .contains("<th:block th:replace=");
        }
    }
}
