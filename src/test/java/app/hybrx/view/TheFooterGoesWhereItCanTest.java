package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il piè di pagina porta dove si può andare (taglio 10, D15, 27/09).
 *
 * <p><b>Prima</b>, su {@code /login} e {@code /register} il piè di pagina aveva «I TUOI DATI» verso {@code /privacy},
 * che è autenticata: rimandava a {@code /login}, la pagina da cui si partiva. Era l'unico collegamento del piè di
 * pagina, sulla pagina in cui chi si registra cerca che cosa succede ai dati di salute.
 */
class TheFooterGoesWhereItCanTest {

    @Test
    @DisplayName("da anonimi: l'informativa, pubblica")
    void anonymousGoesToTheNotice() {
        String footer = TemplatePages.element(new AuthPages().register(Map.of()), "<footer");
        assertThat(footer).contains("href=\"/privacy-policy\"").doesNotContain("href=\"/privacy\"")
                .contains("Informativa privacy");
    }

    @Test
    @DisplayName("da atleta: i tuoi dati, come prima")
    void signedInGoesToTheirData() {
        String footer = TemplatePages.element(new OnboardingPages().page(app.hybrx.model.OnboardingStep.BODY), "<footer");
        assertThat(footer).contains("href=\"/privacy\"");
    }
}
