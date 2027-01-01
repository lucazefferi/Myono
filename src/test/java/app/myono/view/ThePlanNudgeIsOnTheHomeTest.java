package app.myono.view;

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
    @DisplayName("senza piano: il modulo POST con titolo, frase e bottone, sotto «Oggi»")
    void theCardIsUnderToday() throws Exception {
        HomePages home = new HomePages();
        when(home.planNudge.asksFor(eq(BodyPages.ATHLETE), any())).thenReturn(app.myono.service.PlanNudge.Ask.A_PLAN);

        String page = home.render(Map.of());

        Matcher form = Pattern.compile("(?s)<form\\b[^>]*\\bid=\"imposta-piano\"[^>]*>(.*?)</form>").matcher(page);
        assertThat(form.find()).as("la carta").isTrue();
        String tag = form.group().substring(0, form.group().indexOf('>') + 1);
        assertThat(tag).contains("method=\"post\"").contains("action=\"/dashboard/imposta-piano\"")
                .containsPattern("class=\"[^\"]*\\bcard\\b[^\"]*\\bnudge-card\\b");
        assertThat(form.group(1)).contains("Imposta il tuo piano")
                .contains("Non hai ancora impostato il piano di allenamento. Impostalo, così Myono può aiutarti ad allenarti"
                        + " e a gestire allenamento e carichi.")
                .containsPattern("<button type=\"submit\" class=\"btn btn-primary nudge-card-go\" id=\"imposta-piano-go\">"
                        + "Imposta il piano</button>")
                // La carta intera preme il bottone: l'etichetta stesa sotto di lui lo nomina.
                .containsPattern("<label class=\"nudge-card-hit\" for=\"imposta-piano-go\" aria-hidden=\"true\"></label>");
        // Fino al 06/12 subito sotto il saluto e sopra «Oggi»; da allora con gli altri avvisi, sotto (TheNoticesSitUnderTodayTest).
        assertThat(form.start()).as("sotto «Oggi» (06/12)").isGreaterThan(TheNoticesSitUnderTodayTest.endOfToday(page));
    }

    @Test
    @DisplayName("finite le settimane di un piano la stessa carta porta ai progressi e alle schede nuove, di quel piano")
    void theCardAfterTwelveWeeks() throws Exception {
        HomePages home = new HomePages();
        java.util.UUID plan = java.util.UUID.randomUUID();
        when(home.planNudge.asksFor(eq(BodyPages.ATHLETE), any())).thenReturn(new app.myono.service.PlanNudge.Ask(true, plan, 12));

        assertThat(home.render(Map.of())).contains("12 settimane finite").contains("Vedi i progressi")
                .contains("name=\"finito\" value=\"" + plan + "\"").doesNotContain("Imposta il tuo piano");
        MockMvcBuilders.standaloneSetup(home.controller).build()
                .perform(post("/dashboard/imposta-piano").param("finito", plan.toString()))
                .andExpect(redirectedUrl("/piani/finito/" + plan));
        verify(home.planNudge).tapped(BodyPages.ATHLETE, BodyPages.NOW);
    }

    @Test
    @DisplayName("con un piano, o toccata da meno di sette giorni, la carta non c'è")
    void noCardWhenTheServiceSaysNo() throws Exception {
        HomePages home = new HomePages();
        when(home.planNudge.asksFor(eq(BodyPages.ATHLETE), any())).thenReturn(app.myono.service.PlanNudge.Ask.NOTHING);

        assertThat(home.render(Map.of())).doesNotContain("imposta-piano").doesNotContain("nudge-card");
    }

    @Test
    @DisplayName("il tocco scrive l'atleta della sessione, nel momento della richiesta, e porta a «Crea un piano»")
    void theTapIsRecordedAndGoesToThePlans() throws Exception {
        HomePages home = new HomePages();
        var mvc = MockMvcBuilders.standaloneSetup(home.controller).build();

        mvc.perform(post("/dashboard/imposta-piano").param("userId", java.util.UUID.randomUUID().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/piani/nuovo"));

        verify(home.planNudge).tapped(BodyPages.ATHLETE, BodyPages.NOW);
    }
}
