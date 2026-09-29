package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * In «Allenamenti» non c'e' una carta fra la sezione e le tessere (Luca, 29/09: «elimina queste schede intermedie
 * verdine [...] lascia solo la scheda generale che racchiude tutte le schede con le informazioni, come in quella
 * "questa settimana"»). «Ultima sessione» e «I tuoi ultimi sette giorni» sono il loro contenuto, senza fondo, bordo e
 * ombra. Per nome, e solo li': la carta del check-up in «Oggi» e' una tessera vera. Letto sulla regola: su
 * {@code .card} c'e' un {@code :has()} che {@link Cascade} non sa valutare; a schermo l'ha guardato il controllo col
 * browser.
 */
class TheWorkoutsSectionHasNoCardInBetweenTest {

    @Test
    @DisplayName("le due carte di mezzo di «Allenamenti» non hanno fondo, bordo, ombra ne' imbottitura di carta")
    void noCardInBetween() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        Matcher rule = Pattern.compile("#sezione-allenamenti > \\.card\\.last-session,\\s*#sezione-allenamenti > \\.card#days\\s*\\{([^}]*)\\}")
                .matcher(css);

        assertThat(rule.find()).isTrue();
        assertThat(rule.group(1)).contains("background: none;").contains("border: 0;").contains("box-shadow: none;")
                .contains("padding: 4px 4px 0;");
        assertThat(Files.readString(Path.of("src/main/resources/templates/dashboard/index.html")))
                .as("il nome della sezione c'e' ancora nella home")
                .contains("id=\"sezione-allenamenti\"").contains("<section class=\"card\" id=\"days\"");
        assertThat(Files.readString(Path.of("src/main/resources/templates/fragments/last-session.html")))
                .contains("class=\"card last-session\"");
    }
}
