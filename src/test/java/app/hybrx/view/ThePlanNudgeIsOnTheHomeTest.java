package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * «Imposta il tuo piano» sulla home (Luca, 02/11, mock A): la carta grande sotto il saluto e sopra a tutto il resto, un
 * modulo POST con il titolo, la frase e il bottone; non c'è quando il servizio dice che non si vede (un piano, o toccata da
 * meno di sette giorni). E il tocco scrive l'atleta della sessione e porta a «Crea un piano». Il gettone CSRF del modulo e
 * la catena vera li guarda {@code ThePlanNudgeCardIT}.
 */
class ThePlanNudgeIsOnTheHomeTest {

    @Test
    @DisplayName("senza piano: il modulo POST sotto il saluto, con titolo, frase e bottone, prima di «Oggi»")
    void theCardIsUnderTheGreeting() throws Exception {
        HomePages home = new HomePages();
        when(home.planNudge.showsFor(eq(BodyPages.ATHLETE), any())).thenReturn(true);

        String page = home.render(Map.of());

        Matcher form = Pattern.compile("(?s)<form\\b[^>]*\\bid=\"imposta-piano\"[^>]*>(.*?)</form>").matcher(page);
        assertThat(form.find()).as("la carta").isTrue();
        String tag = form.group().substring(0, form.group().indexOf('>') + 1);
        assertThat(tag).contains("method=\"post\"").contains("action=\"/dashboard/imposta-piano\"")
                .containsPattern("class=\"[^\"]*\\bcard\\b[^\"]*\\bplan-nudge\\b");
        assertThat(form.group(1)).contains("Imposta il tuo piano")
                .contains("Non hai ancora impostato il piano di allenamento. Impostalo, così Hybrx può aiutarti ad allenarti"
                        + " e a gestire allenamento e carichi.")
                .containsPattern("<button type=\"submit\" class=\"btn btn-primary plan-nudge-go\" id=\"imposta-piano-go\">"
                        + "Imposta il piano</button>")
                // La carta intera preme il bottone: l'etichetta stesa sotto di lui lo nomina.
                .containsPattern("<label class=\"plan-nudge-hit\" for=\"imposta-piano-go\" aria-hidden=\"true\"></label>");
        int greeting = page.indexOf("page-top-hero");
        int card = form.start();
        assertThat(greeting).as("il saluto").isPositive();
        assertThat(card).as("subito dopo il saluto").isGreaterThan(greeting);
        assertThat(page.substring(greeting, card)).as("niente in mezzo fuori dalla testata")
                .doesNotContain("<section").doesNotContain("<form");
        assertThat(card).as("sopra a «Oggi»").isLessThan(page.indexOf("id=\"sezione-oggi\""));
    }

    @Test
    @DisplayName("con un piano, o toccata da meno di sette giorni, la carta non c'è")
    void noCardWhenTheServiceSaysNo() throws Exception {
        HomePages home = new HomePages();
        when(home.planNudge.showsFor(eq(BodyPages.ATHLETE), any())).thenReturn(false);

        assertThat(home.render(Map.of())).doesNotContain("imposta-piano").doesNotContain("plan-nudge");
    }

    @Test
    @DisplayName("il tocco scrive l'atleta della sessione, nel momento della richiesta, e porta a «Crea un piano»")
    void theTapIsRecordedAndGoesToThePlans() throws Exception {
        HomePages home = new HomePages();
        var mvc = MockMvcBuilders.standaloneSetup(home.controller).build();

        mvc.perform(post("/dashboard/imposta-piano").param("userId", java.util.UUID.randomUUID().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/piani?crea=#crea"));

        verify(home.planNudge).tapped(BodyPages.ATHLETE, BodyPages.NOW);
    }
}
