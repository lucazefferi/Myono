package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;
import java.util.Collection;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.controller.ProfileController;
import app.myono.dto.ProfileForm;
import app.myono.model.OnboardingStep;

/**
 * La data di nascita nella piega del nome, nella configurazione, è un campo di testo (verifiche del taglio 10, regole
 * 2.6, 27/09; visto in Chromium il 03/10).
 *
 * <p><b>Prima</b> era un {@code type="date"} senza vincoli: ma una data scritta a metà è invalida per il browser
 * anche senza {@code required} ({@code validity.badInput}). Aperta la piega, scritto il giorno, richiusa, «Avanti»
 * non partiva: con lo script la frase finiva dentro la piega chiusa, senza lo script il browser scriveva in console
 * «An invalid form control with name='birthDate' is not focusable». Ora la data si scrive come la si dice,
 * «14/05/1994», e la legge il server; la data salvata si mostra nella stessa forma.
 */
class TheSetupReadsATypedDateTest {

    @Test
    @DisplayName("il nome e la data si chiedono solo a chi non li ha, e la data è di testo, senza vincoli di forma del browser")
    void theDateIsAskedOnlyWhenMissing() {
        String known = LayoutPages.main(new OnboardingPages().page(OnboardingStep.BODY));
        assertThat(known).doesNotContain("id=\"birthDate\"").doesNotContain("id=\"displayName\"");
        String missing = LayoutPages.main(new OnboardingPages(OnboardingPages.withoutABirthDate()).page(OnboardingStep.BODY));
        assertThat(OnboardingPages.field(missing, "birthDate")).contains("type=\"text\"")
                .contains("placeholder=\"gg/mm/aaaa\"").doesNotContain("type=\"date\"").doesNotContain("max=")
                .doesNotContain("pattern=");
    }

    @Test
    @DisplayName("«14/05/1994» si salva come il 14 maggio 1994")
    void aDateAsPeopleWriteItIsSaved() {
        OnboardingPages pages = new OnboardingPages();
        pages.post("/welcome/body", "displayName", "Giulia Rossi", "birthDate", "14/05/1994",
                "weightKg", "62,5", "heightCm", "168", "sex", "female");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> fields = ArgumentCaptor.forClass(Collection.class);
        ArgumentCaptor<ProfileForm> form = ArgumentCaptor.forClass(ProfileForm.class);
        verify(pages.users).updateProfile(eq(OnboardingPages.ATHLETE), form.capture(), fields.capture());
        assertThat(form.getValue().getBirthDate()).isEqualTo(LocalDate.of(1994, 5, 14));
    }

    @Test
    @DisplayName("una data che non esiste torna sotto il suo campo, com'era scritta, e niente si salva")
    void aDateThatDoesNotExistComesBack() {
        OnboardingPages pages = new OnboardingPages();
        String page = LayoutPages.main(OnboardingPages.render(pages.post("/welcome/body", "displayName", "Giulia Rossi",
                "birthDate", "31/02/1994", "weightKg", "62,5", "heightCm", "168", "sex", "female")));
        verify(pages.users, never()).updateProfile(any(), any(), any());
        assertThat(OnboardingPages.field(page, "birthDate")).contains("value=\"31/02/1994\"");
        int sentence = page.indexOf("Scrivi la data come 14/05/1994");
        assertThat(sentence).as("la frase sotto la data").isGreaterThan(page.indexOf("id=\"birthDate\""));
    }

    @Test
    @DisplayName("la lettura: la data di un campo data, e giorno, mese e anno con / . o -; 31/02 non è una data")
    void theReading() {
        assertThat(ProfileController.readDate("1994-05-14")).isEqualTo(LocalDate.of(1994, 5, 14));
        assertThat(ProfileController.readDate("14/05/1994")).isEqualTo(LocalDate.of(1994, 5, 14));
        assertThat(ProfileController.readDate("14.5.1994")).isEqualTo(LocalDate.of(1994, 5, 14));
        assertThat(ProfileController.readDate("4-5-1994")).isEqualTo(LocalDate.of(1994, 5, 4));
        assertThatThrownBy(() -> ProfileController.readDate("31/02/1994"))
                .isInstanceOf(java.time.format.DateTimeParseException.class);
        assertThatThrownBy(() -> ProfileController.readDate("014/005/1994"))
                .as("più lunga di una data").isInstanceOf(java.time.format.DateTimeParseException.class);
        assertThatThrownBy(() -> ProfileController.readDate("05/1994"))
                .isInstanceOf(java.time.format.DateTimeParseException.class);
    }
}
