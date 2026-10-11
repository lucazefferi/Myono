package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DashboardSummary;

/**
 * Luca, 11/10, con il mock accanto alla home: <i>«i box del commento del coach falli color accento»</i>, e sull'avviso del
 * carico <i>«metti un comando "ho capito" che lo chiude»</i> - <i>«avviso rosso lascialo come prima»</i>.
 */
class TheCoachSpeaksInTheAccentTest {

    private static final List<Cascade.El> BOX = Cascade.chain("html", "body", "main.app-shell", "div.box-comment",
            "div.ai-feedback", "div.ai-feedback-box");

    private static String value(Cascade css, List<Cascade.El> el, String property) {
        Cascade.Winner winner = css.winner(el, property, Cascade.Context.PHONE);
        return winner == null ? null : winner.value();
    }

    private static List<Cascade.El> with(List<Cascade.El> chain, String... more) {
        List<Cascade.El> out = new java.util.ArrayList<>(chain);
        out.addAll(Cascade.chain(more));
        return out;
    }

    @Test
    @DisplayName("il riquadro del coach e' pieno nell'accento, e testo, «Leggi tutto» e ora hanno l'inchiostro sopra l'accento")
    void theBoxIsTheAccent() throws IOException {
        Cascade css = Cascade.app();
        assertThat(value(css, BOX, "background")).isEqualTo("var(--accent)");
        assertThat(value(css, BOX, "color")).isEqualTo("var(--on-accent)");
        assertThat(value(css, with(BOX, "div.ai-feedback-foot", "details.advice-more", "summary"), "color"))
                .isEqualTo("var(--on-accent)");
        assertThat(value(css, with(BOX, "div.ai-feedback-foot", "span.box-advice-when.muted"), "color"))
                .contains("var(--on-accent)");
    }

    @Test
    @DisplayName("aperto, la riga della domanda prende lo stesso fondo, e la freccia l'inchiostro")
    void theOpenAskIsTheSameBox() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> ask = Cascade.chain("html", "body", "main.app-shell", "div.box-comment.is-advice-open",
                "form.box-chat-ask");
        assertThat(value(css, ask, "background")).isEqualTo("var(--accent)");
        assertThat(value(css, with(ask, "button.box-chat-ask-send"), "color")).isEqualTo("var(--on-accent)");
        assertThat(value(css, with(ask, "input.box-chat-ask-input"), "color"))
                .as("la scritta della casella, sull'accento").isEqualTo("var(--on-accent)");
    }

    @Test
    @DisplayName("l'avviso del carico resta rosso, con «Ho capito» nascosto per lo script e la chiave della settimana")
    void theWarningHasGotIt() throws IOException {
        DashboardSummary summary = mock(DashboardSummary.class);
        when(summary.isLoadSpiking()).thenReturn(true);
        when(summary.isAgainstPlan()).thenReturn(true);
        Map<String, Object> model = new HashMap<>();
        model.put("summary", summary);
        model.put("today", LocalDate.of(2026, 10, 11));
        String hero = TemplatePages.view("fragments/readiness-hero :: loadSpike", model);

        assertThat(hero).contains("alert alert-error load-spike").contains("data-dismiss-key=\"carico-2026-10-05\"")
                .contains("Hai già superato le sedute che ti eri dato per questa settimana")
                .contains("data-dismiss hidden").contains(">Ho capito<");
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).contains("'hybrxDismiss:' + avviso.getAttribute('data-dismiss-key')")
                .contains("if (bottone) bottone.hidden = false;");
    }
}
