package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;

/**
 * Il gettone CSRF in un cookie {@code __Host-}, e mai nella sessione (14/11, «fai come Fedelix»): il deposito vero,
 * che scrive il cookie in una risposta finta e lo rilegge, come {@code CookieFlagsTest} per gli altri cookie. La catena
 * vera è in {@code ASessionOpensOnlyWhereItIsCountedIT}.
 */
class TheFormTokenLivesInACookieTest {

    private final FormTokens tokens = new FormTokens(request -> "cross-site".equals(request.getHeader("Sec-Fetch-Site")));

    @Test
    @DisplayName("il gettone va in __Host-XSRF: HttpOnly, Secure, SameSite=Lax, Path=/, fino alla chiusura del browser")
    void theCookieHasEveryFlag() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/login");
        request.setContextPath("/app");
        MockHttpServletResponse response = new MockHttpServletResponse();
        CsrfToken token = tokens.generateToken(request);
        tokens.saveToken(token, request, response);

        // Il cookie com'è scritto nella risposta, attributi compresi (SameSite è un attributo del Cookie di Servlet 6: la
        // riga finta di MockHttpServletResponse non lo stampa, Tomcat sì - lo guarda ASessionOpensOnlyWhereItIsCountedIT).
        jakarta.servlet.http.Cookie written = response.getCookie(FormTokens.COOKIE);
        assertThat(written).isNotNull();
        assertThat(written.getValue()).isEqualTo(token.getToken());
        assertThat(written.getPath()).as("/ e non il percorso dell'applicazione: un __Host- lo vuole").isEqualTo("/");
        assertThat(written.getSecure()).isTrue();
        assertThat(written.isHttpOnly()).isTrue();
        assertThat(written.getAttribute("SameSite")).isEqualTo("Lax");
        assertThat(written.getMaxAge()).as("fino alla chiusura del browser").isEqualTo(-1);
        assertThat(written.getDomain()).isNull();
        assertThat(token.getHeaderName()).as("l'intestazione di sempre, che htmx legge dal meta").isEqualTo("X-CSRF-TOKEN");
        assertThat(token.getParameterName()).isEqualTo("_csrf");
        assertThat(request.getSession(false)).as("nessuna sessione").isNull();

        MockHttpServletRequest next = new MockHttpServletRequest("POST", "/login");
        next.setCookies(new jakarta.servlet.http.Cookie(FormTokens.COOKIE, token.getToken()));
        assertThat(tokens.loadToken(next).getToken()).isEqualTo(token.getToken());
    }

    /**
     * S-238: il cookie {@code Lax} dell'atleta non parte con un modulo da un altro sito, e il gettone che Spring genera
     * per il confronto, scritto nella risposta, avrebbe preso il posto del suo. Un link da un altro sito invece è un
     * {@code GET}, e la pagina che apre ha il suo gettone.
     */
    @Test
    @DisplayName("un modulo da un altro sito non riceve un cookie; un link da un altro sito sì")
    void aFormFromAnotherSiteGetsNoCookie() {
        MockHttpServletRequest form = new MockHttpServletRequest("POST", "/dashboard");
        form.addHeader("Sec-Fetch-Site", "cross-site");
        MockHttpServletResponse refused = new MockHttpServletResponse();
        tokens.saveToken(tokens.generateToken(form), form, refused);
        assertThat(refused.getHeaders("Set-Cookie")).isEmpty();

        MockHttpServletRequest link = new MockHttpServletRequest("GET", "/dashboard");
        link.addHeader("Sec-Fetch-Site", "cross-site");
        MockHttpServletResponse followed = new MockHttpServletResponse();
        tokens.saveToken(tokens.generateToken(link), link, followed);
        assertThat(followed.getCookie(FormTokens.COOKIE)).isNotNull();
    }

    /** All'uscita il gettone si cancella: Spring salva un gettone nullo, e il cookie scade. */
    @Test
    @DisplayName("uscendo il cookie si cancella, anche da una richiesta che scrive")
    void signingOutClearsIt() {
        MockHttpServletRequest logout = new MockHttpServletRequest("POST", "/logout");
        logout.addHeader("Sec-Fetch-Site", "cross-site");
        MockHttpServletResponse response = new MockHttpServletResponse();
        tokens.saveToken(null, logout, response);
        assertThat(response.getCookie(FormTokens.COOKIE)).isNotNull()
                .extracting(jakarta.servlet.http.Cookie::getMaxAge).isEqualTo(0);
    }
}
