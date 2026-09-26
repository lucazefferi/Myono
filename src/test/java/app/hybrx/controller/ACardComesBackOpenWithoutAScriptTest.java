package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.WorkoutSessionView;

/**
 * Senza script, la carta su cui si e' appena agito torna aperta (verifica browser, 26/09, D2).
 *
 * <p>Riprodotto nel browser senza JavaScript: aperta a mano la carta 2 (Panca), la spunta della serie
 * 1 portava a {@code #session-exercise-<id>} ma la carta arrivava CHIUSA, con il bordo alto sotto la
 * testata fissa: a schermo il fondo della carta 2 e poi la 3. Per la serie dopo si risaliva e si
 * riapriva, ogni volta; uguale con «Salva l'esercizio» e con «Aggiungi un esercizio», dove la carta nuova
 * arrivava chiusa con «AGGIUNTO» come unica cosa in vista. Il costruttore delle schede mette
 * {@code openExerciseId} nel flash; il tracker no. E la nota della seduta, senza script, tornava in
 * cima alla pagina senza «Nota salvata» (D6).
 */
class ACardComesBackOpenWithoutAScriptTest {

    private final TrackerPages pages = new TrackerPages();
    private final WorkoutSessionView open = TrackerPages.inCorso();
    private final UUID second = open.exercises().get(1).id();
    private final UUID secondSet = open.exercises().get(1).sets().get(0).id();

    /** Il tag d'apertura della carta di questo esercizio, nella pagina resa. */
    private static String cardTag(String page, UUID exercise) {
        Matcher tag = Pattern.compile("<details\\b[^>]*id=\"session-exercise-" + exercise + "\"[^>]*>")
                .matcher(page);
        assertThat(tag.find()).as("la carta c'e'").isTrue();
        return tag.group();
    }

    @Test
    @DisplayName("una spunta e un salva sulla seconda carta: il redirect la riporta aperta, con l'ancora")
    void theSecondCardComesBackOpen() {
        pages.with(open);

        for (UUID toggle : new UUID[] {secondSet, null}) {
            TrackerPages.Answer answer = pages.save(open.id(), second, toggle, Map.of(), false);

            assertThat(answer.view()).isEqualTo("redirect:/sessions/" + open.id() + "#session-exercise-" + second);
            assertThat(answer.flash()).containsEntry("openExerciseId", second);
            String page = answer.pageAfterRedirect(open);
            assertThat(cardTag(page, second)).as("aperta").containsPattern("\\bopen\\b");
            assertThat(cardTag(page, open.exercises().get(2).id())).as("la terza no")
                    .doesNotContainPattern("\\bopen\\b");
        }
    }

    @Test
    @DisplayName("la nota e il coach di una carta, e le gambe pesanti: la carta aperta anche li'")
    void everyCardActionKeepsItOpen() {
        pages.with(open);
        when(pages.sessions.requestExerciseFeedback(any(), any(), any())).thenReturn(Optional.empty());

        assertThat(pages.note(open.id(), second, false).flash()).containsEntry("openExerciseId", second);
        assertThat(pages.feedback(open.id(), second, false).flash()).containsEntry("openExerciseId", second);
        assertThat(pages.confirmRaise(open.id(), second, false).flash()).containsEntry("openExerciseId", second);
        TrackerPages.Answer legs = pages.legs(open.id(), second, "LEAVE_OUT", false);
        assertThat(legs.view()).endsWith("#session-exercise-" + second);
        assertThat(legs.flash()).containsEntry("openExerciseId", second);
    }

    @Test
    @DisplayName("«Aggiungi un esercizio» senza script: la carta nuova aperta, con l'ancora")
    void theAddedCardComesBackOpen() {
        pages.with(open);
        UUID added = UUID.randomUUID();
        when(pages.sessions.addExercise(any(), any())).thenReturn(Optional.of(added));

        TrackerPages.Answer answer = pages.add(open.id(), false);

        assertThat(answer.view()).isEqualTo("redirect:/sessions/" + open.id() + "#session-exercise-" + added);
        assertThat(answer.flash()).containsEntry("openExerciseId", added);
    }

    @Test
    @DisplayName("la nota della seduta senza script: torna alla nota, con «Nota salvata»")
    void theSessionNoteSaysSaved() {
        pages.with(open);

        TrackerPages.Answer answer = pages.sessionNote(open.id(), false);

        assertThat(answer.view()).isEqualTo("redirect:/sessions/" + open.id() + "#session-note");
        assertThat(answer.flash()).containsEntry("sessionNoteSaved", true);
        String page = answer.pageAfterRedirect(open);
        Matcher form = Pattern.compile("<form\\b[^>]*id=\"session-note\"[^>]*>(.*?)</form>", Pattern.DOTALL)
                .matcher(page);
        assertThat(form.find()).as("il modulo della nota, con l'id dell'ancora").isTrue();
        assertThat(form.group(1)).containsPattern("class=\"saved-flash\"[^>]*>Nota salvata<");
        assertThat(pages.open(open.id()).page()).as("e senza il flash, niente «Nota salvata» fisso")
                .doesNotContainPattern("class=\"saved-flash\"[^>]*>Nota salvata<");
    }
}
