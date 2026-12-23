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

import app.myono.service.HeavyLegs;

/**
 * «Attenzione alle gambe» sulla Home (Davide, 20/11, con la cattura: «qua deve dire "quando avvii la scheda ti proporrò quali
 * esercizi sostituire, evitare o alleggerire" e tasto sotto "va bene". E sparisce avviso dopo aver accettato»): una carta con
 * il titolo, la frase nuova e «Va bene», che non porta altrove; chiusa con «Va bene», non c'è più.
 */
class TheHeavyLegsNoticeIsOnTheHomeTest {

    private static HeavyLegs.Notice legsOnly() {
        return new HeavyLegs.Notice(UUID.randomUUID(), List.of("le gambe"), true);
    }

    @Test
    @DisplayName("la carta dice cosa farà Myono all'avvio della scheda, ha «Va bene», e non porta alla scheda")
    void theCardSaysWhatWillHappen() throws Exception {
        HomePages home = new HomePages();
        when(home.heavyLegs.noticeForToday(any(), any(), any(), any())).thenReturn(Optional.of(legsOnly()));

        String page = home.render(Map.of());

        java.util.regex.Matcher form = java.util.regex.Pattern.compile("(?s)<form\\b[^>]*\\bid=\"gambe-pesanti\"[^>]*>(.*?)</form>")
                .matcher(page);
        assertThat(form.find()).as("la carta").isTrue();
        assertThat(form.group().substring(0, form.group().indexOf('>') + 1)).contains("method=\"post\"")
                .contains("action=\"/dashboard/gambe-ok\"");
        assertThat(form.group(1)).contains("Attenzione alle gambe")
                .contains("La scheda prevista per oggi carica le gambe: quando avvii l&#39;attività ti consiglierò quali modifiche fare.")
                .contains(">Va bene<").doesNotContain("Apri la scheda").doesNotContain("/plans/");
        assertThat(form.start()).as("sotto «Oggi» (06/12)").isGreaterThan(TheNoticesSitUnderTodayTest.endOfToday(page));
    }

    @Test
    @DisplayName("con altre zone (un dolore, un infortunio) il titolo è generale e la frase le nomina tutte")
    void otherZonesAreNamedToo() throws Exception {
        HomePages home = new HomePages();
        when(home.heavyLegs.noticeForToday(any(), any(), any(), any())).thenReturn(Optional.of(
                new HeavyLegs.Notice(UUID.randomUUID(), List.of("le gambe", "spalla sinistra"), false)));

        String page = home.render(Map.of());

        assertThat(page).contains("Attenzione alla scheda di oggi")
                .contains("La scheda prevista per oggi carica le gambe, spalla sinistra: quando avvii l&#39;attività ti consiglierò quali modifiche fare.");
    }

    /** Luca, 23/12, con la Home di Vetro e la carta due schermate più giù: «Gli avvisi devono essere più evidenti, mettine uno
        tipo allarme in home vicino anello» che al tocco «apre la spiegazione intera». */
    @Test
    @DisplayName("in Vetro l'avviso è un allarme sull'anello che apre un foglio con la frase intera e «Va bene»; la carta in fondo non c'è")
    void inVetroItIsAnAlarmByTheRing() throws Exception {
        HomePages home = new HomePages();
        when(home.heavyLegs.noticeForToday(any(), any(), any(), any())).thenReturn(Optional.of(
                new HeavyLegs.Notice(UUID.randomUUID(), List.of("la spalla destra"), false)));

        String vetro = home.render(Map.of("style", "galassia"));

        String dial = TemplatePages.element(vetro, "class=\"vetro-dial\"");
        assertThat(TemplatePages.element(dial, "class=\"vetro-alarm\"")).startsWith("<button type=\"button\"")
                .contains("data-sheet-open=\"avviso-oggi\"").contains("aria-label=\"Apri l&#39;avviso sulla scheda di oggi\"")
                .contains("<svg");
        String sheet = TemplatePages.element(vetro, "id=\"avviso-oggi\"");
        assertThat(sheet).startsWith("<dialog").contains("Attenzione alla scheda di oggi")
                .contains("La scheda prevista per oggi carica la spalla destra: quando avvii l&#39;attività ti consiglierò quali modifiche fare.")
                .contains("method=\"post\"").contains("action=\"/dashboard/gambe-ok\"").contains(">Va bene<")
                .contains("data-sheet-close");
        assertThat(vetro).as("una volta sola: la carta sotto «Oggi» è di Bento").doesNotContain("id=\"gambe-pesanti\"");

        String bento = home.render(Map.of("style", "bento"));
        assertThat(bento).contains("id=\"gambe-pesanti\"").doesNotContain("vetro-alarm").doesNotContain("id=\"avviso-oggi\"");

        when(home.heavyLegs.noticeIsSeen(any(), any(), any())).thenReturn(true);
        assertThat(home.render(Map.of("style", "galassia"))).as("dopo «Va bene»").doesNotContain("vetro-alarm")
                .doesNotContain("avviso-oggi");
    }

    @Test
    @DisplayName("dopo «Va bene» la carta non c'è; il tocco chiude quella scheda in quel giorno e torna alla Home")
    void afterOkItIsGone() throws Exception {
        HomePages home = new HomePages();
        HeavyLegs.Notice notice = legsOnly();
        when(home.heavyLegs.noticeForToday(any(), any(), any(), any())).thenReturn(Optional.of(notice));
        when(home.heavyLegs.noticeIsSeen(any(), any(), any())).thenReturn(true);
        assertThat(home.render(Map.of())).doesNotContain("gambe-pesanti");

        var mvc = MockMvcBuilders.standaloneSetup(home.controller).build();
        mvc.perform(post("/dashboard/gambe-ok")).andExpect(redirectedUrl("/dashboard"));
        verify(home.heavyLegs).noticeSeen(any(), any(), any());
    }
}
