package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il prodotto si chiama myono, e lo dice ovunque una persona possa leggerlo.
 *
 * <p><b>Dal 09/11 i nomi di prima sono due</b> (Luca: <i>«Adesso parte il rebranding, Miono è il nuovo nome dell'app e deve
 * essere il nuovo logo dappertutto [...] sostituiscilo ovunque»</i>): Koræi e Hybrx. Dal 12/11 Hybrx è uscito anche dai
 * nomi interni (il package, i cookie, le funzioni, le chiavi); resta dove deve poter essere ancora riconosciuto - il cookie
 * {@code hybrx-remember} e il plugin {@code HybrxHealth} di chi non ha aggiornato, il dominio {@code hybrx.it}, la colonna
 * {@code hybrx_wrote} e gli id del catalogo (docs/lavoro/REBRANDING.md §3.2) - e nei
 * commenti, che raccontano com'era: quindi la guardia di Hybrx guarda la parola intera e maiuscola, fuori dai commenti, anche
 * nelle stringhe del codice Java, dove stanno i prompt («You are Hybrx») che fanno dire al coach come si chiama.
 *
 * <p>Il nome precedente e' sopravvissuto al rinominio in sedici stringhe dei due dizionari, ed e'
 * rimasto li' per settimane: nei file {@code .properties} era scritto con la sequenza di escape
 * {@code Kor\u00E6i}, quindi nessuna ricerca del nome in chiaro lo trovava. Si vedeva solo a
 * schermo — <i>"Koræi is writing…"</i> sotto una barra che dice Hybrx — e si e' visto per caso.
 *
 * <p>Da qui un controllo meccanico invece di un'altra ricerca a mano: cerca la sequenza di escape,
 * che e' la forma in cui il nome si nascondeva, oltre alle due scritture in chiaro.
 *
 * <p><b>E senza guardare le maiuscole</b> (24/10, Luca: <i>«Sistema questo refuso»</i>, sul disclaimer di «Obiettivi»):
 * {@code KORÆI}, tutto maiuscolo e con l'escape in minuscolo, e' passato davanti a questa prova, che confrontava le
 * tre forme lettera per lettera.
 *
 * <p>Le migrazioni sono escluse apposta e non per dimenticanza. Due commenti di {@code V44} e
 * {@code V51} nominano il prodotto come si chiamava quando sono state scritte, ed e' corretto che
 * restino: una migrazione applicata e' immutabile, commenti compresi — cambiarne uno cambia il
 * checksum e l'applicazione non parte piu'. Non le legge nessun atleta.
 */
class ProductNameTest {

    /**
     * Le forme in cui il nome vecchio puo' presentarsi: due in chiaro e due nascoste - la seconda e' la Æ maiuscola, che e' un
     * altro carattere ({@code Æ} e non {@code æ}): KORÆI nel disclaimer di «Obiettivi», fino al 24/10.
     */
    private static final List<String> GONE = List.of("Koraei", "Koræi", "Kor\\u00E6i", "Kor\\u00C6i");

    /** Dove una persona legge davvero: dizionari, pagine, script e fogli di stile. */
    private static final List<Path> ROOTS = List.of(
            Path.of("src/main/resources/messages.properties"),
            Path.of("src/main/resources/messages_it.properties"),
            Path.of("src/main/resources/templates"),
            Path.of("src/main/resources/static"));

    private static List<Path> readable() throws IOException {
        List<Path> files = new ArrayList<>();
        for (Path root : ROOTS) {
            if (Files.isRegularFile(root)) {
                files.add(root);
                continue;
            }
            try (Stream<Path> walk = Files.walk(root)) {
                walk.filter(Files::isRegularFile)
                        .filter(p -> {
                            String name = p.getFileName().toString();
                            return name.endsWith(".html") || name.endsWith(".js")
                                    || name.endsWith(".css") || name.endsWith(".json");
                        })
                        .forEach(files::add);
            }
        }
        return files;
    }

