package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.BeatenRecord;
import app.myono.dto.CatalogExercise;
import app.myono.dto.MuscleMap;
import app.myono.dto.RecordRow;
import app.myono.dto.YearRecap;
import app.myono.model.RecordMeasure;
import app.myono.model.Sex;

/**
 * «Il tuo 2026» rendered from the real template (27/12): a wrong expression cuts the page with status 200, and here the page is
 * read for a full year and for one with the days alone, in both languages.
 */
class TheYearRecapRendersTest {

    private static final int[] DAYS = {11, 9, 14, 17, 19, 16, 12, 10, 18, 22, 21, 18};

    private static final List<YearRecap.Discipline> SPORTS = List.of(new YearRecap.Discipline("STRENGTH", 94, 47, 0),
            new YearRecap.Discipline("RUNNING", 71, 35, 47), new YearRecap.Discipline("WALKING", 24, 12, 82),
            new YearRecap.Discipline("SWIMMING", 11, 6, 94), new YearRecap.Discipline(null, 1, 0, 100));

    private static List<YearRecap.Month> months(int[] days) {
        List<YearRecap.Month> months = new ArrayList<>();
        for (int i = 0; i < days.length; i++) {
            months.add(new YearRecap.Month(i + 1, days[i], days[i]));
        }
        return months;
    }

    private static BeatenRecord run(String key, String time, LocalDate day) {
        return new BeatenRecord(new RecordRow(key, null, time, day, null, null, null, RecordMeasure.TIME), BigDecimal.TEN, .03);
    }

    private static final YearRecap.Portrait CAREFUL = new YearRecap.Portrait(YearRecap.Kind.CAREFUL, 77, 2, 2, null, null,
            new YearRecap.Effort(1, List.of(2, 77, 20, 1, 0)));

    private static final LocalDate JANUARY = LocalDate.of(2026, 1, 1);

    private static final YearRecap.Totals NO_TOTALS = new YearRecap.Totals(1, 0, 1, 40, 1);

    private static YearRecap.Gym gym(int sessions, long kilos) {
        MuscleMap muscles = new MuscleMap(false, kilos, List.of(
                new MuscleMap.Group(CatalogExercise.Muscle.QUADRICEPS, 90_000, 29, "#e4141e"),
                new MuscleMap.Group(CatalogExercise.Muscle.GLUTES, 60_000, 19, "#ff7a00")));
        return new YearRecap.Gym(sessions, kilos, kilos / sessions, new YearRecap.Favourite(null, "Squat con bilanciere"), 52, muscles);
    }

    private static YearRecap full(int daysElapsed, YearRecap.Gym gym) {
        return new YearRecap(2026, Sex.MALE, JANUARY, daysElapsed, months(DAYS), SPORTS,
                List.of(new YearRecap.Distance("RUNNING", 812_000, 100), new YearRecap.Distance("WALKING", 286_000, 35),
                        new YearRecap.Distance("CYCLING", 124_000, 15), new YearRecap.Distance("SWIMMING", 56_000, 7),
                        new YearRecap.Distance(null, 6_000, 1)),
                new YearRecap.Longest("RUNNING", 24_300, LocalDate.of(2026, 10, 12)), gym,
                new YearRecap.Records(9, List.of(run("records.5k", "22:41", LocalDate.of(2026, 9, 14)),
                        run("records.10k", "47:55", LocalDate.of(2026, 10, 26)),
                        new BeatenRecord(new RecordRow(null, "Squat", "120.5 kg", LocalDate.of(2026, 11, 3), null, null,
                                new BigDecimal("120.5"), RecordMeasure.LOAD), new BigDecimal("110"), .1))),
                new YearRecap.Totals(31, 4, 5, 240, 3), CAREFUL, new YearRecap.Fitness(29, 9, 88));
    }

    private static YearRecap full() {
        return full(361, gym(94, 312_000));
    }

    /** Ten days of walking without a distance: the least the page is opened for. */
    private static YearRecap minimal() {
        return new YearRecap(2026, null, JANUARY, 365, months(new int[] {0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 4, 5}),
                List.of(new YearRecap.Discipline("WALKING", 10, 100, 0)), List.of(), null, null,
                new YearRecap.Records(0, List.of()), NO_TOTALS, null, null);
    }

