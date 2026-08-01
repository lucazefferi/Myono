package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The chat opens at its end, not at its beginning.
 *
 * <p>It used to open at the first message ever sent. The thread had {@code max-height: none} on this
 * page, which stops it being a scroll container at all and makes the page itself the scroller — so
 * "Apri la chat" landed at the top of a conversation months long, with the input somewhere below
 * the fold, and every visit began by scrolling past the whole history to reach the reply.
 *
 * <p>Three things hold the fix together and each is easy to undo by accident, which is why they are
 * asserted here rather than left to a screenshot: the thread must have a height, something must put
 * it at the bottom on load, and something must put it back after the swap that carries a new reply
 * — the swap replaces the element, and a fresh element starts at the top.
 */
class ChatScrollTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path PAGE = Path.of("src/main/resources/templates/chat/index.html");

    @Test
    @DisplayName("the thread is a scroll container on the chat page, not a block that grows")
    void theThreadScrolls() throws IOException {
        // Comments stripped first. The paragraph above this rule explains what it replaced, in
        // prose that names the very declaration being asserted absent - and a test that a comment
        // can fail is a test about its own documentation.
        String css = withoutComments(read(CSS));

        assertThat(css).containsPattern("\\.thread \\{\\s*height: min\\(");
        assertThat(css)
                .as("a max-height that something else has to undo is a height in two places")
                .doesNotContain("max-height: none");
    }

    @Test
    @DisplayName("it is put at the bottom on arrival and after every reply")
    void itStartsAtTheBottom() throws IOException {
        String js = read(JS);

        assertThat(js).contains("el.scrollTo({ top: el.scrollHeight");
        assertThat(js).contains("DOMContentLoaded");
        assertThat(js)
                .as("the swap replaces the thread, so the new element starts at the top")
                .contains("event.target.id !== 'thread'");
        assertThat(js)
                .as("a reply goes to the bottom; older messages must not")
                .contains("loadingEarlier");
    }

    @Test
    @DisplayName("the jump button ships hidden and is a plain button")
    void theJumpButtonShipsHidden() throws IOException {
        String page = read(PAGE);

        // Hidden in the markup and unhidden only by the scroll listener: with scripting off it
        // never appears, which is right, because with scripting off it could not do anything.
        assertThat(page).containsPattern("class=\"chat-jump\"[^>]*hidden");
        assertThat(page).contains("type=\"button\"");
        assertThat(page)
                .as("it needs a positioned wrapper to sit over the corner of the thread")
                .contains("class=\"thread-wrap\"");
        assertThat(read(JS))
                .as("shown only once the newest message is off screen")
                .contains("AT_BOTTOM_PX");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** The stylesheet without its /* … *\/ blocks. */
    private static String withoutComments(String css) {
        return css.replaceAll("(?s)/\\*.*?\\*/", "");
    }
}
