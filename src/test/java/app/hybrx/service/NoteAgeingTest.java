package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A note stops being a constraint and becomes a question, at a stated age.
 *
 * <p>Reported from the home screen: <i>"non ha più chiesto se sono guarito dalla lussazione. Non può
 * rimanere mesi bloccato su un infortunio ma deve valutare tempistiche e indagare autonomamente se
 * l'infortunio è guarito"</i>. The shoulder had stopped being something the coach asked about and
 * had become only something it planned around — for months.
 *
 * <p>The chat already knew what to do: rule 2c gives it 56 and 84 days. The dashboard cards, which
 * are where this athlete reads their coach every day without opening the chat, knew nothing about
 * it — their note block said a note has no end date and that only the athlete can know, which is
 * true and leads nowhere. Observing that you cannot know, and not asking, is exactly how a
 * limitation becomes permanent.
 */
class NoteAgeingTest {

    private static final Path CHAT = Path.of("src/main/java/app/hybrx/service/CoachPrompt.java");
    private static final Path BOXES =
            Path.of("src/main/java/app/hybrx/service/DashboardCommentService.java");

    @Test
    @DisplayName("a fresh note carries no marking at all")
    void nothingIsAskedAboutARecentNote() {
        assertThat(NoteAgeing.marker(0, 0)).isEmpty();
        assertThat(NoteAgeing.marker(55, 55))
                .as("one day short of the threshold is still a note nobody needs to re-open")
                .isEmpty();
        assertThat(NoteAgeing.needsChecking(55, 55)).isFalse();
    }

    @Test
    @DisplayName("past eight weeks it is worth asking, past twelve it comes first")
    void theTwoThresholds() {
        assertThat(NoteAgeing.marker(56, 56)).contains("WORTH ASKING WHETHER IT STILL HOLDS");
        assertThat(NoteAgeing.marker(83, 83)).contains("WORTH ASKING");
        assertThat(NoteAgeing.marker(84, 84))
                .contains("ASK WHETHER IT STILL HOLDS BEFORE LETTING IT LIMIT ANYTHING");
        assertThat(NoteAgeing.needsChecking(84, 84)).isTrue();
    }

    /**
     * Editing a note is checking it, and resets the clock.
     *
     * <p>Otherwise the coach asks about something the athlete rewrote last week, purely because the
     * first draft is old — which reads as not having been listened to, the very complaint this
     * whole change exists to answer.
     */
    @Test
    @DisplayName("a note touched recently is a note recently checked")
    void editingCountsAsChecking() {
        assertThat(NoteAgeing.marker(400, 3))
                .as("written a year ago, corrected three days ago")
                .isEmpty();
        assertThat(NoteAgeing.needsChecking(400, 3)).isFalse();
    }

    /**
     * The two surfaces have to age a note by the same calendar.
     *
     * <p>The numbers cannot be shared as a constant — the chat states them inside a prose rule the
     * model reads — so this is what keeps them in step. A coach that would ask about the shoulder in
     * the chat at eight weeks and on the home page at six is two coaches.
     */
    @Test
    @DisplayName("the chat and the cards use the same thresholds")
    void bothSurfacesAgree() throws IOException {
        String chat = read(CHAT);

        assertThat(chat)
                .as("rule 2c is where the chat states them")
                .contains("AGE TRIGGERS A QUESTION, NEVER AN ACTION")
                .contains("From " + NoteAgeing.WORTH_ASKING_DAYS + " days")
                .contains("by " + NoteAgeing.MUST_ASK_DAYS + " days you must ask");
    }

    @Test
    @DisplayName("the cards ask, instead of noting that they cannot know")
    void theCardsAskToo() throws IOException {
        String boxes = read(BOXES);

        // Il segno si calcola dove si scrive il blocco delle note, che da quando lo leggono tutti i
        // coach sta in AthleteNotes; la home lo chiama, e la domanda che ne segue resta sua.
        assertThat(read(java.nio.file.Path.of("src/main/java/app/hybrx/service/AthleteNotes.java")))
                .as("the marking is computed in Java: two dates to subtract is a subtraction the"
                        + " model gets wrong, and this one decides whether it asks at all")
                .contains("NoteAgeing.marker(days, sinceTouched)");
        assertThat(boxes)
                .contains("AthleteNotes.appendTo(")
                .as("and the instruction that follows it is an instruction to ask")
                .contains("SO ASK.")
                .as("without turning the question into a verdict")
                .contains("Asking is not deciding.")
                .as("with the rule stated among the rules, not only beside the data")
                .contains("A NOTE THAT HAS GONE UNCHECKED TOO LONG IS WORTH ASKING ABOUT")
                /*
                  E la regola condivisa DELEGA, non concede.

                  Finiva con "One question, at the end of your sentence" - una frase valida per tutte
                  le schede, mentre il blocco per-scheda diceva a quattro di esse di non chiedere. Il
                  modello ha seguito la regola, e la domanda sulla scapola e' comparsa sotto la
                  scheda dell'ultima sessione, che non ha una riga per rispondere. Era gia' stato
                  corretto una volta e la correzione stava solo in uno dei due posti.
                */
                .as("e la regola condivisa non concede da sola: decide la scheda")
                .contains("ASK IS NOT DECIDED HERE")
                .contains("THE SECTION YOU ARE WRITING SAYS WHETHER TO ASK")
                .contains("DO NOT ASK AND DO NOT END WITH A QUESTION");
    }

    /**
     * The other half of the same report, and a different failure.
     *
     * <p>A note written two days earlier said the temporary schedules had been deleted and that
     * schedules would run below 100% for a while. The card answered with <i>"you have completed only
     * 16 of 34 sets, follow the plan without changes"</i> — the exact thing the note had pre-empted.
     * The notes were in the prompt and binding; what was missing was anything telling the coach to
     * read them against the figure it was about to call a shortfall.
     */
    @Test
    @DisplayName("an explained figure is not a finding")
    void aNoteThatExplainsAFigureSettlesIt() throws IOException {
        String boxes = read(BOXES);

        assertThat(boxes)
                .contains("A NOTE THAT EXPLAINS A FIGURE HAS ALREADY SETTLED IT")
                .as("and the reminder sits beside the figures it applies to, not only in the rules"
                        + " thirty lines up: incomplete sets are the easiest number here to mistake"
                        + " for a problem")
                .contains("a completion figure the athlete has already explained is not a");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
