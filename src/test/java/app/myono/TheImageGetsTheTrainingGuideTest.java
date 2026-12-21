package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Every guide file the jar needs reaches the image: named in the pom, copied by the Dockerfile and let through
 * .dockerignore. On 21/12 the gym module was in the pom and the Dockerfile but not in .dockerignore, and Railway
 * failed to build the image while every local build was green.
 */
class TheImageGetsTheTrainingGuideTest {

    private static final Pattern GUIDE = Pattern.compile("docs/prodotto/allenamento/([A-Z-]+\\.md)");

    @Test
    @DisplayName("ogni file della guida nel jar è copiato dal Dockerfile e lasciato passare da .dockerignore")
    void everyGuideFileReachesTheImage() throws IOException {
        String pom = read("pom.xml");
        int from = pom.indexOf("<directory>${basedir}/docs/prodotto/allenamento</directory>");
        assertThat(from).isPositive();
        List<String> inTheJar = Pattern.compile("<include>([A-Z-]+\\.md)</include>")
                .matcher(pom.substring(from, pom.indexOf("</resource>", from)))
                .results().map(m -> m.group(1)).toList();
        assertThat(inTheJar).isNotEmpty();

        List<String> copied = names(read("Dockerfile"));
        List<String> letThrough = Files.readAllLines(Path.of(".dockerignore"), StandardCharsets.UTF_8).stream()
                .map(String::strip).filter(l -> l.startsWith("!"))
                .flatMap(l -> names(l).stream()).toList();

        assertThat(copied).as("COPY nel Dockerfile").containsAll(inTheJar);
        assertThat(letThrough).as("righe ! in .dockerignore").containsAll(inTheJar);
    }

    private static List<String> names(String text) {
        Matcher m = GUIDE.matcher(text);
        return m.results().map(r -> r.group(1)).toList();
    }

    private static String read(String file) throws IOException {
        return Files.readString(Path.of(file), StandardCharsets.UTF_8);
    }
}
