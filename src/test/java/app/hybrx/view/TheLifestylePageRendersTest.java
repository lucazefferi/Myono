package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.controller.LifestyleController;
import app.hybrx.dto.AdaptedWeek;
import app.hybrx.dto.AvailableWeek;
import app.hybrx.dto.DayAvailability;
import app.hybrx.model.DayMoment;
import app.hybrx.model.SportType;

/**
 * «Stile di vita e orari» a sette giorni resa intera, con il layout (29/10, il mock approvato): la settimana in sette caselle, il
 * tempo e la sagoma del giorno, lo stato della settimana, «Conferma e riformula», e un foglio per giorno con i minuti, i momenti
 * a scelta multipla e la disciplina facoltativa. La pagina resa finisce anche in {@code target/orari/}, per guardarla.
 */
class TheLifestylePageRendersTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private static List<DayAvailability> days() {
        return java.util.Arrays.stream(DayOfWeek.values()).map(day -> switch (day) {
            case MONDAY -> new DayAvailability(day, 90, Set.of(DayMoment.EVENING), SportType.RUNNING);
            case WEDNESDAY -> new DayAvailability(day, 120, Set.of(DayMoment.EVENING, DayMoment.MORNING), null);
            default -> DayAvailability.rest(day);
        }).toList();
    }

    static String render(AvailableWeek week, String openDay, LifestyleController.DayTyped typed) throws Exception {
        return render(week, openDay, typed, null);
    }

    static String render(AvailableWeek week, String openDay, LifestyleController.DayTyped typed, AdaptedWeek adapted)
            throws Exception {
        Map<String, Object> model = new HashMap<>();
        model.put("adapted", adapted);
        model.put("week", week);
        model.put("weekIsNext", true);
        model.put("weekBefore", MONDAY.minusWeeks(1));
        model.put("weekAfter", null);
        model.put("weekRaces", List.of());
        model.put("openDay", openDay);
        model.put("minuteChoices", DayAvailability.choices());
        model.put("sportChoices", SportType.selectable());
        model.put("momentChoices", List.of(DayMoment.values()));
        if (typed != null) {
            model.put("dayTyped", typed);
            model.put("dayErrorKey", "availability.error.moment");
        }
        model.put("currentPath", "/orari");
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        String page = LayoutPages.render("user/lifestyle", model, true);
        Files.createDirectories(Path.of("target/orari"));
        Files.writeString(Path.of("target/orari/orari" + (openDay == null ? "" : "-" + openDay)
                + (adapted == null ? "" : "-piano") + ".html"), page);
        return page;
    }

    /** Il foglio di un giorno, dalla sua apertura alla sua chiusura. */
    private static String sheet(String page, String day) {
        int from = page.indexOf("id=\"giorno-" + day + "\"");
        assertThat(from).as("il foglio di " + day).isPositive();
        return page.substring(from, page.indexOf("</dialog>", from));
    }

    private static AvailableWeek copied() {
        return new AvailableWeek(MONDAY, days(), AvailableWeek.State.COPIED, MONDAY.minusWeeks(1));
    }

    @Test
    @DisplayName("la pagina si rende intera: sette caselle, il tempo e lo stato copiato, il totale e la conferma")
    void thePageRenders() throws Exception {
        String page = render(copied(), null, null);

        assertThat(page.trim()).endsWith("</html>");
        assertThat(page).doesNotContain("??");
        assertThat(Pattern.compile("class=\"avail-day").matcher(page).results().count()).isEqualTo(7);
        assertThat(page).contains("La tua prossima settimana").contains("2 – 8 novembre")
                .contains("Da confermare · copiata dalla settimana scorsa")
                .contains(">1h30<").contains(">2h<").contains(">riposo<")
                .contains("2 giorni · 3 h 30′")
                .contains("action=\"/orari/conferma\"").contains("Conferma e riformula la settimana");
        assertThat(page).as("ogni giorno apre il suo foglio, con e senza script")
                .containsPattern("href=\"/orari\\?settimana=2026-11-02&amp;giorno=MONDAY#giorno-MONDAY\"[^>]*data-sheet-open=\"giorno-MONDAY\"");
        assertThat(Pattern.compile("<dialog class=\"checkin-dialog avail-sheet\"").matcher(page).results().count()).isEqualTo(7);
    }

    @Test
    @DisplayName("il foglio di un giorno: minuti da 60 a 600 o «Non mi alleno», i momenti spuntati, la disciplina facoltativa")
    void theDaySheet() throws Exception {
        String page = render(copied(), "WEDNESDAY", null);
        String sheet = sheet(page, "WEDNESDAY");

        assertThat(sheet).contains("data-sheet-autoopen=\"1\"").contains("Mercoledì 4")
                .contains("<option value=\"\">Non mi alleno questo giorno</option>")
                .containsPattern("<option value=\"120\"\\s+selected=\"selected\">2 h</option>")
                .contains("<option value=\"600\">10 h</option>")
                .containsPattern("value=\"MORNING\"[^>]*checked")
                .containsPattern("value=\"EVENING\"[^>]*checked")
                .doesNotContainPattern("value=\"AFTERNOON\"[^>]*checked")
                .as("il riassunto dei momenti, come lo riscrive lo script").containsPattern(">\\s*Mattino, Sera\\s*</summary>")
                .contains("facoltativo").contains("Nessuna preferenza").contains("Non è un vincolo");
        assertThat(Pattern.compile("name=\"momento\"").matcher(sheet).results().count()).isEqualTo(5);
    }

    @Test
    @DisplayName("un giorno rifiutato torna aperto con quello che era scelto, e la frase")
    void aRefusedDayComesBackAsChosen() throws Exception {
        String page = render(copied(), "TUESDAY",
                new LifestyleController.DayTyped("TUESDAY", "90", List.of(), "STRENGTH"));
        String sheet = sheet(page, "TUESDAY");

        assertThat(sheet).contains("Scegli almeno un momento della giornata")
                .containsPattern("<option value=\"90\"\\s+selected=\"selected\">1 h 30′</option>")
                .containsPattern("<option value=\"STRENGTH\"\\s+selected=\"selected\">Palestra</option>");
    }

    @Test
    @DisplayName("una settimana mai impostata non si conferma: dice di cominciare da un giorno")
    void neverSetCannotBeConfirmed() throws Exception {
        String page = render(AvailableWeek.neverSet(MONDAY), null, null);

        assertThat(page).contains("Ancora da impostare").contains("Comincia da un giorno")
                .doesNotContain("action=\"/orari/conferma\"");
    }

    @Test
    @DisplayName("la carta della home: la domenica la settimana dopo, con i giorni che aprono il loro foglio e «Imposta la settimana»")
    void theHomeCard() throws Exception {
        Map<String, Object> model = new HashMap<>();
        model.put("weekToSet", copied());
        model.put("weekToSetIsNext", true);
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        String card = TemplatePages.view("fragments/week-availability :: homeCard", model);
        Files.createDirectories(Path.of("target/orari"));
        Files.writeString(Path.of("target/orari/carta-home.html"), card);

        assertThat(card).contains("Domenica · la prossima settimana").contains("Come sarà la tua settimana?")
                .contains("href=\"/orari?settimana=2026-11-02&amp;giorno=MONDAY#giorno-MONDAY\"")
                .contains("href=\"/orari?settimana=2026-11-02\"").contains("Imposta la settimana");
        assertThat(Pattern.compile("class=\"avail-day").matcher(card).results().count()).isEqualTo(7);
        model.remove("weekToSet");
        assertThat(TemplatePages.view("fragments/week-availability :: homeCard", model)).doesNotContain("avail-home");
    }

    /** Le ripetute di martedì spostate a lunedì, la palestra di mercoledì dove è: il piano sopra, la settimana sotto. */
    private static AdaptedWeek movedToMonday() {
        AdaptedWeek.Item quality = new AdaptedWeek.Item(SportType.RUNNING, new java.math.BigDecimal("8"), 50, "c0", false, false);
        AdaptedWeek.Item gym = new AdaptedWeek.Item(SportType.STRENGTH, null, 60, null, false, false);
        List<AdaptedWeek.Day> plan = new java.util.ArrayList<>();
        List<AdaptedWeek.Day> adapted = new java.util.ArrayList<>();
        for (int col = 0; col < 7; col++) {
            LocalDate date = MONDAY.plusDays(col);
            plan.add(new AdaptedWeek.Day(col, date, col == 1 ? List.of(quality) : col == 2 ? List.of(gym) : List.of(),
                    col == 1 ? "c0" : null, col == 1 ? "0" : ""));
            adapted.add(new AdaptedWeek.Day(col, date, col == 0 ? List.of(quality) : col == 2 ? List.of(gym) : List.of(),
                    col == 0 ? "c0" : null, col <= 1 ? "0" : ""));
        }
        return new AdaptedWeek(MONDAY, plan, adapted, List.of(new AdaptedWeek.Change(0, AdaptedWeek.Op.MOVE, 1, 0, "c0",
                "Le ripetute · 8 km", "Da martedì a lunedì. Martedì non ti alleni.")), "abc123");
    }

    @Test
    @DisplayName("il piano negli orari: due file, un collegamento con la sua tinta e la punta sulla colonna, il perché, «Va bene così»")
    void thePlanFittedToTheHours() throws Exception {
        String page = render(copied(), null, null, movedToMonday());
        String card = page.substring(page.indexOf("data-adapt"), page.indexOf("</section>", page.indexOf("data-adapt")));

        assertThat(page).doesNotContain("??");
        assertThat(card).contains("Il piano, adattato ai tuoi orari").contains(">Il piano<");
        assertThat(Pattern.compile("class=\"adapt-mini").matcher(card).results().count()).isEqualTo(7);
        assertThat(Pattern.compile("class=\"adapt-day").matcher(card).results().count()).isEqualTo(7);
        assertThat(card).as("il collegamento, con la sua tinta e il suo tracciato")
                .containsPattern("<path class=\"adapt-arc is-c0\"[^>]*d=\"M150 2 C 150 26, 50 14, 50 38\"")
                .containsPattern("class=\"adapt-head is-c0\"[^>]*data-col=\"0\"")
                .as("la palestra resta: un filo dritto").contains("d=\"M250 2 L250 46\"")
                .as("il giorno lasciato e quello d'arrivo").contains("adapt-mini is-set is-left is-c0").contains("is-landed is-c0")
                .as("un giorno si tocca, e senza script porta al perché")
                .containsPattern("href=\"#perche-0\"[^>]*data-adapt-touch=\"0\"")
                .contains("id=\"perche-0\"").contains("Da martedì a lunedì. Martedì non ti alleni.")
                .contains(">8 km<").contains("1 spostata").contains("tocca un giorno per sapere perché.");
        assertThat(card).contains("action=\"/orari/adatta\"").contains("name=\"visto\" value=\"abc123\"")
                .containsPattern("value=\"adatta\">Va bene così<").containsPattern("value=\"piano\">Tieni il piano com&#39;era<");
        assertThat(page).as("la conferma sta sotto la carta del piano, non due volte").doesNotContain("action=\"/orari/conferma\"");
    }

    @Test
    @DisplayName("«Il piano non torna»: il motivo, le soluzioni legate a «Va bene così», la prima scelta; e un lento allungato")
    void thePlanThatDoesNotAddUp() throws Exception {
        AdaptedWeek moved = movedToMonday();
        List<AdaptedWeek.Day> adapted = new java.util.ArrayList<>(moved.adapted());
        adapted.set(2, new AdaptedWeek.Day(2, MONDAY.plusDays(2), List.of(new AdaptedWeek.Item(SportType.RUNNING,
                new java.math.BigDecimal("9.5"), 57, null, false, false, true)), null, "1"));
        AdaptedWeek week = new AdaptedWeek(MONDAY, moved.plan(), adapted, List.of(moved.changes().get(0),
                new AdaptedWeek.Change(1, AdaptedWeek.Op.EXTEND, 2, 2, null, "Il lento · 8 km → 9,5 km", "Riprende…")),
                "abc123", new app.hybrx.dto.PlanConflict("Il lungo è la seduta chiave della settimana: senza, arrivi a 8 km, "
                        + "e il piano ne chiede 26.", List.of(
                                new app.hybrx.dto.PlanConflict.Option("shorten", "Accorciarlo a 16 km sabato, che ha 3 h"),
                                new app.hybrx.dto.PlanConflict.Option("accept", "Accettare la settimana più leggera"))));
        String page = render(copied(), null, null, week);
        String card = page.substring(page.indexOf("data-adapt"), page.indexOf("</section>", page.indexOf("data-adapt")));

        assertThat(page).doesNotContain("??");
        assertThat(card).contains("Il piano non torna").contains("e il piano ne chiede 26.")
                .containsPattern("<input type=\"radio\" name=\"soluzione\" value=\"shorten\"[^>]*form=\"adatta\"")
                .containsPattern("value=\"shorten\"[^>]*checked")
                .containsPattern("<input type=\"radio\" name=\"soluzione\" value=\"accept\" form=\"adatta\">")
                .contains("Accorciarlo a 16 km sabato, che ha 3 h")
                .as("il modulo che i radio nominano").containsPattern("<form class=\"adapt-actions\" id=\"adatta\"")
                .as("il lento allungato: la freccia in su e la riga sotto").contains("is-longer").contains("class=\"adapt-up\"")
                .contains("1 allungata");
        assertThat(card.indexOf("plan-conflict")).as("il riquadro sta sopra ai comandi").isLessThan(card.indexOf("adapt-actions\""));
    }

    @Test
    @DisplayName("un piano che ci sta già: la tua settimana sola, e «Va bene così» e basta")
    void aPlanThatAlreadyFits() throws Exception {
        AdaptedWeek moved = movedToMonday();
        AdaptedWeek same = new AdaptedWeek(MONDAY, moved.plan(), moved.plan(), List.of(), "0");
        String page = render(copied(), null, null, same);
        String card = page.substring(page.indexOf("data-adapt"), page.indexOf("</section>", page.indexOf("data-adapt")));

        assertThat(card).contains("Il piano ci sta già nei tuoi orari").contains(">La tua settimana<")
                .doesNotContain("adapt-mini").doesNotContain("adapt-arc").doesNotContain("Tieni il piano")
                .contains("Va bene così");
    }

    @Test
    @DisplayName("il cassetto porta alla pagina, in «I miei piani», e si accende")
    void theDrawerLeadsHere() throws Exception {
        assertThat(render(copied(), null, null)).containsPattern("href=\"/orari\"\\s+aria-current=\"page\"");
    }
}
