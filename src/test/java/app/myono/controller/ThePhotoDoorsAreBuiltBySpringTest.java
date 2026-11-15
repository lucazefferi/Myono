package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code PhotoIntake} e {@code PhotoUploadLimit} li costruisce Spring, mai il codice (15/11, revisione).
 *
 * <p>Tutte e due hanno un costruttore senza il disco per le prove, e con quello il controllo del disco quasi pieno non
 * c'è: un {@code new PhotoIntake()} in {@code src/main} lo spegnerebbe per una superficie senza che niente vada rosso.
 */
class ThePhotoDoorsAreBuiltBySpringTest {

    private static final Pattern BUILT_BY_HAND = Pattern.compile("new\\s+(PhotoIntake|PhotoUploadLimit)\\s*\\(");

    @Test
    @DisplayName("nessun new PhotoIntake( né new PhotoUploadLimit( nel codice di produzione")
    void builtBySpringOnly() throws IOException {
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String code = Files.readString(file, StandardCharsets.UTF_8)
                        .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
                if (BUILT_BY_HAND.matcher(code).find()) {
                    found.add(file.toString());
                }
            }
        }
        assertThat(found).isEmpty();
    }

    @Test
    @DisplayName("la ricerca vede le due grafie")
    void theGuardSeesBothSpellings() {
        assertThat(BUILT_BY_HAND.matcher("x = new PhotoIntake();").find()).isTrue();
        assertThat(BUILT_BY_HAND.matcher("x = new PhotoUploadLimit (limiter, 3);").find()).isTrue();
        assertThat(BUILT_BY_HAND.matcher("PhotoIntake intake;").find()).isFalse();
    }
}
