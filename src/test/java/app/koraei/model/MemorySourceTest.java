package app.koraei.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Properties;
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

        assertThat(MemorySource.CHAT_NOTE.isGenerated()).isFalse();
        assertThat(MemorySource.PROFILE.isGenerated()).isFalse();
    }

    /**
     * The names are written into a CHECK constraint in the schema, so a rename here is a migration
     * there. Spelling them out means the compiler and this test both object rather than the
     * database refusing an insert at three in the morning.
     */
    @Test
    @DisplayName("the enum matches the values the schema accepts")
    void namesMatchTheSchema() {
        assertThat(MemorySource.values())
                .extracting(Enum::name)
                .containsExactlyInAnyOrder("INSIGHT", "CHAT_NOTE", "CHAT_SUMMARY", "PROFILE");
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
