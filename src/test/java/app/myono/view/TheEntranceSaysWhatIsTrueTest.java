package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.myono.model.OnboardingStep;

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
                .isEqualTo("Senza questo consenso non possiamo aprire l'account: Myono lavora con dati di salute.");
        assertThat(messages.getMessage("validation.healthConsent.required", null, java.util.Locale.ENGLISH))
                .contains("open the account").doesNotContain("coach");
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
