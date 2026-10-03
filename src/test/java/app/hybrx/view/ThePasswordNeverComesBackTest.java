package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le password non tornano mai indietro (taglio 10, 27/09).
 *
 * <p>Dopo un rifiuto la registrazione torna con quello che si era scritto, e le due password no: le rimanda vuote il
 * processore di Thymeleaf per {@code th:field} su un {@code <input type="password">} scritto <b>letterale</b>
 * ({@code SpringInputPasswordFieldTagProcessor}), che è scelto dal tipo nel tag. Un {@code th:type}, o un campo di
 * testo con la maschera di un mock, passerebbe dal processore dei campi di testo e rimanderebbe il valore. La
 * prova guarda la pagina resa e, detta tale, la fonte: il tipo letterale è un fatto del sorgente.
 */
class ThePasswordNeverComesBackTest {

    private static final String TYPED = "una frase lunga che nessuno indovina";

    @Test
    @DisplayName("una registrazione rifiutata torna senza le password")
    void aRefusedSignUpDropsThePasswords() {
        AuthPages pages = new AuthPages();
        String page = AuthPages.render(pages.post("/register", AuthPages.signUp("healthConsent", null)));

        assertThat(page).doesNotContain(TYPED);
        assertThat(OnboardingPages.field(page, "password")).doesNotContainPattern("value=\"[^\"]+\"");
        assertThat(OnboardingPages.field(page, "confirmPassword")).doesNotContainPattern("value=\"[^\"]+\"");
        assertThat(OnboardingPages.field(page, "email")).contains("value=\"giulia@example.com\"");
    }

    @Test
    @DisplayName("nella fonte, i campi password sono type=\"password\" scritto nel tag")
    void theTypeIsLiteral() throws Exception {
        for (String template : new String[] {"auth/register.html", "auth/login.html"}) {
            String source = Files.readString(Path.of("src/main/resources/templates", template));
            Matcher field = Pattern.compile("<input\\b[^>]*id=\"(password|confirmPassword)\"[^>]*>").matcher(source);
            int found = 0;
            while (field.find()) {
                found++;
                assertThat(field.group()).as(template).contains(" type=\"password\"").doesNotContain("th:type");
            }
            assertThat(found).as(template + ": i campi password ci sono").isPositive();
        }
    }
}
