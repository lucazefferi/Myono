package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DailyCheckInForm;
import app.hybrx.dto.MemoryEntry;
import app.hybrx.model.MemorySource;

/**
 * <b>Le porte della home restano quelle di prima</b> (taglio 7, 26/09): il ridisegno di {@code /check-up}
 * riscrive la carta e il foglio che la home e la pagina condividono (un frammento solo), e la home non è
 * nel taglio. Il foglio arrivato sulla home si chiude con il bottone che lo chiude lì, non con il
 * collegamento a {@code /check-up}, e non toglie niente dall'indirizzo; le due porte portano ancora a
 * {@code /check-up?compila=true} per chi non ha lo script; e ogni classe che la home disegna - tutta la home
 * resa, non solo le porte del check-up - ha ancora una regola nel foglio di stile: la potatura del taglio
 * non si porta via niente della home (dopo le verifiche del 27/09, quando se n'era portata via una).
 */
class TheHomeKeepsItsCheckUpDoorsTest {

    @Test
    @DisplayName("la pastiglia, la riga di «Oggi» e la carta di «In programma»: collegamenti veri a ?compila, con la porta per lo script")
    void theTwoDoors() {
        String door = TemplatePages.view("fragments/daily-check-in :: door", home());
        assertThat(door.strip()).startsWith("<div class=\"checkin-door\"");
        assertThat(TemplatePages.element(door, "class=\"checkin-state\"")).startsWith("<a")
                .contains("href=\"/check-up?compila=true\"").contains("data-checkin-open");

        String row = TemplatePages.view("fragments/daily-check-in :: row", home());
        assertThat(row).startsWith("<li class=\"record-tile\"");
        assertThat(TemplatePages.element(row, "class=\"record-open\"")).contains("href=\"/check-up?compila=true\"")
                .contains("data-checkin-open");

        String card = TemplatePages.view("fragments/daily-check-in :: programCard", home());
        assertThat(card.strip()).startsWith("<a class=\"card next-planned week-plan checkup-card\"")
                .contains("href=\"/check-up?compila=true\"").contains("data-checkin-open").contains("data-photo=\"checkup\"")
                .contains("Check-up giornaliero").contains("Da fare");
    }

    @Test
    @DisplayName("il foglio sulla home: chiuso, la X è il bottone, niente da togliere dall'indirizzo, manda a /check-in")
    void theSheetOnTheHome() {
        String door = TemplatePages.view("fragments/daily-check-in :: door", home());
        String dialog = TemplatePages.element(door, "class=\"checkin-dialog\"");

        String open = dialog.substring(0, dialog.indexOf('>'));
        assertThat(open).doesNotContain("open=").doesNotContain("data-sheet-autoopen");
        assertThat(TemplatePages.element(dialog, "checkin-close")).startsWith("<button").contains("data-checkin-close");
        assertThat(dialog).contains("action=\"/check-in\"").doesNotContain("data-arrive-here");
    }

