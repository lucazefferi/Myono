package app.myono.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** {@link TextTemplate} dà, per {@code %s}, {@code %d} e {@code %%}, quello che dà {@code String.format}. */
class ATemplateFillsLikeFormatTest {

    private static void same(String template, Object... values) {
        assertThat(TextTemplate.fill(template, values)).isEqualTo(String.format(Locale.ROOT, template, values));
    }

    @Test
    @DisplayName("lo stesso testo di String.format, a capo e caratteri speciali compresi")
    void likeFormat() {
        same("You are %s.\nWrite in %s.\n", "Myono", "Italian");
        same("""
                SELECT %s AS value
                FROM t WHERE id = ?
                """, "heart_rate");
        same("At most %d cards, %d exercises each: 100%% of them.", 4, 12L);
        same("%s and %s", null, "fine");
        same("no placeholder at all");
        same("%s", "a value with %s and % inside");
        same("È così: «%s» — %d", "ünïcode", -3);
        same("extra values are ignored: %s", "one", "two");
        same("%1$s, then %2$s, then %1$s again, then %3$d", "a", "b", 7);
        same("numbered %2$s does not move the next %s", "first", "second");
        same("""
                WHERE %1$s AND %4$s
                  AND %2$s <= %6$s
                """, "a.x", "b.y", "unused", "c.z", "unused", 3000);
    }

    @Test
    @DisplayName("un segnaposto che non conosce, o un valore che manca, è un errore")
    void refuses() {
        assertThatThrownBy(() -> TextTemplate.fill("%.1f", 1.5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TextTemplate.fill("%s %s", "one")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TextTemplate.fill("%d", "text")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TextTemplate.fill("100%")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TextTemplate.fill("%3$s", "one")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TextTemplate.fill("%1$.2f", 1.5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TextTemplate.fill("%0$s", "zero")).isInstanceOf(IllegalArgumentException.class);
    }
}
