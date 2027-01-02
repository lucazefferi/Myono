package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'iscrizione a passi (31/12, il mock dell'ingresso leggero approvato da Davide), resa dal controller vero da anonimi
 * ({@link AuthPages}): una pagina e un modulo solo, la schermata aperta la dice il server. I passaggi li prova
 * {@code mobile/tests/signup.test.mjs}, la pagina intera il controllo col dito.
 */
class TheSignUpReadsLikeTheMockTest {

    private static final java.util.List<String> STEPS = java.util.List.of("sport", "account", "telefono", "condizioni");

    private static java.util.List<String> steps(String main) {
        return java.util.regex.Pattern.compile("data-signup-step=\"(\\w+)\"").matcher(main).results().map(m -> m.group(1)).toList();
    }

    private static String open(String main) {
        var open = java.util.regex.Pattern.compile("<section class=\"[^\"]*is-open\"[^>]*data-signup-step=\"(\\w+)\"|"
                + "<section[^>]*data-signup-step=\"(\\w+)\"[^>]*class=\"[^\"]*is-open\"").matcher(main).results()
                .map(m -> m.group(1) != null ? m.group(1) : m.group(2)).toList();
        assertThat(open).as("una schermata aperta sola").hasSize(1);
        return open.getFirst();
    }

    @Test
    @DisplayName("quattro schermate in un modulo, tre nell'app; si comincia dagli sport, dopo un rifiuto dall'account")
    void theServerSaysWhichScreenIsOpen() {
        String main = LayoutPages.main(new AuthPages().register(Map.of()));
        assertThat(steps(main)).isEqualTo(STEPS);
        assertThat(open(main)).as("the promise before the sports is gone").isEqualTo("sport");
        assertThat(main).contains("Passo 1 di 4", "Hai già un account?").doesNotContain("signup-demo");
        assertThat(main.split("<form", -1)).hasSize(2);

        String inTheApp = LayoutPages.main(new AuthPages().registerInTheApp());
        assertThat(steps(inTheApp)).as("nell'app la promessa non è una schermata").isEqualTo(java.util.List.of("sport", "account", "condizioni"));
        assertThat(open(inTheApp)).isEqualTo("sport");

        AuthPages refusing = new AuthPages();
        org.mockito.Mockito.when(refusing.registration.refusal(org.mockito.ArgumentMatchers.any()))
                .thenReturn("registration.failed.email-mismatch");
        String refused = LayoutPages.main(AuthPages.render(refusing.post("/register", AuthPages.signUp("confirmEmail", "altra@example.com"))));
        assertThat(open(refused)).isEqualTo("account");
        assertThat(refused).contains("Le due email non sono uguali.");
        assertThat(refused).as("quello che era già scelto torna").containsPattern("value=\"RUNNING\"[^>]*checked")
                .containsPattern("value=\"IPHONE\"[^>]*checked");
    }

    @Test
    @DisplayName("nell'app il telefono non si chiede, e le guide non ci sono")
    void inTheAppThePhoneIsKnown() {
        String main = LayoutPages.main(new AuthPages().registerInTheApp());
        assertThat(steps(main)).containsExactly("sport", "account", "condizioni");
        assertThat(main).as("three screens, three marks, the first current").contains("Passo 1 di 3")
                .doesNotContain("Passo 4 di");
        assertThat(main).doesNotContain("data-signup-guide", "name=\"phone\"").contains("name=\"remember-me\"");
    }

    @Test
    @DisplayName("email e password due volte, i dieci sport del mock nel loro ordine, i documenti fuori dalle etichette")
    void theFieldsAreTheMocks() {
        String main = LayoutPages.main(new AuthPages().register(Map.of()));
        String form = main.substring(main.indexOf("<form"), main.indexOf("</form>"));
        assertThat(form).containsSubsequence("id=\"email\"", "id=\"confirmEmail\"", "id=\"password\"", "id=\"confirmPassword\"", "id=\"birthDate\"")
                .contains("data-signup-eye=\"password\"", "data-signup-eye=\"confirmPassword\"", "Attiva il mio account")
                .doesNotContain("preferredAccent");
        assertThat(java.util.regex.Pattern.compile("data-sport=\"(\\w+)\"").matcher(form).results().map(m -> m.group(1)).toList())
                .containsExactly("running", "strength", "trail", "calisthenics", "hyrox", "crossfit", "ocr", "hiking", "walking", "other");
        assertThat(OnboardingPages.field(form, "newsConsent")).as("le novità mai spuntate da noi").doesNotContain("checked", "required");
        for (String doc : new String[] {"href=\"/privacy-policy\"", "href=\"/terms\""}) {
            int at = form.indexOf(doc);
            assertThat(at).isNotNegative();
            assertThat(form.lastIndexOf("<label", at)).as("%s fuori dall'etichetta", doc)
                    .isLessThan(form.lastIndexOf("</label>", at));
        }
    }
}
