package app.myono.security;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.util.RateLimiter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Chi non è entrato apre una sessione in un punto solo: la visita a un modulo pubblico che {@link LoginThrottleFilter}
 * conta, e la registrazione scaduta che torna con i suoi valori (scan, giro 10, 03/10: S-238 e S-202 riaperta).
 *
 * <p><b>Un contesto suo, e nessun {@code csrf()} qui dentro.</b> Il {@code csrf()} di spring-security-test sostituisce
 * il deposito dei gettoni del filtro vero con il suo, costruito su quello di Spring, e lo lascia lì per tutto il
 * contesto in cache: in {@code WebSecurityIT}, dopo la prima prova che lo usa, queste prove guardavano il deposito
 * di Spring e non {@link FormTokens} - rosse o verdi secondo l'ordine. La proprietà ({@code app.public-base-url})
 * fa un contesto diverso, e serve anche: è l'origine contro cui si legge l'{@code Origin} di un altro sito.
 */
@SpringBootTest(properties = "app.public-base-url=https://app.myono.example")
@AutoConfigureMockMvc
@RequiresDocker
class ASessionOpensOnlyWhereItIsCountedIT extends DatabaseIntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RateLimiter rateLimiter;

    @BeforeEach
    void resetRateLimits() {
        rateLimiter.reset();
    }

    /**
     * Un {@code POST} senza cookie, rifiutato dal gettone, non apre una sessione (S-238).
     *
     * <p><b>Prima</b> la apriva due volte: il deposito dei gettoni salvava in una sessione nuova quello appena
     * generato per il confronto, e {@code StaleVisit} ne apriva una per rimandare all'accesso. Cinquemila {@code POST}
     * senza cookie erano 5663 sessioni in memoria per mezz'ora, e il limitatore dell'accesso non le vedeva: il
     * gettone rifiuta prima. La sola risposta che la apre ancora è la registrazione scaduta che dice di venire da
     * qui ({@code WebSecurityIT.aStaleSignUpComesBackToItsForm}): lì c'è un flash da tenere.
     */
    @Test
    @DisplayName("un POST senza cookie, rifiutato, non apre una sessione")
    void aRefusedPostWithoutACookieOpensNoSession() throws Exception {
        for (String path : new String[] {"/qualunque", "/dashboard", "/login", "/logout", "/register",
                "/api/health/context"}) {
            MvcResult answer = mockMvc.perform(post(path).param("email", "x@example.com")).andReturn();
            assertThat(answer.getResponse().getStatus()).as("POST " + path).isEqualTo(302);
            assertThat(answer.getRequest().getSession(false)).as("nessuna sessione per POST " + path).isNull();
        }
    }

    /**
     * Un {@code POST} da un altro sito - una pagina che invia da sola un modulo a Myono, navigazione di primo livello -
     * non tocca il cookie dell'atleta (S-238).
     *
     * <p><b>Prima</b>: il cookie {@code SameSite=Lax} non parte, il server apriva una sessione nuova e rispondeva
     * {@code Set-Cookie: JSESSIONID=<nuovo>} e {@code 302 /login?expired}; il browser sostituiva il cookie dell'atleta,
     * e chi non aveva «Mantieni l'accesso» si ritrovava fuori - visto in Chromium da due revisori. Ora la richiesta
     * che dice di venire da un altro sito ({@code Sec-Fetch-Site: cross-site}, o un {@code Origin} che non è il
     * nostro) è un 403 e basta: nessuna sessione, nessun cookie scritto, nessun account.
     */
    @Test
    @DisplayName("un POST da un altro sito: 403, nessuna sessione, nessun cookie scritto")
    void aPostFromAnotherSiteLeavesTheAthletesCookieAlone() throws Exception {
        for (String[] foreign : new String[][] {{"Sec-Fetch-Site", "cross-site"}, {"Origin", "https://altro.example"}}) {
            for (String path : new String[] {"/dashboard", "/logout", "/login", "/register"}) {
                String what = foreign[0] + " POST " + path;
                MvcResult answer = mockMvc.perform(post(path).header(foreign[0], foreign[1])
                                .param("email", "attacker@example.com").param("displayName", "Chi attacca"))
                        .andExpect(status().isForbidden())
                        .andReturn();
                assertThat(answer.getRequest().getSession(false)).as("nessuna sessione: " + what).isNull();
                assertThat(answer.getResponse().getCookies()).as("nessun cookie scritto: " + what).isEmpty();
                assertThat(answer.getResponse().getHeaders("Set-Cookie")).as(what).isEmpty();
            }
        }
        // E il modulo mandato dalla pagina nostra resta quello di prima: torna con i suoi valori.
        mockMvc.perform(post("/register").header("Origin", "https://app.myono.example").param("email", "g@example.com"))
                .andExpect(redirectedUrl("/register?scaduta"));
    }

    /**
     * Un cookie morto su una pagina protetta: all'accesso come prima, ma il cookie si cancella invece di essere
     * sostituito da una sessione nuova (S-238, il gemello di F2 del taglio 10): mille {@code GET /dashboard} con mille
     * cookie inventati erano mille sessioni. La richiesta dopo arriva senza cookie, quindi nessun giro; il modulo
     * di accesso apre la sua quando lo disegna, sotto il conto di S-202.
     */
    @Test
    @DisplayName("una pagina protetta con un cookie morto: all'accesso, il cookie si cancella, nessuna sessione")
    void aDeadCookieOnAProtectedPageOpensNoSession() throws Exception {
        MvcResult page = mockMvc.perform(get("/dashboard").with(deadSession()))
                .andExpect(redirectedUrl("/login?expired"))
                .andReturn();
        MvcResult htmx = mockMvc.perform(get("/dashboard").header("HX-Request", "true").with(deadSession()))
                .andExpect(status().isNoContent())
                .andExpect(header().string("HX-Redirect", "/login?expired"))
                .andReturn();
        MvcResult form = mockMvc.perform(post("/qualunque").with(deadSession()))
                .andExpect(redirectedUrl("/login?expired"))
                .andReturn();
        for (MvcResult answer : java.util.List.of(page, htmx, form)) {
            assertThat(answer.getRequest().getSession(false)).as(answer.getRequest().getRequestURI()).isNull();
            assertThat(answer.getResponse().getCookie("JSESSIONID")).isNotNull()
                    .extracting(jakarta.servlet.http.Cookie::getMaxAge).isEqualTo(0);
        }
        mockMvc.perform(get("/login").param("expired", "")).andExpect(status().isOk());
    }

    /**
     * Le pagine che chi non è entrato può aprire, e che non hanno un modulo da mandare, non aprono una sessione
     * (S-202, riaperta).
     *
     * <p><b>Prima</b>: il conto per rete del 24/09 guardava i {@code GET} di {@code /login} e {@code /register}, ma
     * ogni pagina che disegna il telaio scrive il gettone CSRF, e scriverlo lo salvava in una sessione nuova:
     * {@code HEAD /login}, {@code HEAD /register}, {@code /login/throttled} e le pagine d'errore ne aprivano una
     * per richiesta, senza limite (~0,7 KB l'una). Ora il gettone apre una sessione solo nella visita che il limite
     * conta; altrove si salva solo in una sessione che c'è già.
     */
    @Test
    @DisplayName("HEAD, /login/throttled e le pagine d'errore non aprono una sessione; il modulo sì, ed è contato")
    void theAnonymousPagesWithoutAFormOpenNoSession() throws Exception {
        var asked = new java.util.LinkedHashMap<String, AbstractMockHttpServletRequestBuilder<?>>();
        asked.put("HEAD /login", head("/login"));
        asked.put("HEAD /register", head("/register"));
        asked.put("GET /login/throttled", get("/login/throttled"));
        asked.put("HEAD /login/throttled", head("/login/throttled"));
        asked.put("GET /error/403", get("/error/403"));
        asked.put("GET /error/404", get("/error/404"));
        asked.put("GET /error/500", get("/error/500"));
        asked.put("GET /css/che-non-c-e.css", get("/css/che-non-c-e.css"));
        java.util.List<String> opened = new java.util.ArrayList<>();
        for (int round = 0; round < 3; round++) {
            for (var request : asked.entrySet()) {
                MvcResult answer = mockMvc.perform(request.getValue()).andReturn();
                if (answer.getRequest().getSession(false) != null) {
                    opened.add(request.getKey());
                }
            }
        }
        assertThat(opened).as("le sessioni aperte, una per richiesta").isEmpty();

        MvcResult signIn = mockMvc.perform(get("/login")).andExpect(status().isOk()).andReturn();
        assertThat(signIn.getRequest().getSession(false)).as("il modulo di accesso tiene il suo gettone").isNotNull();
        assertThat(signIn.getResponse().getContentAsString()).contains("name=\"_csrf\"");
    }

    /** Un cookie di sessione che il server non conosce più (un rilascio, trenta minuti). */
    private static RequestPostProcessor deadSession() {
        return request -> {
            request.setRequestedSessionId("morta-" + java.util.UUID.randomUUID());
            request.setRequestedSessionIdValid(false);
            return request;
        };
    }
}
