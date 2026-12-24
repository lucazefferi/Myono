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

    /**
     * 23/12, Luca, with the card circled on his phone: «Troppo alta questa carta copre troppo schermo». Five rows, six
     * with a name on two lines; now the name on one line beside the sets, the bar, and the time beside the commands.
     */
    @Test
    @DisplayName("in corso sta su tre righe: nome e serie, barra, tempo e comandi")
    void theRunningHeadIsThreeRows() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        Matcher rule = Pattern.compile("(?m)^\\.session-top\\.is-running\\s*\\{([^}]*)\\}").matcher(css);
        assertThat(rule.find()).isTrue();
        assertThat(rule.group(1)).contains("display: flex;").contains("flex-wrap: wrap;").contains("padding: 8px 16px;");
        assertThat(css)
                .contains(".session-top.is-running .session-counter,\n.session-top.is-running .session-actions-head { display: contents; }")
                .contains(".session-top.is-running .session-meter { order: 5; flex: 0 0 100%;")
                .contains(".session-top.is-running .session-counter-time { order: 6;")
                .contains(".session-top.is-running .session-actions-head .btn { min-height: 44px;");
        Matcher name = Pattern.compile("(?m)^\\.session-top\\.is-running > \\.page-title\\s*\\{([^}]*)\\}").matcher(css);
        assertThat(name.find()).isTrue();
        assertThat(name.group(1)).as("il nome su una riga").contains("white-space: nowrap;").contains("text-overflow: ellipsis;");
    }
}
