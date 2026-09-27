package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MvcResult;

import app.hybrx.controller.ProfileSheet;
import app.hybrx.dto.ProfileForm;

/**
 * Ogni foglio del profilo scrive i suoi campi, e nessun altro (taglio 9, J2 e D4, 27/09).
 *
 * <p><b>Prima</b> il profilo era un modulo solo che scriveva tutte le colonne: aperto in due schede, chi
 * salvava per secondo riscriveva i valori della sua pagina, e il peso vecchio della seconda scheda tornava
 * indietro e si registrava come pesata di oggi. Ora ogni foglio manda i suoi campi a
 * {@code POST /profile/<foglio>} e il servizio scrive quelli ({@code UserService.updateProfile} con i nomi);
 * una parte che non c'è è un 404, e il modulo lungo ({@code POST /profile}) non c'è più. Le due transazioni
 * intrecciate su PostgreSQL sono in {@code TwoProfileSheetsBothLandIT}.
 */
class EveryProfileSheetWritesOnlyItsFieldsTest {

    @Test
    @DisplayName("ogni foglio chiede al servizio di scrivere i suoi campi, e solo quelli")
    void eachSheetNamesItsFields() {
        for (ProfileSheet sheet : ProfileSheet.values()) {
            var page = new AccountPages.Profile();
            String[] fields = everything();

            MvcResult result = page.post("/profile/" + sheet.id(), fields);

            assertThat(result.getResponse().getRedirectedUrl()).as(sheet.id()).isEqualTo("/profile");
            verify(page.users).updateProfile(eq(AccountPages.ATHLETE), any(ProfileForm.class), eq(sheet.fields()));
        }
    }

    @Test
    @DisplayName("«Peso e altezza» con tutto il modulo addosso: arriva il peso, non il nome né la lingua")
    void theBodySheetReadsOnlyTheBody() {
        var page = new AccountPages.Profile();

        page.post("/profile/corpo", everything());

        ArgumentCaptor<ProfileForm> form = ArgumentCaptor.forClass(ProfileForm.class);
        verify(page.users).updateProfile(eq(AccountPages.ATHLETE), form.capture(), eq(List.of("weightKg", "heightCm")));
        assertThat(form.getValue().getWeightKg()).isEqualByComparingTo("63");
        assertThat(form.getValue().getDisplayName()).as("il nome non letto").isNull();
        assertThat(form.getValue().getPreferredLanguage()).isNull();
        assertThat(form.getValue().getLifestyle()).isNull();
    }

    @Test
    @DisplayName("«Età e sesso»: la data di un dodicenne è rifiutata, come all'iscrizione")
    void tooYoungIsRefused() {
        var page = new AccountPages.Profile();

        MvcResult result = page.post("/profile/eta", "birthDate", LocalDate.now().minusYears(12).toString(),
                "sex", "female");

        verify(page.users, never()).updateProfile(any(), any(), any());
        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/profile?eta=true#eta");
        assertThat((Map<String, Object>) result.getFlashMap()).containsKey("profileErrors");
        assertThat(result.getFlashMap().get("profileErrors").toString()).contains("birthDate");
    }

    /**
     * «Peso e altezza» risponde alla scala dell'altezza, non solo alla sua forma (verifiche del taglio 9, M18):
     * «999» ha la forma di un'altezza, e nel database non c'è un vincolo che la fermi - il foglio senza la scala
     * la salvava.
     */
    @Test
    @DisplayName("«Peso e altezza»: un'altezza fuori scala, «999», è rifiutata dal server")
    void theHeightHasItsScale() {
        var page = new AccountPages.Profile();

        MvcResult result = page.post("/profile/corpo", "weightKg", "62", "heightCm", "999");

        verify(page.users, never()).updateProfile(any(), any(), any());
        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/profile?corpo=true#corpo");
        assertThat(((Map<?, ?>) result.getFlashMap().get("profileErrors")).get("heightCm"))
                .isEqualTo("validation.height.range");
    }

    /**
     * Il flash di un rifiuto tiene al più un carattere oltre il campo, per il limite di quel campo (la regola di
     * S-201; verifiche del taglio 9, M09): tagliava ogni numero a 21, e il peso ha un campo di 6.
     */
    @Test
    @DisplayName("il flash di un rifiuto taglia ogni campo al suo limite, più uno")
    void theFlashIsCutByTheField() {
        var page = new AccountPages.Profile();

        MvcResult body = page.post("/profile/corpo", "weightKg", "6".repeat(100), "heightCm", "1".repeat(100));
        MvcResult heart = page.post("/profile/fc", "maxHr", "9".repeat(100));
        MvcResult name = page.post("/profile/nome", "displayName", " ".repeat(500));

        Map<?, ?> typed = (Map<?, ?>) body.getFlashMap().get("profileTyped");
        assertThat(typed.get("weightKg").toString()).hasSize(app.hybrx.dto.TextLimits.BODY_WEIGHT + 1);
        assertThat(typed.get("heightCm").toString()).hasSize(app.hybrx.dto.TextLimits.BODY_MEASURE + 1);
        assertThat(((Map<?, ?>) heart.getFlashMap().get("profileTyped")).get("maxHr").toString())
                .hasSize(app.hybrx.dto.TextLimits.HEART_RATE + 1);
        assertThat(((Map<?, ?>) name.getFlashMap().get("profileTyped")).get("displayName").toString())
                .hasSize(app.hybrx.dto.TextLimits.DISPLAY_NAME + 1);
    }

