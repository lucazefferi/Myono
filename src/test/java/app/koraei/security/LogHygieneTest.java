package app.koraei.security;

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
 * Nothing secret and nothing personal is ever written to a log line.
 *
 * <p>Logs are the least protected place data lands: they are read on a terminal, shipped to whatever
 * collects them, kept long after the row they describe was deleted, and quoted into bug reports. A
 * password or an access token in one is a credential leaked to everywhere the log goes, and it will
 * not be noticed, because the line looks exactly like every other line.
 *
 * <p>So the {@code SECURITY} log identifies an athlete by {@code userId} and never by email — an
 * account id means nothing outside our own database, while an email address is a person. That is a
 * property somebody has to keep true on every new log statement, which is what this test is for.
 *
 * <p>It reads the source rather than the output on purpose: a runtime check only sees the lines that
 * happened to be written during the test, and the dangerous one is always in the branch nobody
 * exercised.
 */
class LogHygieneTest {

    private static final Path SOURCE = Path.of("src/main/java");

    /** A whole logging call, including arguments that continue onto the next lines. */
    private static final Pattern LOG_CALL = Pattern.compile(
            "\\blog(?:ger)?\\w*\\.(?:trace|debug|info|warn|error)\\s*\\(" + "[^;]*?\\);",
            Pattern.DOTALL);

    /**
     * What must never appear inside one.
     *
     * <p>Deliberately not the bare word "token": this application counts model tokens and logs those
     * totals, which is a number, not a credential. The names below are the credentials themselves.
     */
    private static final Pattern FORBIDDEN = Pattern.compile(
            "password|passwd|\\bpwd\\b|secret|accessToken|refreshToken|access_token|refresh_token"
                    + "|apiKey|api_key|credential|getEmail\\(\\)|\\.email\\(\\)|encryptionKey",
            Pattern.CASE_INSENSITIVE);

    @Test
    @DisplayName("no log statement mentions a credential or an email address")
    void logsCarryNoSecretsOrPii() throws IOException {
        List<String> offenders = new ArrayList<>();

        try (Stream<Path> files = Files.walk(SOURCE)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file, StandardCharsets.UTF_8);
                Matcher call = LOG_CALL.matcher(source);
                while (call.find()) {
                    Matcher hit = FORBIDDEN.matcher(call.group());
                    if (hit.find()) {
                        offenders.add(file.getFileName() + ": '" + hit.group() + "' in "
                                + call.group().replaceAll("\\s+", " ").strip());
                    }
                }
            }
        }

        assertThat(offenders)
                .as("these log statements would write a credential or an email address; "
                        + "log the userId instead, and never the value itself")
                .isEmpty();
    }

    /** A scan that matched no logging calls at all would pass by finding nothing. */
    @Test
    @DisplayName("the scan really sees the logging calls")
    void theScanSeesTheLogging() throws IOException {
        int found = 0;
        try (Stream<Path> files = Files.walk(SOURCE)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher call = LOG_CALL.matcher(Files.readString(file, StandardCharsets.UTF_8));
                while (call.find()) {
                    found++;
                }
            }
        }
        assertThat(found).as("the pattern found no logging at all").isGreaterThan(50);
    }
}
