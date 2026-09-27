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
    @DisplayName("la settimana, il profilo, la home: bottoni del modulo che chiude, verso mete dell'elenco")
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
        assertThat(targets).containsExactly("/planned", "/profile");
        assertThat(closing).contains(">Vai alla home</button>");

        // Nessun collegamento esce dalla configurazione: gli unici <a> riaprono un passo.
        Matcher link = Pattern.compile("<a [^>]*href=\"([^\"]*)\"").matcher(main.substring(main.indexOf("class=\"onboarding\"")));
        while (link.find()) {
            assertThat(link.group(1)).as("un collegamento dall'ultima schermata").startsWith("/welcome/");
        }
    }
}