    private static String page(YearRecap recap, Locale locale) {
        Map<String, Object> model = new HashMap<>();
        model.put("recap", recap);
        model.put("stories", recap.stories());
        model.put("fullScreen", true);
        return TemplatePages.view("recap/year :: main", model, locale);
    }

    private static String story(String page, String name) {
        return TemplatePages.element(page, "data-yr-story=\"" + name + "\"");
    }

    /** What is read on the screen: no tags, one space. */
    private static String words(String html) {
        return html.replaceAll("<[^>]*>", " ").replace("&#39;", "'").replaceAll("[\\s\\u00A0]+", " ").trim();
    }

    /** The numbers of the closing story, each with what it counts. */
    private static List<String> figures(String page) {
        List<String> figures = new ArrayList<>();
        Matcher figure = Pattern.compile("<b>([^<]*)</b><span>([^<]*)</span>").matcher(story(page, "end"));
        while (figure.find()) {
            figures.add(figure.group(1) + " " + figure.group(2));
        }
        return figures;
    }

    @Test
    @DisplayName("un anno pieno: nove storie, un trattino per ciascuna, e i numeri scritti in italiano")
    void aFullYearInItalian() {
        String page = page(full(), Locale.ITALIAN);

        assertThat(page.split("data-yr-story=", -1)).hasSize(10);
        assertThat(page.split("data-yr-seg", -1)).hasSize(10);
        assertThat(page).contains("data-yr-title=\"Il mio 2026\"").contains("data-yr-file=\"myono-2026.jpg\"")
                .doesNotContain("??").endsWith("</main>");
        assertThat(words(story(page, "days"))).contains("2 di 9").contains("Ti sei allenato 187 giorni Su 361 giorni dell'anno finora. Più di uno su due.")
                .contains("Ottobre è il mese più costante: 22 giorni.");
        assertThat(words(story(page, "distance"))).contains("Hai percorso 1.284 km Più di 30 maratone.").contains("Corsa 812 km").contains("Altro 6,0 km")
                .contains("L'uscita più lunga: 24,3 km (corsa, 12 ottobre).");
        assertThat(story(page, "distance")).as("la distanza e la sua unità restano sulla stessa riga").contains("24,3\u00A0km (corsa");
        assertThat(words(story(page, "gym"))).contains("Hai sollevato 312 tonnellate Pari a 52 elefanti africani × 52").contains("Quadricipiti")
                .contains("3.319 kg volume medio ad allenamento").contains("Squat con bilanciere il tuo esercizio preferito")
                .doesNotContain("52 min");
        assertThat(words(story(page, "records"))).contains("Hai superato 9 record Eccone 3:")
                .contains("22:41").contains("14 SET").contains("120,5 kg");
        assertThat(words(story(page, "intro"))).contains("Il mio 2026").contains("201 allenamenti");
        assertThat(words(story(page, "end"))).startsWith("Il mio 2026").doesNotContain("2027");
    }

    @Test
    @DisplayName("lo stesso anno in inglese, con i numeri e i mesi dell'inglese")
    void aFullYearInEnglish() {
        String page = page(full(), Locale.ENGLISH);

        assertThat(page).contains("data-yr-title=\"My 2026\"").doesNotContain("??");
        assertThat(words(story(page, "days"))).contains("You trained 187 days").contains("October is your steadiest month: 22 days.");
        assertThat(words(story(page, "distance"))).contains("You covered 1,284 km").contains("The longest one: 24.3 km (run, 12 October).");
        assertThat(words(story(page, "records"))).contains("You beat 9 records Here are 3 of them:").contains("120.5 kg");
    }

    @Test
    @DisplayName("solo i giorni: tre storie, nessuna frase su quello che non c'è, un numero solo alla fine")
    void aYearWithTheDaysAlone() {
        String page = page(minimal(), Locale.ITALIAN);

        assertThat(page.split("data-yr-story=", -1)).hasSize(4);
        assertThat(words(story(page, "intro"))).contains("in 3 storie");
        assertThat(words(story(page, "days"))).contains("Hai fatto sport per 10 giorni Su 365 giorni dell'anno.").doesNotContain("finora")
                .doesNotContain("Più di uno su due").contains("Dicembre è il mese più costante: 5 giorni.");
        assertThat(figures(page)).containsExactly("10 giorni");
        assertThat(page).doesNotContain("??").endsWith("</main>");
    }

