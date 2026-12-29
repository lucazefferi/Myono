package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import app.myono.model.Accent;
import app.myono.model.Theme;
import app.myono.util.LookCookie;

/**
 * Ogni cookie che scriviamo esce con HttpOnly, Secure e SameSite.
 *
 * <p>Segnalato da una scansione della produzione: {@code LANG} usciva senza HttpOnly e senza Secure.
 * Erano vere tutte e due, e la prima era una scelta - il commento diceva che il cookie "non contiene
 * segreti, quindi leggibile da script e' innocuo".
 *
 * <p><b>Quel ragionamento e' sbagliato, ed e' il motivo per cui questo controllo esiste.</b> La
 * domanda non e' se il valore sia un segreto: e' se qualcosa di nostro abbia bisogno di leggerlo da
 * uno script. Niente ne ha bisogno - la lingua la decide il server a ogni richiesta - quindi il flag
 * non costa nulla e toglie il cookie dalla portata di qualunque script finisca su una pagina. Un
 * permesso concesso senza motivo resta un permesso.
 *
 * <p>Il controllo e' su tutti e due i cookie e non solo su quello segnalato: erano gia' diversi fra
 * loro, ed e' cosi' che si diventa diversi.
 */
class CookieFlagsTest {

    private static final boolean IN_PRODUCTION = true;

    /** Come li scrive l'applicazione in produzione, dove il traffico e' cifrato. */
    private static jakarta.servlet.http.Cookie langCookie() {
        var resolver = (org.springframework.web.servlet.i18n.CookieLocaleResolver)
                new LocaleConfig(new PersistLanguageInterceptor(null, null), null, null, null, null, null).localeResolver(IN_PRODUCTION);
        MockHttpServletResponse response = new MockHttpServletResponse();
        resolver.setLocaleContext(new MockHttpServletRequest(), response,
                new org.springframework.context.i18n.SimpleLocaleContext(java.util.Locale.ITALIAN));
        return response.getCookie(LocaleConfig.LOCALE_COOKIE);
    }

    @Test
    @DisplayName("la lingua esce con HttpOnly, Secure e SameSite")
    void theLanguageCookieIsHardened() {
        var cookie = langCookie();

        assertThat(cookie).isNotNull();
        assertThat(cookie.isHttpOnly())
                .as("niente lo legge da uno script, quindi niente deve poterlo leggere")
                .isTrue();
        assertThat(cookie.getSecure())
                .as("in produzione il traffico e' cifrato e il cookie non deve uscire in chiaro")
                .isTrue();
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
        assertThat(cookie.getPath()).isEqualTo("/");
        assertThat(cookie.getMaxAge()).isEqualTo((int) Duration.ofDays(365).toSeconds());
    }

    /**
     * E in sviluppo locale no, altrimenti la lingua si azzererebbe a ogni clic.
     *
     * <p>Un cookie Secure su http:// il browser non lo rimanda indietro. E' la stessa ragione, e lo
     * stesso interruttore, del cookie di sessione: dimenticare di attivare il profilo locale lascia
     * sicuri, dimenticare quello di produzione lascia impossibilitati ad accedere - un guasto che si
     * nota in pochi secondi.
     */
    @Test
    @DisplayName("in locale, su http, il flag Secure resta giu'")
    void locallyItIsNotSecure() {
        var resolver = (org.springframework.web.servlet.i18n.CookieLocaleResolver)
                new LocaleConfig(new PersistLanguageInterceptor(null, null), null, null, null, null, null).localeResolver(false);
        MockHttpServletResponse response = new MockHttpServletResponse();
        resolver.setLocaleContext(new MockHttpServletRequest(), response,
                new org.springframework.context.i18n.SimpleLocaleContext(java.util.Locale.ITALIAN));

        var cookie = response.getCookie(LocaleConfig.LOCALE_COOKIE);
        assertThat(cookie.getSecure()).isFalse();
        assertThat(cookie.isHttpOnly()).as("HttpOnly invece vale ovunque").isTrue();
    }

    /**
     * <b>E il cookie che e' davvero una credenziale</b> - "mantieni l'accesso", trenta giorni - esce
     * con gli stessi tre attributi, verificati allo stesso modo: scrivendolo.
     *
     * <p>Era l'unico dei tre non coperto qui, e l'unico dei tre senza SameSite. Il javadoc di
     * SecurityConfig diceva che il customiser lo impostava, il customiser non esisteva, e il test
     * che portava il nome della proprieta' leggeva il sorgente come testo cercando tre stringhe,
     * nessuna delle quali era "SameSite". Audit di sicurezza di settembre 2026, M-1: una proprieta'
     * osservabile a runtime si verifica a runtime.
     */
    @Test
    @DisplayName("il cookie \"mantieni l'accesso\" esce con HttpOnly, Secure e SameSite=Lax")
    void theRememberMeCookieIsHardened() {
        var users = org.mockito.Mockito.mock(
                org.springframework.security.core.userdetails.UserDetailsService.class);
        var services = SecurityConfig.rememberMeServices("chiave-di-prova", 30, IN_PRODUCTION, users,
                new org.springframework.security.web.authentication.rememberme
                        .InMemoryTokenRepositoryImpl());

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("remember-me", "true");
        MockHttpServletResponse response = new MockHttpServletResponse();
        var athlete = org.springframework.security.core.userdetails.User
                .withUsername("atleta@example.com").password("x").roles("USER").build();
        services.loginSuccess(request, response,
                org.springframework.security.authentication.UsernamePasswordAuthenticationToken
                        .authenticated(athlete, null, athlete.getAuthorities()));

        var cookie = response.getCookie("myono-remember");
        assertThat(cookie).as("il cookie e' stato scritto").isNotNull();
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getSecure()).isTrue();
        assertThat(cookie.getAttribute("SameSite"))
                .as("un altro sito non deve poterlo spendere per conto dell'atleta")
                .isEqualTo("Lax");
        assertThat(cookie.getMaxAge()).isEqualTo((int) Duration.ofDays(30).toSeconds());
    }

    /** L'altro cookie che scriviamo, con gli stessi tre attributi e per le stesse ragioni. */
    @Test
    @DisplayName("anche il tema esce con gli stessi tre attributi")
    void theLookCookieIsHardenedToo() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        LookCookie.write(response, Theme.DARK, Accent.CHROME);

        var cookie = response.getCookie(LookCookie.NAME);
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getSecure()).isTrue();
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
        // Sei mesi, non un anno (13/11, SpotBugs COOKIE_PERSISTENT): la pagina lo riscrive quando non torna con il profilo.
        assertThat(cookie.getMaxAge()).isEqualTo((int) Duration.ofDays(180).toSeconds());
    }
}
