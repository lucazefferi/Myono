package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * How much of a conversation one page draws, and how the athlete reaches the rest.
 *
 * <p>The thread shows the fifty most recent messages, which is right for a page that opens at its
 * end — and until the "show earlier" button there was no way to reach the fifty-first from anywhere
 * in the interface. The history was in the database, in the export, and nowhere a person could look.
 *
 * <p>The arithmetic of that button is what this covers. It matters because the size it asks for
 * arrives in a query string: it is a number chosen by whoever typed the URL, and it decides how
 * many rows this application renders into one document.
 */
class ChatHistoryPagingTest {

    @Test
    @DisplayName("a visit draws the fifty most recent messages")
    void theFirstPageIsFifty() {
        assertThat(ChatHistoryService.firstPage()).isEqualTo(50);
    }

    @Test
    @DisplayName("each press adds another fifty")
    void eachPressAddsAPage() {
        assertThat(ChatHistoryService.nextPage(50)).isEqualTo(100);
        assertThat(ChatHistoryService.nextPage(100)).isEqualTo(150);
    }

    @Test
    @DisplayName("a count below the first page still asks for the first page plus one")
    void nothingShownStillAdvances() {
        // "shown" is what is on screen, and the button cannot ask for less than a page. Zero
        // arrives when the parameter is missing; a negative arrives when somebody edits the URL.
        assertThat(ChatHistoryService.nextPage(0)).isEqualTo(100);
        assertThat(ChatHistoryService.nextPage(-5)).isEqualTo(100);
    }

    @Test
    @DisplayName("no number in a URL can ask for more than five hundred")
    void theCeilingHolds() {
        // Without this, "?shown=100000000" is a request to lay out a hundred million bubbles in one
        // document - a page that never finishes rendering, produced by a query string.
        assertThat(ChatHistoryService.nextPage(Integer.MAX_VALUE))
                .isEqualTo(ChatHistoryService.MAX_DISPLAY);
        assertThat(ChatHistoryService.nextPage(100_000_000)).isEqualTo(500);
    }

    @Test
    @DisplayName("the ceiling is above the first page, or the button could never do anything")
    void theCeilingLeavesRoom() {
        assertThat(ChatHistoryService.MAX_DISPLAY).isGreaterThan(ChatHistoryService.firstPage());
    }
}
