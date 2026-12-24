package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.service.EffortAsk;

/**
 * «Quanto hai spinto?» (07/11, Luca: «Aggiungi il tocco alla fine degli allenamenti e gare, tutti [...] con 10 livelli come
 * dolori»; dal mock 2, «Nella media» al centro). Sulla Home sotto al commento del coach, dieci gradini e tre fasce, verso
 * {@code /sforzo}; il messaggio in chat è in
 * {@code TheCoachWritesFirstTest.theEffortInTheChat}.
 */
class HowHardDidYouPushTest {

    private static final UUID RUN = UUID.randomUUID();
    private static final EffortAsk.Card CARD = new EffortAsk.Card(RUN, "Corsa lenta", "oggi", false);

    @Test
    @DisplayName("la carta: in «Oggi», dieci gradini verso /sforzo, le tre fasce e «Dopo»")
    void theCardAsks() throws Exception {
        HomePages home = new HomePages();
        when(home.efforts.waiting(any(), any(), any(), any(), any())).thenReturn(Optional.of(CARD));

        String page = home.render(Map.of());
        String card = TemplatePages.element(page, "<section class=\"effort-ask\"");

        assertThat(card).contains("Quanto hai spinto?").contains("Corsa lenta · oggi")
                .contains("hx-post=\"/sforzo\"").contains("hx-target=\"closest .effort-ask\"")
                .contains("name=\"activity\" value=\"" + RUN + "\"").contains("name=\"back\" value=\"home\"")
                .contains("action=\"/sforzo/dopo\"").contains(">Dopo<");
        assertThat(card.split("name=\"decision\"", -1)).as("da 1 a 10").hasSize(11);
        assertThat(card).containsSubsequence("Tranquillo", "Nella media", "Ho dato tutto");
        String today = TemplatePages.element(page, "<section class=\"card home-section\" id=\"sezione-oggi\"");
        assertThat(today).as("nella carta di «Oggi»").contains("effort-ask");

        when(home.efforts.waiting(any(), any(), any(), any(), any()))
                .thenReturn(Optional.of(new EffortAsk.Card(RUN, "Corsa lenta", "ieri", true)));
        assertThat(TemplatePages.element(home.render(Map.of()), "<section class=\"effort-ask\""))
                .as("al femminile dal profilo").contains("Tranquilla").doesNotContain("Tranquillo");

        when(home.efforts.waiting(any(), any(), any(), any(), any())).thenReturn(Optional.empty());
        assertThat(home.render(Map.of())).doesNotContain("effort-ask");
    }

    /**
     * Il sesso della frase arriva dal profilo della richiesta, che la Home ha già letto (15/11, DA-FARE §83): la carta
     * rileggeva l'account per saperlo. Con un'atleta, «true»; senza profilo, niente, e la carta lo legge da sé.
     */
    @Test
    @DisplayName("la Home passa il sesso del profilo alla carta, e senza profilo non passa niente")
    void theHomeHandsOverTheSex() throws Exception {
        HomePages home = new HomePages();
        when(home.efforts.waiting(any(), any(), any(), any(), any())).thenReturn(Optional.empty());
        home.render(Map.of());
        org.mockito.Mockito.verify(home.efforts).waiting(any(), any(), any(), any(), org.mockito.ArgumentMatchers.isNull());

        HomePages her = new HomePages();
        when(her.efforts.waiting(any(), any(), any(), any(), any())).thenReturn(Optional.empty());
        when(her.athlete.profile()).thenReturn(Optional.of(new app.myono.dto.AthleteProfile("Atleta", "a@b.c",
                java.time.LocalDate.of(1990, 5, 1), new java.math.BigDecimal("60"), new java.math.BigDecimal("168"), null,
                app.myono.model.SupportedLanguage.ITALIAN, app.myono.model.Theme.DARK, app.myono.model.Accent.ATOMIC,
                app.myono.model.Sex.FEMALE, app.myono.model.Lifestyle.ACTIVE, null, null, null, null, null, false,
                app.myono.model.LookStyle.BENTO, false)));
        her.render(Map.of());
        org.mockito.Mockito.verify(her.efforts).waiting(any(), any(), any(), any(), org.mockito.ArgumentMatchers.eq(true));
    }

    @Test
    @DisplayName("le fasce: 1-3 tranquillo, 4-6 nella media, 7-10 ho dato tutto")
    void theBands() {
        assertThat(List.of(1, 3, 4, 6, 7, 10).stream().map(EffortAsk::bandOf).toList())
                .containsExactly("easy", "easy", "fair", "fair", "all", "all");
    }
}
