package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La riga di un esercizio si apre con la sola freccia.
 *
 * <p>Era il comando del box "Volume settimanale" - la parola ESPANDI in accento accanto alla
 * freccia, che diventava RIDUCI ad aperto - e questa prova ne teneva fermi i due testi. La parola
 * e' stata tolta: <i>"togli espandi e lascia solo l'icona"</i>. Su una riga che porta gia' il nome
 * dell'esercizio, il numero di serie e la maniglia per spostarlo, e' l'unica delle quattro cose
 * che non dice niente dell'esercizio, e si mangiava ottanta pixel al nome.
 *
 * <p>Quello che resta da tenere fermo e' che il comando ABBIA ANCORA UN NOME: un segno senza testo
 * non si legge da solo, quindi l'etichetta e' passata su aria-label. Una prova che guardasse solo
 * l'assenza della parola sarebbe verde anche il giorno in cui il comando diventa muto.
 */
class PlanExerciseFoldStyleTest {

    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("il comando e' la sola freccia, e ha comunque un nome")
    void savedExerciseUsesTheChevronAlone() throws IOException {
        String html = read(BUILDER);

        assertThat(html).containsSubsequence(
                "class=\"plan-exercise-fold-control\" th:attr=\"aria-label=#{plan.expand}\"",
                "class=\"session-detail-mark\" aria-hidden=\"true\"");
        // RISTRETTO ALLA RIGA DELL'ESERCIZIO. Le due parole che si alternano esistono ancora in
        // questa pagina, ma su un altro comando: il bottone "aggiungi esercizio", che da aperto
        // dice "Riduci". Cercarle in tutto il file direbbe che questa regola e' rotta mentre
        // riguarda un elemento che non c'entra - e' la trappola delle verifiche di assenza.
        int summary = html.indexOf("class=\"plan-exercise-summary\"");
        assertThat(summary).isGreaterThan(0);
        assertThat(html.substring(summary, html.indexOf("</summary>", summary)))
                .as("la parola accanto alla freccia non c'e' piu'")
                .doesNotContain("card-fold-open")
                .doesNotContain("card-fold-close");
        assertThat(html.split("class=\"plan-exercise-fold-control\"", -1).length - 1)
                .as("new exercises are server-rendered immediately, so there is no second client-side draft row")
                .isEqualTo(1);
        assertThat(html).doesNotContain("plan-exercise-draft-template");
    }

    /**
     * Il bersaglio resta di quarantaquattro pixel anche ora che dentro c'e' solo un segno da
     * quindici: e' la meta' del comando che si tocca, e un segno alto quindici non si prende.
     */
    @Test
    @DisplayName("la freccia tiene il suo bersaglio e gira quando la riga si apre")
    void theChevronKeepsItsTargetAndTurns() throws IOException {
        String css = read(CSS);

        int rule = css.indexOf(".plan-exercise-fold-control {");
        String block = css.substring(rule, css.indexOf('}', rule));

        assertThat(block)
                .contains("min-height: 44px;")
                .contains("color: var(--accent-text);");
        assertThat(block)
                .as("niente piu' tipografia: non c'e' piu' testo da impaginare")
                .doesNotContain("text-transform")
                .doesNotContain("letter-spacing");
        assertThat(css)
                .contains(".plan-builder-exercise[open] > .plan-exercise-summary .session-detail-mark")
                .contains("rotate(-135deg)");
    }

    /**
     * Il nome e la nota di un esercizio aperto hanno ancora il loro disegno.
     *
     * <p>Esiste per un difetto che non si vede da nessuna parte. {@code .plan-edit-field} stava in
     * un elenco di selettori insieme a {@code .plan-set-field}; togliendo il secondo se n'è andato
     * anche il blocco, e il primo è rimasto appeso alla regola successiva — che se l'è presa. Le
     * graffe restano pari, nessuna prova diventa rossa, e la pagina <b>si disegna</b>: solo che il
     * campo del nome perde il suo riempimento e il testo esce dalla pastiglia.
     *
     * <p>La regola generale, che vale per qualunque foglio di stile: <b>togliere un selettore da un
     * elenco lascia il vicino senza blocco</b>. Qui si controlla che i due che contano abbiano
     * ancora il proprio.
     */
    @Test
    @DisplayName("il campo del nome e la sua etichetta hanno ancora un blocco tutto loro")
    void theExerciseFieldKeepsItsOwnRule() throws IOException {
        String css = read(CSS);

        assertThat(rule(css, ".plan-edit-field {"))
                .as("la <label> che avvolge nome e nota")
                .contains("display: grid")
                .contains("margin: 0");
        assertThat(rule(css, ".plan-edit-field input {"))
                .as("e il campo dentro, che prende tutta la riga")
                .contains("width: 100%");
        assertThat(rule(css, ".plan-field-label {"))
                .as("l'etichetta sopra al campo, che era quella che si e' presa il blocco altrui")
                .contains("font-family: var(--cond)");
    }

    /**
     * Il corpo di una regola, dalla graffa aperta alla chiusa.
     *
     * <p>Cercata a inizio riga: {@code .plan-field-label {} compare anche dentro a
     * {@code .plan-edit-field-notes > .plan-field-label {}, e senza l'a capo si finisce a leggere
     * il corpo del vicino - che ha una dichiarazione sola e fa fallire la prova su una regola
     * intatta.
     */
    private static String rule(String css, String selector) {
        int start = css.indexOf("\n" + selector);
        assertThat(start).as(selector + " esiste come regola sua").isGreaterThan(0);
        return css.substring(start, css.indexOf('}', start));
    }

    /**
     * La crocetta che elimina l'esercizio vive nel corpo aperto, non sopra il comando che lo
     * richiude: erano finite una sull'altra, e sbagliare mira voleva dire cancellare invece di
     * chiudere. E sta sulla riga dell'etichetta, non di lato al campo: prima aveva una riga tutta
     * sua con mezza carta di vuoto a sinistra, e accanto al campo gli toglieva quarantaquattro
     * pixel di larghezza a un nome che deve andare a capo.
     */
    @Test
    @DisplayName("la crocetta sta nel corpo, sulla riga dell'etichetta, e non sopra la freccia")
    void editActionsLiveInTheOpenBody() throws IOException {
        String html = read(BUILDER);
        String css = read(CSS);

        int head = html.indexOf("class=\"plan-exercise-title-head\"");
        assertThat(head).as("la riga dell'etichetta esiste").isGreaterThan(0);
        String block = html.substring(head, html.indexOf("</div>", head));
        assertThat(block)
                .as("l'etichetta e la crocetta, sulla stessa riga")
                .contains("plan.field.exercise")
                .contains("data-plan-draft-remove-exercise");
        assertThat(block)
                .as("il campo sta sotto, non dentro alla riga")
                .doesNotContain("plan-exercise-title\"");
        assertThat(html)
                .as("niente piu' fila di comandi tutta sua sopra al modulo")
                .doesNotContain("plan-exercise-head-actions");
        assertThat(rule(css, ".plan-exercise-title-head {"))
                .doesNotContain("position: absolute");
        assertThat(css)
                .doesNotContain(".plan-builder-exercise[open] > .plan-exercise-summary .session-detail-mark { display: none; }");
    }
}
