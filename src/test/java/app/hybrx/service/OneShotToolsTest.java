package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A call with no conversation behind it must not be given the tool catalogue.
 *
 * <p>This is a bug that already shipped, and it is worth naming precisely because nothing about it
 * looks wrong at the call site. {@code CoachClient.get()} returns the model with every tool
 * attached; the tools read the athlete's id from the tool context; and the tool context is
 * something only the chat sets, because only the chat has a conversation to carry it. A one-shot
 * comment therefore ran with tools available and no athlete behind them, and the moment the model
 * chose to call one — a decision it makes differently for different content — the tool threw
 * "Tool executed without an athlete in the context" and the athlete read "the coach could not
 * answer". Under some boxes and not others, on the same page.
 *
 * <p>Two ways to fix it and only one is right. Passing the tool context would work and would also
 * let a comment about the volume chart quietly make three more billed round trips before answering.
 * These calls have their entire input in the prompt already. {@code withoutTools()} exists for
 * exactly this and its own documentation says so.
 *
 * <p>Enforced by reading the sources, because the failure needs a model that decides to call a tool
 * and no unit test can make that decision happen.
 */
class OneShotToolsTest {

    /** Every service that asks the model for one answer with no conversation behind it. */
    private static final List<Path> ONE_SHOT = List.of(
            Path.of("src/main/java/app/hybrx/service/OneShotCoach.java"),
            Path.of("src/main/java/app/hybrx/service/NightlyJobs.java"),
            Path.of("src/main/java/app/hybrx/service/MealEstimateService.java"),
            Path.of("src/main/java/app/hybrx/service/ScheduleVisionService.java"),
            Path.of("src/main/java/app/hybrx/service/SelfReportNotes.java"));

    /** The one place a conversation exists, and the only place tools belong. */
    private static final Path CHAT = Path.of("src/main/java/app/hybrx/service/ChatService.java");

    @Test
    @DisplayName("no one-shot call takes the client with tools on it")
    void oneShotCallsAreToolFree() throws IOException {
        for (Path service : ONE_SHOT) {
            assertThat(withoutComments(read(service)))
                    .as("%s must use coach.withoutTools()", service)
                    .doesNotContain("coach.get()");
        }
    }

    @Test
    @DisplayName("the chat keeps its tools, and passes the athlete they need")
    void theChatKeepsThem() throws IOException {
        String chat = read(CHAT);

        assertThat(chat).contains("coach.get()");
        // The other half of the same rule: tools without this throw on the first call.
        assertThat(chat).contains("CoachTools.USER_ID_KEY");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** Source without its block comments — the paragraphs above name the call being banned. */
    private static String withoutComments(String source) {
        Matcher m = Pattern.compile("(?s)/\\*.*?\\*/|//[^\n]*").matcher(source);
        return m.replaceAll("");
    }
}
