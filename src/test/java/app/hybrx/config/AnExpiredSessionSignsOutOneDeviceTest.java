package app.hybrx.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.web.authentication.rememberme.InMemoryTokenRepositoryImpl;
import org.springframework.security.web.authentication.rememberme.PersistentRememberMeToken;

import app.hybrx.security.GracefulRememberMeServices;

/**
 * Una sessione scaduta per il limite, o per un cambio password, esce da quel dispositivo e basta.
 *
 * <p>Con il limite di tre sessioni finalmente vero (S-023), la sessione più vecchia scade al quarto
 * accesso; e Spring, per una sessione scaduta, esegue tutti i gestori di uscita, compreso quello del
 * remember-me, che cancella i token dell'atleta su ogni dispositivo. Accedere dal quarto avrebbe
 * scollegato gli altri tre.
 */
class AnExpiredSessionSignsOutOneDeviceTest {

    @Test
    @DisplayName("l'uscita di una sessione scaduta toglie il cookie di quel dispositivo e nessun token")
    void onlyThisDeviceIsSignedOut() {
        InMemoryTokenRepositoryImpl tokens = new InMemoryTokenRepositoryImpl();
        tokens.createNewToken(new PersistentRememberMeToken("atleta@b.c", "telefono", "t", new Date()));
        var rememberMe = new GracefulRememberMeServices("chiave",
                name -> User.withUsername(name).password("x").roles("USER").build(), tokens);
        MockHttpServletResponse response = new MockHttpServletResponse();

        SecurityConfig.expiredSessionLogout(rememberMe).forEach(handler -> handler.logout(
                new MockHttpServletRequest(), response,
                new TestingAuthenticationToken("atleta@b.c", null, "ROLE_USER")));

        assertThat(tokens.getTokenForSeries("telefono")).as("gli altri dispositivi restano").isNotNull();
        assertThat(List.of(response.getCookies())).anySatisfy(cookie ->
                assertThat(cookie.getMaxAge()).isZero());
    }

    /** E sono proprio questi i gestori che il filtro delle sessioni riceve: un fatto del sorgente. */
    @Test
    @DisplayName("il filtro delle sessioni concorrenti usa questi gestori")
    void theConcurrencyFilterUsesThem() throws IOException {
        String config = Files.readString(Path.of("src/main/java/app/hybrx/config/SecurityConfig.java"));
        assertThat(config).contains("filter.setLogoutHandlers(expiredSessionLogout(rememberMeServices));");
    }
}
