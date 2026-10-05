package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Una foto parte piccola, e un invio che porta una foto si vede</b> (05/10).
 *
 * <p>Luca, con il pasto fermo su «Sto stimando…»: <i>«rimane all'infinito»</i>. La foto originale, 5-15
 * MB, non arrivava mai su una rete mobile lenta, e la pagina diceva che il modello stava stimando. Da
 * allora {@code app.js} («Una foto parte piccola») la ridisegna nel telefono alla misura a cui la porta il
 * server, e su un modulo marcato dice l'invio, e dice se la foto non arriva.
 *
 * <p>Qui i due fatti del sorgente che il browser non può controllare da sé. <b>La misura è una, in due
 * posti</b>: se lo script mandasse meno di {@link ImageShrink#MODEL_EDGE_PX}, il modello vedrebbe una foto
 * peggiore di prima; se mandasse di più, il telefono manderebbe pixel che il server butta. E <b>ogni
 * modulo HTMX che manda una foto è seguito</b>: uno nuovo senza il segno tornerebbe a dire «Sto stimando…»
 * su una foto che non parte. Il comportamento - la foto ridisegnata, la percentuale, la frase dopo un
 * invio fermo - si guarda in Chromium (skill {@code controllo-ui}): il progetto non ha un banco che esegua
 * lo script.
 */
class ThePhotoLeavesSmallTest {

    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    private static final Pattern FORM = Pattern.compile("(?s)<form\\b([^>]*)>(.*?)</form>");

    @Test
    @DisplayName("lo script ridisegna la foto al lato a cui la porta il server prima del modello")
    void theBrowserShrinksToTheServersEdge() throws IOException {
        String js = withoutComments(Files.readString(JS, StandardCharsets.UTF_8));
        Matcher edge = Pattern.compile("var LATO = (\\d+);").matcher(js);

        assertThat(edge.find()).as("il lato lungo dello script, «var LATO = …;»").isTrue();
        assertThat(Integer.parseInt(edge.group(1))).isEqualTo(ImageShrink.MODEL_EDGE_PX);
    }

    @Test
    @DisplayName("ogni modulo HTMX che manda una foto dice l'invio, e ha il posto per «la foto non è arrivata»")
    void everyHtmxPhotoFormIsWatched() throws IOException {
        List<String> unwatched = new ArrayList<>();
        int watched = 0;
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".html")).toList()) {
                Matcher form = FORM.matcher(Files.readString(file, StandardCharsets.UTF_8));
                while (form.find()) {
                    if (!sendsAPhotoWithHtmx(form.group(1), form.group(2))) {
                        continue;
                    }
                    if (isWatched(form.group(1), form.group(2))) {
                        watched++;
                    } else {
                        unwatched.add(TEMPLATES.relativize(file) + ": " + form.group(1).strip());
                    }
                }
            }
        }

        assertThat(unwatched).as("moduli che mandano una foto con HTMX senza data-photo-watch, le due frasi"
                + " e data-photo-lost-here").isEmpty();
        assertThat(watched).as("il pasto e la chat, almeno").isGreaterThanOrEqualTo(2);
    }

    /** La guardia prova anche se stessa: il modulo del pasto di prima non era seguito. */
    @Test
    @DisplayName("la guardia vede il modulo del pasto com'era prima del 05/10")
    void theGuardSeesTheMealFormOfBefore() {
        String tag = " th:action=\"@{/nutrition}\" method=\"post\" enctype=\"multipart/form-data\""
                + " th:hx-post=\"@{/nutrition}\" hx-encoding=\"multipart/form-data\" hx-indicator=\"#meal-status\"";
        String body = "<div id=\"pasto-error\"></div>"
                + "<input type=\"file\" id=\"meal-photo\" name=\"photo\" accept=\"image/*\" multiple>";

        assertThat(sendsAPhotoWithHtmx(tag, body)).isTrue();
        assertThat(isWatched(tag, body)).isFalse();
    }

    private static boolean sendsAPhotoWithHtmx(String tag, String body) {
        return tag.matches("(?s).*\\bhx-post=.*")
                && body.matches("(?s).*<input\\b[^>]*type=\"file\"[^>]*accept=\"image[^>]*>.*");
    }

    private static boolean isWatched(String tag, String body) {
        return tag.matches("(?s).*\\bdata-photo-watch\\b.*")
                && tag.contains("data-photo-sending=")
                && tag.contains("data-photo-lost=")
                && body.contains("data-photo-lost-here");
    }

    private static String withoutComments(String js) {
        return js.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
    }
}
