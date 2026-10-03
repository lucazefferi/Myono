package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.hybrx.model.OnboardingStep;

/**
 * L'ingresso dice il vero (taglio 10, D12 e le frasi della critica della pagina, E14, 27/09).
 *
 * <p><b>Prima</b>: il benvenuto diceva «Solo le prime due servono davvero» - le obbligatorie sono la prima e la
 * terza (Tu, Allenamento), e la seconda (Misure) è facoltativa: si leggeva «le misure sono obbligatorie». Il corpo
 * diceva «Questi quattro campi» sopra cinque asterischi. E l'errore del consenso sanitario diceva che serve «per
 * usare il coach», quando serve per aprire l'account.
 */
class TheEntranceSaysWhatIsTrueTest {

    @Test
    @DisplayName("il benvenuto nomina le due obbligatorie per nome, e non dice «le prime due»")
    void theWelcomeNamesTheRequiredOnes() {
        String page = LayoutPages.main(new OnboardingPages().page(OnboardingStep.WELCOME));
        assertThat(page).doesNotContain("prime due").contains("Tu").contains("Allenamento");
        assertThat(page).containsPattern("«Tu» e «Allenamento»");
    }

    @Test
    @DisplayName("il corpo non conta i campi obbligatori con un numero")
    void theBodyDoesNotCount() {
        String page = LayoutPages.main(new OnboardingPages().page(OnboardingStep.BODY));
        assertThat(page).doesNotContain("quattro campi").doesNotContain("four");
    }

    @Test
    @DisplayName("il consenso sanitario serve ad aprire l'account, nei due pacchetti")
    void theHealthConsentSentenceIsTrue() {
        ResourceBundleMessageSource messages = messages();
        assertThat(messages.getMessage("validation.healthConsent.required", null, java.util.Locale.ITALIAN))
                .isEqualTo("Senza questo consenso non possiamo aprire l'account: Hybrx lavora con dati di salute.");
        assertThat(messages.getMessage("validation.healthConsent.required", null, java.util.Locale.ENGLISH))
                .contains("open the account").doesNotContain("coach");
    }

    /**
     * Le frasi minori delle verifiche del taglio 10 (§4 delle regole, 27/09). La fine prometteva «Ora Hybrx può
     * risponderti con i tuoi numeri» anche dove nessun modello risponde - il benvenuto ha la sua variante, la fine
     * no: ora dice quello che è vero con e senza, che i conti partono dai suoi numeri. «Nel tuo profilo» era vero a
     * metà: discipline e obiettivi si cambiano in {@code /goals}. E «Go to the home» non è inglese.
     */
    @Test
    @DisplayName("la fine non promette risposte senza un modello, e dice dove si cambia tutto")
    void theLastScreenPromisesWhatIsThere() {
        OnboardingPages pages = new OnboardingPages();
        org.mockito.Mockito.when(pages.reader.isAvailable()).thenReturn(false);
        org.mockito.Mockito.when(pages.proposals.isAvailable()).thenReturn(false);
        pages.notAsked.add(OnboardingStep.PLAN);
        String done = LayoutPages.main(pages.page(OnboardingStep.DONE));
        assertThat(done).contains("Da qui Hybrx parte dai tuoi numeri").doesNotContain("risponder");
        assertThat(done).doesNotContain("Nel tuo profilo").contains(">Dal profilo</button>")
                .contains(">dagli obiettivi</button>");
        String welcome = LayoutPages.main(new OnboardingPages().page(OnboardingStep.WELCOME));
        assertThat(welcome).doesNotContain("Nel tuo profilo").contains("Dal profilo e dagli obiettivi.");

        ResourceBundleMessageSource messages = messages();
        assertThat(messages.getMessage("onboarding.done.go", null, java.util.Locale.ENGLISH)).isEqualTo("Go to Home");
    }

    /**
     * L'undicesima nota (verifiche del taglio 10, D-2): la frase diceva «premi di nuovo Avanti per salvarle», e il
     * secondo «Avanti» rispondeva «Una alla volta: riprova fra un momento» - dieci note sono dieci interazioni, e il
     * limite è dieci al minuto. Il limite resta (Luca, 27/09: <i>«riprova tra un minuto»</i>): la frase lo dice.
     */
    @Test
    @DisplayName("l'undicesima nota dice di riprovare tra un minuto, non di premere di nuovo")
    void theEleventhNoteSaysWhen() {
        ResourceBundleMessageSource messages = messages();
        assertThat(messages.getMessage("onboarding.notes.tooMany", null, java.util.Locale.ITALIAN))
                .contains("Riprova tra un minuto").doesNotContain("di nuovo");
        assertThat(messages.getMessage("onboarding.notes.tooMany", null, java.util.Locale.ENGLISH))
                .contains("Try again in a minute").doesNotContain("again to save");
    }

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        return messages;
    }
}
