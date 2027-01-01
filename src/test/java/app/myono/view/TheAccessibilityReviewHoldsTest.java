package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>La revisione di accessibilita' dell'08/12</b> (WCAG 2.1 AA, ogni pagina in Chromium con axe e un dito misurato a 44
 * punti): quello che ha corretto, tenuto fermo. Lo zoom bloccato resta per decisione di Luca (<i>«le app non offrono
 * zoom»</i>, DECISIONI 2026-12-08). Che a schermo sia cosi' lo misura il controllo col dito (skill {@code controllo-ui}).
 */
class TheAccessibilityReviewHoldsTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    private static String rule(String css, String selector) {
        int at = css.indexOf(selector);
        assertThat(at).as("manca la regola " + selector).isNotNegative();
        return css.substring(at, css.indexOf('}', at));
    }

    @Test
    @DisplayName("le frecce della settimana, l'interruttore, «Come si calcola» e le caselle del mese prendono il dito a 44")
    void theSmallTargetsTake44() throws IOException {
        String css = read("src/main/resources/static/css/app.css");
        assertThat(rule(css, ".week-carousel .week-nav::after {")).as("36 + 4 + 4").contains("inset: -4px");
        assertThat(rule(css, ":is(.consent-row, .plan-beside) .consent-switch::after {")).as("31 + 7 + 7")
                .contains("inset: -7px 0");
        assertThat(rule(css, ".nutrition-explain > summary::before {")).as("20 + 12 + 12").contains("inset: -12px 0");
        assertThat(rule(css, ".agenda-month-cell > a::after {")).as("43 + 1 + 1, dentro le fughe da 4").contains("inset: -1px");
    }

    @Test
    @DisplayName("il primo Tab porta a «Vai al contenuto», e ogni barra e la casella del menu hanno un nome")
    void theFrameCanBeReadAndSkipped() throws IOException {
        String layout = read("src/main/resources/templates/layout.html").replaceAll("(?s)<!--.*?-->", "");
        int skip = layout.indexOf("<a class=\"skip-link\" href=\"#contenuto\"");
        assertThat(skip).as("il salto al contenuto").isPositive();
        assertThat(skip).as("prima di ogni altra cosa che prende il fuoco").isLessThan(layout.indexOf("id=\"menu-toggle\""));
        assertThat(layout).contains("<span id=\"contenuto\" tabindex=\"-1\"></span>\n<main");
        assertThat(layout)
                .contains("th:if=\"${chrome}\" th:attr=\"aria-label=#{nav.menu}\"")
                .contains("<nav class=\"top\" th:if=\"${chrome}\" th:attr=\"aria-label=#{nav.header}\">")
                .contains("th:attr=\"aria-label=#{nav.bar}\"")
                .contains("<nav class=\"footer-links\" th:attr=\"aria-label=#{nav.footer}\">");
    }

    @Test
    @DisplayName("quello che scorre si raggiunge da tastiera, e la carta della landing dice a voce cosa ha risposto")
    void whatScrollsTakesTheFocus() throws IOException {
        assertThat(read("src/main/resources/templates/fragments/week-strip.html"))
                .contains("class=\"week-track\" data-week-track tabindex=\"0\" role=\"region\"");
        // Until 27/12 the landing had a phone that scrolled; now a card that answers two questions, and what it says is a status.
        assertThat(read("src/main/resources/templates/landing.html"))
                .contains("<p class=\"lp-try__says\" role=\"status\">")
                .contains("<div role=\"group\" aria-labelledby=\"lp-night\">")
                .contains("<div role=\"group\" aria-labelledby=\"lp-calves\">");
    }

    @Test
    @DisplayName("«Nuovo piano» ha il suo titolo per chi legge, e i collegamenti delle pagine legali sono sottolineati")
    void titlesAndLinksAreThere() throws IOException {
        String css = read("src/main/resources/static/css/app.css");
        for (String page : List.of("plan-why", "plan-race", "plan-sports", "plan-main", "plan-years", "plan-gym", "plan-words", "plan-proposal")) {
            assertThat(read("src/main/resources/templates/training/" + page + ".html"))
                    .as("il titolo della pagina è la domanda, e lo leggono tutti").contains("<h1 class=\"page-title\"");
        }
        assertThat(read("src/main/resources/static/css/landing.css"))
                .contains(".lp-legal p a, .lp-legal li a, .lp-legal td a { text-decoration: underline;");
        assertThat(rule(css, ".chat-form:focus-within,")).as("il fuoco della chat, all'accento pieno")
                .contains("border-color: var(--accent);");
    }
}
