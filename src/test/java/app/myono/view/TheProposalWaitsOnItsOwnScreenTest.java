package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>La proposta si aspetta su una schermata sua</b> (05/12, Luca: <i>«Quando utente clicca dammi una proposta si apre
 * schermata apposta con scritto "myono Sta lavorando la tua scheda. [...]"»</i>, e <i>«deve esserci qualche tipo di animazione
 * carina, figa per intrattenere l'utente mentre aspetta»</i>).
 *
 * <p>Una schermata intera (fragments/proposal-wait), dal tocco: è l'attesa di htmx del bottone, e la stessa schermata sta nella
 * proposta che gira sul server. La seconda prova tiene la freccia di ogni tendina, chiesta lo stesso giorno: una regola sola su
 * {@code select}, e nessuna regola che la cancelli con la scorciatoia {@code background:}.
 */
class TheProposalWaitsOnItsOwnScreenTest {

    private static String css() throws IOException {
        return Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replace("\r\n", "\n").replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("il bottone della proposta accende la schermata intera, con il marchio, le parole di Luca e la scheda che si scrive")
    void theTapOpensTheScreen() throws IOException {
        String page = GymPages.newPage(new GymPages.Server().newPlan("coach"));
        String screen = TemplatePages.element(page, "id=\"plan-create-wait\"");
        assertThat(screen).contains("class=\"proposal-wait htmx-indicator\"").contains("class=\"logo-mark\"")
                .contains("Myono sta lavorando alla tua scheda")
                .contains("Potrebbe volerci un pochino di tempo, perché ragiona a fondo per adattarla a te.")
                .contains("Leggo il tuo profilo").contains("Controllo ogni dettaglio");
        assertThat(Pattern.compile("class=\"proposal-wait-row\"").matcher(screen).results().count()).isEqualTo(5);
        assertThat(page).containsPattern("hx-post=\"/plans/new/draft\"[^>]*hx-indicator=\"#plan-create-wait\"");

        String rules = css();
        assertThat(rules).contains(".proposal-wait { position: fixed; inset: 0; z-index: 1000;")
                .contains(".proposal-wait.htmx-indicator { display: none; }")
                .contains(".proposal-wait.htmx-indicator.htmx-request { display: flex;");
        assertThat(rules).as("ferma con «riduci movimento»")
                .containsPattern("prefers-reduced-motion: reduce\\)\\s*\\{\\s*\\.proposal-wait, \\.proposal-wait-orbit");
    }

    @Test
    @DisplayName("ogni tendina ha la freccia dal foglio di stile, e nessuna regola la cancella con la scorciatoia background:")
    void everyDropdownHasItsArrow() throws IOException {
        String rules = css();
        int at = rules.indexOf("\nselect {");
        String select = rules.substring(at);
        select = select.substring(0, select.indexOf("\n}"));
        assertThat(select).contains("background-image:\n    linear-gradient(45deg").contains("linear-gradient(-45deg")
                .contains("background-position: right 32px top calc(50% - 2px), right 24px top calc(50% - 2px);")
                .contains("padding-right: 48px;");
        assertThat(rules).doesNotContain(".gym-pick-box");
        // Dopo la regola della freccia: la regola di tutti i campi, prima, scrive il fondo con la scorciatoia e perde.
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(rules);
        rule.region(at + select.length(), rules.length());
        while (rule.find()) {
            String selector = rule.group(1);
            if (Pattern.compile("(^|[\\s,>(])select\\b").matcher(selector).find()) {
                assertThat(rule.group(2)).as(selector.strip()).doesNotContainPattern("(^|[\\s;])background:");
            }
        }
    }
}
