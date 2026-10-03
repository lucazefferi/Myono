package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.OnboardingStep;

/**
 * Ogni uscita dall'ultima schermata chiude la configurazione (taglio 10, T10-D21, critica della pagina E7, 27/09).
 *
 * <p><b>Prima</b> «Nel tuo profilo» era un collegamento a {@code /profile}: la configurazione restava aperta, e al
 * prossimo accesso si tornava su {@code /welcome}. Il mock 43 aggiunge la riga della settimana, che porta a
 * {@code /planned}: anche lei, un collegamento, avrebbe fatto lo stesso. Ora ogni uscita è un bottone dell'unico
 * modulo che chiude, con la meta in {@code to}, confrontata con l'elenco chiuso del controller. Le sole eccezioni
 * sono le righe «Lasciate per dopo», che restano nella configurazione: riaprono un passo.
 */
class EveryExitOfTheLastScreenClosesTest {

    @Test
    @DisplayName("la settimana, il profilo, gli obiettivi, la home: bottoni del modulo che chiude, verso mete dell'elenco")
    void everyExitIsAButtonOfTheClosingForm() {
        OnboardingPages pages = new OnboardingPages();
        when(pages.proposals.current(any())).thenReturn(Optional.of(org.mockito.Mockito.mock(
                app.hybrx.service.PlanProposalService.ProposedWeek.class)));
        String main = LayoutPages.main(pages.page(OnboardingStep.DONE));

        int form = main.indexOf("<form id=\"onboarding-close\"");
        assertThat(form).isNotNegative();
        String closing = main.substring(form, main.indexOf("</form>", form));
        assertThat(closing.substring(0, closing.indexOf('>'))).contains("action=\"/welcome/close\"")
                .contains("method=\"post\"").contains("data-send-once");

        List<String> targets = new ArrayList<>();
        Matcher button = Pattern.compile("<button[^>]*>").matcher(closing);
        while (button.find()) {
            Matcher to = Pattern.compile("name=\"to\" value=\"([^\"]*)\"").matcher(button.group());
            if (to.find()) {
                targets.add(to.group(1));
            }
        }
        // Le mete dell'elenco chiuso (OnboardingController.EXITS, provato in OnboardingExitTest); la home è il
        // bottone senza meta, che il controller manda alla home.
        assertThat(targets).containsExactly("/planned", "/profile", "/goals");
        assertThat(closing).contains(">Vai alla home</button>");

        // Nessun collegamento esce dalla configurazione: gli unici <a> riaprono un passo.
        Matcher link = Pattern.compile("<a [^>]*href=\"([^\"]*)\"").matcher(main.substring(main.indexOf("class=\"onboarding\"")));
        while (link.find()) {
            assertThat(link.group(1)).as("un collegamento dall'ultima schermata").startsWith("/welcome/");
        }
    }

    /**
     * Anche la barra in alto (verifiche del taglio 10, D-3, 27/09; Luca: <i>«1 si»</i>). Il marchio e l'icona del
     * profilo erano collegamenti: dalla fine portavano a {@code /dashboard} e a {@code /profile} con la configurazione
     * aperta, la home diceva «La configurazione è a metà» sotto «Tutto pronto», e il prossimo accesso tornava su
     * {@code /welcome}. Sulla fine sono bottoni del modulo che chiude ({@code form="onboarding-close"}); sulle altre
     * schermate restano collegamenti, perché lì la configurazione non si chiude.
     */
    @Test
    @DisplayName("sulla fine il marchio e il profilo della barra in alto chiudono; sulle domande restano collegamenti")
    void theTopBarClosesToo() {
        OnboardingPages pages = new OnboardingPages();
        String done = topBar(pages.page(OnboardingStep.DONE));
        assertThat(done).containsPattern("<button[^>]*class=\"logo\"[^>]*form=\"onboarding-close\"[^>]*"
                + "name=\"to\"\\s+value=\"/dashboard\"");
        assertThat(done).containsPattern("<button[^>]*class=\"rbtn\"[^>]*form=\"onboarding-close\"[^>]*"
                + "name=\"to\"\\s+value=\"/profile\"");
        assertThat(done).as("nessun collegamento della barra esce dalla fine").doesNotContain("<a ");

        String body = topBar(pages.page(OnboardingStep.BODY));
        assertThat(body).contains("<a class=\"logo\" href=\"/dashboard\"").contains("<a class=\"rbtn\" href=\"/profile\"")
                .doesNotContain("onboarding-close");
    }

    private static String topBar(String page) {
        int at = page.indexOf("<nav class=\"top\"");
        assertThat(at).as("la barra in alto").isNotNegative();
        return page.substring(at, page.indexOf("</nav>", at));
    }
}
