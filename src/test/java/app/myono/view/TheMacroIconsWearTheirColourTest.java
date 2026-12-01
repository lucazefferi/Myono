package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.El;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le righe del monitor del cibo (calorie, carboidrati, proteine, grassi): il colore della macro sta
 * sull'icona, un filo piu' grande, e non su un quadratino accanto al nome. Luca, 28/09: <i>«elimina
 * questi pallini colorati e dai il colore corrispondente alle icone ingrandendole leggermente»</i>.
 */
class TheMacroIconsWearTheirColourTest {

    /** Dal 01/12 le tre icone stanno sotto i loro anelli, e quella delle calorie accanto a «Calorie effettive» (il mock del box). */
    private static List<El> icon(String macro) {
        if (macro.equals("macro-kcal")) {
            return Cascade.chain("html", "body", "main.app-shell", "section.nutrition-today", "div.nutrition-head",
                    "span.macro-kcal.nutrition-kcal-ico", "svg.ico");
        }
        return Cascade.chain("html", "body", "main.app-shell", "section.nutrition-today", "ul.macro-rings",
                "li.macro-ring." + macro, "span.macro-name.macro-ring-name", "svg.ico");
    }

    @Test
    @DisplayName("l'icona di ogni macro ha il colore della sua barra, e 17 punti")
    void theIconIsTheColour() throws IOException {
        Cascade css = Cascade.app();
        for (String macro : List.of("macro-carbs", "macro-protein", "macro-fat", "macro-kcal")) {
            assertThat(css.winner(icon(macro), "color", Context.PHONE).value())
                    .as("il colore di %s", macro).contains("var(--macro)");
            assertThat(Cascade.px(css.winner(icon(macro), "width", Context.PHONE))).isEqualTo(17);
        }
        assertThat(css.winner(icon("macro-protein"), "color", Context.PHONE).value())
                .as("in chiaro il ciano sul bianco si scurisce").contains("--macro-shade");
    }

    @Test
    @DisplayName("niente quadratino colorato accanto al nome")
    void thereIsNoSwatch() throws IOException {
        String card = Files.readString(Path.of("src/main/resources/templates/fragments/nutrition-card.html"));
        assertThat(card).doesNotContainPattern("class=\"[^\"]*\\bmacro-icon\\b");
    }
}