    @Test
    @DisplayName("ogni classe che la home disegna del check-up ha ancora la sua regola")
    void everyClassOfTheDoorsIsStillStyled() throws IOException {
        String css = (read("app.css") + read("checkin.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        Set<String> classes = new LinkedHashSet<>();
        for (String fragment : new String[] {"door", "row", "programCard"}) {
            String html = TemplatePages.view("fragments/daily-check-in :: " + fragment, home());
            Matcher attribute = Pattern.compile("class=\"([^\"]+)\"").matcher(html);
            while (attribute.find()) {
                for (String name : attribute.group(1).split("\\s+")) {
                    if (name.startsWith("checkin-") || name.startsWith("record-")) {
                        classes.add(name);
                    }
                }
            }
        }
        assertThat(classes).contains("checkin-state", "checkin-state-dot", "checkin-dialog", "record-open");
        classes.removeAll(NAMES_ONLY);
        for (String name : classes) {
            assertThat(Pattern.compile("\\." + Pattern.quote(name) + "(?![-\\w])").matcher(css).find())
                    .as("«.%s» è sulla home e non ha più una regola", name).isTrue();
        }
    }

    /**
     * <b>Ogni classe della home resa ha ancora una regola</b>, non solo quelle del check-up (verifica delle
     * regole, A1, e del browser, 2, 27/09). La prova di prima guardava le classi {@code checkin-*} e
     * {@code record-*} delle due porte, e DECISIONI (13) diceva che guardava tutta la home: il taglio ha tolto
     * {@code .memory-text} dal foglio con le regole delle note, e sulla carta «Note nuove» della home il testo
     * è passato da 15,5 a 16 punti, da {@code --ink-2} al colore del testo, con il margine di un paragrafo -
     * a ogni larghezza e in tutti e due i temi, e nessuna prova l'ha visto.
     *
     * <p>La home è resa intera, con una nota nuova e un allenamento, come la vede Giulia; ogni nome di classe
     * del {@code <main>} deve comparire in un selettore di {@code app.css} o {@code checkin.css} (i due fogli
     * che il telaio carica), con i confini di parola. I nomi senza regola per scelta sono in
     * {@link #HOME_NAMES_ONLY}, ognuno con il perché.
     */
    @Test
    @DisplayName("ogni classe che la home disegna, di ogni carta, ha ancora una regola nel foglio")
    void everyClassOnTheHomeIsStillStyled() throws Exception {
        String css = (read("app.css") + read("checkin.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        String selectors = selectorsOf(css);
        String main = wholeHome();
        assertThat(main).as("la carta delle note c'è, se no la prova non la guarda")
                .contains("class=\"card memory-card\"").contains("class=\"memory-text\"");

        Set<String> classes = new LinkedHashSet<>();
        Matcher attribute = Pattern.compile("\\sclass=\"([^\"]+)\"").matcher(main);
        while (attribute.find()) {
            for (String name : attribute.group(1).trim().split("\\s+")) {
                classes.add(name);
            }
        }
        classes.removeAll(HOME_NAMES_ONLY);
        Set<String> bare = new LinkedHashSet<>();
        for (String name : classes) {
            if (!Pattern.compile("\\." + Pattern.quote(name) + "(?![-\\w])").matcher(selectors).find()) {
                bare.add(name);
            }
        }
        assertThat(bare).as("classi disegnate sulla home che non hanno nessuna regola").isEmpty();
    }

    /**
     * Il testo della nota sulla carta della home, chiesto alla cascata con la catena vera: 15,5 punti, il
     * secondo inchiostro, 9 punti sotto e niente sopra (com'era a {@code 44c0fb2}, misurato nel browser).
     */
    @Test
    @DisplayName("il testo della nota sulla home: 15,5 punti, --ink-2, margine 0 0 9px, alla cascata")
    void theNoteOnTheHomeKeepsItsLook() throws IOException {
        Cascade sheet = Cascade.app();
        List<Cascade.El> chain = Cascade.chain("main.container", "a.card.memory-card", "p.memory-text");
        for (Cascade.Context context : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT,
                new Cascade.Context(390, true, false))) {
            assertThat(sheet.winner(chain, "font-size", context)).as("%s", context)
                    .extracting(Cascade.Winner::value).isEqualTo("15.5px");
            assertThat(sheet.winner(chain, "color", context)).as("%s", context)
                    .extracting(Cascade.Winner::value).isEqualTo("var(--ink-2)");
            assertThat(Cascade.px(sheet.winner(chain, "margin-top", context))).as("%s", context).isZero();
            assertThat(Cascade.px(sheet.winner(chain, "margin-bottom", context))).as("%s", context).isEqualTo(9);
        }
    }

    /**
     * I nomi della home che non hanno una regola per scelta, tutti di prima del taglio 7: li prende lo
     * script ({@code week-plans}, e {@code meal-log-save}/{@code meal-analyse} per spegnere i bottoni del
     * pasto in volo), li cercano le prove per trovare una carta ({@code next-workout},
     * {@code dashboard-empty}, disegnate da {@code .card}), o sono il gruppo e la prima delle stelle
     * dell'anello ({@code gauge-stars}; {@code gauge-star--1} parte senza ritardo, le altre due lo
     * hanno). Più il gruppo dei DOMS nel foglio ({@link #NAMES_ONLY}). E dal 27/09, con il monitor del cibo
     * tornato sulla home, due nomi che su {@code /diet} erano già senza regola: {@code nutrition-today}, la carta
     * delle cifre, disegnata da {@code .card} e cercata dalle prove, e {@code delete-x}, la X di un pasto, che
     * prende l'aspetto da {@code .orb-x} e il nome che {@code OrbXStyleTest} cerca. E dal 03/10 {@code manual-field},
     * il gruppo di campi di una disciplina in «Inserisci attività»: lo script lo trova da {@code data-manual-for} e lo
     * nasconde con {@code hidden}, e la sua sola regola era un {@code .manual-field[hidden]} che non serviva
     * ({@code [hidden]} vince già in cima al foglio, {@code src/main/resources/static/CLAUDE.md}).
     */
    private static final Set<String> HOME_NAMES_ONLY = Set.of("checkin-doms", "week-plans", "meal-log-save",
            "meal-analyse", "next-workout", "dashboard-empty", "gauge-stars", "gauge-star--1",
            "nutrition-today", "delete-x", "manual-field");

    /** La home come la vede Giulia, con una nota nuova e altre due. */
    private static String wholeHome() throws Exception {
        HomePages pages = new HomePages();
        org.springframework.ui.ExtendedModelMap model = pages.model(Map.of());
        model.addAttribute("newestNote", new MemoryEntry(java.util.UUID.randomUUID(),
                "Dorme meglio quando corre al mattino.", MemorySource.INSIGHT,
                java.time.Instant.parse("2026-09-25T06:30:00Z"), null, null));
        model.addAttribute("otherNewNotes", 2);
        model.addAttribute("today", BodyPages.NOW.today());
        model.addAttribute("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        model.addAttribute("nativeApp", false);
        return TheHomeRendersWholeTest.renderMain("dashboard/index", model);
    }

    /** Solo i selettori del foglio, senza le dichiarazioni: un nome in un {@code content: ""} non conta. */
    private static String selectorsOf(String css) {
        return css.replaceAll("\\{[^{}]*\\}", "{}");
    }

    /**
     * I nomi che non hanno mai avuto una regola: il gruppo dei DOMS nel foglio si chiama così per chi legge
     * il markup, e il suo aspetto è quello di ogni {@code .checkin-metric}.
     */
    private static final Set<String> NAMES_ONLY = Set.of("checkin-doms");

    private static Map<String, Object> home() {
        Map<String, Object> model = new HashMap<>();
        model.put("checkInForm", new DailyCheckInForm());
        model.put("dailyCheckIn", null);
        return model;
    }

    private static String read(String sheet) throws IOException {
        return Files.readString(Path.of("src/main/resources/static/css/" + sheet), StandardCharsets.UTF_8);
    }
}
