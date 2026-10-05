package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il «+» dentro a un cerchio è disegnato, non scritto.
 *
 * <p>Erano cinque cerchi con dentro il carattere «+» del font, centrati da una flex. Una flex centra
 * la <b>riga di testo</b>, non l'inchiostro: il segno di questo font sta un terzo di pixel fuori dal
 * centro, e un cerchio da ventiquattro pixel è piccolo abbastanza perché si veda. Su quelli che
 * <b>ruotano</b> — «aggiungi esercizio» e «aggiungi un'attività» diventano una X quando la piega si
 * apre — lo scarto ruota con loro e si legge come una X storta: <i>"tutti i + del app che se
 * cliccati diventano x con l'animazione non sono centrati rispetto il cerchio"</i>.
 *
 * <p>Due barre in posizione assoluta con {@code margin: auto} sono centrate per costruzione, a
 * qualunque misura e in qualunque font. La prova guarda quello: che nessuno dei cerchi torni a
 * scrivere il segno, e che le due barre siano una il contrario dell'altra — altrimenti la croce non
 * è una croce.
 */
class ThePlusIsDrawnNotWrittenTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /**
     * I cerchi che portano un «+». Erano cinque: il «+» delle serie della creazione guidata ({@code .plan-set-plus}) se
     * n'è andato il 05/10, quando le sue serie hanno preso «+ AGGIUNGI SERIE» del tracker, che è una scritta.
     */
    private static final List<String> CIRCLES = List.of(
            "plan-new-plus", "manual-entry-plus", "agenda-add", "story-plus");

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8);
    }

    /** Il corpo della regola che ha esattamente questo selettore, cercata a inizio riga. */
    private static String rule(String css, String selector) {
        int start = css.indexOf("\n" + selector + " {");
        assertThat(start).as(selector + " esiste come regola sua").isGreaterThan(0);
        return css.substring(start, css.indexOf('}', start));
    }

    private static double number(String declarations, String property) {
        Matcher m = Pattern.compile(property + ":\\s*([0-9.]+)px").matcher(declarations);
        assertThat(m.find()).as(property + " in «" + declarations.trim() + "»").isTrue();
        return Double.parseDouble(m.group(1));
    }

    @Test
    @DisplayName("nessuno dei cerchi scrive il segno: il glifo del markup e' a misura zero")
    void noneOfThemTypesetsTheMark() throws IOException {
        String css = css();
        int group = css.indexOf(".plan-new-plus,\n.manual-entry-plus,");
        assertThat(group).as("il gruppo che azzera il testo").isGreaterThan(0);
        String block = css.substring(group, css.indexOf('}', group));

        CIRCLES.forEach(circle ->
                assertThat(block).as(circle + " sta nel gruppo").contains("." + circle));
        assertThat(block)
                .as("il '+' del markup resta per chi non ha il foglio di stile, ma non si disegna")
                .contains("font-size: 0")
                .contains("position: relative");
    }

    /**
     * Le due barre sono una il contrario dell'altra: se le misure non si scambiano, la croce ha un
     * braccio più lungo dell'altro — che è il difetto di partenza visto da un'altra parte.
     */
    @Test
    @DisplayName("le due barre di ogni croce sono uguali e incrociate")
    void everyCrossIsSquare() throws IOException {
        String css = css();

        for (String circle : CIRCLES) {
            String across = rule(css, "." + circle + "::before");
            String down = rule(css, "." + circle + "::after");
            assertThat(number(across, "width"))
                    .as(circle + ": la barra in piedi e' lunga quanto quella sdraiata")
                    .isEqualTo(number(down, "height"));
            assertThat(number(across, "height"))
                    .as(circle + ": e spessa uguale")
                    .isEqualTo(number(down, "width"));
            assertThat(number(across, "width"))
                    .as(circle + ": e la croce e' piu' lunga che spessa")
                    .isGreaterThan(number(across, "height"));
        }
    }

    @Test
    @DisplayName("le barre stanno al centro per costruzione, non per un aggiustamento")
    void theBarsAreCentredByConstruction() throws IOException {
        String css = css();
        int shared = css.indexOf(".plan-new-plus::before, .plan-new-plus::after,");
        assertThat(shared).isGreaterThan(0);
        String block = css.substring(shared, css.indexOf('}', shared));

        assertThat(block)
                .contains("position: absolute")
                .contains("inset: 0")
                .contains("margin: auto");
        assertThat(block)
                .as("niente spinte a mano: centrano il caso di oggi e rompono la misura di domani")
                .doesNotContain("translate")
                .doesNotContain("top:")
                .doesNotContain("left:");
    }

    /**
     * Il bottone pieno e i bottoni normali hanno la stessa misura di testo: stanno uno accanto
     * all'altro in libreria e nel tracker, e mezzo pixel di differenza si legge come «un'altra famiglia»
     * senza che si capisca perché. <i>"Ha un font troppo grande rispetto agli altri due bottoni"</i>.
     *
     * <p>Il titolo dentro a «Aggiungi un esercizio» del tracker si riportava la misura di quando era un
     * {@code <h2>}. Il 05/10 la sua regola è uscita con il foglio della scheda, perché la scheda non usa più
     * quel bottone, e questa prova è stata tagliata come se guardasse solo la scheda: il tracker è andato in
     * produzione con il titolo a 20 punti. Adesso la prova guarda il tracker, sulla cascata.
     */
    @Test
    @DisplayName("il bottone pieno ha la misura di testo degli altri bottoni, e il titolo dentro anche")
    void theFilledButtonMatchesTheOthers() throws IOException {
        String css = css();

        assertThat(number(rule(css, ".plan-new"), "font-size"))
                .isEqualTo(number(rule(css, ".btn"), "font-size"));
        java.util.List<Cascade.El> title = Cascade.chain("html", "body", "main.app-shell", "div#workout-tracker",
                "form.plan-add-new", "button.plan-new.plan-add-open", "span.plan-add-title");
        Cascade.Winner size = Cascade.app().winner(title, "font-size", Cascade.Context.PHONE);
        assertThat(size).isNotNull();
        assertThat(size.value()).as("vince «%s»", size.selector()).isEqualTo("inherit");
    }
}
