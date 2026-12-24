package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import java.util.Collection;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.ProfileForm;
import app.myono.model.OnboardingStep;

/**
 * «Parlami di te», il mock 41 (taglio 10, 27/09): il nome e la data di nascita arrivano dalla registrazione, e sono
 * una riga con la penna - il summary di una piega che apre i due campi sulla stessa pagina.
 *
 * <p>La piega ha due trappole, e questa prova le tiene tutte e due. Un campo con un vincolo del browser dentro una
 * piega chiusa ferma «Avanti» senza una parola ({@code src/main/resources/templates/CLAUDE.md}): i due campi non ne portano, e li guarda
 * il server. E una piega chiusa su un nome che manca, o su una data rifiutata, nasconde proprio la cosa da scrivere:
 * arriva aperta. Il mock mette una penna che cambia pagina: buttava quello che si era scritto sotto (E4).
 */
class TheBodyNameRowTest {

    @Test
    @DisplayName("la riga dice il nome e la data, la piega è chiusa, i campi non hanno vincoli")
    void theRowIsClosedWhenBothAreThere() {
        String main = LayoutPages.main(new OnboardingPages().page(OnboardingStep.BODY));
        String fold = main.substring(main.indexOf("<details class=\"onboarding-who\""), main.indexOf("</details>"));
        assertThat(fold.substring(0, fold.indexOf('>'))).doesNotContain("open");
        assertThat(fold).contains("Giulia Rossi").contains("Nascita 12 apr 1993")
                .contains("aria-label=\"Cambia il nome o la data di nascita\"");
        for (String id : new String[] {"displayName", "birthDate"}) {
            assertThat(OnboardingPages.field(main, id)).doesNotContain("required").doesNotContain("max=")
                    .doesNotContain("pattern=");
        }
        assertThat(OnboardingPages.field(main, "displayName")).contains("value=\"Giulia Rossi\"");
        // Nella forma in cui si scrive: la data della piega è di testo (verifiche del taglio 10, regole 2.6).
        assertThat(OnboardingPages.field(main, "birthDate")).contains("value=\"12/04/1993\"");
    }

    @Test
    @DisplayName("un nome rifiutato riapre la piega, con la frase sotto il campo")
    void aRefusalOpensIt() {
        OnboardingPages pages = new OnboardingPages();
        String main = LayoutPages.main(OnboardingPages.render(pages.post("/welcome/body", "displayName", " ",
                "birthDate", "1993-04-12", "weightKg", "62", "heightCm", "168", "sex", "female")));
        String open = main.substring(main.indexOf("<details class=\"onboarding-who\""));
        assertThat(open.substring(0, open.indexOf('>'))).contains("open");
        assertThat(open.indexOf("field-error")).isGreaterThan(open.indexOf("id=\"displayName\""));
    }

    @Test
    @DisplayName("Avanti con la piega chiusa salva anche nome e data, com'erano")
    void aClosedFoldStillSends() {
        OnboardingPages pages = new OnboardingPages();
        pages.post("/welcome/body", "displayName", "Giulia Rossi", "birthDate", "1993-04-12",
                "weightKg", "62,5", "heightCm", "168", "sex", "female");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> fields = ArgumentCaptor.forClass(Collection.class);
        ArgumentCaptor<ProfileForm> form = ArgumentCaptor.forClass(ProfileForm.class);
        verify(pages.users).updateProfile(eq(OnboardingPages.ATHLETE), form.capture(), fields.capture());
        assertThat(fields.getValue()).contains("displayName", "birthDate", "weightKg");
        assertThat(form.getValue().getDisplayName()).isEqualTo("Giulia Rossi");
        assertThat(form.getValue().getWeightKg()).isEqualByComparingTo("62.5");
    }

    @Test
    @DisplayName("appena iscritta senza data: la piega arriva aperta")
    void aMissingDateOpensIt() {
        OnboardingPages pages = new OnboardingPages(new app.myono.dto.AthleteProfile("Giulia Rossi",
                "giulia@example.com", null, null, null, null, app.myono.model.SupportedLanguage.ITALIAN,
                app.myono.model.Theme.DARK, app.myono.model.Accent.TIFFANY, null, null, null, null, null, null,
                "Europe/Rome", false, app.myono.model.LookStyle.BENTO, false));
        String main = LayoutPages.main(pages.page(OnboardingStep.BODY));
        String open = main.substring(main.indexOf("<details class=\"onboarding-who\""));
        assertThat(open.substring(0, open.indexOf('>'))).contains("open");
        verify(pages.users, org.mockito.Mockito.never()).updateProfile(any(), any(), any());
    }
}