    @Test
    @DisplayName("il 30 dicembre di un anno bisestile l'anno non è ancora finito")
    void aLeapYearHasOneMoreDay() {
        YearRecap recap = new YearRecap(2028, null, LocalDate.of(2028, 1, 1), 365, months(DAYS), List.of(), List.of(), null, null, new YearRecap.Records(0, List.of()), NO_TOTALS, null, null);
        String page = page(recap, Locale.ITALIAN);

        assertThat(words(story(page, "days"))).contains("Su 365 giorni dell'anno finora.");
    }

    private static YearRecap portrayed(Sex sex, YearRecap.Portrait portrait) {
        return new YearRecap(2026, sex, JANUARY, 365, months(DAYS), SPORTS, List.of(), null, null, new YearRecap.Records(0, List.of()),
                NO_TOTALS, portrait, null);
    }

    /** 28/12, Luca: «sei uno sportivo prudente, sei rimasto in zona 2 per il 77% degli allenamenti». */
    @Test
    @DisplayName("che sportivo sei: il tipo, la percentuale, il commento e le cinque zone")
    void whatKindOfAthlete() {
        String story = story(page(full(), Locale.ITALIAN), "portrait");
        assertThat(words(story)).contains("Sei uno sportivo prudente 77% del tuo allenamento in zona 2. Costruisci la base")
                .contains("2 Fondo lento");
        assertThat(story).contains("y=\"0\" height=\"96\"").contains("y=\"92\" height=\"4\"").doesNotContain("height=\"0\"");
        assertThat(story.split("class=\"yr-track\"", -1)).as("la pista c'è per tutte").hasSize(6);

        YearRecap.Portrait complete = new YearRecap.Portrait(YearRecap.Kind.COMPLETE, 31, 4, 4, null, null,
                new YearRecap.Effort(33, List.of(7, 30, 30, 31, 2)));
        assertThat(words(story(page(portrayed(Sex.FEMALE, complete), Locale.ITALIAN), "portrait")))
                .contains("Sei una sportiva completa 31% del tuo allenamento nella zona che hai usato di più, la 4.");
        YearRecap.Portrait hybrid = new YearRecap.Portrait(YearRecap.Kind.HYBRID, 82, 0, 0, "STRENGTH", "RUNNING", null);
        assertThat(words(story(page(portrayed(null, hybrid), Locale.ITALIAN), "portrait")))
                .contains("Il tuo stile è ibrido 82% dei tuoi allenamenti fra palestra e corsa.").doesNotContain("Zona").doesNotContain("battito");
    }

