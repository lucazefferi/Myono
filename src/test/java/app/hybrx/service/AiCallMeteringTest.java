package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Every call to the model is counted. No exceptions, and none that can be added by accident.
 *
 * <p>The daily cap was counted from a ledger that three callers never wrote to: the nightly
 * insight, the nightly chat compaction, and every embedding made to recall or store a memory. All
 * three called the provider directly, so an athlete's real spend was the ledger's total plus
 * however many of those had happened — and the limit whose whole job is to bound the bill could not
 * see the calls it was supposed to bound.
 *
 * <p>Fixing the three was easy. Keeping them fixed is what this test is for: a fourth caller is one
 * {@code client.prompt()} away, and nothing about writing it would remind anyone that a number in
 * a properties file depends on it.
 *
 * <p>Reading the source rather than the runtime is deliberate. The property being checked is "this
 * file also mentions the budget", which is a fact about the code, not about any one execution — an
 * integration test would only prove that the paths it happened to exercise were metered.
 */
class AiCallMeteringTest {

    private static final Path SERVICES = Path.of("src/main/java/app/hybrx/service");

    /** How a billed call is made: a chat completion, or an embedding. */
    private static final Pattern BILLED_CALL =
            Pattern.compile("\\.prompt\\(\\)|\\bmodel\\.embed\\(|\\bembeddingModel\\b");

    /** Any mention of the guard at all — a check, a reservation, a ledger write. */
    private static final Pattern MENTIONS_BUDGET =
            Pattern.compile("AiBudgetGuard|budget\\.(reserve|checkAllowance|dailyCap|recordCall)");

    /**
     * {@link CoachClient} holds the clients and {@link AiConfigNames#CONFIG} builds them; neither
     * makes a call. {@link UnnamedMedicines} reads the prompt of a call somebody else makes - and
     * meters - to change its words: {@code request.prompt()} is the call's content, not a new call.
     * Everything else that can reach the provider has to answer to the budget.
     */
    private static final List<String> HOLDS_THE_CLIENT_BUT_NEVER_CALLS =
            List.of("CoachClient.java", "UnnamedMedicines.java");

    /** Marker for the class name of the config, kept as a nested type to avoid a magic string. */
    private static final class AiConfigNames {
        static final String CONFIG = "AiConfig.java";
    }

    @Test
    @DisplayName("every service that calls the model also answers to the budget")
    void nothingCallsTheModelWithoutBeingCounted() throws IOException {
        List<String> unmetered = new ArrayList<>();

        try (Stream<Path> sources = Files.walk(SERVICES)) {
            for (Path source : sources.filter(p -> p.toString().endsWith(".java")).toList()) {
                String name = source.getFileName().toString();
                if (HOLDS_THE_CLIENT_BUT_NEVER_CALLS.contains(name)
                        || AiConfigNames.CONFIG.equals(name)) {
                    continue;
                }
                String code = Files.readString(source, StandardCharsets.UTF_8);
                Matcher call = BILLED_CALL.matcher(code);
                if (call.find() && !MENTIONS_BUDGET.matcher(code).find()) {
                    unmetered.add(name);
                }
            }
        }

        assertThat(unmetered)
                .as("these call the model without going through AiBudgetGuard, so the daily cap "
                        + "cannot see them; reserve() before the call")
                .isEmpty();
    }

    /** A scan pointed at the wrong directory would pass by finding nothing. */
    @Test
    @DisplayName("the scan actually finds the services that call the model")
    void theScanSeesTheCallers() throws IOException {
        List<String> callers = new ArrayList<>();
        try (Stream<Path> sources = Files.walk(SERVICES)) {
            for (Path source : sources.filter(p -> p.toString().endsWith(".java")).toList()) {
                String code = Files.readString(source, StandardCharsets.UTF_8);
                if (BILLED_CALL.matcher(code).find()) {
                    callers.add(source.getFileName().toString());
                }
            }
        }

        // Chat, the gym coach, the schedule scan, the nightly insight, the nightly compaction and
        // the memory embeddings. If this drops, the pattern above stopped matching something.
        assertThat(callers).hasSizeGreaterThanOrEqualTo(6);
    }
}
