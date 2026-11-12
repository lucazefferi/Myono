package app.myono.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.UserService;

/**
 * Scan S-017: un {@code from} con le graffe su {@code /appearance} era un 500.
 *
 * <p>{@code "redirect:/x{y}"} passa da {@code RedirectView}, che legge le graffe come variabili del
 * modello e lancia su quella che non trova. Il percorso era «sicuro» per ogni altro verso - una
 * barra sola, niente schema, niente host - e non per questo. Un percorso con le graffe torna alla
 * home, come ogni altro percorso che non si può seguire.
 */
class ABraceInTheReturnPathIsNotAnErrorTest {

    private final MockMvc mvc;

    ABraceInTheReturnPathIsNotAnErrorTest() {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(
                new CurrentUser(UUID.randomUUID(), "a@b.c", "Athlete", Role.USER));
        mvc = MockMvcBuilders.standaloneSetup(
                new AppearanceController(mock(UserService.class), currentUser)).build();
    }

    @Test
    @DisplayName("un percorso con le graffe torna alla home, non e' un errore")
    void aBraceGoesHome() throws Exception {
        mvc.perform(post("/appearance").param("theme", "dark").param("from", "/plan/{id}"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));
    }

    @Test
    @DisplayName("un percorso normale resta dov'era")
    void anOrdinaryPathStays() throws Exception {
        mvc.perform(post("/appearance").param("theme", "dark").param("from", "/plan"))
                .andExpect(redirectedUrl("/plan"));
    }

    /**
     * Un percorso di ventimila caratteri non sta nell'header {@code Location}, e Tomcat rispondeva
     * 500 (scan, giro 4). Nessuna pagina dell'applicazione ha un indirizzo così: torna alla home.
     */
    @Test
    @DisplayName("un percorso piu' lungo di un indirizzo vero torna alla home")
    void anOverlongPathGoesHome() throws Exception {
        mvc.perform(post("/appearance").param("theme", "dark").param("from", "/plan?" + "x".repeat(20_000)))
                .andExpect(redirectedUrl("/dashboard"));
    }

    /**
     * Un header porta solo ASCII: «/€» faceva togliere a Tomcat il {@code Location} - un 302 verso il
     * nulla, pagina bianca - con una traccia WARN nel log (scan, giro 5). La pagina manda sempre
     * l'indirizzo codificato, quindi un carattere oltre l'ASCII viene solo da una richiesta scritta a
     * mano.
     */
    @Test
    @DisplayName("un percorso con caratteri oltre l'ASCII torna alla home")
    void aPathBeyondAsciiGoesHome() throws Exception {
        for (String from : new String[] {"/€€€", "/café", "/plan x"}) {
            mvc.perform(post("/appearance").param("theme", "dark").param("from", from))
                    .andExpect(redirectedUrl("/dashboard"));
        }
    }
}
