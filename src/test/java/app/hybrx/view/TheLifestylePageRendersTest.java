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
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.controller.LifestyleController;
import app.hybrx.dto.AdaptedWeek;
import app.hybrx.dto.AvailableWeek;
import app.hybrx.dto.DayAvailability;
import app.hybrx.model.SportType;

/**
 * «Stile di vita e orari» a sette giorni resa intera, con il layout (29/10, il mock approvato): la settimana in sette caselle, lo
 * stato della settimana, «Conferma e riformula»; e dal 30/10 gli orari a un tocco: il giorno toccato acceso, sotto le ore intere
 * da 1 a 6 e la disciplina in una tendina, nessun foglio (i sei momenti con «Indifferente» fino al 02/11). La pagina resa finisce anche in
 * {@code target/orari/}, per guardarla.
 */
class TheLifestylePageRendersTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private static List<DayAvailability> days() {
        return java.util.Arrays.stream(DayOfWeek.values()).map(day -> switch (day) {
            case MONDAY -> new DayAvailability(day, 90, SportType.RUNNING);
            case WEDNESDAY -> new DayAvailability(day, 120, null);
            case SATURDAY -> new DayAvailability(day, 180, null);
            default -> DayAvailability.rest(day);
        }).toList();
    }

    static String render(AvailableWeek week, String openDay, String errorKey) throws Exception {
        return render(week, openDay, errorKey, null);
    }

    static String render(AvailableWeek week, String openDay, String errorKey, AdaptedWeek adapted) throws Exception {
        return render(week, openDay, errorKey, adapted, null);
    }

    /** Con {@code setupWeek}: questa settimana (0) o la prossima (1) passano da «Sistema la settimana». */
    static String render(AvailableWeek week, String openDay, String errorKey, AdaptedWeek adapted, Integer setupWeek)
            throws Exception {
        Map<String, Object> model = new HashMap<>();
        model.put("setupWeek", setupWeek);
        model.put("adapted", adapted);
        model.put("week", week);
        model.put("weekIsNext", true);
        model.put("weekBefore", MONDAY.minusWeeks(1));
        model.put("weekAfter", null);
        model.put("weekRaces", List.of());
        model.put("openDay", openDay);
        model.put("chosenDay", openDay == null ? null : week.day(DayOfWeek.valueOf(openDay)));
        model.put("minuteChoices", DayAvailability.choices());
        model.put("sportChoices", SportType.selectable());
        if (errorKey != null) {
            model.put("dayErrorKey", errorKey);
        }
        model.put("currentPath", "/orari");
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        String page = LayoutPages.render("user/lifestyle", model, true);
        Files.createDirectories(Path.of("target/orari"));
        Files.writeString(Path.of("target/orari/orari" + (openDay == null ? "" : "-" + openDay)
                + (adapted == null ? "" : "-piano") + ".html"), page);
        return page;
    }

    /** Il pannello del giorno, sotto i sette giorni. */
    private static String panel(String page) {
        int from = page.indexOf("id=\"orari-giorno\"");
        assertThat(from).as("il pannello del giorno").isPositive();
        return page.substring(from, page.indexOf("</form>", from));
    }

    static AvailableWeek copied() {
        return new AvailableWeek(MONDAY, days(), AvailableWeek.State.COPIED, MONDAY.minusWeeks(1));
    }

    @Test
    @DisplayName("la pagina si rende intera: sette giorni con la spunta e il tempo, lo stato copiato, il totale, la conferma; niente fogli")
    void thePageRenders() throws Exception {
        String page = render(copied(), null, null);

        assertThat(page.trim()).endsWith("</html>");
        assertThat(page).doesNotContain("??");
        assertThat(Pattern.compile("class=\"avail-day").matcher(page).results().count()).isEqualTo(7);
        assertThat(page).contains("La tua prossima settimana").contains("2 – 8 novembre")
                .contains("Da confermare · copiata dalla settimana scorsa")
                .contains(">1h30<").contains(">2h<").contains(">3h<")
                .contains("ogni tocco salva").contains("Senza spunta il giorno è di riposo")
                .contains("3 giorni · 6 h 30′")
                .contains("action=\"/orari/conferma\"").contains("Conferma e riformula la settimana");
        // Un tocco spunta o toglie il giorno (04/11, Luca: «continua a non selezionare e deselezionare i giorni al primo
        // tocco»): ogni giorno è un bottone del modulo del tocco, non un collegamento che lo apre.
        assertThat(page).as("ogni giorno spunta al primo tocco")
                .containsPattern("<form id=\"orari-tocco\" action=\"/orari/giorno\" method=\"post\">")
                .contains("name=\"tocco\" value=\"1\"")
                .containsPattern("<button class=\"avail-day[^\"]*\" type=\"submit\" form=\"orari-tocco\" name=\"giorno\" value=\"MONDAY\"")
                .doesNotContain("giorno=MONDAY#orari-giorni");
        assertThat(page).as("i fogli di un giorno non ci sono più").doesNotContain("avail-sheet").doesNotContain("<select id=\"minuti");
        assertThat(panel(page)).as("senza un giorno scelto le righe sono spente")
                .containsPattern("<fieldset class=\"avail-step is-off\" disabled=\"disabled\"");
    }

    @Test
    @DisplayName("il giorno scelto: acceso con la spunta, le ore intere da 1 a 6, la disciplina in una tendina, niente momenti")
    void theChosenDay() throws Exception {
        String page = render(copied(), "WEDNESDAY", null);
        String panel = panel(page);

        assertThat(page).containsPattern("<button class=\"avail-day is-set is-on\" type=\"submit\" form=\"orari-tocco\" name=\"giorno\" value=\"WEDNESDAY\"[^>]*aria-pressed=\"true\"");
        assertThat(panel).contains("data-avail-autosave").contains("name=\"giorno\" value=\"WEDNESDAY\"")
                .as("le ore fanno del giorno un giorno di allenamento").contains("name=\"allena\" value=\"si\"")
                .contains("Quante ore hai · Mer 4?")
                .containsPattern("name=\"minuti\" id=\"ore-120\" value=\"120\" checked")
                .contains("value=\"360\"").doesNotContain("value=\"90\"").doesNotContain("value=\"420\"")
                .contains(">1</b><small>ora</small>").contains(">6</b><small>ore</small>")
                // «Quando?» non c'è dal 02/11 (Luca: «Elimina selezione fascia, non la usiamo e non ci interessa per ora»).
                .doesNotContain("name=\"momento\"").doesNotContain("Tarda mattinata").doesNotContain(">Indifferente<")
                .contains("<select id=\"orari-sport\" name=\"sport\">").contains("Nessuna preferenza");
        assertThat(panel).doesNotContain("is-off");
    }

    @Test
    @DisplayName("un giorno di riposo scelto ha le ore accese e la disciplina spenta")
    void aRestDay() throws Exception {
        String rest = render(copied(), "TUESDAY", "availability.error.refused");
        assertThat(rest).containsPattern("<button class=\"avail-day is-on\" type=\"submit\" form=\"orari-tocco\" name=\"giorno\" value=\"TUESDAY\"[^>]*aria-pressed=\"false\"");
        String panel = panel(rest);
        assertThat(panel).contains("Questa scelta non si poteva leggere").doesNotContainPattern("name=\"minuti\"[^>]*checked");
        assertThat(Pattern.compile("<fieldset class=\"avail-step is-off\">").matcher(panel).results().count())
                .as("la disciplina, spenta finché non ci sono le ore").isEqualTo(1);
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
                .contains("href=\"/orari?settimana=2026-11-02&amp;giorno=MONDAY#orari-giorni\"")
                .contains("href=\"/orari?settimana=2026-11-02\"").contains("Imposta la settimana");
        assertThat(Pattern.compile("class=\"avail-day").matcher(card).results().count()).isEqualTo(7);
        model.remove("weekToSet");
        assertThat(TemplatePages.view("fragments/week-availability :: homeCard", model)).doesNotContain("avail-home");
    }

    /** Le ripetute di martedì spostate a lunedì, la palestra di mercoledì dove è: il piano sopra, la settimana sotto. */
    static AdaptedWeek movedToMonday() {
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
    @DisplayName("il piano negli orari: due file, un collegamento con la sua tinta e la punta sulla colonna, il perché, «Applica» e «Lascia com'è» (F5b, 01/11)")
    void thePlanFittedToTheHours() throws Exception {
        String page = render(copied(), null, null, movedToMonday());
        String card = page.substring(page.indexOf("data-adapt"), page.indexOf("</section>", page.indexOf("data-adapt")));

        assertThat(page).doesNotContain("??");
        assertThat(card).contains("Il piano, adattato ai tuoi orari").contains(">Il piano<");
        assertThat(Pattern.compile("class=\"adapt-mini").matcher(card).results().count()).isEqualTo(7);
        assertThat(Pattern.compile("class=\"adapt-day").matcher(card).results().count()).isEqualTo(7);
        assertThat(card).as("il collegamento, con la sua tinta e il suo tracciato")
                .as("fino in fondo alla banda, dove comincia la seduta sotto: senza punta (04/11)")
                .containsPattern("<path class=\"adapt-arc is-c0\"[^>]*d=\"M150 2 C 150 30, 50 18, 50 48\"")
                .containsPattern("<path class=\"adapt-arc is-c0\"[^>]*data-adapt-from=\"1\"[^>]*data-col=\"0\"")
                .as("la palestra resta: nessuna linea, e nessuna punta").doesNotContain("adapt-stay").doesNotContain("adapt-head")
                .as("il giorno lasciato e quello d'arrivo").contains("adapt-mini is-set is-left is-c0").contains("is-landed is-c0")
                .as("un giorno si tocca, e senza script porta al perché")
                .containsPattern("href=\"#perche-0\"[^>]*data-adapt-touch=\"0\"")
                .contains("id=\"perche-0\"").contains("Da martedì a lunedì. Martedì non ti alleni.")
                .contains(">8 km<").contains("1 spostata").contains("tocca un giorno per sapere perché.");
        assertThat(card).contains("action=\"/orari/adatta\"").contains("name=\"visto\" value=\"abc123\"")
                .containsPattern("value=\"adatta\">Applica<").containsPattern("value=\"piano\">Lascia com&#39;è<")
                .doesNotContain("Va bene così").doesNotContain("Tieni il piano");
        assertThat(page).as("la conferma sta sotto la carta del piano, non due volte").doesNotContain("action=\"/orari/conferma\"");
    }

    @Test
    @DisplayName("«Il piano non torna»: il motivo, le soluzioni legate a «Applica», la prima scelta; e un lento allungato")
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
    @DisplayName("un piano che ci sta già: la tua settimana sola, e «Applica» e basta")
    void aPlanThatAlreadyFits() throws Exception {
        AdaptedWeek moved = movedToMonday();
        AdaptedWeek same = new AdaptedWeek(MONDAY, moved.plan(), moved.plan(), List.of(), "0");
        String page = render(copied(), null, null, same);
        String card = page.substring(page.indexOf("data-adapt"), page.indexOf("</section>", page.indexOf("data-adapt")));

        assertThat(card).contains("Il piano ci sta già nei tuoi orari").contains(">La tua settimana<")
                .doesNotContain("adapt-mini").doesNotContain("adapt-arc").doesNotContain("Tieni il piano")
                .contains(">Applica<");
    }

    @Test
    @DisplayName("il cassetto porta alla pagina, in «I miei piani», e si accende")
    void theDrawerLeadsHere() throws Exception {
        assertThat(render(copied(), null, null)).containsPattern("href=\"/orari\"\\s+aria-current=\"page\"");
    }
}
