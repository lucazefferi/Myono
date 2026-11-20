package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.myono.model.SessionKind;
import app.myono.service.HeavyLegs;

/**
 * «Attenzione alle gambe» sulla Home (Davide, 20/11, con la cattura: «qua deve dire "quando avvii la scheda ti proporrò quali
 * esercizi sostituire, evitare o alleggerire" e tasto sotto "va bene". E sparisce avviso dopo aver accettato»): una carta con
 * il titolo, la frase nuova e «Va bene», che non porta altrove; chiusa con «Va bene», non c'è più.
 */
class TheHeavyLegsNoticeIsOnTheHomeTest {

    private static HeavyLegs.Warning warning() {
        return new HeavyLegs.Warning(UUID.randomUUID(), "Ipertrofia", SessionKind.LONG_RUN, false,
                List.of(new HeavyLegs.Exercise(UUID.randomUUID(), "Split squat bulgaro", "Goblet squat")));
    }

    @Test
    @DisplayName("la carta dice cosa farà Myono all'avvio della scheda, ha «Va bene», e non porta alla scheda")
    void theCardSaysWhatWillHappen() throws Exception {
        HomePages home = new HomePages();
        when(home.heavyLegs.forToday(any(), any())).thenReturn(Optional.of(warning()));

        String page = home.render(Map.of());

        java.util.regex.Matcher form = java.util.regex.Pattern.compile("(?s)<form\\b[^>]*\\bid=\"gambe-pesanti\"[^>]*>(.*?)</form>")
                .matcher(page);
        assertThat(form.find()).as("la carta").isTrue();
        assertThat(form.group().substring(0, form.group().indexOf('>') + 1)).contains("method=\"post\"")
                .contains("action=\"/dashboard/gambe-ok\"");
        assertThat(form.group(1)).contains("Attenzione alle gambe")
                .contains("Quando avvii la scheda ti proporrò quali esercizi sostituire, evitare o alleggerire.")
                .contains(">Va bene<").doesNotContain("Apri la scheda").doesNotContain("/plans/");
        assertThat(form.start()).as("sopra a «Oggi»").isLessThan(page.indexOf("id=\"sezione-oggi\""));
    }

    @Test
    @DisplayName("dopo «Va bene» la carta non c'è; il tocco chiude quella scheda in quel giorno e torna alla Home")
    void afterOkItIsGone() throws Exception {
        HomePages home = new HomePages();
        HeavyLegs.Warning warning = warning();
        when(home.heavyLegs.forToday(any(), any())).thenReturn(Optional.of(warning));
        when(home.heavyLegs.noticeIsSeen(any(), any(), any())).thenReturn(true);
        assertThat(home.render(Map.of())).doesNotContain("gambe-pesanti");

        var mvc = MockMvcBuilders.standaloneSetup(home.controller).build();
        mvc.perform(post("/dashboard/gambe-ok")).andExpect(redirectedUrl("/dashboard"));
        verify(home.heavyLegs).noticeSeen(any(), any(), any());
    }
}
