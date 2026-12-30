package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.InstantEnergy;
import app.myono.dto.InstantEnergy.State;

/** «Energia istantanea» on the page (30/12, Davide): the name and the state, the dial, what it means: one row. */
class TheInstantEnergyCardTest {

    private static String card(State state, Integer angle, boolean oob) {
        Map<String, Object> model = new HashMap<>();
        model.put("face", new InstantEnergy(state, angle));
        return TemplatePages.view("fragments/instant-energy :: card(energy=${face}, oob=" + oob + ")", model);
    }

    @Test
    @DisplayName("each state has its word, its colour and what to do")
    void theFourFaces() {
        assertThat(card(State.READY, 60, false)).contains("energy-now is-ready").contains(">Carico<")
                .contains("Livello ottimale: hai energia da spendere.").contains("*in base ai pasti registrati")
                .contains("href=\"/dashboard?tab=alimentazione\"").doesNotContain("hx-swap-oob").doesNotContain("??");
        assertThat(card(State.LOW, -30, false)).contains("energy-now is-low").contains(">Medio<")
                .contains("Livello medio: mangia per ricaricarti.");
        assertThat(card(State.EMPTY, -90, false)).contains("energy-now is-empty").contains(">Scarico<")
                .contains("Livello basso: fai un pasto per ricaricarti.");
    }

    @Test
    @DisplayName("with meals missing there is no needle, and the tap opens the box of the meal")
    void theQuestionHasNoNeedle() {
        String unknown = card(State.UNKNOWN, null, false);
        assertThat(unknown).contains("energy-now is-unknown").contains("Hai mangiato?").doesNotContain("energy-needle")
                .doesNotContain("energy-trail").contains("pasto=");
        assertThat(card(State.READY, 60, false)).contains("energy-needle").contains("energy-trail");
    }

    @Test
    @DisplayName("the «?» explains the colours, green first, and that only logged meals count")
    void theExplanation() {
        String body = TemplatePages.element(card(State.READY, 60, false), "data-explain-list");
        assertThat(body.indexOf("Verde")).isPositive().isLessThan(body.indexOf("Giallo"));
        assertThat(body.indexOf("Giallo")).isLessThan(body.indexOf("Rosso"));
        assertThat(body).contains("Conta solo i pasti che registri");
    }

    /** Davide, 30/12, with a workout just closed: «lui mi dice ancora mangia qualcosa prima di allenarti». The card does not know of it. */
    @Test
    @DisplayName("it says the level of energy, never whether to train")
    void itNeverSpeaksOfTraining() {
        for (State state : State.values()) {
            assertThat(card(state, state == State.UNKNOWN ? null : 0, false)).doesNotContainIgnoringCase("allena");
        }
    }

    /** The marks the climb is worked out on (app.js, paintDials; mobile/tests/dial.test.mjs). */
    @Test
    @DisplayName("the dial carries its value and the angle of each tick, and grey has none")
    void theDialCanClimb() {
        String page = card(State.READY, 60, false);
        assertThat(page).contains("data-dial=\"60\"").contains("data-at=\"-120\"").contains("data-at=\"0\"");
        assertThat(card(State.LOW, 0, false)).contains("data-dial=\"0\"");
        assertThat(card(State.UNKNOWN, null, false)).doesNotContain("data-dial");
    }

    @Test
    @DisplayName("a meal logged from the Home sends the card back with it, out of band")
    void itFollowsTheMeal() {
        assertThat(card(State.READY, 60, true)).contains("id=\"energia\"").contains("hx-swap-oob=\"true\"");
    }

    @Test
    @DisplayName("only the guide wraps, and every state has the same measures")
    void oneScale() throws IOException {
        Cascade css = Cascade.app();
        for (String style : List.of("galassia", "bento")) {
            for (String word : List.of("span.energy-name", "strong.energy-state", "span.energy-basis")) {
                assertThat(css.winner(in(style, "div.energy-side", word), "white-space", Cascade.Context.PHONE).value())
                        .as(style + " " + word).isEqualTo("nowrap");
            }
            assertThat(css.winner(in(style, "details.explain.energy-explain"), "position", Cascade.Context.PHONE).value())
                    .as("the «?» stands in the corner and adds no air over the row").isEqualTo("absolute");
            assertThat(Cascade.px(css.winner(in(style, "details.explain.energy-explain", "summary"), "height",
                    Cascade.Context.PHONE))).as("a finger").isEqualTo(44);
            assertThat(css.winner(in(style, "p.energy-what"), "min-height", Cascade.Context.PHONE).value())
                    .as("three lines of 18 in every state").isEqualTo("54px");
        }
    }

    @Test
    @DisplayName("in Vetro it wears the glass of the condition card, in Bento no box")
    void theGlassOfTheCondition() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> hero = Cascade.chain("html[data-style=galassia]", "body", "main.app-shell", "section.card.home-section",
                "section.condition-card", "div.vetro-hero");
        for (String property : List.of("background", "border-radius")) {
            assertThat(css.winner(in("galassia"), property, Cascade.Context.PHONE).value()).as(property)
                    .isEqualTo(css.winner(hero, property, Cascade.Context.PHONE).value());
        }
        assertThat(css.winner(in("bento"), "background", Cascade.Context.PHONE)).isNull();
    }

    private static List<Cascade.El> in(String style, String... rest) {
        List<String> all = new java.util.ArrayList<>(List.of("html[data-style=" + style + "]", "body", "main.app-shell",
                "section.card.home-section", "section.condition-card", "section.energy-now.is-low"));
        all.addAll(List.of(rest));
        return Cascade.chain(all.toArray(String[]::new));
    }
}
