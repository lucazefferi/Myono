package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.OnboardingStep;

/**
 * Un rifiuto dell'ingresso si vede, e i consensi si chiedono prima (taglio 10, D7 con la critica della pagina
 * E10, 27/09).
 *
 * <p><b>Prima</b>: {@code /register} a 360 è alta 1621, i due consensi non avevano {@code required}, quindi senza
 * spunta il modulo partiva, il server rifiutava, e la pagina tornava <b>in cima</b> con la frase sotto la casella,
 * 1200 punti più giù: «Crea account non fa niente». Lo stesso per il corpo della configurazione, alta 1923: una
 * frequenza fuori scala tornava in cima con la frase in fondo. Nessuna di queste pagine portava
 * {@code data-arrive-here}. E con lo script, un {@code required} sulle caselle avrebbe fatto leggere «Compila
 * questo campo.» sotto un consenso: la frase è quella del server, scritta sul campo.
 */
class ARefusalIsInViewTest {

    @Test
    @DisplayName("registrazione: il primo rifiuto di campo porta data-arrive-here")
    void theSignUpRefusalArrivesInView() {
        AuthPages pages = new AuthPages();
        String page = AuthPages.render(pages.post("/register", AuthPages.signUp("healthConsent", null)));

        // Da <main>: il commento in testa al template (quello HTML, che arriva al browser) nomina l'attributo.
        int arrive = page.indexOf("data-arrive-here", page.indexOf("<main"));
        assertThat(arrive).as("una frase portata in vista").isNotNegative();
        assertThat(page.substring(arrive, page.indexOf('<', arrive) > 0 ? page.indexOf("</", arrive) : arrive))
                .contains("Senza questo consenso");
    }

    @Test
    @DisplayName("registrazione: i due consensi sono required, con la frase del server per lo script")
    void theConsentsAreRequiredWithTheirSentence() {
        String page = new AuthPages().register(Map.of());

        assertThat(OnboardingPages.field(page, "privacyAccepted")).contains("required")
                .contains("data-invalid-message=\"Devi accettare l&#39;informativa sulla privacy.\"");
        assertThat(OnboardingPages.field(page, "healthConsent")).contains("required")
                .contains("data-invalid-message=\"Senza questo consenso non possiamo aprire l&#39;account: "
                        + "Hybrx lavora con dati di salute.\"");
    }

    @Test
    @DisplayName("configurazione: la frequenza fuori scala torna con la frase in vista")
    void theBodyRefusalArrivesInView() {
        OnboardingPages pages = new OnboardingPages();
        String page = OnboardingPages.render(pages.post("/welcome/body", "displayName", "Giulia Rossi",
                "birthDate", "1993-04-12", "weightKg", "62", "heightCm", "168", "sex", "female", "maxHr", "400"));

        int arrive = page.indexOf("data-arrive-here");
        assertThat(arrive).isNotNegative().isGreaterThan(page.indexOf("id=\"maxHr\""));
    }

    /** La pagina che lo script legge: il messaggio del campo per valueMissing e rangeOverflow, non quello del browser. */
    @Test
    @DisplayName("lo script legge la frase del campo anche per un campo vuoto o una data oltre il max")
    void theScriptReadsTheFieldsSentence() throws Exception {
        String script = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/js/app.js"));
        int start = script.indexOf("function messageFor(field)");
        String messageFor = script.substring(start, script.indexOf("\n  }\n", start));
        assertThat(messageFor).contains("field.dataset.invalidMessage")
                .contains("valueMissing").contains("rangeOverflow");
        assertThat(messageFor.indexOf("field.dataset.invalidMessage"))
                .as("la frase del campo prima di quella generica «Compila questo campo.»")
                .isLessThan(messageFor.indexOf("own.required"));
    }
}
