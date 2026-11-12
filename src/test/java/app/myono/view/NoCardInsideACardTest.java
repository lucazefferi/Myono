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
 * Una carta dentro una carta non ha fondo, bordo ne' ombra suoi (Luca, 29/09: «elimina TUTTE le schede intermedie con
 * accenti sbiaditi dalla app», dopo «Allenamenti» e con «Non hai fatto questo allenamento» dentro «Programma»). Una regola
 * sola, `.card .card`, per ogni pagina e ogni tavolozza: le carte di mezzo arrivavano da frammenti diversi (last-session,
 * skip-box, home-today) e una regola per nome se ne sarebbe persa una. Letto sulla regola: su {@code .card} c'e' un
 * {@code :has()} che {@link Cascade} non sa valutare; a schermo l'ha guardato il controllo col browser.
 */
class NoCardInsideACardTest {

    @Test
    @DisplayName("una carta dentro una carta e' solo il suo contenuto")
    void aNestedCardHasNoFace() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        Matcher rule = Pattern.compile("(?m)^\\.card \\.card\\s*\\{([^}]*)\\}").matcher(css);

        assertThat(rule.find()).isTrue();
        assertThat(rule.group(1)).contains("background: none;").contains("border: 0;").contains("box-shadow: none;")
                .doesNotContain("--solid");
        assertThat(rule.find()).as("una regola sola").isFalse();
    }
}
