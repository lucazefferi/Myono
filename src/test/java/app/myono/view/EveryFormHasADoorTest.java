package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni indirizzo a cui una pagina manda qualcosa ha un metodo che risponde.
 *
 * <p><b>Scritta perché è successo.</b> <i>"E il tasto «tieni il precedente» non funziona."</i> Il
 * modulo postava a {@code /sessions/{id}/exercises/{id}/raise/decline}, e quel metodo nel
 * controller non c'era: c'erano il modello e il servizio, completi, e la porta no. La richiesta
 * tornava 404 e HTMX su una risposta che non è 2xx <b>non scambia niente</b> — nessun errore,
 * nessun movimento, la pagina identica a prima. È la forma di guasto più silenziosa di questa
 * applicazione, ed è già scritta in {@code CLAUDE.md} per un'altra sua faccia (un 500 su un nome di
 * frammento con i parametri).
 *
 * <p>Nessuna prova poteva accorgersene: il servizio aveva la sua ed era verde, il markup nominava
 * l'indirizzo giusto, e i due non si incontravano da nessuna parte. Questa prova è quel posto.
 *
 * <p>Confronta le <i>forme</i> degli indirizzi e non gli indirizzi: {@code ${qualcosa}} nel
 * template e {@code {qualcosa}} nella mappatura diventano lo stesso segnaposto, perché è la strada
 * a dover esistere, non l'identificatore.
 */
class EveryFormHasADoorTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final Path CONTROLLERS = Path.of("src/main/java/app/myono/controller");

    /**
     * {@code th:action}, {@code th:hx-post} e {@code formaction}: le strade con cui una pagina manda
     * qualcosa. L'ultima anche scritta dentro a un {@code th:attr}, com'e' «Costruisci il programma»
     * nel foglio delle date (25/09): un bottone che manda lo stesso modulo a un secondo indirizzo e'
     * una porta come le altre, e la prima stesura di questa prova non la vedeva.
     */
    private static final Pattern POSTED = Pattern.compile(
            "th:(?:action|hx-post|formaction)=\"@\\{([^\"]*)\\}\""
                    + "|(?<![\\w:-])formaction=@\\{([^}]*)\\}", Pattern.DOTALL);

    /** L'indirizzo trovato, qualunque delle due forme l'abbia scritto. */
    private static String urlOf(Matcher posted) {
        return posted.group(1) != null ? posted.group(1) : posted.group(2);
    }

    /**
     * {@code @PostMapping("…")}, {@code @GetMapping("…")} e il {@code @RequestMapping} nudo; e un elenco di indirizzi,
     * {@code @PostMapping({"…", "…"})}, che la prima stesura non vedeva (25/10, «Modifica» delle analisi con l'indirizzo
     * di prima accanto).
     */
    private static final Pattern MAPPED = Pattern.compile(
            "@(?:Post|Get|Put|Delete|Request)Mapping\\(\\s*(?:value\\s*=\\s*)?(?:\"([^\"]+)\"|\\{\\s*((?:\"[^\"]*\"\\s*,?\\s*)+)\\})");

    /** Gli indirizzi di una mappatura, uno o un elenco. */
    private static List<String> mappedUrls(Matcher mapping) {
        if (mapping.group(1) != null) {
            return List.of(mapping.group(1));
        }
        List<String> urls = new java.util.ArrayList<>();
        Matcher quoted = Pattern.compile("\"([^\"]+)\"").matcher(mapping.group(2));
        while (quoted.find()) {
            urls.add(quoted.group(1));
        }
        return urls;
    }

    /** Un pezzo di indirizzo scritto dal template: {@code ' + ${x.id()} + '}. */
    private static final Pattern GLUED = Pattern.compile("'\\s*\\+\\s*\\$\\{[^}]*\\}\\s*\\+\\s*'");

    /** E lo stesso quando chiude l'indirizzo invece di stare in mezzo. */
    private static final Pattern TAIL = Pattern.compile("'\\s*\\+\\s*\\$\\{[^}]*\\}\\s*$");

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Path> filesUnder(Path root, String suffix) {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(p -> p.toString().endsWith(suffix)).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * La forma di un indirizzo: ogni pezzo variabile diventa lo stesso segnaposto, così
     * {@code '/sessions/' + ${workout.id()} + '/finish'} e {@code /sessions/{sessionId}/finish} si
     * riconoscono.
     */
    private static String shape(String url) {
        String clean = String.join(" ", url.trim().split("\\s+"));
        // I parametri in coda - @{...(page=${page})} - non fanno parte della strada.
        int query = clean.indexOf("}(");
        if (query < 0) {
            query = clean.lastIndexOf("(");
            // Dopo una stringa ('/piani/' + ...) o dopo un indirizzo scritto per intero (/plans/import(ritorno=...)).
            if (query > 0 && clean.indexOf(')', query) > 0
                    && (clean.charAt(query - 1) == '\'' || clean.substring(0, query).matches("/[\\w/-]*"))) {
                clean = clean.substring(0, query);
            }
        }
        clean = GLUED.matcher(clean).replaceAll("/{}/");
        clean = TAIL.matcher(clean).replaceAll("/{}");
        clean = clean.replace("'", "").replaceAll("\\{[^}]*\\}", "{}");
        clean = clean.replaceAll("/{2,}", "/");
        return clean.endsWith("/") && clean.length() > 1
                ? clean.substring(0, clean.length() - 1) : clean;
    }

    @Test
    @DisplayName("nessun modulo posta a un indirizzo che non esiste")
    void everyPostedUrlIsMapped() {
        Set<String> doors = new LinkedHashSet<>();
        for (Path controller : filesUnder(CONTROLLERS, ".java")) {
            Matcher mapping = MAPPED.matcher(read(controller));
            while (mapping.find()) {
                mappedUrls(mapping).forEach(url -> doors.add(shape(url)));
            }
        }
        // Il controller REST delle attività ha il prefisso sulla classe; qui interessano le pagine.
        doors.add(shape("/api/activities"));
        // E /logout non lo serve un controller: lo serve Spring Security, che monta il suo filtro.
        // Scritto qui e non saltato in silenzio: un elenco di eccezioni che si legge e' la
        // differenza fra "questa prova sa una cosa" e "questa prova ne ignora un'altra".
        doors.add("/logout");
        // E /profile/{part} risponde solo ai fogli del profilo, gli altri nomi sono un 404 (taglio 9,
        // 27/09): la porta vera e' l'elenco dell'enum, non il segnaposto, che qui accetterebbe tutto.
        doors.remove(shape("/profile/{part}"));
        for (app.myono.controller.ProfileSheet sheet : app.myono.controller.ProfileSheet.values()) {
            doors.add("/profile/" + sheet.id());
        }
        // And /persone/p/{code}/{act} answers only the five words of the acts (13/12); any other is a 404.
        doors.remove(shape("/persone/p/{code}/{act}"));
        for (String act : app.myono.controller.PeopleController.actWords()) {
            doors.add("/persone/p/{}/" + act);
        }

        Set<String> orphans = new LinkedHashSet<>();
        for (Path template : filesUnder(TEMPLATES, ".html")) {
            String markup = read(template).replaceAll("(?s)<!--.*?-->", "");
            Matcher posted = POSTED.matcher(markup);
            while (posted.find()) {
                String shape = shape(urlOf(posted));
                if (!shape.startsWith("/") || doors.contains(shape)) {
                    continue;
                }
                orphans.add(shape + "  (" + TEMPLATES.relativize(template) + ")");
            }
        }

        assertThat(orphans)
                .as("questi indirizzi sono scritti in una pagina e non li riceve nessuno: "
                        + "HTMX non scambia su un 404, quindi a schermo non succede niente")
                .isEmpty();
    }

    /** La guardia vede ogni grafia che promette di vedere: una guardia su un'assenza fallisce aperta. */
    @Test
    @DisplayName("la guardia vede action, hx-post e formaction, anche dentro th:attr")
    void theGuardSeesEverySpelling() {
        for (String markup : List.of(
                "<form th:action=\"@{/programma/elimina}\">",
                "<form th:hx-post=\"@{/programma/elimina}\">",
                "<button th:formaction=\"@{/programma/elimina}\">",
                "<button th:attr=\"formaction=@{/programma/elimina}, data-saving-label=#{x}\">")) {
            Matcher posted = POSTED.matcher(markup);
            assertThat(posted.find()).as(markup).isTrue();
            assertThat(shape(urlOf(posted))).as(markup).isEqualTo("/programma/elimina");
        }
        Matcher both = MAPPED.matcher("@PostMapping({\"/a/{id}/modifica\", \"/a/{id}/nome\"})");
        assertThat(both.find()).isTrue();
        assertThat(mappedUrls(both)).as("un elenco di indirizzi").containsExactly("/a/{id}/modifica", "/a/{id}/nome");
        Matcher one = MAPPED.matcher("@PostMapping(value = \"/a\")");
        assertThat(one.find()).isTrue();
        assertThat(mappedUrls(one)).containsExactly("/a");
        assertThat(POSTED.matcher("<button data-formaction=@{/x}>").find())
                .as("un data- che finisce per formaction non e' una porta")
                .isFalse();
    }
}
