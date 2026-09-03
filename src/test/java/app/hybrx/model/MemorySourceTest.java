package app.hybrx.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Every memory source must be showable and must be prunable-or-not on purpose.
 *
 * <p>This test exists because the bug it prevents already happened twice. The memory list renders
 * the source as a badge by building {@code memory.source.<name>} from the enum, exactly as the
 * activity list builds {@code sport.<name>} — and adding {@code CHAT_SUMMARY} without its label
 * would have printed {@code ??memory.source.chat_summary_it??} on the athlete's own memory page.
 * A test that walks the values is worth more than remembering, because it fails the build instead
 * of reaching a screen.
 */
class MemorySourceTest {

    @ParameterizedTest
    @EnumSource(MemorySource.class)
    @DisplayName("every source has a label in both languages")
    void everySourceIsTranslated(MemorySource source) throws IOException {
        String key = "memory.source." + source.name().toLowerCase(Locale.ROOT);
        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            assertThat(load(bundle).getProperty(key))
                    .as("%s must define %s", bundle, key)
                    .isNotBlank();
        }
    }

    /**
     * Pruning is allowed to delete what the application wrote, never what the athlete asked for.
     * Pinned per value rather than as a rule, so adding a source forces a deliberate answer to
     * "may this be deleted to save space?" instead of inheriting one by accident.
     */
    @Test
    @DisplayName("only machine-written memories may be pruned")
    void onlyGeneratedSourcesArePrunable() {
        assertThat(MemorySource.INSIGHT.isGenerated()).isTrue();
        assertThat(MemorySource.CHAT_SUMMARY.isGenerated()).isTrue();

        assertThat(MemorySource.SELF_REPORT.isGenerated())
                .as("the athlete's words, but the machine's idea to keep them - and something has"
                        + " to bound a category that fills by itself")
                .isTrue();

        assertThat(MemorySource.CHAT_NOTE.isGenerated()).isFalse();
        assertThat(MemorySource.PROFILE.isGenerated()).isFalse();
    }

    /**
     * The names are written into a CHECK constraint in the schema, so a value added here without a
     * migration is an insert the database refuses at three in the morning.
     *
     * <p>Read from the migrations rather than typed out twice. The list used to be spelled here as
     * a second copy, which is a guard only until somebody updates one copy: adding
     * {@code SELF_REPORT} to the enum and to {@code V72} left this test failing while the schema and
     * the code agreed perfectly, which is a false alarm - and the day it happens the other way
     * round it would be silence instead.
     *
     * <p>Numeric version order, not alphabetical: {@code V10} redefines the constraint {@code V1}
     * created, and sorted as text {@code V10} comes before {@code V1__init}.
     */
    @Test
    @DisplayName("the enum matches the values the schema accepts")
    void namesMatchTheSchema() throws IOException {
        assertThat(MemorySource.values())
                .extracting(Enum::name)
                .containsExactlyInAnyOrderElementsOf(sourcesTheSchemaAccepts());
    }

    /** The values in the last {@code chk_ai_memory_source} CHECK any migration defines. */
    private static List<String> sourcesTheSchemaAccepts() throws IOException {
        Pattern check = Pattern.compile(
                "source\\s+IN\\s*\\(([^)]*)\\)", Pattern.CASE_INSENSITIVE);
        List<String> accepted = List.of();
        try (Stream<Path> files = Files.list(Path.of("src/main/resources/db/migration"))) {
            List<Path> inVersionOrder = files
                    .filter(file -> file.getFileName().toString().endsWith(".sql"))
                    .sorted(java.util.Comparator.comparingInt(MemorySourceTest::versionOf))
                    .toList();
            for (Path file : inVersionOrder) {
                // Comments stripped first. Every one of these migrations explains itself above the
                // statement, naming the sources in prose, and a naive scan reads the explanation.
                // The fifth time this project has learned that.
                String sql = Files.readString(file, StandardCharsets.UTF_8)
                        .replaceAll("(?m)^\\s*--.*$", "");
                Matcher found = check.matcher(sql);
                while (found.find()) {
                    accepted = Stream.of(found.group(1).split(","))
                            .map(value -> value.trim().replace("'", ""))
                            .filter(value -> !value.isEmpty())
                            .toList();
                }
            }
        }
        assertThat(accepted)
                .as("no migration defines the sources the schema accepts")
                .isNotEmpty();
        return accepted;
    }

    private static int versionOf(Path migration) {
        String name = migration.getFileName().toString();
        return Integer.parseInt(name.substring(1, name.indexOf("__")));
    }

    private Properties load(String name) throws IOException {
        Properties properties = new Properties();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(name)) {
            assertThat(in).as("%s must be on the classpath", name).isNotNull();
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