    @Test
    @DisplayName("una parte che non c'è è un 404, e il modulo lungo non c'è più")
    void unknownPartsAndTheLongForm() {
        var page = new AccountPages.Profile();

        assertThat(page.post("/profile/tema", "theme", "light").getResolvedException())
                .isInstanceOf(app.hybrx.exception.NotFoundException.class);
        assertThat(page.post("/profile", everything()).getResponse().getStatus())
                .as("POST /profile: una scheda aperta prima del rilascio non riscrive tutte le colonne").isEqualTo(405);
        verify(page.users, never()).updateProfile(any(), any(), any());
        verify(page.users, never()).updateProfile(any(), any());
    }

    @Test
    @DisplayName("la lingua si applica salvando il suo foglio")
    void theLanguageApplies() {
        var page = new AccountPages.Profile();
        when(page.users.getPreferredLanguage(AccountPages.ATHLETE)).thenReturn(app.hybrx.model.SupportedLanguage.ENGLISH);

        page.post("/profile/lingua", "preferredLanguage", "en");

        verify(page.users).getPreferredLanguage(AccountPages.ATHLETE);
    }

    /**
     * Riempire il profilo da /profile continua la configurazione invece di fermarsi lì (Davide: «dopo aver
     * salvato il profilo deve automaticamente portare alla sezione obiettivi»), solo mentre la configurazione
     * è aperta: chi usa l'app da mesi e corregge il peso non entra in un percorso guidato.
     *
     * <p>Con i fogli (T9-D3, 27/09) si va avanti dal foglio che completa l'ultimo dato richiesto, non da
     * ogni foglio salvato: «Lingua» durante la configurazione resta sul profilo. Era una lettura del sorgente
     * in {@code OnboardingTest}; qui si chiama il controller.
     */
    @Test
    @DisplayName("il foglio che completa i dati richiesti porta al passo dopo; gli altri restano sul profilo")
    void theSetupGoesOnFromTheSheetThatCompletesIt() {
        var page = new AccountPages.Profile();
        when(page.onboarding.isOpen(AccountPages.ATHLETE)).thenReturn(true);
        when(page.onboarding.firstMissingRequired(AccountPages.ATHLETE))
                .thenReturn(java.util.Optional.of(app.hybrx.model.OnboardingStep.BODY),
                        java.util.Optional.empty());
        when(page.onboarding.nextAfter(AccountPages.ATHLETE, app.hybrx.model.OnboardingStep.SPORTS))
                .thenReturn(app.hybrx.model.OnboardingStep.GOALS);

        MvcResult body = page.post("/profile/corpo", "weightKg", "62,5", "heightCm", "168");

        assertThat(body.getResponse().getRedirectedUrl()).isEqualTo("/welcome/" + app.hybrx.model.OnboardingStep.GOALS.id());

        var language = new AccountPages.Profile();
        when(language.onboarding.isOpen(AccountPages.ATHLETE)).thenReturn(true);
        when(language.onboarding.firstMissingRequired(AccountPages.ATHLETE))
                .thenReturn(java.util.Optional.of(app.hybrx.model.OnboardingStep.BODY));
        assertThat(language.post("/profile/lingua", "preferredLanguage", "it").getResponse().getRedirectedUrl())
                .as("la lingua non completa niente").isEqualTo("/profile");
        // E non chiede niente alla configurazione: un foglio senza dati richiesti non può completarla, e le due
        // letture dello stato sarebbero spese per niente a ogni lingua, tipo o attività salvati.
        verify(language.onboarding, never()).isOpen(AccountPages.ATHLETE);
        verify(language.onboarding, never()).firstMissingRequired(AccountPages.ATHLETE);

        var done = new AccountPages.Profile();
        when(done.onboarding.isOpen(AccountPages.ATHLETE)).thenReturn(false);
        assertThat(done.post("/profile/corpo", "weightKg", "63", "heightCm", "168").getResponse().getRedirectedUrl())
                .as("a configurazione finita si resta sul profilo").isEqualTo("/profile");
    }

    /** Il modulo lungo di prima, tutto: quello che una scheda vecchia manderebbe. */
    private static String[] everything() {
        return new String[] {"displayName", "Giulia Rossi", "birthDate", "1993-04-12", "weightKg", "63",
            "heightCm", "168", "maxHr", "", "sex", "female", "lifestyle", "active", "athleteType", "hybrid",
            "waistCm", "", "neckCm", "", "hipCm", "", "preferredLanguage", "it"};
    }
}
