package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.config.LocaleConfig;

/**
 * L'informativa elenca i cookie che l'applicazione scrive, e non altri.
 *
 * <p>Il 24/09 il §9 elencava un «cookie anti-CSRF» che non esiste - la protezione non usa un cookie
 * suo - e non elencava quello della lingua ({@link LocaleConfig#LOCALE_COOKIE}), che si scrive a ogni
 * accesso e dura un anno. Deciso da Luca che la protezione resti com'è; e che l'informativa dica cosa
 * mettiamo nel browser dell'atleta, a cosa serve e quanto dura, senza scendere in come è fatta la
 * sicurezza: *«nella policy non dare info troppo dettagliate, potrebbe aiutare un hacker»*.
 */
class ThePolicyListsTheCookiesWeWriteTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("il cookie della lingua c'è, e l'informativa lo nomina in tutte e due le lingue")
    void theLanguageCookieIsListed() throws IOException {
        assertThat(LocaleConfig.LOCALE_COOKIE).isNotBlank();
        assertThat(read("src/main/resources/templates/legal/privacy-policy-it.html"))
                .contains("Il cookie della lingua");
        assertThat(read("src/main/resources/templates/legal/privacy-policy-en.html"))
                .contains("The language cookie");
    }

    @Test
    @DisplayName("un cookie anti-CSRF non lo scriviamo, e l'informativa non lo elenca")
    void thereIsNoAntiCsrfCookieToList() throws IOException {
        assertThat(read("src/main/java/app/myono/config/SecurityConfig.java"))
                .as("la protezione non scrive un cookie suo")
                .doesNotContain("CookieCsrfTokenRepository");
        assertThat(read("src/main/resources/templates/legal/privacy-policy-it.html"))
                .doesNotContain("cookie anti-CSRF");
        assertThat(read("src/main/resources/templates/legal/privacy-policy-en.html"))
                .doesNotContain("anti-CSRF cookie");
    }
}
