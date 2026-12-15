package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.El;
import app.myono.view.Cascade.Winner;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * On «Pasti e nutrizione» the history is the page, not a sheet (14/12, «il dito del grafico fa problemi a scorrere
 * verticalmente»): its body was a scroller with overscroll contain, and a vertical drag that started on a chart moved
 * nothing. Measured with a real finger over CDP; this keeps the cascade that fixed it. In a sheet the body still scrolls.
 */
class TheMealsChartLetsThePageScrollTest {

    private static String value(List<El> chain, String property) throws java.io.IOException {
        Winner winner = Cascade.app().winner(chain, property, Context.PHONE);
        return winner == null ? null : winner.value();
    }

    @Test
    @DisplayName("On the meals page the history body is not a scroller, in a sheet it still is")
    void theBodyLetsTheFingerThrough() throws java.io.IOException {
        List<El> onPage = Cascade.chain("html", "body", "main.app-shell", "section.card.meals-history",
                "div.checkin-form", "div.record-sheet-body.nutrition-trend");
        assertThat(value(onPage, "overflow")).isEqualTo("visible");
        assertThat(value(onPage, "overscroll-behavior")).isEqualTo("auto");

        List<El> inASheet = Cascade.chain("html", "body", "main.app-shell", "dialog.checkin-dialog",
                "div.checkin-form", "div.record-sheet-body.nutrition-trend");
        assertThat(value(inASheet, "overflow-y")).isEqualTo("auto");
    }

    /**
     * 15/12, Luca on Android, the list «I giorni» running out of the card and under the footer: the page kept the sheet's
     * ceiling, 92% of the screen, on a body that no longer scrolls inside.
     */
    @Test
    @DisplayName("On the meals page the history has no sheet ceiling, in a sheet it still has")
    void theHistoryIsAsTallAsItsDays() throws java.io.IOException {
        Cascade css = Cascade.ofText(sheet("app.css") + "\n" + sheet("checkin.css"));
        List<El> onPage = Cascade.chain("html", "body", "main.app-shell.meals-page", "section.card.meals-history",
                "div.checkin-form");
        Winner page = css.winner(onPage, "max-height", Context.PHONE);
        assertThat(page == null ? null : page.value()).isEqualTo("none");

        List<El> inASheet = Cascade.chain("html", "body", "main.app-shell", "dialog.checkin-dialog", "div.checkin-form");
        assertThat(css.winner(inASheet, "max-height", Context.PHONE).value()).contains("92dvh");
    }

    private static String sheet(String name) throws java.io.IOException {
        return java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css", name));
    }
}