    @Test
    @DisplayName("ogni tipo ha le sue parole, nelle due lingue e per chiunque")
    void everyKindHasItsWords() {
        java.util.Set<String> said = new java.util.HashSet<>();
        for (YearRecap.Kind kind : YearRecap.Kind.values()) {
            boolean heart = kind.ordinal() <= YearRecap.Kind.COMPLETE.ordinal();
            YearRecap.Portrait portrait = new YearRecap.Portrait(kind, 60, heart ? 1 : 0, heart ? 2 : 0, heart ? null : "RUNNING",
                    heart ? null : "STRENGTH", heart ? new YearRecap.Effort(15, List.of(30, 30, 25, 10, 5)) : null);
            for (Sex sex : new Sex[] {Sex.MALE, Sex.FEMALE, null}) {
                for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
                    String words = words(story(page(portrayed(sex, portrait), locale), "portrait"));
                    assertThat(words).as(kind + " " + sex + " " + locale).doesNotContain("??").doesNotContain("{").doesNotContain("''");
                }
            }
            said.add(words(story(page(portrayed(Sex.MALE, portrait), Locale.ITALIAN), "portrait")));
        }
        assertThat(said).hasSize(YearRecap.Kind.values().length);
    }

    /** 28/12, Luca: «non mostrare mesi vuoti nel grafico». */
    @Test
    @DisplayName("chi comincia a settembre ha quattro mesi, larghi, e i giorni da settembre")
    void aYearBegunInSeptember() {
        YearRecap recap = new YearRecap(2026, Sex.FEMALE, LocalDate.of(2026, 9, 23), 96, months(DAYS).subList(8, 12), SPORTS, List.of(),
                null, null, new YearRecap.Records(0, List.of()), NO_TOTALS, null, null);
        String days = story(page(recap, Locale.ITALIAN), "days");

        assertThat(words(days)).contains("Ti sei allenata").contains("Su 96 giorni, da settembre.").doesNotContain("agosto").doesNotContain("dell'anno");
        assertThat(days.split("class=\"yr-dots\"", -1)).hasSize(5);
        assertThat(days).contains("viewBox=\"0 0 48 48\"");
        assertThat(words(story(page(recap, Locale.ENGLISH), "days"))).contains("Out of 96 days, since September.");
    }

    @Test
    @DisplayName("ogni mese ha tutti i suoi puntini dentro il disegno, quanti che siano in fila")
    void everyDotIsInsideTheDrawing() {
        for (int across : new int[] {3, 4, 6, 7}) {
            Matcher dot = Pattern.compile("M(\\d+) (\\d+)h").matcher(YearRecap.Month.dots(1, 31, across));
            int dots = 0;
            while (dot.find()) {
                dots++;
                assertThat(Integer.parseInt(dot.group(1))).isBetween(4, across * 8 - 4);
                assertThat(Integer.parseInt(dot.group(2))).isBetween(4, YearRecap.Month.height(across) - 4);
            }
            assertThat(dots).isEqualTo(31);
        }
    }

    /** Read aloud, «22 ottobre» is a date: the month comes before its days. */
    @Test
    @DisplayName("letto a voce, il mese viene prima dei suoi giorni")
    void theMonthIsReadBeforeItsDays() {
        assertThat(words(story(page(full(), Locale.ITALIAN), "days"))).contains("ottobre 22 O").doesNotContain("22 ottobre");
    }

    @Test
    @DisplayName("l'ultima storia ha i numeri dell'anno, ognuno con la sua icona")
    void theClosingNumbers() {
        assertThat(figures(page(full(), Locale.ITALIAN))).containsExactly("187 giorni", "1.284 km",
                "312 tonnellate", "9 record");
        assertThat(figures(page(full(), Locale.ENGLISH))).containsExactly("187 days", "1,284 km", "312 tonnes",
                "9 records");
        assertThat(TemplatePages.element(story(page(full(), Locale.ITALIAN), "end"), "class=\"yr-line\"").split("<li", -1)).hasSize(5);
    }

    /** 27/12, Luca: «devo poter condividere ogni schermata non solo ultima», «immagini di sfondo mancano in tante». */
    @Test
    @DisplayName("ogni storia ha la sua foto, una diversa per ognuna, e il suo Condividi con le frasi dei rifiuti")
    void everyStoryHasItsPhotoAndIsShared() {
        String page = page(full(), Locale.ITALIAN);
        java.util.Set<String> photos = new java.util.HashSet<>();
        for (String name : full().stories()) {
            String story = story(page, name);
            Matcher photo = Pattern.compile("class=\"yr-photo\"[^>]*src=\"(/img/anno/[a-z-]+\\.webp)\"").matcher(story);
            assertThat(photo.find()).as("la foto di " + name).isTrue();
            assertThat(java.nio.file.Path.of("src/main/resources/static" + photo.group(1))).exists();
            photos.add(photo.group(1));
            assertThat(TemplatePages.element(story, "data-yr-share")).as("il bottone di " + name).contains("Condividi")
                    .contains("data-story-failed=\"").contains("data-story-denied=\"").contains("data-story-unavailable=\"")
                    .contains("data-story-saved=\"").contains("data-yr-save=\"");
        }
        assertThat(photos).hasSize(full().stories().size());
    }

    private static YearRecap of(String... sports) {
        List<YearRecap.Discipline> slices = new ArrayList<>();
        for (String sport : sports) {
            slices.add(new YearRecap.Discipline(sport, 10, 100 / sports.length, slices.size() * 100 / sports.length));
        }
        List<YearRecap.Distance> distances = "SWIMMING".equals(sports[0])
                ? List.of(new YearRecap.Distance("SWIMMING", 90_000, 100)) : List.of();
        return new YearRecap(2026, null, JANUARY, 365, months(DAYS), slices, distances, null, null, new YearRecap.Records(0, List.of()), NO_TOTALS, null, null);
    }

    /** 28/12, Luca: «E se uno ha corsa, palestra e nuoto?» A swimmer was given a runner, and a runner a barbell. */
    @Test
    @DisplayName("il manifesto da condividere mostra la disciplina più allenata, la copertina la seconda")
    void thePostersAreTheAthletesOwnSports() {
        assertThat(of("SWIMMING", "STRENGTH", "RUNNING").photos()).containsEntry("end", "nuoto").containsEntry("intro", "stacco")
                .containsEntry("distance", "vasca");
        assertThat(of("STRENGTH", "HYROX", "SWIMMING").photos()).as("due discipline con la stessa foto ne fanno una")
                .containsEntry("end", "stacco").containsEntry("intro", "nuoto").containsEntry("distance", "vivo");
        assertThat(of("RUNNING", "TRAIL").photos()).as("chi corre e basta non vede un bilanciere")
                .containsEntry("end", "corsa").containsEntry("intro", "corsa");
        assertThat(of((String) null).photos()).containsEntry("end", "corsa");
        for (YearRecap recap : List.of(of("SWIMMING", "STRENGTH"), of("RUNNING"), full())) {
            assertThat(recap.photos().keySet()).containsAll(recap.stories());
            for (String photo : recap.photos().values()) {
                assertThat(java.nio.file.Path.of("src/main/resources/static/img/anno/atleta-" + photo + ".webp")).exists();
            }
        }
    }

    /** 28/12, Luca: «continuano a sembrare dati riferiti al solo muscolo citato». */
    @Test
    @DisplayName("prima i numeri dell'anno, e per ultimo il muscolo più allenato")
    void theMuscleIsReadLast() {
        String gym = words(story(page(full(), Locale.ITALIAN), "gym"));

        assertThat(gym).containsSubsequence("tonnellate", "volume medio", "esercizio preferito", "Quadricipiti il gruppo più allenato");
        assertThat(gym.substring(gym.indexOf("Quadricipiti"))).startsWith("Quadricipiti il gruppo più allenato").doesNotContain("volume").doesNotContain("esercizio");
    }

    /** 28/12, Luca: «metti una canzone di sottofondo mentre utente scorre carosello», «solo in app, non nelle condivise». */
    @Test
    @DisplayName("la musica si toglie con un bottone, e il suo file c'è")
    void theSongCanBeSilenced() {
        String page = page(full(), Locale.ITALIAN);

        assertThat(page).containsOnlyOnce("data-yr-song").contains("<audio src=\"/audio/anno-synth.mp3\" preload=\"none\" loop")
                .contains("data-yr-sound aria-pressed=\"false\" hidden aria-label=\"Musica\"");
        assertThat(java.nio.file.Path.of("src/main/resources/static/audio/anno-synth.mp3")).exists();
    }

    /** 28/12, Luca: «Manca logo myono ovunque, mettilo in bianco in alto a dx». */
    @Test
    @DisplayName("ogni storia ha il marchio in alto, bianco")
    void everyStoryHasTheLogo() throws java.io.IOException {
        String page = page(full(), Locale.ITALIAN);
        for (String name : full().stories()) {
            assertThat(story(page, name)).as(name).containsOnlyOnce("class=\"logo-mark\"");
        }
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/year-recap.css")))
                .contains(".yr-place > .logo-mark::before { background: #fff; }");
    }

    /** 28/12, Luca: «col colore della palette come quella nella carta in home, anziché gradiente giallo rosso». */
    @Test
    @DisplayName("i muscoli hanno i colori della tavolozza, come nella carta della Home")
    void theMusclesWearTheColoursOfTheHome() {
        String gym = story(page(full(), Locale.ITALIAN), "gym");

        assertThat(gym).as("dall'accento, il gruppo più allenato, verso il dettaglio")
                .contains("class=\"recovery-load is-load-10\"").contains("class=\"recovery-load is-load-7\"")
                .contains("class=\"recovery-body\"").contains("-piatta.png").doesNotContain("fill=\"#");
    }

    /** 28/12: the runner stands in front of the figures, and only the runner has been cut out of the photograph. */
    @Test
    @DisplayName("sui due manifesti c'è l'anno, e il corridore gli passa davanti")
    void theYearIsOnTheTwoPosters() {
        String page = page(full(), Locale.ITALIAN);
        assertThat(page.split("class=\"yr-year\"", -1)).hasSize(3);
        assertThat(story(page, "intro")).contains("yr-ahead").contains("/img/anno/atleta-corsa-davanti.webp");
        assertThat(story(page, "end")).contains("/img/anno/atleta-stacco.webp").doesNotContain("davanti");
        assertThat(java.nio.file.Path.of("src/main/resources/static/img/anno/atleta-corsa-davanti.webp")).exists();
    }

    /** 28/12, Luca: «Troppe misure diverse di font, crea disordine»: there were twelve. Outside them only the year and a button. */
    @Test
    @DisplayName("le parole delle storie hanno quattro misure, e nessun'altra")
    void theWordsHaveFourSizes() throws java.io.IOException {
        String sheet = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/year-recap.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        java.util.regex.Matcher rule = java.util.regex.Pattern.compile("([^{}]+)\\{[^{}]*font-size: ([^;}]+)").matcher(sheet);
        java.util.Set<String> sizes = new java.util.TreeSet<>();
        while (rule.find()) {
            if (!rule.group(1).contains(".yr-year > b") && !rule.group(1).contains(".btn")) {
                sizes.add(rule.group(2).strip());
            }
        }
        assertThat(sizes).containsExactly("var(--yr-figure)", "var(--yr-label)", "var(--yr-second)", "var(--yr-text)");
    }

    /** 28/12, Luca, on an iPhone: the words leave room for the bar at the foot, so the dark behind them reaches down as much. */
    @Test
    @DisplayName("il buio sotto le parole arriva in fondo anche dove c'è la barra dell'iPhone")
    void theDarkReachesTheEdgeOfTheGlass() throws java.io.IOException {
        String sheet = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/year-recap.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        java.util.regex.Matcher dark = java.util.regex.Pattern.compile("\\.yr-body::before \\{[^}]*?inset: ([^;]+);").matcher(sheet);
        assertThat(dark.find()).isTrue();
        assertThat(dark.group(1)).endsWith("- env(safe-area-inset-bottom, 0px))");
    }

    /** 28/12, Luca: «le icone multiple sulla distanza rompono la coerenza grafica». The sport with most kilometres speaks for all. */
    @Test
    @DisplayName("sopra ogni cifra c'è una sola icona, quella dei chilometri dello sport con più strada")
    void everyFigureHasOneSign() {
        String line = TemplatePages.element(story(page(full(), Locale.ITALIAN), "end"), "class=\"yr-line\"");
        assertThat(line.split("<svg", -1).length).isEqualTo(line.split("<li", -1).length).isEqualTo(5);
    }

    private static YearRecap with(YearRecap.Records records, YearRecap.Totals totals, YearRecap.Fitness fitness) {
        return new YearRecap(2026, Sex.FEMALE, JANUARY, 365, months(DAYS), SPORTS, List.of(), null, null, records, totals, null, fitness);
    }

    /** 28/12, Luca: workouts, weeks in a row, races, sports; «se non ci sono gare, N record battuti». */
    @Test
    @DisplayName("la copertina: allenamenti, settimane di fila, gare o record, sport")
    void theCover() {
        YearRecap.Records nine = new YearRecap.Records(9, List.of());
        assertThat(cover(with(nine, new YearRecap.Totals(31, 1, 5, 40, 1), null))).contains("31 settimane di fila").contains("1 gara")
                .contains("5 sport").doesNotContain("record");
        assertThat(cover(with(nine, new YearRecap.Totals(1, 0, 1, 40, 1), null))).contains("9 record").contains("1 sport")
                .doesNotContain("gar").doesNotContain("di fila");
        assertThat(cover(with(new YearRecap.Records(0, List.of()), NO_TOTALS, null))).doesNotContain("gar").doesNotContain("record");
    }

    private static String cover(YearRecap recap) {
        return words(TemplatePages.element(story(page(recap, Locale.ITALIAN), "intro"), "class=\"yr-line is-four\""));
    }

    private static String rank(YearRecap recap) {
        return words(story(page(recap, Locale.ITALIAN), "rank"));
    }

    /** 28/12, Luca, on «E ti muovi più del 31% degli adulti del mondo»: «Mi muovo meno del 69%? c'è qualcosa che non torna». */
    @Test
    @DisplayName("la classifica: solo confronti che dicono con chi, il migliore per primo, o niente")
    void theRank() {
        YearRecap.Records none = new YearRecap.Records(0, List.of());
        YearRecap.Totals often = new YearRecap.Totals(5, 0, 2, 400, 5);
        YearRecap.Totals enough = new YearRecap.Totals(5, 0, 2, 150, 3);
        YearRecap.Fitness fit = new YearRecap.Fitness(23, 10, 90);

        assertThat(rank(full())).contains("Sei nel top 12% degli uomini della tua età, per fitness. E ti alleni più del 63% degli uomini in Europa.");
        assertThat(rank(with(none, often, fit))).contains("Sei nel top 9% degli europei, per quanto spesso ti alleni. E per fitness nel top 10% delle donne della tua età.");
        assertThat(rank(with(none, enough, null))).contains("Ti alleni più del 71% delle donne in Europa.").doesNotContain("top");
        assertThat(with(none, enough, null).stories()).contains("rank").doesNotContain("fitness");
        assertThat(with(none, new YearRecap.Totals(5, 0, 2, 149, 4), new YearRecap.Fitness(33, 0, 68)).stories())
                .as("poco più della metà non è una classifica").contains("fitness").doesNotContain("rank");
    }

    @Test
    @DisplayName("ogni confronto ha le sue parole, nelle due lingue e per chiunque")
    void everyRankHasItsWords() {
        for (Sex sex : new Sex[] {Sex.MALE, Sex.FEMALE, null}) {
            for (int days : new int[] {3, 5}) {
                for (YearRecap.Fitness fitness : new YearRecap.Fitness[] {null, sex == null ? null : new YearRecap.Fitness(23, 10, 90)}) {
                    YearRecap recap = new YearRecap(2026, sex, JANUARY, 365, months(DAYS), SPORTS, List.of(), null, null,
                            new YearRecap.Records(0, List.of()), new YearRecap.Totals(5, 0, 2, 400, days), null, fitness);
                    for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
                        assertThat(words(story(page(recap, locale), "rank"))).as(sex + " " + days + " " + locale)
                                .contains("%").doesNotContain("??").doesNotContain("{");
                    }
                }
            }
        }
    }

    /** 28/12, Luca: «Il tuo fitness ha 35 anni non vuol dire niente». */
    @Test
    @DisplayName("l'età di fitness si chiama così, e quanto è meno della sua")
    void theFitnessAge() {
        assertThat(words(story(page(full(), Locale.ITALIAN), "fitness"))).contains("La tua età di fitness è 29 anni 9 anni meno di te.");
        YearRecap same = with(new YearRecap.Records(0, List.of()), NO_TOTALS, new YearRecap.Fitness(33, 0, 50));
        assertThat(words(story(page(same, Locale.ITALIAN), "fitness"))).contains("Proprio la tua età.");
    }

    /** 28/12, Luca: «Basta con queste spiegazioni, non metterle mai». */
    @Test
    @DisplayName("nessuna storia spiega da dove viene un numero")
    void noNumberExplainsItself() {
        String page = words(page(full(), Locale.ITALIAN));
        assertThat(page).doesNotContain("registrat").doesNotContain("esclus").doesNotContain("stimat").doesNotContain("in tutto")
                .doesNotContain("La somma").doesNotContain("record personali");
    }

    /** 28/12, Luca: «due bottoni sotto a ogni schermata». The photograph stays on the phone: a field with no name is never sent. */
    @Test
    @DisplayName("ogni storia si condivide e prende una foto dell'atleta, che non parte dal telefono")
    void everyStoryTakesTheAthletesPhotograph() {
        String page = page(full(), Locale.ITALIAN);
        for (String name : full().stories()) {
            assertThat(story(page, name)).contains("data-yr-share").contains("data-yr-pick").contains("data-yr-own")
                    .contains("Sostituisci immagine di sfondo");
            assertThat(TemplatePages.element(story(page, name), "data-yr-drop")).as("il cestino c'è solo con la sua foto")
                    .contains(" hidden").contains("aria-label=\"Rimetti l&#39;immagine originale\"");
            assertThat(story(page, name).contains("data-yr-person")).as("davanti all'anno, dove l'anno c'è")
                    .isEqualTo(story(page, name).contains("class=\"yr-year\""));
        }
        assertThat(page).doesNotContain("<form");
        Matcher field = Pattern.compile("<input[^>]*type=\"file\"[^>]*>").matcher(page);
        assertThat(field.find()).isTrue();
        assertThat(field.group()).contains("accept=\"image/*\"").doesNotContain("name=").doesNotContain("multiple");
        assertThat(field.find()).as("un campo solo").isFalse();
    }

    @Test
    @DisplayName("sotto la prima maratona e il primo elefante il paragone non c'è")
    void aComparisonNeedsAWholeOne() {
        assertThat(of("SWIMMING").marathons()).isEqualTo(2);
        assertThat(gym(1, 5_999).elephants()).isZero();
        assertThat(words(story(page(full(361, gym(1, 6_000)), Locale.ITALIAN), "gym"))).contains("Pari a un elefante africano × 1");
        assertThat(words(story(page(full(361, gym(1, 850)), Locale.ITALIAN), "gym"))).doesNotContain("elefant");
    }

    /** 27/12, Luca: a pie and not photographs, «nella parte alta della 2, non in una nuova». */
    @Test
    @DisplayName("la torta delle discipline sta nella storia dei giorni, sopra di loro, e i suoi spicchi fanno il giro intero")
    void thePieIsOnTopOfTheDays() {
        String days = story(page(full(), Locale.ITALIAN), "days");
        String pie = TemplatePages.element(days, "class=\"yr-top\"");

        assertThat(days.indexOf("yr-top")).isLessThan(days.indexOf("yr-body"));
        assertThat(words(pie)).contains("201 allenamenti").contains("Palestra 47%").contains("Corsa 35%")
                .contains("Camminata 12%").contains("Nuoto 6%").contains("Altro &lt;1%");
        assertThat(pie.split("class=\"yr-slice", -1)).as("uno spicchio sotto l'uno per cento non si disegna").hasSize(5);
        assertThat(pie).contains("stroke-dashoffset=\"0\"").contains("stroke-dashoffset=\"-47\"").contains("stroke-dashoffset=\"-94\"");

        assertThat(page(minimal(), Locale.ITALIAN)).as("una disciplina sola non ha una torta").doesNotContain("yr-top");
    }

    @Test
    @DisplayName("un mese ha un punto per ogni suo giorno, acceso per ogni giorno di allenamento")
    void aDotADay() {
        String february = story(page(full(), Locale.ITALIAN), "days").split("<li", -1)[SPORTS.size() + 2];
        Matcher rest = Pattern.compile("yr-dots-rest\"[^>]* d=\"([^\"]*)\"").matcher(february);
        Matcher lit = Pattern.compile("yr-dots-lit\"[^>]* d=\"([^\"]*)\"").matcher(february);
        assertThat(rest.find() && lit.find()).isTrue();
        assertThat(lit.group(1).split("h", -1)).hasSize(DAYS[1] + 1);
        assertThat(rest.group(1).split("h", -1)).hasSize(28 - DAYS[1] + 1);
    }

    @Test
    @DisplayName("senza chili il numero della palestra sono le sedute")
    void withoutKilosTheSessionsSpeak() {
        String fromTheWatch = page(full(361, new YearRecap.Gym(12, 0, 0, null, 52, null)), Locale.ITALIAN);
        assertThat(words(story(fromTheWatch, "gym"))).contains("Hai fatto 12 sedute in palestra.").contains("52 min in media ad allenamento")
                .doesNotContain("kg").doesNotContain("preferito");
        assertThat(figures(fromTheWatch)).as("niente chili da condividere").hasSize(3).noneMatch(one -> one.contains("tonnellate"));
    }

    /** The CSP drops an inline style in silence, and the sheet «muscoli» belongs to the page of the volume. */
    @Test
    @DisplayName("niente stile in linea, niente foglio dei muscoli, un titolo solo, e si esce dalla X")
    void thePageKeepsTheRulesOfTheHouse() {
        for (YearRecap recap : List.of(full(), minimal())) {
            String page = page(recap, Locale.ITALIAN);
            assertThat(page).doesNotContain(" style=").doesNotContain("id=\"muscoli\"");
            assertThat(page.split("<h1", -1)).hasSize(2);
            assertThat(TemplatePages.element(page, "yr-close")).contains("href=\"/dashboard\"").contains("aria-label=\"Chiudi\"");
            assertThat(TemplatePages.element(page, "data-yr-back")).startsWith("<button type=\"button\"").contains("aria-label=\"");
            assertThat(TemplatePages.element(page, "data-yr-next")).startsWith("<button type=\"button\"").contains("aria-label=\"");
        }
    }
}
