package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.view.Cascade.Context;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Luca, 15/12: the glow under the Feed cards goes, on the Home, only under the condition card and «Myono dice», in
 * Galassia only; and «Myono dice» wears the twinkling stars of anything the model wrote. Since 19/12 the feed's posts have
 * no glow either: they are the black card on the page.
 */
class TheHomeTilesGlowLikeTheFeedTest {

    private static List<Cascade.El> home(String style, String... rest) {
        List<String> all = new ArrayList<>(List.of("html[data-style=" + style + "]", "body",
                "main.app-shell.has-carousel[data-home-tab=oggi]", "div.home-track", "div.home-slide"));
        all.addAll(List.of(rest));
        return Cascade.chain(all.toArray(String[]::new));
    }

    private static String shadow(List<Cascade.El> chain) throws IOException {
        Cascade.Winner won = Cascade.app().winner(chain, "box-shadow", Context.PHONE);
        return won == null ? null : won.value();
    }

    @Test
    @DisplayName("in Galassia l'alone del Feed sta sotto «Myono dice», e sotto nessun'altra tessera della Home")
    void onlyTheCoachGlows() throws IOException {
        // 20/12, Luca: «Rimuovi box di sfondo non solo alone neon» - la condizione non ha più scatola né alone.
        assertThat(shadow(home("galassia", "section.card.home-section", "section.condition-card", "div.readiness",
                "div.readiness-left.bento-tile"))).as("la condizione").isEqualTo("none");
        assertThat(shadow(home("galassia", "section.card.home-section", "div.box-comment", "div.ai-feedback-box")))
                .as("Myono dice").startsWith("var(--neon-under)");
        // 19/12, Luca: «togli la card con alone neon dietro a quella nera»: the feed's post has no glow any more.
        String post = shadow(Cascade.chain("html[data-style=galassia]", "body", "main.app-shell", "article.post"));
        assertThat(post == null ? "" : post).as("il Feed, dal 19/12").doesNotContain("--neon-under");
        List<List<Cascade.El>> others = List.of(
                home("galassia", "section.card.home-section"),
                home("galassia", "section.card.home-section", "section.condition-card", "div.readiness",
                        "div.condition-numbers", "div.tiles", "div.tile"),
                home("galassia", "section.card.home-section", "a.today-slide"),
                home("galassia", "section.card.home-section", "div.card.nudge-card"));
        for (List<Cascade.El> other : others) {
            String value = shadow(other);
            assertThat(value == null ? "" : value).as("%s", other.get(other.size() - 1)).doesNotContain("--neon-under");
        }
        assertThat(shadow(home("bento", "section.card.home-section", "section.condition-card", "div.readiness",
                "div.readiness-left.bento-tile"))).as("in the new Bento too").isEqualTo("none");
    }

    /** The condition without a box (20/12): no background and no border, in both styles. */
    @Test
    @DisplayName("la condizione sta sulla pagina, senza fondo né bordo")
    void theConditionHasNoBox() throws IOException {
        Cascade css = Cascade.app();
        for (String style : List.of("galassia", "bento")) {
            List<Cascade.El> condition = home(style, "section.card.home-section", "section.condition-card", "div.readiness",
                    "div.readiness-left.bento-tile");
            assertThat(css.winner(condition, "background", Context.PHONE).value()).as(style).isEqualTo("none");
            assertThat(css.winner(condition, "border-color", Context.PHONE).value()).as(style).isEqualTo("transparent");
            assertThat(css.winner(condition, "display", Context.PHONE, "::before").value()).as(style).isEqualTo("none");
        }
    }

    @Test
    @DisplayName("«Myono dice» porta le tre stelline che brillano")
    void theCoachBoxHasItsStars() throws IOException {
        String box = Files.readString(Path.of("src/main/resources/templates/fragments/box-comment.html"));
        int at = box.indexOf("class=\"ai-feedback-box\"");
        assertThat(at).isPositive();
        String inside = box.substring(at, box.indexOf("<div class=\"ai-feedback-body\"", at));
        assertThat(inside).contains("ai-feedback-stars").contains("icon('ai')");
    }
}
