package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.Collection;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MvcResult;

import app.hybrx.model.OnboardingStep;

/**
 * I sedici anni si dicono sotto la data, e nessuna strada scrive una data più giovane (taglio 10, D5 con la
 * critica del server E6, 27/09).
 *
 * <p><b>Prima</b> il controllo stava in {@code ProfileForm.isOldEnough}, un {@code @AssertTrue}: l'errore finiva
 * sulla proprietà {@code oldEnough}, che nessun template disegna, e «Avanti» rimandava la schermata del corpo in
 * cima, senza una parola. E contava sull'oggi della macchina. Ora la regola ha una casa sola
 * ({@code UserService.ageRefusal}, l'oggi del servizio), la chiedono tutte le strade che scrivono la data, e la
 * frase sta sotto il campo, con {@code data-arrive-here}. Le prove passano dal binder vero.
 */
class SixteenIsSaidUnderTheDateTest {

    /** Quindici anni sull'oggi del servizio, che è l'orologio della regola: un orologio solo nella stanza. */
    private static final String FIFTEEN =
            app.hybrx.service.AthleteClockForTests.rome().serviceToday().minusYears(15).toString();

    @Test
    @DisplayName("configurazione, «Parlami di te»: quindici anni tornano con la frase sotto la data, niente scritto")
    void theBodyStepSaysIt() {
        OnboardingPages pages = new OnboardingPages();
        MvcResult result = pages.post("/welcome/body", "displayName", "Giulia Rossi", "birthDate", FIFTEEN,
                "weightKg", "62", "heightCm", "168", "sex", "female");

        verify(pages.users, never()).updateProfile(any(), any(), any());
        String page = OnboardingPages.render(result);
        assertThat(page).containsPattern("data-arrive-here[^>]*>[^<]*almeno 16 anni|almeno 16 anni[^<]*<")
                .contains("value=\"" + FIFTEEN + "\"");
        int date = page.indexOf("id=\"birthDate\"");
        int sentence = page.indexOf("almeno 16 anni");
        assertThat(sentence).as("la frase sta dopo il campo della data, non in cima").isGreaterThan(date);
    }

    /**
     * {@code POST /welcome/shape} scritto a mano con una data di nascita: le misure scrivono solo le misure. Con
     * la data dentro, il seme del modulo più il binding scrivevano tutto quello che arrivava (E6).
     */
    @Test
    @DisplayName("«Le misure» scritte a mano con una data: la data non si scrive")
    void theShapeStepWritesOnlyTheMeasures() {
        OnboardingPages pages = new OnboardingPages();
        pages.post("/welcome/shape", "neckCm", "34", "waistCm", "72", "hipCm", "95", "birthDate", "2012-01-01");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> fields = ArgumentCaptor.forClass(Collection.class);
        verify(pages.users).updateProfile(eq(OnboardingPages.ATHLETE), any(), fields.capture());
        assertThat(fields.getValue()).containsExactlyInAnyOrder("neckCm", "waistCm", "hipCm");
    }

    /**
     * Il campo della data dice fino a quando: il selettore del telefono non lascia scegliere un rifiuto (D14). Sulla
     * registrazione, dove la data e' un campo in vista; nella configurazione la data sta nella piega della riga del
     * nome (mock 41), e li' non porta vincoli del browser - un max rifiutato in una piega chiusa ferma «Avanti»
     * senza una parola - e la frase la dice il server, sotto il campo (la prova qui sopra).
     */
    @Test
    @DisplayName("il campo della data ha il max dei sedici anni, e la frase sua; nella piega nessun vincolo")
    void theDateFieldHasItsMax() {
        String field = OnboardingPages.field(new AuthPages().register(java.util.Map.of()), "birthDate");
        assertThat(field).contains("max=\"2010-09-27\"")
                .contains("data-range-message=\"Per aprire un account bisogna avere almeno 16 anni.\"")
                // Vuota, la data dice che serve: diceva «almeno 16 anni» (verifiche del taglio 10, regole 2.3).
                .contains("data-missing-message=\"Inserisci la data di nascita: da qui viene la tua età.\"");

        String folded = OnboardingPages.field(new OnboardingPages().page(OnboardingStep.BODY), "birthDate");
        assertThat(folded).doesNotContain("max=").doesNotContain("required");
    }
}
