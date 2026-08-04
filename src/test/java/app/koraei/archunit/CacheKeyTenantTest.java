package app.koraei.archunit;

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
 * Every cache key names the athlete.
 *
 * <p>This rule exists because of a real bypass, and the shape of it is worth keeping in front of
 * whoever adds the next cache. {@code TelemetryQueryService.series} checked ownership on its first
 * line and was annotated {@code @Cacheable(key = "#activityId + ':' + #metric")}. Both halves looked
 * right. Together they were a hole: <b>a cache hit does not run the method</b>, so the ownership
 * check never executed, and once the owner had drawn their chart the series was served to anybody
 * presenting that activity id.
 *
 * <p>The comment above it argued that naming the activity in the key was enough to keep one
 * athlete's data away from another. That is the seductive part — it makes the key specific to the
 * activity, which is not the same as scoped to its owner, and a reviewer reading the guard on line
 * one has already been reassured before reaching the annotation.
 *
 * <p>So the rule is mechanical: a key expression that does not mention the athlete does not pass,
 * whatever else it mentions. Where a genuinely global cache is wanted one day, the exception belongs
 * here, in the list, with its reason written down — not as a quiet omission in an annotation.
 */
class CacheKeyTenantTest {

    private static final Path SOURCES = Path.of("src/main/java/app/koraei");

    /** {@code @Cacheable(...)}, {@code @CachePut(...)}, {@code @CacheEvict(...)} and their arguments. */
    private static final Pattern CACHE_ANNOTATION =
            Pattern.compile("@(Cacheable|CachePut|CacheEvict)\\s*\\(([^)]*)\\)", Pattern.DOTALL);

    /** What the key expression must contain: the athlete, however the parameter is spelled. */
    private static final Pattern NAMES_THE_ATHLETE =
            Pattern.compile("#(userId|user\\.id|athleteId|principal)");

    @Test
    @DisplayName("no cached value is keyed without the athlete it belongs to")
    void everyCacheKeyIsScopedToTheAthlete() throws IOException {
        List<String> offenders = new ArrayList<>();

        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file, StandardCharsets.UTF_8);
                Matcher annotation = CACHE_ANNOTATION.matcher(source);
                while (annotation.find()) {
                    String arguments = annotation.group(2);
                    // A cache with no key at all is worse than one keyed wrongly: Spring derives it
                    // from every parameter, which happens to include the athlete today and stops
                    // doing so the moment somebody adds an overload.
                    if (!arguments.contains("key")) {
                        offenders.add(file.getFileName() + ": @" + annotation.group(1)
                                + " with no explicit key");
                    } else if (!NAMES_THE_ATHLETE.matcher(arguments).find()) {
                        offenders.add(file.getFileName() + ": " + arguments.replaceAll("\\s+", " "));
                    }
                }
            }
        }

        assertThat(offenders)
                .as("a cache hit does not run the method, so the key is the only access control "
                        + "left: every one of these must name the athlete")
                .isEmpty();
    }
}
