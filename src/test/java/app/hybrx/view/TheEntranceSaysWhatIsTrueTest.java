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
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        assertThat(messages.getMessage("validation.healthConsent.required", null, java.util.Locale.ITALIAN))
                .isEqualTo("Senza questo consenso non possiamo aprire l'account: Hybrx lavora con dati di salute.");
        assertThat(messages.getMessage("validation.healthConsent.required", null, java.util.Locale.ENGLISH))
                .contains("open the account").doesNotContain("coach");
    }
}
