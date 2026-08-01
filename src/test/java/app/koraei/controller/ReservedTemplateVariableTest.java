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
    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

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

    /**
     * The reserved names that would only ever appear by mistake.
     *
     * <p>A subset of {@link #RESERVED}: these are the ones that look like something from this
     * application's own vocabulary, so a template writes them meaning a workout or a request of
     * ours and gets Thymeleaf's context object. {@code param} and {@code locale} are left out
     * because pages use them on purpose.
     */
    private static final Set<String> MISTAKEABLE = Set.of(
            "session", "request", "response", "application", "object", "root", "vars",
            "servletContext", "themes");

    /** {@code th:each="name : ..."} and {@code th:with="name=..."}, which bind names too. */
    private static final Pattern EACH =
            Pattern.compile("th:each=\"\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*[,:]");
    private static final Pattern WITH =
            Pattern.compile("th:with=\"\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*=");

    /** Markup without its comments, which explain past bugs by quoting them. */
    private static String withoutComments(String markup) {
        return markup.replaceAll("(?s)<!--.*?-->", "");
    }

    @Test
    @DisplayName("no loop or local variable in a template is named after a context object")
    void noTemplateShadowsAContextObject() throws IOException {
        // The same mistake in the other half of the same feature, and the first version of this
        // test could not see it: a controller can be spotless while a template writes
        // th:each="session : ${sessionVolumes}", which fails identically and just as totally -
        // "Cannot set variable called 'session' into web variables map: such name is a reserved
        // word", and the page never renders.
        List<String> offences = new ArrayList<>();

        try (Stream<Path> pages = Files.walk(TEMPLATES)) {
            for (Path page : pages.filter(p -> p.toString().endsWith(".html")).toList()) {
                String markup = Files.readString(page, StandardCharsets.UTF_8);
                for (Pattern binding : List.of(EACH, WITH)) {
                    Matcher matcher = binding.matcher(markup);
                    while (matcher.find()) {
                        if (RESERVED.contains(matcher.group(1))) {
                            offences.add(page + " binds \"" + matcher.group(1) + "\"");
                        }
                    }
                }
            }
        }

        assertThat(offences)
                .as("these names resolve to Thymeleaf's own context objects, not to the value bound")
                .isEmpty();
    }

    @Test
    @DisplayName("no template reads a reserved name it never bound")
    void noTemplateReadsAContextObjectByAccident() throws IOException {
        // The other half of the same mistake, and the reason this test exists twice over. Renaming
        // th:each="session" to th:each="run" fixed the binding and left ${session.distanceKm()}
        // three lines below it - which resolves, silently, to the servlet session's attribute map,
        // and dies with "method distanceKm() cannot be found on type SessionAttributeMap".
        //
        // A reference to one of these names is always the context object, and this application has
        // no use for any of THESE in a template - unlike ${param}, which is how a page reads a
        // query parameter and is used deliberately on the login and privacy pages. The narrower
        // set is the one whose members look like domain objects and would be written by mistake.
        //
        // Comments stripped first: the template that once had this bug explains it in prose that
        // names the expression, and a test a comment can fail is a test about its own
        // documentation.
        List<String> offences = new ArrayList<>();

        try (Stream<Path> pages = Files.walk(TEMPLATES)) {
            for (Path page : pages.filter(p -> p.toString().endsWith(".html")).toList()) {
                String markup = withoutComments(Files.readString(page, StandardCharsets.UTF_8));
                for (String reserved : MISTAKEABLE) {
                    Matcher use = Pattern.compile("\\$\\{\\s*" + reserved + "[.\\[]").matcher(markup);
                    if (use.find()) {
                        offences.add(page + " reads ${" + reserved + "…}");
                    }
                }
            }
        }

        assertThat(offences)
                .as("these resolve to Thymeleaf's context objects, whatever the page meant")
                .isEmpty();
    }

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
