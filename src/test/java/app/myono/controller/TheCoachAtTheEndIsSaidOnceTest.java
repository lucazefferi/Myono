package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.GymCoachReply;
import app.myono.dto.WorkoutSessionView;

/**
 * «Termina» senza il modello: una frase sola, dove il riepilogo del coach sarebbe (verifica browser,
 * 26/09, D6).
 *
 * <p>Dal 21/10 il riepilogo non lo chiede «Termina», che risponde subito (Luca, con «Un attimo…» sotto il bottone): lo
 * chiede il riquadro, quando la pagina è sullo schermo. Senza script lo chiede ancora «Termina».
 *
 * <p>Riprodotto nel browser, in locale dove il modello non c'e': in cima al riepilogo un avviso rosso
 * «Myono non è disponibile al momento.», e piu' giu' «Nessun commento disponibile per questo
 * allenamento.» - due frasi per la stessa assenza, la prima con il tono di un errore subito dopo aver
 * finito. Adesso il perche' sta nel riquadro del coach, al posto dell'altra, con e senza script.
 */
class TheCoachAtTheEndIsSaidOnceTest {

    private static final String UNAVAILABLE = "Myono non è disponibile al momento.";
    private static final String NO_COMMENT = "Nessun commento disponibile per questo allenamento.";

    private final TrackerPages pages = new TrackerPages();
    private final WorkoutSessionView closed = TrackerPages.chiusa(TrackerPages.inCorso());

    private int count(String html, String sentence) {
        return html.split(java.util.regex.Pattern.quote(sentence), -1).length - 1;
    }

    @Test
    @DisplayName("con lo script: «Termina» risponde subito, e il riquadro chiede il riepilogo da sé")
    void withTheScriptTheFinishDoesNotWait() {
        pages.with(closed);
        when(pages.sessions.finish(any(), any())).thenReturn(true);

        String html = pages.finish(closed.id(), true).html();

        org.mockito.Mockito.verify(pages.sessions, org.mockito.Mockito.never()).summarise(any(), any());
        // Dal 10/12 la richiesta la porta il riquadro intorno (ai-summary-box), dal 16/12 nella carta di «Quanto hai spinto?».
        String box = app.myono.view.TemplatePages.element(html, "class=\"box-comment ai-summary-box");
        assertThat(box).contains("hx-post=\"/sessions/" + closed.id() + "/summary\"")
                .contains("hx-trigger=\"load\"").contains("Myono sta scrivendo il riepilogo");
        assertThat(count(html, NO_COMMENT)).as("non ancora: lo sta scrivendo").isZero();
    }

    @Test
    @DisplayName("con lo script: il perche' una volta, nel riquadro del coach, e nessun avviso in cima")
    void withTheScript() {
        pages.with(closed);
        when(pages.sessions.summarise(any(), any()))
                .thenReturn(Optional.of(GymCoachReply.unavailable("gym.error.unavailable")));

        String html = pages.summary(closed.id()).html();

        assertThat(count(html, UNAVAILABLE)).as("una volta").isEqualTo(1);
        assertThat(count(html, NO_COMMENT)).as("non anche l'altra").isZero();
        assertThat(html).containsPattern("class=\"ai-feedback ai-summary\"[\\s\\S]*" + UNAVAILABLE)
                .doesNotContain("hx-trigger");
    }

    @Test
    @DisplayName("senza script: il riepilogo si chiede a «Termina», e il perche' arriva dal flash")
    void withoutAScript() {
        pages.with(closed);
        when(pages.sessions.finish(any(), any())).thenReturn(true);
        when(pages.sessions.summarise(any(), any()))
                .thenReturn(Optional.of(GymCoachReply.unavailable("gym.error.unavailable")));

        TrackerPages.Answer answer = pages.finish(closed.id(), false);
        String page = answer.pageAfterRedirect(closed);

        assertThat(count(page, UNAVAILABLE)).isEqualTo(1);
        assertThat(count(page, NO_COMMENT)).isZero();
    }

    @Test
    @DisplayName("riaperta dopo, senza il perche': «Nessun commento disponibile», una volta")
    void laterItSaysThereIsNone() {
        pages.with(closed);

        String page = pages.open(closed.id()).page();

        assertThat(count(page, NO_COMMENT)).isEqualTo(1);
        assertThat(count(page, UNAVAILABLE)).isZero();
    }
}
