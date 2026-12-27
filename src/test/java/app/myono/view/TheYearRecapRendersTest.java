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
import app.myono.dto.HeartRateZone;
import app.myono.dto.MuscleMap;
import app.myono.dto.PhoneHistoryView;
import app.myono.dto.RecordRow;
import app.myono.dto.YearRecap;
import app.myono.model.RecordMeasure;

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

    private static PhoneHistoryView.Point resting(int month, String value) {
        return new PhoneHistoryView.Point(LocalDate.of(2026, month, 1), 20, new BigDecimal(value), null);
    }

    private static BeatenRecord run(String key, String time, LocalDate day) {
        return new BeatenRecord(new RecordRow(key, null, time, day, null, null, null, RecordMeasure.TIME), BigDecimal.TEN, .03);
    }

    private static YearRecap.Heart heart(int months) {
        List<PhoneHistoryView.Point> resting = new ArrayList<>();
        for (int month = 12 - months + 1; month <= 12; month++) {
            resting.add(resting(month, String.valueOf(70 - month)));
        }
        return new YearRecap.Heart(763_200, 140, List.of(new HeartRateZone(1, 95, 22), new HeartRateZone(2, 114, 39),
                new HeartRateZone(3, 133, 21), new HeartRateZone(4, 152, 13), new HeartRateZone(5, 171, 5)), resting);
    }

    private static YearRecap.Gym gym(int sessions, int withSets, long kilos) {
        MuscleMap muscles = new MuscleMap(false, kilos, List.of(
                new MuscleMap.Group(CatalogExercise.Muscle.QUADRICEPS, 90_000, 29, "#e4141e"),
                new MuscleMap.Group(CatalogExercise.Muscle.GLUTES, 60_000, 19, "#ff7a00")));
        return new YearRecap.Gym(sessions, withSets, kilos, 2140, 52, muscles);
    }

    private static YearRecap full(int daysElapsed, YearRecap.Gym gym, YearRecap.Heart heart) {
        return new YearRecap(2026, daysElapsed, months(DAYS), SPORTS,
                List.of(new YearRecap.Distance("RUNNING", 812_000, 100), new YearRecap.Distance("WALKING", 286_000, 35),
                        new YearRecap.Distance("CYCLING", 124_000, 15), new YearRecap.Distance("SWIMMING", 56_000, 7),
                        new YearRecap.Distance(null, 6_000, 1)),
                new YearRecap.Longest("RUNNING", 24_300, LocalDate.of(2026, 10, 12)), gym, heart,
                new YearRecap.Records(9, List.of(run("records.5k", "22:41", LocalDate.of(2026, 9, 14)),
                        run("records.10k", "47:55", LocalDate.of(2026, 10, 26)),
                        new BeatenRecord(new RecordRow(null, "Squat", "120.5 kg", LocalDate.of(2026, 11, 3), null, null,
                                new BigDecimal("120.5"), RecordMeasure.LOAD), new BigDecimal("110"), .1))));
    }

    private static YearRecap full() {
        return full(361, gym(94, 94, 312_000), heart(12));
    }

    /** Ten days of walking without a distance: the least the page is opened for. */
    private static YearRecap minimal() {
        return new YearRecap(2026, 365, months(new int[] {0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 4, 5}),
                List.of(new YearRecap.Discipline("WALKING", 10, 100, 0)), List.of(), null, null, null,
                new YearRecap.Records(0, List.of()));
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
        return html.replaceAll("<[^>]*>", " ").replace("&#39;", "'").replaceAll("\\s+", " ").trim();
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
    @DisplayName("un anno pieno: sette storie, un trattino per ciascuna, e i numeri scritti in italiano")
    void aFullYearInItalian() {
        String page = page(full(), Locale.ITALIAN);

        assertThat(page.split("data-yr-story=", -1)).hasSize(8);
        assertThat(page.split("data-yr-seg", -1)).hasSize(8);
        assertThat(page).contains("data-yr-title=\"Il tuo 2026\"").contains("data-yr-file=\"myono-2026.jpg\"")
                .doesNotContain("??").endsWith("</main>");
        assertThat(words(story(page, "days"))).contains("2 di 7").contains("Su 361 giorni dell'anno finora. Più di uno su due.")
                .contains("Ottobre è il mese più costante: 22 giorni.");
        assertThat(words(story(page, "distance"))).contains("1.284 km").contains("Corsa 812 km").contains("Altro 6,0 km")
                .contains("L'uscita più lunga: 24,3 km (corsa, 12 ottobre).");
        assertThat(words(story(page, "gym"))).contains("312 tonnellate Il peso sollevato in 94 sedute.").contains("Quadricipiti")
                .contains("2.140 serie").contains("52 min a seduta");
        assertThat(words(story(page, "heart"))).contains("212 ore").contains("Con il battito registrato, in 140 allenamenti.")
                .contains("Zona 2 - Fondo lento 39%").contains("Battito a riposo: 69 in gennaio, 58 in dicembre.");
        assertThat(words(story(page, "records"))).contains("Record personali battuti nel 2026. Eccone 3:")
                .contains("22:41").contains("14 SET").contains("120,5 kg");
        assertThat(words(story(page, "end"))).contains("Ci vediamo nel 2027.");
    }

    @Test
    @DisplayName("lo stesso anno in inglese, con i numeri e i mesi dell'inglese")
    void aFullYearInEnglish() {
        String page = page(full(), Locale.ENGLISH);

        assertThat(page).contains("data-yr-title=\"Your 2026\"").doesNotContain("??");
        assertThat(words(story(page, "days"))).contains("October is your steadiest month: 22 days.");
        assertThat(words(story(page, "distance"))).contains("1,284 km").contains("The longest one: 24.3 km (run, 12 October).");
        assertThat(words(story(page, "heart"))).contains("Resting heart rate: 69 in January, 58 in December.");
        assertThat(words(story(page, "records"))).contains("Personal records beaten in 2026.").contains("120.5 kg");
    }

    @Test
    @DisplayName("solo i giorni: tre storie, nessuna frase su quello che non c'è, un numero solo alla fine")
    void aYearWithTheDaysAlone() {
        String page = page(minimal(), Locale.ITALIAN);

        assertThat(page.split("data-yr-story=", -1)).hasSize(4);
        assertThat(words(story(page, "intro"))).contains("in 3 storie");
        assertThat(words(story(page, "days"))).contains("Su 365 giorni dell'anno.").doesNotContain("finora")
                .doesNotContain("Più di uno su due").contains("Dicembre è il mese più costante: 5 giorni.");
        assertThat(figures(page)).containsExactly("10 giorni in movimento");
        assertThat(words(story(page, "end"))).as("l'anno è finito").contains("Buon 2027.").doesNotContain("Ci vediamo");
        assertThat(page).doesNotContain("??").endsWith("</main>");
    }

    @Test
    @DisplayName("il 30 dicembre di un anno bisestile l'anno non è ancora finito")
    void aLeapYearHasOneMoreDay() {
        YearRecap recap = new YearRecap(2028, 365, months(DAYS), List.of(), List.of(), null, null, null, new YearRecap.Records(0, List.of()));
        String page = page(recap, Locale.ITALIAN);

        assertThat(words(story(page, "days"))).contains("Su 365 giorni dell'anno finora.");
        assertThat(words(story(page, "end"))).contains("Ci vediamo nel 2029.").doesNotContain("Buon 2029.");
    }

    @Test
    @DisplayName("una zona con poco tempo ha comunque un pezzo di barra, una senza tempo no")
    void aSmallZoneIsStillSeen() {
        YearRecap.Heart heart = new YearRecap.Heart(763_200, 140,
                List.of(new HeartRateZone(1, 95, 98), new HeartRateZone(2, 114, 2), new HeartRateZone(3, 133, 0)), List.of());
        String story = story(page(full(361, gym(94, 94, 312_000), heart), Locale.ITALIAN), "heart");

        assertThat(story).contains("width=\"98%\"").containsOnlyOnce("width=\"3%\"");
        assertThat(story.split("class=\"yr-track\"", -1)).as("la pista c'è per tutte").hasSize(4);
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
        assertThat(figures(page(full(), Locale.ITALIAN))).containsExactly("187 giorni in movimento", "1.284 km",
                "312 tonnellate sollevate", "9 record battuti");
        assertThat(figures(page(full(), Locale.ENGLISH))).containsExactly("187 active days", "1,284 km", "312 tonnes lifted",
                "9 records beaten");
        assertThat(TemplatePages.element(story(page(full(), Locale.ITALIAN), "end"), "is-pairs").split("<svg", -1)).hasSize(5);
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
        assertThat(story(page, "end")).contains("href=\"/dashboard\"");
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
    @DisplayName("i chili dicono da quante sedute vengono, e senza chili il numero sono le sedute")
    void theKilosSayWhereTheyComeFrom() {
        assertThat(words(story(page(full(361, gym(94, 60, 312_000), null), Locale.ITALIAN), "gym")))
                .contains("Il peso sollevato in 60 sedute registrate nell'app, su 94 in tutto.");
        assertThat(words(story(page(full(361, gym(1, 1, 850), null), Locale.ITALIAN), "gym")))
                .contains("850 kg Il peso sollevato in 1 seduta.");

        String fromTheWatch = page(full(361, new YearRecap.Gym(12, 0, 0, 0, null, null), null), Locale.ITALIAN);
        assertThat(words(story(fromTheWatch, "gym"))).contains("12 Sedute in palestra.").doesNotContain("serie").doesNotContain("0 kg");
        assertThat(figures(fromTheWatch)).as("niente chili da condividere").hasSize(3).noneMatch(one -> one.contains("sollevat"));
    }

    @Test
    @DisplayName("il battito a riposo si racconta da tre mesi in su, con il primo e l'ultimo mese letti davvero")
    void restingHeartNeedsThreeMonths() {
        assertThat(words(story(page(full(361, null, heart(2)), Locale.ITALIAN), "heart"))).doesNotContain("a riposo");
        assertThat(words(story(page(full(361, null, heart(3)), Locale.ITALIAN), "heart")))
                .contains("Battito a riposo: 60 in ottobre, 58 in dicembre.");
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
