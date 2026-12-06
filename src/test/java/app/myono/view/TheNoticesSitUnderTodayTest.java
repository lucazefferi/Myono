package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.SetupBanner;

/**
 * Gli avvisi della home stanno sotto la carta «Oggi» (06/12, Luca, con la cattura di «Sistema la settimana» sopra la carta
 * della condizione: <i>«Confermo avvisi sotto alla scheda con condizione»</i>). Fino ad allora la pila della configurazione
 * stava sopra al saluto, disegnata dal telaio, e le carte degli avvisi fra il saluto e «Oggi». Sulla home la pila la disegna
 * la pagina, e il telaio la salta: una volta sola.
 */
class TheNoticesSitUnderTodayTest {

    /** Dove finisce la carta «Oggi» nella pagina resa: quello che sta sotto comincia da qui. */
    static int endOfToday(String page) {
        String open = "<section class=\"card home-section\" id=\"sezione-oggi\"";
        String today = TemplatePages.element(page, open);
        return page.indexOf(open) + today.length();
    }

    @Test
    @DisplayName("la pila della configurazione e «Imposta il tuo piano» sotto «Oggi», la pila una volta sola")
    void theStackAndTheCardsAreUnderToday() throws Exception {
        HomePages home = new HomePages();
        when(home.planNudge.showsFor(eq(BodyPages.ATHLETE), any())).thenReturn(true);
        Map<String, Object> flash = Map.of("setupBanners", List.of(new SetupBanner("dashboard.noGoals.title",
                "dashboard.noGoals", "dashboard.noGoals.action", "/goals?obiettivi#disciplines")));

        String page = home.render(flash);

        int stack = page.indexOf("class=\"setup-banners\"");
        assertThat(stack).as("la pila è nella pagina").isPositive();
        assertThat(page.indexOf("class=\"setup-banners\"", stack + 1)).as("una volta sola").isNegative();
        int today = endOfToday(page);
        assertThat(stack).as("sotto «Oggi»").isGreaterThan(today);
        assertThat(page.indexOf("id=\"imposta-piano\"")).as("e la carta del piano sotto la pila").isGreaterThan(stack);
        assertThat(page.substring(page.indexOf("page-top-hero"), page.indexOf("id=\"sezione-oggi\"")))
                .as("fra il saluto e «Oggi» nessun avviso").doesNotContain("nudge-card").doesNotContain("setup-banners");
    }

    @Test
    @DisplayName("il telaio salta la pila sulla home, dove la disegna la pagina; altrove la disegna lui")
    void theFrameSkipsItOnTheHome() {
        Map<String, Object> model = new java.util.HashMap<>();
        model.put("setupBanners", List.of(new SetupBanner("dashboard.noGoals.title", "dashboard.noGoals",
                "dashboard.noGoals.action", "/goals?obiettivi#disciplines")));
        assertThat(TemplatePages.view("layout :: div.setup-banners", model)).as("altrove, nel telaio")
                .contains("class=\"setup-banners\"");

        model.put("bannersBelowToday", true);
        assertThat(TemplatePages.view("layout :: div.setup-banners", model)).as("sulla home il telaio no; la pagina sì, "
                + "con setupBanners(true): theStackAndTheCardsAreUnderToday").doesNotContain("setup-banners");
    }
}
