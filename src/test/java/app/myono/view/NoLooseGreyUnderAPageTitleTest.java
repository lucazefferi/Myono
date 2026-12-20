package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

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
 * No loose grey sentence under a page title (19/12, Luca: «Tutti i testi grigi, liberi, mischiati in app non vanno bene»,
 * then «Il testo grigio sciolto è presente un po' ovunque in app, no! Sistemalo»). A page header holds its title; a datum of
 * the page (a date, an email, a count) is a {@code page-top-meta} line, and an explanation goes in the «?». The header is
 * the source fact this reads: the markup of every template, comments out.
 */
class NoLooseGreyUnderAPageTitleTest {

    private static final Pattern HEADER = Pattern.compile("<header class=\"page-top[^\"]*\"[^>]*>(.*?)</header>", Pattern.DOTALL);
    private static final Pattern GREY = Pattern.compile("<p\\b[^>]*class=\"[^\"]*\\bmuted\\b[^\"]*\"");

    @Test
    @DisplayName("nessuna testata di pagina ha un paragrafo grigio sciolto")
    void noHeaderHasALooseGreyParagraph() throws Exception {
        List<String> loose = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".html")).sorted().toList()) {
                String page = Files.readString(file, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
                Matcher header = HEADER.matcher(page);
                while (header.find()) {
                    if (GREY.matcher(header.group(1)).find()) {
                        loose.add(file.toString());
                    }
                }
            }
        }
        assertThat(loose).as("una spiegazione va nel «?», un dato della pagina è page-top-meta").isEmpty();
    }

    @Test
    @DisplayName("la guardia vede il paragrafo grigio in una testata, e lascia passare la riga del dato")
    void theGuardSeesTheGrey() {
        String grey = "<header class=\"page-top\"><h1>Peso</h1><p class=\"muted\" th:text=\"#{x}\">x</p></header>";
        String meta = "<header class=\"page-top\"><h1>Peso</h1><p class=\"page-top-meta\" th:text=\"${d}\">x</p></header>";
        Matcher one = HEADER.matcher(grey);
        Matcher two = HEADER.matcher(meta);
        assertThat(one.find() && GREY.matcher(one.group(1)).find()).isTrue();
        assertThat(two.find() && GREY.matcher(two.group(1)).find()).isFalse();
    }
}
