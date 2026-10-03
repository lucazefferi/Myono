package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.OnboardingStep;

/**
 * Il guscio della configurazione, i mock 40-43 (taglio 10, 27/09): il conto in alto, le barre in quattro stati, la
 * testata della casa con l'occhiello che dice se la domanda si può lasciare.
 *
 * <p><b>Prima</b> le barre avevano due stati - fatta e questa - e una domanda saltata era una barra vuota come una
 * ancora da fare: alla fine non si vedeva quale si era lasciata. Il benvenuto diceva «Passo 0 di 9» a chi legge con
 * uno screen reader (critica della pagina, E14), e il marchio stava tre volte sulla stessa schermata (E5). Le pagine
 * sono rese dal controller vero ({@link OnboardingPages}).
 */
class TheSetupShellReadsLikeTheMockTest {

    /**
     * Il benvenuto dice «qualche domanda», e non il numero (Luca, 27/09: <i>«scrivi solo "qualche domanda" anziché il
     * numero preciso»</i>): diceva «8 domande», e spuntata la palestra gli obiettivi dicevano «Passo 4 di 9» - il
     * numero promesso all'inizio non era quello della fine (verifiche del taglio 10, D-8). I «Passo N di …» restano,
     * contati sulle domande di questa atleta.
     */
    @Test
    @DisplayName("il conto: «qualche domanda» sul benvenuto, il passo sulle domande, «Fatto» alla fine")
    void theCountSaysWhereYouAre() {
        OnboardingPages pages = new OnboardingPages();
        String welcome = pages.page(OnboardingStep.WELCOME);
        assertThat(count(welcome)).isEqualTo("Qualche domanda");
        assertThat(LayoutPages.main(welcome)).contains("Circa cinque minuti, qualche domanda.")
                .doesNotContainPattern("\\d+ domande");
        assertThat(count(pages.page(OnboardingStep.SPORTS))).isEqualTo("Passo 3 di 9");
        assertThat(count(pages.page(OnboardingStep.DONE))).isEqualTo("Fatto");

        // Il passo segue le domande che si fanno: senza scheda e senza settimana sono sette.
        OnboardingPages fewer = new OnboardingPages();
        fewer.notAsked.add(OnboardingStep.GYM);
        fewer.notAsked.add(OnboardingStep.PLAN);
        assertThat(count(fewer.page(OnboardingStep.WELCOME))).isEqualTo("Qualche domanda");
        assertThat(count(fewer.page(OnboardingStep.SPORTS))).isEqualTo("Passo 3 di 7");
        assertThat(fewer.page(OnboardingStep.WELCOME)).doesNotContain("Passo 0");
    }

    @Test
    @DisplayName("le barre: fatta, saltata, questa, da fare - e ognuna lo dice a chi non la vede")
    void fourStatesAndTheirWords() {
        OnboardingPages pages = new OnboardingPages();
        pages.satisfied.put(OnboardingStep.BODY, true);
        String page = pages.page(OnboardingStep.SPORTS);
        String bars = page.substring(page.indexOf("<ol class=\"onboarding-progress\""), page.indexOf("</ol>",
                page.indexOf("<ol class=\"onboarding-progress\"")));

        assertThat(bars).contains("aria-label=\"Passo 3 di 9\"");
        assertThat(bar(bars, "Tu")).contains("is-done").contains("Tu, fatta");
        assertThat(bar(bars, "Misure")).contains("is-skipped").contains("Misure, lasciata per dopo");
        assertThat(bar(bars, "Settimana tipo")).contains("is-current").contains("aria-current=\"step\"")
                .contains("Settimana tipo, questa");
        assertThat(bar(bars, "Obiettivi")).doesNotContain("is-").contains("Obiettivi, da fare");
    }

    /**
     * Il passo delle discipline si chiama «La tua settimana tipo» (Luca, 03/10: «la sezione cosa alleni deve essere
     * nominata la tua settimana tipo»): il titolo della scheda, il titolo della pagina e l'occhiello, che dice il nome
     * della barra. E lo stesso, poche ore dopo, la sezione di /goals che fa la stessa domanda ({@code TheGoalsPageTest}).
     */
    @Test
    @DisplayName("il passo delle discipline è «La tua settimana tipo», ovunque nella configurazione")
    void theSportsStepIsTheTypicalWeek() {
        String page = new OnboardingPages().page(OnboardingStep.SPORTS).replaceAll("(?s)<!--.*?-->", "");

        assertThat(page).contains("<title>La tua settimana tipo</title>")
                .contains(">La tua settimana tipo</h1>")
                .contains("Settimana tipo · obbligatoria")
                .doesNotContain("Cosa alleni").doesNotContain("Allenamento");
    }

    @Test
    @DisplayName("una obbligatoria fatta a metà si accende sui suoi essenziali (D11)")
    void aRequiredStepLightsOnItsEssentials() {
        OnboardingPages pages = new OnboardingPages();
        pages.essentialsOnly.add(OnboardingStep.BODY);
        String page = pages.page(OnboardingStep.SHAPE);
        // E lo dice anche a chi non la vede: con la sola classe accesa lo screen reader leggeva «Tu, da fare» sotto
        // una barra piena (mutazione D11a2, 27/09).
        assertThat(bar(page.substring(page.indexOf("onboarding-progress")), "Tu")).contains("is-done")
                .contains("Tu, fatta");
    }

    @Test
    @DisplayName("la testata: l'occhiello dice di chi è la domanda e se si può lasciare; il marchio non c'è")
    void theHeadingSaysWhetherItCanWait() {
        OnboardingPages pages = new OnboardingPages();
        String body = LayoutPages.main(pages.page(OnboardingStep.BODY));
        assertThat(body).contains("<header class=\"page-top\">").contains("Tu · obbligatoria");
        assertThat(LayoutPages.main(pages.page(OnboardingStep.SHAPE))).contains("Misure · facoltativa");
        // Il marchio lo porta la barra in alto: dentro al guscio non si ripete, e non c'è più la tessera.
        assertThat(body).doesNotContain("onboarding-mark").doesNotContain("onboarding-card")
                .doesNotContain("fragments/brand");
        // Il benvenuto e la fine hanno la loro testata, una sola.
        String welcome = LayoutPages.main(pages.page(OnboardingStep.WELCOME));
        assertThat(welcome.split("<h1", -1).length - 1).isEqualTo(1);
        assertThat(welcome).contains("Ciao Giulia Rossi, partiamo da te");
        String done = LayoutPages.main(pages.page(OnboardingStep.DONE));
        assertThat(done.split("<h1", -1).length - 1).isEqualTo(1);
        assertThat(done).contains("Tutto pronto, Giulia Rossi");
    }

    private static String count(String page) {
        Matcher m = Pattern.compile("<p class=\"onboarding-count\">([^<]*)</p>").matcher(page);
        assertThat(m.find()).as("il conto c'è").isTrue();
        return m.group(1).strip();
    }

    private static String bar(String bars, String name) {
        int at = bars.indexOf(">" + name + ", ");
        assertThat(at).as("la barra di «%s»", name).isNotNegative();
        return bars.substring(bars.lastIndexOf("<li", at), at + name.length() + 30);
    }
}
