package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Dopo «Aggiungi attività» si sceglie: programmare o registrare</b> (Luca, 08/10): <i>«Aggiungo un passo in più
 * dopo aver cliccato "aggiungi attività" che serve a scegliere se vuoi programmare un'attività o se vuoi registrare
 * un'attività già eseguita»</i>. Un foglio di scelta con due righe: la prima porta a «Nuova seduta» (che salvando
 * torna sulla home), la seconda apre «Registra un allenamento» sulla home (<code>?inserisci</code>).
 *
 * <p>Il foglio arriva aperto da <code>?aggiungi</code> come ogni altro foglio che il server manda aperto, e non
 * si impila con quello della seduta, del cibo o del manuale: uno per volta.
 */
class TheAddActivityAsksFirstTest {

    private static String choice(String page) {
        return TemplatePages.element(page, "id=\"add-activity\"");
    }

    @Test
    @DisplayName("il foglio di scelta ha due righe: programma (Nuova seduta dell'agenda, torna qui) e registra (?inserisci)")
    void twoWaysIn() throws Exception {
        String sheet = choice(new HomePages().render(Map.of()));

        assertThat(sheet).contains(">Che attività aggiungi?<");
        String plan = TemplatePages.element(sheet, "href=\"/planned?nuova=&amp;da=dashboard#new-session\"");
        assertThat(plan).contains("Programma un&#39;attività");
        String done = TemplatePages.element(sheet, "href=\"/dashboard?inserisci=#sezione-allenamenti\"");
        assertThat(done).contains("Registra un&#39;attività").contains("data-sheet-open=\"manual-sheet\"")
                .as("con lo script chiude la scelta prima di aprire l'altro foglio, senza impilarli")
                .contains("data-sheet-replaces");
    }

    /**
     * Dal 02/11 il foglio aveva una quarta riga per segnare una gara o un evento; dal 03/11 no (Luca, barrandola: *«Il più [...] di
     * questa schermata, esclusa la voce su gare eventi»*). La data si fissa dalla tessera «Fissa una gara o un evento», accanto a
     * «Crea un piano».
     */
    @Test
    @DisplayName("il foglio ha tre righe, avvia, programma e registra: niente gare né eventi (03/11)")
    void noRaceOrEvent() throws Exception {
        String page = new HomePages().render(Map.of());
        String sheet = choice(page);
        assertThat(sheet).doesNotContain("/programma?aggiungi=true").doesNotContain("Fissa una gara o un evento");
        assertThat(TemplatePages.element(page, "id=\"sezione-programma\""))
                .as("la gara si fissa dalla tessera accanto a «Crea un piano»").contains("/programma?aggiungi=true#evento");
    }

    @Test
    @DisplayName("chiuso di norma; ?aggiungi lo manda aperto, con il parametro da togliere e la X-collegamento")
    void opensWhereAsked() throws Exception {
        HomePages home = new HomePages();
        String closed = choice(home.render(Map.of()));
        assertThat(closed.substring(0, closed.indexOf('>'))).doesNotContainPattern("\\sopen[\\s=>]")
                .doesNotContain("data-sheet-autoopen");

        String open = choice(home.render(Map.of(), "aggiungi", ""));
        assertThat(open.substring(0, open.indexOf('>'))).containsPattern("\\sopen[\\s=>]")
                .contains("data-sheet-autoopen=\"1\"").contains("data-sheet-autoopen-drop=\"aggiungi\"");
        assertThat(open).as("senza script la X è un collegamento alla home pulita")
                .containsPattern("<a class=\"orb-x\" data-sheet-close[^>]*href=\"/dashboard\"");
    }

    @Test
    @DisplayName("?inserisci manda aperto «Registra un'attività» e non la scelta; un foglio per volta")
    void theSecondRowOpensTheManualSheet() throws Exception {
        HomePages home = new HomePages();
        String page = home.render(Map.of(), "inserisci", "");

        String manual = TemplatePages.element(page, "id=\"manual-sheet\"");
        assertThat(manual.substring(0, manual.indexOf('>'))).containsPattern("\\sopen[\\s=>]")
                .contains("data-sheet-autoopen-drop=\"inserisci\"");
        assertThat(manual).as("la X riporta alla home senza ?inserisci")
                .containsPattern("<a class=\"orb-x\" data-sheet-close[^>]*href=\"/dashboard\"");
        assertThat(choice(page).substring(0, choice(page).indexOf('>'))).doesNotContainPattern("\\sopen[\\s=>]");

        String both = home.render(Map.of(), "aggiungi", "", "foglio", "nota", "seduta", "non-un-id");
        assertThat(count(both, "data-sheet-autoopen=")).as("uno solo").isEqualTo(1);
    }

    private static int count(String text, String needle) {
        int n = 0;
        for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + 1)) {
            n++;
        }
        return n;
    }
}
