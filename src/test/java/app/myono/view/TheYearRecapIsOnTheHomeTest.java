package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The card of «Il tuo 2026» on the Home (27/12). It is a gift and asks for nothing, so it stays out of the notices that open
 * over the page, and without a year to tell it leaves nothing behind.
 */
class TheYearRecapIsOnTheHomeTest {

    @Test
    @DisplayName("con un anno da raccontare la carta sta fra gli avvisi, porta al resoconto e dice quell'anno")
    void theCardLeadsToTheYear() throws Exception {
        String page = new HomePages().render(Map.of("yearRecap", 2026));

        String notices = TemplatePages.element(page, "<div class=\"today-notices\">");
        String card = TemplatePages.element(notices, "yr-card\"");
        assertThat(card).startsWith("<a ").contains("href=\"/resoconto/anno\"")
                .contains("Il tuo 2026 è pronto").contains("Fino al 15 gennaio");
        assertThat(page.split("class=\"card yr-card\"", -1)).as("una volta sola").hasSize(2);
    }

    @Test
    @DisplayName("senza l'anno la carta non c'è")
    void withoutAYearThereIsNoCard() throws Exception {
        assertThat(new HomePages().render(Map.of())).contains("today-notices").doesNotContain("yr-card");
    }

    @Test
    @DisplayName("mai fra gli avvisi che si aprono sopra la home finché non si risolvono")
    void itNeverOpensOverTheHome() throws Exception {
        String page = Files.readString(Path.of("src/main/resources/templates/fragments/home-notices.html"), StandardCharsets.UTF_8);

        assertThat(TemplatePages.element(page, "notices-pop")).isNotEmpty().doesNotContain("yr-card");
        assertThat(page).contains("yr-card");
    }
}
