package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The two places an athlete can send Hybrx a picture, and the four things that keep them honest.
 *
 * <p>All four are invisible from a screenshot, which is why they are asserted here rather than left
 * to a visual check.
 */
class PhotoUploadControlsTest {

    private static final Path CHAT = Path.of("src/main/resources/templates/chat/index.html");
    /** Dal taglio 7 la foto delle note sta nel foglio «Aggiungi una nota», sulla pagina. */
    private static final Path NOTES =
            Path.of("src/main/resources/templates/ai/memory.html");

    /**
     * A form that uploads has to say so twice.
     *
     * <p>HTMX does not read {@code enctype} off the form — it needs {@code hx-encoding} — and a
     * browser with scripting off does not read {@code hx-encoding}. Either one on its own is a
     * photograph that silently never arrives in one of the two paths, and the athlete gets an answer
     * about a picture the coach never saw.
     */
    @Test
    @DisplayName("both upload forms declare the encoding for HTMX and for a plain submit")
    void bothEncodingsAreDeclared() throws IOException {
        assertThat(read(CHAT))
                .as("the chat must carry both encodings")
                .contains("enctype=\"multipart/form-data\"")
                .contains("hx-encoding=\"multipart/form-data\"");
        // The notes' photograph posts without htmx since 26/09 (taglio 7: the sheet, PRG), from a button
        // of the note's own form: the encoding is the button's (formenctype), and there is no htmx path.
        assertThat(read(NOTES))
                .contains("formenctype=\"multipart/form-data\"")
                .doesNotContain("hx-encoding=\"");
    }

    /**
     * {@code accept="image/*"} is what makes a phone offer the camera and the library together, which
     * is the whole request: take a photo or send a screenshot. A bare file input opens a file browser.
     */
    @Test
    @DisplayName("both inputs accept images only, and offer the camera")
    void bothInputsAcceptImages() throws IOException {
        assertThat(read(CHAT)).contains("type=\"file\" name=\"photo\" accept=\"image/*\"");
        assertThat(read(NOTES)).contains("name=\"photo\" accept=\"image/*\"");
    }

    /**
     * The chat's text field cannot be {@code required} any more: a photograph with nothing typed is a
     * whole turn. The pair is still validated server-side, so nothing at all is still refused.
     */
    @Test
    @DisplayName("a photo with no words can be sent")
    void thePhotoCanTravelAlone() throws IOException {
        String chat = read(CHAT);
        int at = chat.indexOf("name=\"message\" id=\"chat-input\"");
        assertThat(at).as("il campo del messaggio c'e'").isNotNegative();
        // Solo il tag del campo, non tutta la pagina: un "required" altrove non dice niente di lui,
        // e un'assenza cercata su un testo troppo largo o troppo stretto e' verde per sempre - era
        // cosi' dopo che il limite era passato da maxlength="2000" a TextLimits.
        String tag = chat.substring(chat.lastIndexOf("<textarea", at), chat.indexOf('>', at) + 1);
        assertThat(tag).containsPattern("\\bth:maxlength=")
                .doesNotContainPattern("\\brequired\\b");
    }

    /**
     * What the coach read out of an image is text produced by a model reading something a stranger
     * printed. It is rendered escaped, and the proposal is offered rather than stored: the note lands
     * in the box the athlete was already going to press the button under.
     */
    @Test
    @DisplayName("the reading is escaped, and the note is proposed rather than saved")
    void theReadingIsEscapedAndTheNoteIsProposed() throws IOException {
        String notes = read(NOTES);

        assertThat(notes).contains("th:text=\"${photoReading.reading()}\"");
        assertThat(notes)
                .as("model output about a photograph must never be rendered as markup")
                .doesNotContain("th:utext=\"${photoReading");
        // The proposal fills the existing note field: one form, one button, nothing stored until the
        // athlete presses it.
        assertThat(notes).contains("${photoReading != null} ? ${photoReading.note()} : null");
        // The photograph is a button of the note's own form since 26/09 (taglio 7, critica della pagina
        // E11): the box is the caption, and in a form of its own it travelled only with htmx's
        // hx-include - without the script the words were lost. NoRedirectForAPhotoRefusedToHtmxTest
        // renders the page and checks it.
        assertThat(notes).contains("th:formaction=\"@{/memory/photo}\"").doesNotContain("hx-include=\"");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
