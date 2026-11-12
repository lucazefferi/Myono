package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La carta dell'allenamento in corso e' ferma sotto la barra in cima (29/09, «rendila fissa in alto»),
 * all'altezza che app.js misura. Letto sulla regola e non chiesto alla cascata: su {@code .card} c'e'
 * un {@code :has()} che {@link Cascade} non sa valutare, e che - giustamente - rifiuta di saltare.
 * Che stia ferma a schermo, sotto la barra, l'ha misurato il controllo col browser.
 */
class TheRunningHeadIsStickyTest {

    @Test
    @DisplayName("in corso ferma sotto la barra, all'altezza misurata dallo script")
    void theRunningHeadSticks() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        Matcher rule = Pattern.compile("(?m)^\\.session-top\\.is-running\\s*\\{([^}]*)\\}").matcher(css);

        assertThat(rule.find()).isTrue();
        assertThat(rule.group(1)).contains("position: sticky;").contains("top: var(--altezza-barra, 69px);");
        assertThat(Files.readString(Path.of("src/main/resources/static/js/app.js")))
                .contains("style.setProperty('--altezza-barra'");
    }
}
