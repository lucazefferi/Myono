package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutSessionView;

/**
 * Una data o una durata respinte si vedono, nella piega aperta e con il valore scritto (26/09, P9).
 *
 * <p>Riprodotto nel browser prima della correzione: una data domani, o 0 minuti (il campo ha
 * {@code min="0"}, il server vuole da 1 a 600). Con lo script la frase c'era, ma la piega rinasceva
 * chiusa e il campo tornava al valore del database - la frase parlava di un campo che non si vedeva.
 * Senza script il redirect buttava la chiave: nessuna frase.
 */
class ARefusedDateOrDurationIsSeenTest {

    private final TrackerPages pages = new TrackerPages();
    private final WorkoutSessionView open = TrackerPages.inCorso();
    private static final LocalDateTime TOMORROW = LocalDateTime.of(2026, 9, 27, 18, 30);

    private static String fold(String html) {
        int at = html.indexOf("<details class=\"session-when\"");
        return html.substring(at, html.indexOf('>', at) + 1);
    }

    @Test
    @DisplayName("con lo script: la frase, la piega aperta, la data com'era scritta")
    void theDateWithTheScript() {
        pages.with(open);
        when(pages.sessions.moveTo(any(), any(), any())).thenReturn(false);

        String html = pages.moveTo(open.id(), TOMORROW, true).html();

        assertThat(html).contains("Data non utilizzabile");
        assertThat(fold(html)).contains("open");
        assertThat(html).containsPattern("id=\"session-when\"[^>]*value=\"2026-09-27T18:30\"");
    }

    @Test
    @DisplayName("con lo script: 0 minuti, la frase, la piega aperta, lo 0")
    void theDurationWithTheScript() {
        pages.with(open);
        when(pages.sessions.stateDuration(any(), any(), any())).thenReturn(false);

        String html = pages.duration(open.id(), 0, true).html();

        assertThat(html).contains("La durata va da 1 a 600 minuti");
        assertThat(fold(html)).contains("open");
        assertThat(html).containsPattern("name=\"minutes\"[^>]*value=\"0\"");
    }

    @Test
    @DisplayName("senza script: la stessa pagina, dal flash")
    void withoutAScriptTheFlashCarriesIt() {
        pages.with(open);
        when(pages.sessions.moveTo(any(), any(), any())).thenReturn(false);
        when(pages.sessions.stateDuration(any(), any(), any())).thenReturn(false);

        TrackerPages.Answer date = pages.moveTo(open.id(), TOMORROW, false);
        assertThat(date.view()).isEqualTo("redirect:/sessions/" + open.id());
        assertThat(date.flash()).containsEntry("gymError", "session.when.refused")
                .containsEntry("whenOpen", true).containsEntry("typedWhen", "2026-09-27T18:30");
        String page = date.pageAfterRedirect(open);
        assertThat(page).contains("Data non utilizzabile");
        assertThat(fold(page)).contains("open");
        assertThat(page).containsPattern("id=\"session-when\"[^>]*value=\"2026-09-27T18:30\"");

        TrackerPages.Answer minutes = pages.duration(open.id(), 900, false);
        assertThat(minutes.flash()).containsEntry("gymError", "session.duration.refused")
                .containsEntry("typedMinutes", 900);
        assertThat(minutes.pageAfterRedirect(open)).containsPattern("name=\"minutes\"[^>]*value=\"900\"");
    }

    /**
     * Una data svuotata e respinta, senza script: la piega torna aperta anche se non c'e' un valore da
     * rimettere (verifica delle prove, V21: una piega aperta solo «se c'e' un valore» era verde).
     */
    @Test
    @DisplayName("senza script, una data svuotata e respinta: la frase e la piega aperta, senza valore")
    void anEmptyDateWithoutAScript() {
        pages.with(open);
        when(pages.sessions.moveTo(any(), any(), any())).thenReturn(false);

        TrackerPages.Answer date = pages.moveTo(open.id(), null, false);

        assertThat(date.flash()).containsEntry("gymError", "session.when.refused")
                .containsEntry("whenOpen", true).doesNotContainKey("typedWhen");
        assertThat(fold(date.pageAfterRedirect(open))).contains("open");
    }

    /**
     * La durata su una seduta chiusa sotto la pagina non e' rifiutata per quello che si e' scritto:
     * la piega diceva «da 1 a 600 minuti» sopra un 60 giusto (verifica delle prove, 26/09). Dice «già
     * chiuso», come le serie ({@code ExerciseSave.NOT_OPEN}), con e senza script.
     */
    @Test
    @DisplayName("la durata su una seduta chiusa: «già chiuso», non «da 1 a 600 minuti»")
    void theDurationOnAClosedWorkoutSaysItIsClosed() {
        WorkoutSessionView closed = TrackerPages.chiusa(open);
        pages.with(closed);
        when(pages.sessions.stateDuration(any(), any(), any())).thenReturn(false);

        TrackerPages.Answer withScript = pages.duration(closed.id(), 60, true);
        assertThat(withScript.model()).containsEntry("gymError", WorkoutSessionController.ALREADY_CLOSED)
                .doesNotContainKeys("whenOpen", "typedMinutes");
        assertThat(withScript.html()).contains("Questo allenamento è già chiuso")
                .doesNotContain("600 minuti");

        TrackerPages.Answer without = pages.duration(closed.id(), 60, false);
        assertThat(without.flash()).containsEntry("gymError", WorkoutSessionController.ALREADY_CLOSED)
                .doesNotContainKeys("whenOpen", "typedMinutes");
    }

    @Test
    @DisplayName("accettate: la piega chiusa, e niente di scritto portato con sé")
    void acceptedClosesTheFold() {
        pages.with(open);
        when(pages.sessions.moveTo(any(), any(), any())).thenReturn(true);
        when(pages.sessions.stateDuration(any(), any(), any())).thenReturn(true);

        TrackerPages.Answer date = pages.moveTo(open.id(), LocalDateTime.of(2026, 9, 25, 18, 30), true);
        assertThat(date.model()).doesNotContainKeys("whenOpen", "typedWhen");
        assertThat(fold(date.html())).doesNotContain("open");
        assertThat(pages.moveTo(open.id(), LocalDateTime.of(2026, 9, 25, 18, 30), false).flash()).isEmpty();
        assertThat(pages.duration(open.id(), 60, true).model()).doesNotContainKeys("whenOpen", "typedMinutes");
        assertThat(pages.duration(open.id(), 60, false).flash()).isEmpty();
    }
}
