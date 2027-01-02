package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.OnboardingStep;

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
    @DisplayName("registrazione: senza il consenso a OpenAI l'account non si apre, e la casella dice a chi vanno i dati")
    void theDataGoToOpenAiOnlyWithAYes() {
        String page = AuthPages.render(new AuthPages().post("/register", AuthPages.signUp("aiConsent", null)));

        assertThat(page).contains("il coach di Myono usa OpenAI.</div>");
        assertThat(page).contains("Acconsento all&#39;invio a OpenAI dei miei dati, anche sulla salute");
        assertThat(OnboardingPages.field(page, "aiConsent")).contains("required").doesNotContain("checked");
    }

    @Test
    @DisplayName("registrazione: i due consensi sono required, con la frase del server per lo script")
    void theConsentsAreRequiredWithTheirSentence() {
        String page = new AuthPages().register(Map.of());

        assertThat(OnboardingPages.field(page, "privacyAccepted")).contains("required")
                .contains("data-missing-message=\"Devi accettare le condizioni e l&#39;informativa sulla privacy.\"");
        assertThat(OnboardingPages.field(page, "healthConsent")).contains("required")
                .contains("data-missing-message=\"Senza questo consenso non possiamo aprire l&#39;account: "
                        + "Myono lavora con dati di salute.\"");
    }

    @Test
    @DisplayName("configurazione: il peso fuori scala torna con la frase in vista")
    void theBodyRefusalArrivesInView() {
        OnboardingPages pages = new OnboardingPages();
        String page = OnboardingPages.render(pages.post("/welcome/body", "displayName", "Giulia Rossi",
                "birthDate", "1993-04-12", "weightKg", "900", "heightCm", "168", "sex", "female"));

        int arrive = page.indexOf("data-arrive-here");
        assertThat(arrive).isNotNegative().isGreaterThan(page.indexOf("id=\"weightKg\""));
    }

    /**
     * La pagina che lo script legge: la frase del campo vuoto per {@code valueMissing}, quella della data oltre il max per
     * {@code rangeOverflow}, non quella del browser. Qui non c'e' un motore JavaScript: la prova chiede le due
     * condizioni intere, ognuna con il suo attributo, e il resto lo guarda il controllo col dito (skill controllo-ui).
     *
     * <p><b>Prima</b> era un attributo solo, {@code data-invalid-message}, letto per {@code valueMissing ||
     * rangeOverflow}: la data di nascita lasciata vuota diceva «Per aprire un account bisogna avere almeno 16 anni»
     * (verifiche del taglio 10, regole 2.3). E la prova cercava le parole una per una: con {@code &&} al posto di
     * {@code ||} restava verde (J2).
     */
    @Test
    @DisplayName("lo script legge la frase del campo vuoto e quella della data oltre il max, ognuna per il suo caso")
    void theScriptReadsTheFieldsSentence() throws Exception {
        String script = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/js/app.js"));
        int start = script.indexOf("function messageFor(field)");
        String messageFor = script.substring(start, script.indexOf("\n  }\n", start)).replaceAll("\\s+", " ");
        String missing = "if (field.validity.valueMissing && field.dataset.missingMessage) { "
                + "return field.dataset.missingMessage; }";
        String range = "if (field.validity.rangeOverflow && field.dataset.rangeMessage) { "
                + "return field.dataset.rangeMessage; }";
        assertThat(messageFor).contains(missing).contains(range).doesNotContain("invalidMessage");
        assertThat(messageFor.indexOf(missing)).as("la frase del campo prima di quella generica «Compila questo campo.»")
                .isLessThan(messageFor.indexOf("own.required"));
    }
}
