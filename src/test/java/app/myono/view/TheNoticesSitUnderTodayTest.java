package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import app.myono.dto.SetupBanner;

/**
 * Gli avvisi della home stanno sotto la carta «Oggi» (06/12, Luca, con la cattura di «Sistema la settimana» sopra la carta
 * della condizione: <i>«Confermo avvisi sotto alla scheda con condizione»</i>). Fino ad allora la pila della configurazione
 * stava sopra al saluto, disegnata dal telaio, e le carte degli avvisi fra il saluto e «Oggi». Sulla home la pila la disegna
 * la pagina, e il telaio la salta: una volta sola.
 */
class TheNoticesSitUnderTodayTest {

    /**
     * Where the notices start: below the content of «Oggi», inside its card. Since 14/12 they stay there (Luca: «I messaggi
     * sempre sulla scheda di oggi»): after the card they showed above every tab of the carousel.
     */
    static int endOfToday(String page) {
        String today = TemplatePages.element(page, "<section class=\"card home-section\" id=\"sezione-oggi\"");
        int notices = page.indexOf("<div class=\"today-notices\">");
        assertThat(notices).as("gli avvisi hanno il loro posto").isPositive();
        assertThat(today).as("dentro la carta «Oggi»").contains("<div class=\"today-notices\">");
        return notices;
    }

    @Test
    @DisplayName("la pila della configurazione e «Imposta il tuo piano» sotto «Oggi», la pila una volta sola")
    void theStackAndTheCardsAreUnderToday() throws Exception {
        HomePages home = new HomePages();
        when(home.planNudge.asksFor(eq(BodyPages.ATHLETE), any())).thenReturn(app.myono.service.PlanNudge.Ask.A_PLAN);
        Map<String, Object> flash = Map.of("setupBanners", List.of(new SetupBanner("dashboard.weightReminder.title",
                "dashboard.weightReminder", "dashboard.weightReminder.action", "/weight?pesa=true#pesa")));

        String page = home.render(flash);

        int stack = page.indexOf("class=\"setup-banners\"");
        assertThat(stack).as("la pila è nella pagina").isPositive();
        assertThat(page.indexOf("class=\"setup-banners\"", stack + 1)).as("una volta sola").isNegative();
        int today = endOfToday(page);
        assertThat(stack).as("sotto il contenuto di «Oggi»").isGreaterThan(today);
        assertThat(TemplatePages.element(page, "id=\"sezione-oggi\"")).as("e dentro la sua carta (14/12)")
                .contains("class=\"setup-banners\"").contains("id=\"imposta-piano\"");
        assertThat(page.indexOf("id=\"imposta-piano\"")).as("e la carta del piano sotto la pila").isGreaterThan(stack);
        assertThat(page.substring(page.indexOf("home-date"), page.indexOf("id=\"sezione-oggi\"")))
                .as("fra il saluto e «Oggi» nessun avviso").doesNotContain("nudge-card").doesNotContain("setup-banners");
    }

    /**
     * Luca, 27/12: «Avviso della carta subito sotto scheda home, sopra a chiedi a myono. Tutti gli avvisi d'ora in poi andranno
     * lì». They closed «Oggi», under the coach's comment and «Quanto hai spinto?», where one had to scroll to them.
     */
    @ParameterizedTest
    @ValueSource(strings = {"bento", "galassia"})
    @DisplayName("tutti gli avvisi stanno fra i numeri del giorno e «Chiedi a Myono», nei due stili")
    void theNoticesAreAboveTheLineToAsk(String style) throws Exception {
        HomePages home = new HomePages();
        when(home.planNudge.asksFor(eq(BodyPages.ATHLETE), any())).thenReturn(app.myono.service.PlanNudge.Ask.A_PLAN);
        Map<String, Object> flash = Map.of("style", style, "yearRecap", 2026, "setupBanners",
                List.of(new SetupBanner("dashboard.weightReminder.title", "dashboard.weightReminder", "dashboard.weightReminder.action",
                        "/weight?pesa=true#pesa")));

        String page = home.render(flash);

        String notices = TemplatePages.element(page, "<div class=\"today-notices\">");
        assertThat(notices).contains("class=\"setup-banners\"").contains("id=\"imposta-piano\"").contains("yr-card\"");
        int start = page.indexOf("<div class=\"today-notices\">");
        assertThat(page.split("today-notices", -1)).as("un posto solo").hasSize(2);
        assertThat(page.indexOf("id=\"numeri\"")).as("sotto la condizione").isPositive().isLessThan(start);
        assertThat(page.indexOf("class=\"box-chat-ask\"")).as("sopra «Chiedi a Myono»")
                .isGreaterThan(start + notices.length());
        assertThat(TemplatePages.element(page, "<div class=\"today-notes\">")).as("in fondo non ne resta nessuno")
                .doesNotContain("nudge-card").doesNotContain("yr-card").doesNotContain("skip-box");
    }

    @Test
    @DisplayName("il telaio salta la pila sulla home, dove la disegna la pagina; altrove la disegna lui")
    void theFrameSkipsItOnTheHome() {
        Map<String, Object> model = new java.util.HashMap<>();
        model.put("setupBanners", List.of(new SetupBanner("dashboard.weightReminder.title", "dashboard.weightReminder",
                "dashboard.weightReminder.action", "/weight?pesa=true#pesa")));
        assertThat(TemplatePages.view("layout :: div.setup-banners", model)).as("altrove, nel telaio")
                .contains("class=\"setup-banners\"");

        model.put("bannersBelowToday", true);
        assertThat(TemplatePages.view("layout :: div.setup-banners", model)).as("sulla home il telaio no; la pagina sì, "
                + "con setupBanners(true): theStackAndTheCardsAreUnderToday").doesNotContain("setup-banners");
    }
}
