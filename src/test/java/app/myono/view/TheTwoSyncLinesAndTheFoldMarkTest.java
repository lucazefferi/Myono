package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Due richieste, una regola sola: <b>la stessa cosa si disegna nello stesso modo.</b>
 *
 * <p>Chiesto di mettere anche per la salute lo stesso widget, con la stessa grafica della riga di sopra, e <i>«l'icona che
 * espande il monitor nutrizionale deve essere come tutte le altre, ovvero a destra e con lo stesso
 * simbolo»</i>. Sono la stessa frase detta di due cose: un collegamento a un account collegato, e
 * una piega che si apre. Due disegni per la stessa azione sono due cose da imparare.
 *
 * <p>La piega del monitor nutrizionale non c'è più dal taglio 6 (26/09): il monitor è il contenuto di
 * «Alimentazione», e sulla home resta una porta, una riga come le altre. La sua prova è uscita con lei.
 */
class TheTwoSyncLinesAndTheFoldMarkTest {

    private static final Path HOME = Path.of("src/main/resources/templates/dashboard/index.html");

    private static String senzaCommenti(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
    }

    /**
     * La riga della salute ha il disegno delle righe di collegamento: la pastiglia, il puntino acceso o spento,
     * la freccina. Era la riga di una fonte esterna, con le stesse classi; quella è uscita il 19/10 (DECISIONI 2026-10-19
     * (9)) e la riga della salute è rimasta sola, con le stesse classi.
     */
    @Test
    @DisplayName("la salute ha la riga dei collegamenti, con le sue classi")
    void healthWearsTheSyncLine() throws IOException {
        String home = senzaCommenti(HOME);

        int salute = home.indexOf("id=\"sync-health\"");
        assertThat(salute).as("la riga della salute c'e'").isGreaterThan(0);

        // Dal <a> che la apre e non dall'id: la classe sta PRIMA dell'id sullo stesso tag, e un
        // ritaglio che parte dall'id se la lascia fuori - il controllo sarebbe rosso sul codice
        // giusto, che e' il modo in cui l'ho scoperto.
        String riga = home.substring(home.lastIndexOf("<a ", salute), home.indexOf("</a>", salute));
        assertThat(riga)
                .as("stessa pastiglia, stesso puntino, stessa freccina")
                .contains("class=\"sync-line\"")
                .contains("sync-dot")
                .contains("'sync-on' : 'sync-off'")
                .contains("sync-go");
        assertThat(riga)
                .as("e dice una delle due cose")
                .contains("#{dashboard.health.on}")
                .contains("#{dashboard.health.off}");
    }

    /**
     * <b>Niente riga con il pilota spento.</b> Con {@code app.health.enabled} a false la lettura dal
     * telefono non esiste per quel deploy, e una riga che invita a collegarla sarebbe una funzione
     * presentata come disponibile quando non lo è — la stessa regola scritta per gli abbonamenti.
     */
    @Test
    @DisplayName("con il pilota spento la riga della salute non c'e'")
    void noLineWhenThePilotIsOff() throws IOException {
        assertThat(senzaCommenti(HOME))
                .as("la riga e' condizionata al pilota")
                .contains("th:if=\"${healthEnabled}\"");
        assertThat(Files.readString(
                        Path.of("src/main/java/app/myono/controller/DashboardController.java"),
                        StandardCharsets.UTF_8))
                .as("e il valore e' lo stesso che legge la pagina Connessioni, non un secondo flag")
                .contains("${app.health.enabled:false}")
                .contains("model.addAttribute(\"healthEnabled\", healthEnabled)");
    }
}
