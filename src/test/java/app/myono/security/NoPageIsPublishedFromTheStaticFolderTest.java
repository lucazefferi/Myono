package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Nessuna pagina sotto {@code static/}: {@code /js/**}, {@code /css/**} e gli altri file statici si aprono senza accesso
 * ({@code SecurityConfig}), e una pagina li' e' pubblicata a chiunque, fuori dal layout, dalla CSP delle pagine e dai
 * controlli di sicurezza. La pagina di prova della vibrazione ({@code /js/haptic-test.html}, 29/09) e' rimasta in
 * produzione per dodici giorni con la scritta «provvisoria» (scan S-266, tolta nel lotto 1b dei moduli in esecuzione).
 * Una pagina sta in {@code templates/}, con il suo controller.
 *
 * <p>Un elenco dei tipi che la cartella porta, non di quelli vietati: con «niente .html» la stessa pagina rimessa come
 * {@code .htm} o {@code .xhtml} passava (revisione di sicurezza del lotto 1b). E un SVG e' un documento anche lui: aperto
 * da solo esegue i suoi script.
 */
class NoPageIsPublishedFromTheStaticFolderTest {

    /**
     * Quello che la cartella statica porta. Un tipo nuovo si aggiunge qui, sapendo che si pubblica a chiunque. Dal 23/12
     * {@code bin}: il corpo in 3D della sagoma del recupero, una superficie con licenza CC BY, che il browser non apre come
     * pagina (parte come {@code application/octet-stream}).
     */
    private static final Set<String> SERVED = Set.of("css", "js", "png", "webp", "svg", "woff2", "ico", "json", "bin", "mp3");

    /** Un SVG che fa qualcosa da solo: uno script, un gestore di evento, un pezzo di HTML dentro. */
    private static final Pattern ACTIVE_SVG = Pattern.compile("<script|\\son[a-z]+\\s*=|<foreignObject",
            Pattern.CASE_INSENSITIVE);

    private static String extension(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static List<Path> staticFiles() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources/static"))) {
            // CLAUDE.md non entra nel jar (pom.xml, <exclude>**/CLAUDE.md</exclude>): non si pubblica.
            return files.filter(Files::isRegularFile)
                    .filter(file -> !file.getFileName().toString().equals("CLAUDE.md"))
                    .toList();
        }
    }

    @Test
    @DisplayName("sotto static/ ci sono solo i tipi che la cartella porta: nessuna pagina, in nessuna grafia")
    void onlyServedTypesUnderStatic() throws IOException {
        assertThat(staticFiles()).filteredOn(file -> !SERVED.contains(extension(file))).isEmpty();
    }

    @Test
    @DisplayName("nessun SVG sotto static/ ha uno script, un gestore di evento o un pezzo di HTML")
    void noSvgDoesAnythingByItself() throws IOException {
        for (Path file : staticFiles()) {
            if (extension(file).equals("svg")) {
                assertThat(ACTIVE_SVG.matcher(Files.readString(file)).find()).as(file.toString()).isFalse();
            }
        }
    }

    @Test
    @DisplayName("la guardia degli SVG vede ogni forma che promette, e lascia passare un disegno")
    void theGuardSeesEverySpelling() {
        for (String active : List.of("<svg><script>alert(1)</script></svg>", "<svg><SCRIPT src=x></SCRIPT></svg>",
                "<svg onload=\"x()\"></svg>", "<svg><g onclick = 'x()'/></svg>", "<svg><foreignObject/></svg>")) {
            assertThat(ACTIVE_SVG.matcher(active).find()).as(active).isTrue();
        }
        assertThat(ACTIVE_SVG.matcher("<svg viewBox=\"0 0 24 24\"><path d=\"M0 0h24\" stroke-linecap=\"round\"/></svg>")
                .find()).isFalse();
    }
}
