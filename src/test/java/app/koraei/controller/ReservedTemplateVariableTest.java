package app.koraei.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * No controller may name a model attribute after one of Thymeleaf's own context objects.
 *
 * <p>The tracker shipped with {@code model.addAttribute("session", workout)}. It compiled, every
 * test passed, and the page died the moment a browser asked for it: {@code ${session}} does not
 * resolve to the model attribute at all, it resolves to the servlet session's attribute map, so
 * {@code ${session.planName()}} failed with "method planName() cannot be found on type
 * SessionAttributeMap" — a 500 on the one page "Esegui Scheda" sends the athlete to.
 *
 * <p>Nothing else catches this. The shadowing is silent, the compiler has no opinion about a
 * string, and a unit test on the controller only checks the view name. What makes it worth a test
 * of its own is that the failure is total (the page never renders) and the cause is invisible in
 * review — {@code "session"} is the obvious name for the thing being shown.
 *
 * <p>Reading the source is deliberate: the names are string literals, so there is nothing in the
 * compiled class or in the Spring context to inspect until the request that breaks arrives.
 */
class ReservedTemplateVariableTest {

    private static final Path CONTROLLERS = Path.of("src/main/java/app/koraei/controller");

    /**
     * Thymeleaf's expression objects in a Spring MVC web context. Any of these as a model
     * attribute name is shadowed by the context object of the same name.
     */
    private static final Set<String> RESERVED = Set.of(
            "session", "param", "application", "request", "response", "servletContext",
            "locale", "ctx", "vars", "root", "object", "beans", "execInfo", "themes");

    /** {@code model.addAttribute("name", ...)} and {@code addFlashAttribute("name", ...)}. */
    private static final Pattern ATTRIBUTE =
            Pattern.compile("add(?:Flash)?Attribute\\(\\s*\"([^\"]+)\"");

    @Test
    @DisplayName("no model attribute is named after a Thymeleaf context object")
    void noControllerShadowsAContextObject() throws IOException {
        List<String> offences = new ArrayList<>();

        try (Stream<Path> sources = Files.walk(CONTROLLERS)) {
            for (Path source : sources.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher matcher = ATTRIBUTE.matcher(Files.readString(source, StandardCharsets.UTF_8));
                while (matcher.find()) {
                    if (RESERVED.contains(matcher.group(1))) {
                        offences.add(source.getFileName() + " -> \"" + matcher.group(1) + '"');
                    }
                }
            }
        }

        assertThat(offences)
                .as("model attributes shadowed by a Thymeleaf context object; rename them")
                .isEmpty();
    }

    /** The scan is worthless if it is pointed at the wrong directory, so prove it found sources. */
    @Test
    @DisplayName("the scan actually reads the controllers")
    void theScanSeesSomething() throws IOException {
        try (Stream<Path> sources = Files.walk(CONTROLLERS)) {
            assertThat(sources.filter(p -> p.toString().endsWith(".java")).count())
                    .isGreaterThan(5);
        }
    }
}
