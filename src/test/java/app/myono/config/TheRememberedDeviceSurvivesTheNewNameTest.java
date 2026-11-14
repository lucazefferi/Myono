package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.security.GracefulRememberMeServices;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.rememberme.InMemoryTokenRepositoryImpl;
import org.springframework.security.web.authentication.rememberme.PersistentRememberMeToken;
import org.springframework.security.web.authentication.rememberme.PersistentTokenBasedRememberMeServices;

/**
 * Il cookie di «mantieni l'accesso» ha cambiato nome con l'app, il 12/11: da {@code hybrx-remember} a
 * {@code myono-remember}.
 *
 * <p>Cambiare il nome e basta avrebbe fatto uscire tutti: il browser avrebbe continuato a mandare il cookie di
 * prima, e il server non l'avrebbe più letto. Quindi il nome di prima si legge ancora, quando quello nuovo manca, e
 * al primo passaggio il browser riceve il cookie con il nome nuovo e l'ordine di buttare il vecchio. Buttarlo conta:
 * il token ruota a ogni ingresso, e un cookie vecchio rimasto lì con il valore di prima, letto il giorno in cui il
 * nuovo scade, sembrerebbe un cookie rubato - e Spring a un furto risponde cancellando l'accesso su tutti i
 * dispositivi. Qui con il servizio vero, quello che {@code SecurityConfig} costruisce, e un deposito in memoria.
 */
class TheRememberedDeviceSurvivesTheNewNameTest {

    private final InMemoryTokenRepositoryImpl tokens = new InMemoryTokenRepositoryImpl();
    private final UserDetailsService users = name -> User.withUsername(name).password("x").roles("USER").build();
    private final PersistentTokenBasedRememberMeServices services =
            SecurityConfig.rememberMeServices("chiave-di-prova", 30, true, users, tokens);

    private static Cookie remembered(String name, String series, String value) {
        return new Cookie(name, Base64.getEncoder().encodeToString(
                (inACookie(series) + ":" + inACookie(value)).getBytes(StandardCharsets.UTF_8)).replace("=", ""));
    }

    private static MockHttpServletRequest with(Cookie... cookies) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSecure(true);
        request.setCookies(cookies);
        return request;
    }

    @Test
    @DisplayName("chi ha il cookie con il nome di prima entra, riceve quello con il nome nuovo e butta il vecchio")
    void theOldNameStillGetsInAndIsReplaced() {
        tokens.createNewToken(new PersistentRememberMeToken("atleta@b.c", shaped("serie"), shaped("valore"), new Date()));
        MockHttpServletResponse response = new MockHttpServletResponse();

        var entered = services.autoLogin(
                with(remembered(GracefulRememberMeServices.COOKIE_BEFORE, "serie", "valore")), response);

        assertThat(entered).as("il cookie di prima del cambio di nome vale ancora").isNotNull();
        Cookie fresh = response.getCookie(GracefulRememberMeServices.COOKIE);
        assertThat(fresh).as("il cookie con il nome nuovo").isNotNull();
        assertThat(fresh.getMaxAge()).isPositive();
        assertThat(fresh.getAttribute("SameSite")).isEqualTo("Lax");
        Cookie old = response.getCookie(GracefulRememberMeServices.COOKIE_BEFORE);
        assertThat(old).as("l'ordine di buttare il vecchio").isNotNull();
        assertThat(old.getMaxAge()).isZero();
        assertThat(old.getPath()).isEqualTo(fresh.getPath());
    }

    @Test
    @DisplayName("con tutti e due nel browser vale il nuovo: il vecchio, rimasto indietro, non sembra un furto")
    void theNewNameWinsOverAStaleOldOne() {
        tokens.createNewToken(new PersistentRememberMeToken("atleta@b.c", shaped("serie"), shaped("di-oggi"), new Date()));
        tokens.createNewToken(new PersistentRememberMeToken("atleta@b.c", shaped("telefono"), shaped("t"), new Date()));
        MockHttpServletResponse response = new MockHttpServletResponse();

        var entered = services.autoLogin(with(
                remembered(GracefulRememberMeServices.COOKIE_BEFORE, "serie", "di-ieri"),
                remembered(GracefulRememberMeServices.COOKIE, "serie", "di-oggi")), response);

        assertThat(entered).isNotNull();
        assertThat(response.getCookie(GracefulRememberMeServices.COOKIE_BEFORE).getMaxAge())
                .as("il vecchio rimasto indietro si butta in questa stessa risposta").isZero();
        assertThat(tokens.getTokenForSeries(shaped("telefono"))).as("gli altri dispositivi restano").isNotNull();
    }

    @Test
    @DisplayName("chi ha solo il nome nuovo non riceve niente che parli del vecchio")
    void theNewNameAloneSaysNothingOfTheOld() {
        tokens.createNewToken(new PersistentRememberMeToken("atleta@b.c", shaped("serie"), shaped("valore"), new Date()));
        MockHttpServletResponse response = new MockHttpServletResponse();

        services.autoLogin(with(remembered(GracefulRememberMeServices.COOKIE, "serie", "valore")), response);

        assertThat(response.getCookie(GracefulRememberMeServices.COOKIE)).isNotNull();
        assertThat(response.getCookie(GracefulRememberMeServices.COOKIE_BEFORE)).isNull();
    }

    @Test
    @DisplayName("un cookie non valido si cancella con tutti e due i nomi")
    void aBadCookieIsClearedUnderBothNames() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        var entered = services.autoLogin(
                with(remembered(GracefulRememberMeServices.COOKIE_BEFORE, "serie-che-non-esiste", "x")), response);

        assertThat(entered).isNull();
        assertThat(response.getCookie(GracefulRememberMeServices.COOKIE_BEFORE).getMaxAge()).isZero();
    }

    @Test
    @DisplayName("l'ordine di buttare il nome vecchio è Secure anche su una richiesta che non lo è (13/11, SpotBugs)")
    void theOldNameIsDroppedSecurely() {
        MockHttpServletRequest plain = with(remembered(GracefulRememberMeServices.COOKIE_BEFORE, "serie-che-non-esiste", "x"));
        plain.setSecure(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        services.autoLogin(plain, response);

        assertThat(response.getCookie(GracefulRememberMeServices.COOKIE_BEFORE).getSecure())
                .as("prendeva request.isSecure(), unico fra i cookie: gli altri seguono la configurazione").isTrue();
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
