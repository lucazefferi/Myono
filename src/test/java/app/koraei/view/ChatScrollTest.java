package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The chat is scrolled by the page, and it opens at its end.
 *
 * <p>Two requirements that have pulled against each other twice, which is why they are asserted
 * together rather than in whichever test happened to be written last.
 *
 * <p>The thread began as an ordinary block: the page scrolled, and opening the chat landed on the
 * first message ever sent, with the input somewhere below the fold. That was fixed by giving the
 * thread a height and an overflow of its own, which solved the arrival and introduced a scroller
 * inside a page — reported after use, because on a phone a flick that starts on a bubble then does
 * something different from a flick that starts two centimetres lower.
 *
 * <p>So the height is gone again and the page scrolls, and the arrival is solved where it should
 * have been in the first place: in the script, which puts the page at the end on load and after
 * every reply. Both halves are asserted here so that restoring either one alone fails.
 */
class ChatScrollTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path PAGE = Path.of("src/main/resources/templates/chat/index.html");

    /**
     * The thread has no scroller of its own, on any page.
     *
     * <p>Asserted as the absence of a height rather than the presence of {@code height: auto},
     * because the way this comes back is somebody adding a height, not somebody writing an
     * override. Comments are stripped first: the prose above the rule names the declarations it
     * replaced, and a test a comment can fail is a test about its own documentation.
     */
    @Test
    @DisplayName("the thread is a plain column, so the page is what scrolls")
    void thePageScrolls() throws IOException {
        String css = withoutComments(read(CSS));

        assertThat(css)
                .as("a height on the thread makes it a scroll container inside the page again")
                .doesNotContainPattern("\\.thread \\{[^}]*height:")
                .doesNotContainPattern("\\.thread \\{[^}]*overflow-y: auto");
    }

    /**
     * And the reason the height was ever added is still handled.
     *
     * <p>Without this the change would simply reintroduce the original bug: a conversation months
     * long opening at its oldest message. The script scrolls the window instead of the thread, and
     * the three moments it has to do it at are all asserted — on load, after a reply, and not after
     * the button that fetches older messages, which wants the opposite.
     */
    @Test
    @DisplayName("the page is put at the end on arrival and after every reply, but not when reading back")
    void itStartsAtTheEnd() throws IOException {
        String js = read(JS);

        assertThat(js)
                .as("the window, not the thread: the thread no longer has a scroll position")
                .contains("document.scrollingElement || document.documentElement");
        assertThat(js).contains("el.scrollTo({ top: el.scrollHeight");
        assertThat(js).contains("DOMContentLoaded");
        assertThat(js)
                .as("the swap replaces the thread, and the page must follow the new last message")
                .contains("event.target.id !== 'thread'");
        assertThat(js)
                .as("a reply goes to the bottom; older messages must not")
                .contains("loadingEarlier");
    }

    /**
     * The jump button, fixed to the screen.
     *
     * <p>It used to be absolutely positioned inside a wrapper around the thread, which worked while
     * the thread had a bottom edge on screen. It has none now — it is as tall as the conversation —
     * so an absolute button would sit at the end of the messages, which is several screens below
     * the athlete who needs it.
     */
    @Test
    @DisplayName("the jump button is fixed to the viewport and ships hidden")
    void theJumpButtonIsFixed() throws IOException {
        String page = read(PAGE);

        // Hidden in the markup and unhidden only by the scroll listener: with scripting off it
        // never appears, which is right, because with scripting off it could not do anything.
        assertThat(page).containsPattern("class=\"chat-jump\"[^>]*hidden");
        assertThat(page).contains("type=\"button\"");
        assertThat(withoutComments(read(CSS)))
                .containsPattern("\\.chat-jump \\{[^}]*position: fixed")
                .as("clear of the floating bottom bar, or it lands on top of it")
                .containsPattern("\\.chat-jump \\{[^}]*var\\(--bar-h\\)");
        assertThat(read(JS))
                .as("shown only once the newest message is off screen")
                .contains("AT_BOTTOM_PX");
    }

    /**
     * A margin either side, on the size of screen that provoked the complaint.
     *
     * <p>The card used to be pulled out past the shell's gutter to within four pixels of the screen
     * edge. That was won back from a real measurement — 228px of text on a 390px phone is
     * unreadable — but it went too far, and the text looked like it was falling off the display.
     * Twelve pixels keeps a visible margin and still leaves about 320px of line.
     */
    @Test
    @DisplayName("the chat card sits inside a margin rather than out past it")
    void thereIsAMarginOnAPhone() throws IOException {
        String css = withoutComments(read(CSS));

        assertThat(css)
                .as("the pull-out is what made the text touch the edge of the screen")
                .doesNotContainPattern("\\.chat-shell > \\.chat-page \\{[^}]*margin-left: -");
        assertThat(css).containsPattern("\\.chat-shell \\{[^}]*padding-left: 12px");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** The stylesheet without its /* … *\/ blocks. */
    private static String withoutComments(String css) {
        return css.replaceAll("(?s)/\\*.*?\\*/", "");
    }
}
