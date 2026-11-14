package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.rememberme.InMemoryTokenRepositoryImpl;
import org.springframework.security.web.authentication.rememberme.PersistentRememberMeToken;

import jakarta.servlet.http.Cookie;

/**
 * Due richieste con lo stesso cookie ricordato, e la prima l'ha appena ruotato.
 *
 * <p><b>Scan S-057, visto in produzione.</b> Sessione scaduta, la pagina fa partire più richieste
 * insieme: la prima ruota il token, la seconda arriva con quello vecchio, e Spring la leggeva come un
 * furto - cancellava i token dell'atleta su tutti i dispositivi e rispondeva 500. Qui con il servizio
 * vero e un deposito di token in memoria.
 */
class ARememberedDeviceSurvivesARaceTest {

    private final InMemoryTokenRepositoryImpl tokens = new InMemoryTokenRepositoryImpl();
    private final UserDetailsService users = name -> User.withUsername(name).password("x").roles("USER").build();
    private final GracefulRememberMeServices services =
            new GracefulRememberMeServices("chiave", users, tokens);

    private MockHttpServletRequest withCookie(String series, String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        String raw = Base64.getEncoder().encodeToString(
                (inACookie(series) + ":" + inACookie(value)).getBytes(StandardCharsets.UTF_8)).replace("=", "");
        request.setCookies(new Cookie("remember-me", raw));
        return request;
    }

    @Test
    @DisplayName("la seconda richiesta con il token appena sostituito entra, e nessun token sparisce")
    void theSecondRequestInFlightGetsIn() {
        tokens.createNewToken(new PersistentRememberMeToken("atleta@b.c", shaped("serie"), shaped("vecchio"), new Date()));
        tokens.createNewToken(new PersistentRememberMeToken("atleta@b.c", shaped("telefono"), shaped("t"), new Date()));

        var first = services.autoLogin(withCookie("serie", "vecchio"), new MockHttpServletResponse());
        var second = services.autoLogin(withCookie("serie", "vecchio"), new MockHttpServletResponse());

        assertThat(first).isNotNull();
        assertThat(second).as("la richiesta partita prima della rotazione").isNotNull();
        assertThat(tokens.getTokenForSeries(shaped("telefono"))).as("gli altri dispositivi restano").isNotNull();
    }

    /**
     * <b>Scan S-112.</b> La pazienza è per le richieste dello stesso dispositivo, non per un token
     * revocato: cambiare la password o uscire cancella le serie, e chi rimanda il valore appena
     * sostituito entro i trenta secondi entrava lo stesso, dalla memoria della grazia.
     */
    @Test
    @DisplayName("un token revocato non entra, nemmeno dentro i trenta secondi di grazia")
    void aRevokedDeviceDoesNotGetInDuringTheGrace() {
        tokens.createNewToken(new PersistentRememberMeToken("atleta@b.c", shaped("serie"), shaped("vecchio"), new Date()));
        assertThat(services.autoLogin(withCookie("serie", "vecchio"), new MockHttpServletResponse()))
                .as("il primo passaggio ruota il token").isNotNull();

        tokens.removeUserTokens("atleta@b.c");
        var afterRevocation = services.autoLogin(withCookie("serie", "vecchio"), new MockHttpServletResponse());

        assertThat(afterRevocation).as("la serie non c'è più").isNull();
    }

    @Test
    @DisplayName("un token vecchio fuori tempo è un furto: via i token, ma niente 500")
    void aRealTheftSignsOutWithoutAnError() {
        tokens.createNewToken(new PersistentRememberMeToken("atleta@b.c", shaped("serie"), shaped("attuale"), new Date()));

        MockHttpServletResponse response = new MockHttpServletResponse();
        var stolen = services.autoLogin(withCookie("serie", "rubato"), response);

        assertThat(stolen).isNull();
        assertThat(tokens.getTokenForSeries(shaped("serie"))).as("i token dell'atleta sono cancellati").isNull();
        assertThat(List.of(response.getCookies())).anySatisfy(cookie -> {
            assertThat(cookie.getName()).isEqualTo("remember-me");
            assertThat(cookie.getMaxAge()).isZero();
        });
    }

    /**
     * Una parola nella forma dei cookie che l'applicazione scrive: il Base64 di sedici byte. Dal 14/11 un cookie di
     * un'altra forma si rifiuta prima di cercarne la serie ({@code GracefulRememberMeServices.couldBeOurs}).
     */
    static String shaped(String word) {
        return java.util.Base64.getEncoder().encodeToString(
                java.util.Arrays.copyOf(word.repeat(16).getBytes(StandardCharsets.UTF_8), 16));
    }

    /** Come Spring scrive una parte nel cookie: la parola nella sua forma, codificata per l'indirizzo. */
    static String inACookie(String word) {
        return java.net.URLEncoder.encode(shaped(word), StandardCharsets.UTF_8);
    }
}
