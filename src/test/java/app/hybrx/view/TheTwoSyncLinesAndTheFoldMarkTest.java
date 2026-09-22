package app.hybrx.view;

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
 * <p><i>«Metti lo stesso widget anche per health, stessa grafica sotto strava»</i> e <i>«l'icona che
 * espande il monitor nutrizionale deve essere come tutte le altre, ovvero a destra e con lo stesso
 * simbolo»</i>. Sono la stessa frase detta di due cose: un collegamento a un account collegato, e
 * una piega che si apre. Due disegni per la stessa azione sono due cose da imparare.
 */
class TheTwoSyncLinesAndTheFoldMarkTest {

    private static final Path HOME = Path.of("src/main/resources/templates/dashboard/index.html");
    private static final Path NUTRITION =
            Path.of("src/main/resources/templates/fragments/nutrition-card.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String senzaCommenti(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
    }

    /**
     * La riga della salute è la riga di Strava: <b>stesse classi</b>, non una copia somigliante.
     *
     * <p>Le classi sono il disegno — la pastiglia, il puntino acceso o spento, la freccina — quindi
     * cercarle è cercare che siano lo stesso oggetto. Un disegno copiato a mano è un disegno che fra
     * un mese diverge dal primo.
     */
    @Test
    @DisplayName("la salute ha la riga di Strava, con le stesse classi e subito sotto")
    void healthWearsTheSameLineAsStrava() throws IOException {
        String home = senzaCommenti(HOME);

        int strava = home.indexOf("id=\"sync\"");
        int salute = home.indexOf("id=\"sync-health\"");
        assertThat(strava).as("la riga di Strava c'e'").isGreaterThan(0);
        assertThat(salute).as("e quella della salute e' SOTTO, non sopra").isGreaterThan(strava);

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
                .as("e dice una delle due cose, come l'altra")
                .contains("#{dashboard.health.on}")
                .contains("#{dashboard.health.off}");
    }

    /**
     * <b>Niente riga con il pilota spento.</b> Con {@code HEALTH_SYNC_ENABLED} a false la lettura dal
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
                        Path.of("src/main/java/app/hybrx/controller/DashboardController.java"),
                        StandardCharsets.UTF_8))
                .as("e il valore e' lo stesso che legge la pagina Connessioni, non un secondo flag")
                .contains("${app.health.enabled:false}")
                .contains("model.addAttribute(\"healthEnabled\", healthEnabled)");
    }

    /**
     * Il segno della piega del monitor nutrizionale è quello di tutte le altre, <b>nel markup</b> e
     * in fondo alla riga.
     *
     * <p>Era un triangolo pieno che il foglio di stile disegnava con un {@code ::after} attaccato al
     * titolo: quindi a sinistra, appeso alla scritta, e di un'altra forma. Il resto
     * dell'applicazione usa {@code .session-detail-mark} — la freccina in accento — e la mette in
     * fondo.
     */
    @Test
    @DisplayName("il monitor nutrizionale porta il segno di tutte le altre pieghe, a destra")
    void theNutritionFoldWearsTheHouseMark() throws IOException {
        assertThat(senzaCommenti(NUTRITION))
                .as("il segno sta nel markup, come su ogni altra piega")
                .contains("class=\"session-detail-mark\"");

        String css = Files.readString(CSS, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", " ");
        assertThat(css)
                .as("e il foglio non ne disegna piu' uno suo appeso al titolo")
                .doesNotContain(".nutrition-accordion > summary h3::after");
        assertThat(css)
                .as("gira all'apertura come le altre")
                .contains(".nutrition-accordion[open] > summary .session-detail-mark");
        // In fondo alla riga anche quando la cifra di oggi non c'e': senza il margine automatico
        // resterebbe appiccicato al titolo, che e' esattamente il difetto da cui si parte.
        assertThat(css)
                .containsPattern("\\.nutrition-accordion > summary \\.session-detail-mark \\{[^}]*"
                        + "margin-left:\\s*auto");
    }
}