    @Test
    @DisplayName("il nome precedente non compare da nessuna parte che un atleta possa leggere")
    void theOldNameIsGone() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : readable()) {
            String old = oldNameIn(Files.readString(file, StandardCharsets.UTF_8));
            if (old != null) {
                offenders.add(file + " -> " + old);
            }
        }

        assertThat(offenders)
                .as("nei .properties si nasconde come sequenza di escape, che nessuna ricerca del"
                        + " nome in chiaro trova")
                .isEmpty();
    }

    /** La forma del nome vecchio trovata nel testo, o {@code null}: senza guardare le maiuscole, ne' del nome ne' dell'escape. */
    static String oldNameIn(String content) {
        String lower = content.toLowerCase(java.util.Locale.ROOT);
        return GONE.stream().filter(old -> lower.contains(old.toLowerCase(java.util.Locale.ROOT))).findFirst().orElse(null);
    }

    @Test
    @DisplayName("la guardia vede ogni grafia del nome vecchio, e lascia passare il nome nuovo")
    void theGuardSeesEverySpelling() {
        for (String spelling : List.of("Koraei", "KORAEI", "Koræi", "KORÆI", "Kor\\u00E6i", "KOR\\u00c6I", "kor\\u00e6i")) {
            assertThat(oldNameIn("x=" + spelling + " non offre")).as(spelling).isNotNull();
        }
        assertThat(oldNameIn("x=Myono non offre consigli")).isNull();
    }

    /**
     * Hybrx come parola che si legge: maiuscola, intera, non attaccata a un trattino o a un punto ({@code X-Hybrx-Ahead},
     * {@code app.myono}) ne' a un altro nome ({@code HybrxHealth}, {@code HybrxApp}).
     */
    private static final java.util.regex.Pattern HYBRX =
            java.util.regex.Pattern.compile("(?<![\\w.\\-])(Hybrx|HYBRX)(?![\\w\\-])");

    /** Il testo senza i commenti, che raccontano com'era e devono poterlo nominare: secondo il tipo di file. */
    static String withoutComments(String name, String content) {
        if (name.endsWith(".properties")) {
            // Le sequenze di escape si sciolgono prima: «\\u00ABHybrx» ha una B davanti al nome, che la guardia leggerebbe
            // come un altro nome, ed e' proprio la forma in cui Koraei si e' nascosto per settimane.
            java.util.regex.Matcher escape = java.util.regex.Pattern.compile("\\\\u([0-9a-fA-F]{4})")
                    .matcher(content.replaceAll("(?m)^\\s*[#!].*$", ""));
            return escape.replaceAll(m -> java.util.regex.Matcher.quoteReplacement(
                    String.valueOf((char) Integer.parseInt(m.group(1), 16))));
        }
        if (name.endsWith(".html")) {
            return content.replaceAll("(?s)<!--.*?-->", "");
        }
        return content.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)(^|[^:\\\\\"'])//.*$", "$1");
    }

    /**
     * L'accordo dei tester dice Hybrx apposta: la versione 1 e' il testo firmato da chi c'era fino al 09/11, e resta com'era;
     * la 2, da rifirmare, dice in cima che e' per il rebranding e chiama l'app «Myono, gia' denominata Hybrx».
     */
    private static final Path SIGNED_NDA = Path.of("src/main/resources/templates/fragments/tester-nda.html");

    /**
     * Le informative e i termini dicono una volta come si chiamava l'app (dalla privacy 1.27 e dai termini 1.2): chi ha accettato la
     * versione di prima deve poter riconoscere il servizio. Quella frase, e nessun'altra.
     */
    private static final Path LEGAL = Path.of("src/main/resources/templates/legal");
    private static final String RENAME_NOTE = "<strong>Hybrx</strong>";

    /** Hybrx dove lo si legge, o {@code null}. */
    static String hybrxIn(String name, String content) {
        java.util.regex.Matcher m = HYBRX.matcher(withoutComments(name, content));
        return m.find() ? m.group() : null;
    }

    @Test
    @DisplayName("Hybrx non compare piu' dove un atleta lo legge, ne' nei prompt che fanno parlare il coach")
    void hybrxIsGone() throws IOException {
        List<Path> files = new ArrayList<>(readable());
        try (Stream<Path> walk = Files.walk(Path.of("src/main/java"))) {
            walk.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
        }
        List<String> offenders = new ArrayList<>();
        for (Path file : files) {
            if (file.endsWith(SIGNED_NDA)) {
                continue;
            }
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (file.startsWith(LEGAL)) {
                text = text.replace(RENAME_NOTE, "");
            }
            String found = hybrxIn(file.getFileName().toString(), text);
            if (found != null) {
                offenders.add(file + " -> " + found);
            }
        }
        assertThat(offenders).as("il nome dell'app e' Myono dal 09/11").isEmpty();
    }

    /**
     * Un indirizzo con il nome di prima: la casella {@code info@hybrx.it} e l'account Instagram {@code @hybrx}. Il 12/11
     * Luca ha creato {@code info@myono.it} e l'account {@code @myono_app}, e della casella vecchia ha detto: <i>«Deve
     * sparire da front end, poi sparirà anche da Aruba»</i>. Quindi nessuna pagina, nessuna frase e nessun valore di
     * riserva della configurazione li nomina più; i commenti sì, perché raccontano com'era.
     */
    private static final java.util.regex.Pattern OLD_ADDRESS =
            java.util.regex.Pattern.compile("(?:@|&#64;|&#x40;)hybrx", java.util.regex.Pattern.CASE_INSENSITIVE);

    /**
     * Oltre alle pagine: i file della configurazione, perché un valore di riserva scritto qui è quello che la produzione
     * mostra se Railway non ne dà un altro; e gli script dell'app nativa, che scrivono i testi dei permessi e la pagina
     * offline (la revisione del 12/11 ha notato che la guardia non li leggeva).
     */
    private static final List<Path> SETTINGS = List.of(
            Path.of("src/main/resources/application.properties"),
            Path.of("src/main/resources/application-prod.properties"),
            Path.of("src/main/resources/application-local.properties"),
            Path.of("mobile/scripts/configure.mjs"),
            Path.of("mobile/scripts/prepare.mjs"));

    /** L'indirizzo di prima dove lo si legge, o {@code null}. */
    static String oldAddressIn(String name, String content) {
        java.util.regex.Matcher m = OLD_ADDRESS.matcher(withoutComments(name, content));
        return m.find() ? m.group() : null;
    }

    @Test
    @DisplayName("la casella e l'account Instagram di prima non si leggono piu': ne' nelle pagine, ne' nei valori della configurazione")
    void theOldAddressesAreGone() throws IOException {
        List<Path> files = new ArrayList<>(readable());
        for (Path settings : SETTINGS) {
            if (Files.isRegularFile(settings)) {
                files.add(settings);
            }
        }
        try (Stream<Path> walk = Files.walk(Path.of("src/main/java"))) {
            walk.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
        }
        List<String> offenders = new ArrayList<>();
        for (Path file : files) {
            String found = oldAddressIn(file.getFileName().toString(), Files.readString(file, StandardCharsets.UTF_8));
            if (found != null) {
                offenders.add(file + " -> " + found);
            }
        }
        assertThat(offenders).as("dal 12/11 si scrive a info@myono.it e si tagga @myono_app").isEmpty();
    }

    @Test
    @DisplayName("la guardia degli indirizzi vede la casella e l'account di prima, e lascia passare quelli nuovi e i commenti")
    void theAddressGuardSeesBoth() {
        assertThat(oldAddressIn("a.properties", "app.tester.instagram=${TESTER_INSTAGRAM:@hybrx}")).isNotNull();
        assertThat(oldAddressIn("a.html", "<a href=\"mailto:info@Hybrx.it\">scrivici</a>")).isNotNull();
        assertThat(oldAddressIn("a.html", "<p>info&#64;hybrx.it</p>")).as("scritto come entità HTML").isNotNull();
        assertThat(oldAddressIn("a.properties", "# era @hybrx fino al 12/11\napp.tester.instagram=${TESTER_INSTAGRAM:@myono_app}"))
                .isNull();
        assertThat(oldAddressIn("a.html", "<a href=\"mailto:info@myono.it\">scrivici</a>")).isNull();
    }

    /**
     * «Myono» nelle scritte si scrive con la maiuscola (Luca, 09/11: <i>«Myono maiuscolo nelle scritte»</i>); minuscolo resta
     * il logo, che e' un disegno, e i nomi dei file ({@code myono-mark.svg}, {@code favicon-myono-pink-32.png},
     * {@code myono.jpg}). Il primo giro l'aveva scritto minuscolo dappertutto, come nel logo.
     */
    private static final java.util.regex.Pattern LOWER =
            java.util.regex.Pattern.compile("(?<![\\w./\\-@])myono(?![\\w\\-/@]|\\.[a-z])");

    /** «myono» minuscolo dove lo si legge come parola, o {@code null}. */
    static String lowerIn(String name, String content) {
        java.util.regex.Matcher m = LOWER.matcher(withoutComments(name, content));
        return m.find() ? m.group() : null;
    }

    @Test
    @DisplayName("Myono si legge con la maiuscola, e i nomi dei file restano minuscoli")
    void myonoIsCapitalised() throws IOException {
        List<Path> files = new ArrayList<>(readable());
        try (Stream<Path> walk = Files.walk(Path.of("src/main/java"))) {
            walk.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
        }
        List<String> offenders = new ArrayList<>();
        for (Path file : files) {
            String found = lowerIn(file.getFileName().toString(), Files.readString(file, StandardCharsets.UTF_8));
            if (found != null) {
                offenders.add(file + " -> " + found);
            }
        }
        assertThat(offenders).as("«Myono maiuscolo nelle scritte»").isEmpty();
    }

    @Test
    @DisplayName("la guardia della maiuscola vede la parola e lascia passare i file")
    void theCapitalGuardSeesTheWordOnly() {
        assertThat(lowerIn("a.properties", "chat.typing=myono sta scrivendo")).isEqualTo("myono");
        assertThat(lowerIn("a.properties", "x=Apri \\u00ABmyono propone\\u00BB")).isEqualTo("myono");
        assertThat(lowerIn("a.html", "<p>Torna a myono.</p>")).isEqualTo("myono");
        assertThat(lowerIn("A.java", "String p = \"You are myono, the coach\";")).isEqualTo("myono");

        assertThat(lowerIn("a.html", "<img src=\"/img/myono-story.png\"> <link href=\"/img/favicon-myono-pink-32.png\">")).isNull();
        assertThat(lowerIn("a.js", "a.download = \"myono.jpg\";")).isNull();
        assertThat(lowerIn("a.properties", "# myono, il logo")).isNull();
        assertThat(lowerIn("a.properties", "chat.typing=Myono sta scrivendo")).isNull();
    }

    @Test
    @DisplayName("la guardia di Hybrx vede la parola che si legge, e lascia passare i nomi interni e i commenti")
    void theHybrxGuardSeesTheWordOnly() {
        assertThat(hybrxIn("a.properties", "chat.typing=Hybrx sta scrivendo")).isEqualTo("Hybrx");
        assertThat(hybrxIn("a.properties", "x=Apri \\u00ABHybrx propone\\u00BB")).isEqualTo("Hybrx");
        assertThat(hybrxIn("a.html", "<p>Torna a Hybrx</p>")).isEqualTo("Hybrx");
        assertThat(hybrxIn("A.java", "String p = \"You are Hybrx, the coach\";")).isEqualTo("Hybrx");
        assertThat(hybrxIn("A.java", "String h = \"HOW HYBRX DECIDES\";")).isEqualTo("HYBRX");

        assertThat(hybrxIn("a.properties", "# Hybrx te la scrive, si diceva")).isNull();
        assertThat(hybrxIn("a.html", "<!--/* il marchio di Hybrx */-->")).isNull();
        assertThat(hybrxIn("a.js", "var p = Plugins.HybrxHealth; h['X-Hybrx-Before'] = '1'; // Hybrx")).isNull();
        assertThat(hybrxIn("A.java", "package app.myono; plan.markWrittenByHybrx(); /* Hybrx */")).isNull();
        assertThat(hybrxIn("a.properties", "story.foot.brand=hybrx.it")).isNull();
    }

    @Test
    @DisplayName("e i due dizionari il nome nuovo lo dicono davvero")
    void andTheNewOneIsThere() throws IOException {
        // Senza questa meta' i test sopra passerebbero anche su due dizionari vuoti.
        assertThat(Files.readString(Path.of("src/main/resources/messages.properties")))
                .contains("Myono");
        assertThat(Files.readString(Path.of("src/main/resources/messages_it.properties")))
                .contains("Myono");
    }
}
