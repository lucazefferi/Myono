package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import app.myono.dto.DailyEnergy;
import app.myono.dto.MealLogged;

/**
 * <b>Il monitor del cibo torna sulla home, intero e aperto</b> (Luca, 27/09: <i>«Poi rimetti il monitor
 * nutrizionale nella home»</i>, e <i>«E rimetti il monitor nutrizionale esteso in homepage»</i>).
 *
 * <p>Dal taglio 6 (26/09) la home aveva una porta sola: la riga «Alimentazione» con la cifra della testata
 * di {@code /diet} e il {@code +} del pasto. Ora, dove stava la porta - sotto l'ultima seduta, il posto che
 * il monitor aveva prima del taglio - c'è il monitor di {@code /diet} com'è oggi: la testata con la cifra,
 * le quattro barre, la carta del coach, i pasti di oggi, i sette giorni e gli obiettivi, con i loro fogli.
 * <b>Lo stesso frammento</b> ({@code nutrition-card :: nutritionCard}), riempito dallo stesso
 * {@code NutritionCardModel}: la cifra non può essere due numeri. Sopra resta la riga «Alimentazione», senza
 * più la cifra (la dice il monitor, subito sotto): porta alla pagina, con il piano del nutrizionista. Il pasto
 * dalla home si registra nella piega in fondo alle cifre, come prima del taglio, e la riga non ha più il
 * {@code +} (27/09, {@code TheMealLogIsInTheMonitorTest}).
 *
 * <p>Senza script ogni comando del monitor torna sulla pagina da cui è partito: le righe, i fogli e le loro X
 * portano a {@code /dashboard?…} sulla home e a {@code /diet?…} su Alimentazione, e ogni modulo dice da dove
 * viene ({@code back}).
 */
class TheHomeHoldsTheMonitorTest {

    /** Il contenitore del cibo, dal suo tag d'apertura alla sua chiusura. */
    private static String monitor(String page) {
        return TemplatePages.element(page, "<div id=\"nutrition\" class=\"nutrition-page\"");
    }

    @Test
    @DisplayName("sulla home il monitor intero: la testata, le barre, il coach, i pasti, i sette giorni e gli obiettivi")
    void theWholeMonitorIsOnTheHome() throws Exception {
        String main = new HomePages().render(Map.of());

        String monitor = monitor(main);
        assertThat(monitor).as("il contenitore del cibo sulla home").isNotEmpty();
        assertThat(monitor).contains("class=\"nutrition-head\"").contains("class=\"macro-rings\"")
                .contains("id=\"comment-nutrition\"").contains("id=\"pasti\"")
                .contains("Riso, pollo e zucchine").contains("Yogurt greco, avena e mirtilli")
                .contains("class=\"nutrition-more\"")
                .contains("id=\"obiettivi\"").contains("id=\"settimana\"").contains("id=\"pasto\"");
        // Aperto: non dentro a una piega, e senza la piega di prima del taglio 6 (data-remember="nutrition").
        String before = main.substring(0, main.indexOf("<div id=\"nutrition\""));
        assertThat(count(before, "<details")).as("il monitor non sta dentro a una piega")
                .isEqualTo(count(before, "</details>"));
        assertThat(monitor).doesNotContain("nutrition-accordion").doesNotContain("data-remember=\"nutrition\"");
        // Dal 30/09 subito sotto le carte di oggi e sopra la settimana («sposta i box dei macro subito sotto gli allenamenti odierni»).
        assertThat(main.indexOf("week-today")).isLessThan(main.indexOf("<div id=\"nutrition\""));
        // Dal 05/10 sotto al piano di allenamento, non piu' sopra («sposta intero box piano di allenamento sopra a nutrizione»).
        assertThat(main.indexOf("id=\"sezione-programma\"")).isLessThan(main.indexOf("<div id=\"nutrition\""));
    }

    /**
     * <b>Un bento, non una carta sola</b> (Luca, 29/09: <i>«cibo decade l'ordine "tutto dentro box nutrizione" e
     * segui nuove linee guida»</i>, dopo il 28/09 in cui il parere, i pasti e le due righe erano dentro alla carta
     * delle cifre): sulla home e su {@code /diet} il contenitore {@code section.nutrition-today} non e' una carta, e
     * le sue parti sono tessere una accanto o sotto l'altra - il coach, i pasti e le due righe stanno dentro
     * quel contenitore e nessuna carta apre accanto a lui.
     */
    @Test
    @DisplayName("il cibo e' una pila di tessere: il contenitore non e' una carta, e le sue parti ci stanno dentro")
    void theFoodIsABento() throws Exception {
        String home = monitor(new HomePages().render(Map.of()));
        String diet = monitor(BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model()));
        for (String monitor : List.of(home, diet)) {
            String stack = TemplatePages.element(monitor, "<section class=\"nutrition-today\"");
            assertThat(stack).contains("id=\"nutrition-coach\"").contains("id=\"pasti\"")
                    .contains("class=\"nutrition-more\"").contains("class=\"nutrition-actions\"");
            assertThat(monitor).as("il contenitore non e' una carta").doesNotContain("class=\"card nutrition-today");
        }
        // Sulla home la cornice della carta sola (04/11: «una card unica che racchiude le altre come "in programma"»), con il
        // bordo delle altre carte dal 07/11; su /diet no.
        assertThat(home).contains("<div id=\"nutrition\" class=\"nutrition-page\" data-on-home=\"si\"");
        assertThat(diet).doesNotContain("data-on-home");
        List<Cascade.El> framed = Cascade.chain("html", "body", "main.app-shell", "div#nutrition.nutrition-page[data-on-home]",
                "section.nutrition-today");
        // Il bordo delle altre carte dal 07/11 (era grigio chiaro, e prima il colore di dettaglio): TheFoodBoxHasTheCardFrameTest.
        assertThat(Cascade.app().winner(framed, "border", Cascade.Context.PHONE).value()).contains("var(--line)");
        // Dentro alla cornice i tre anelli stanno più stretti: otto punti fra le caselle (01/12; erano le quattro barre).
        List<Cascade.El> rings = new java.util.ArrayList<>(framed);
        rings.addAll(Cascade.chain("ul.macro-rings"));
        assertThat(Cascade.app().winner(rings, "gap", Cascade.Context.PHONE).value()).isEqualTo("8px");
        for (String monitor : List.of(home, diet)) {
            String outside = monitor.replace(TemplatePages.element(monitor, "<section class=\"nutrition-today\""), "");
            assertThat(outside).as("nessuna carta fuori dal contenitore del cibo, fogli a parte")
                    .doesNotContainPattern("<(section|div)[^>]*class=\"card\\b");
        }
    }

    @Test
    @DisplayName("i macro sono tre tessere in fila, con il fianco da due e il filo di luce")
    void theBarsAreTiles() throws IOException {
        // Dal 01/12 tre anelli in tre colonne (il mock del box); erano quattro barre in due colonne.
        List<Cascade.El> stack = Cascade.chain("html", "body", "main.app-shell", "div#nutrition.nutrition-page",
                "section.nutrition-today");
        List<Cascade.El> list = chain(stack, "ul.macro-rings");
        List<Cascade.El> tile = chain(list, "li.macro-ring.macro-carbs");
        Cascade sheet = Cascade.app();
        assertThat(sheet.winner(list, "display",
                Cascade.Context.PHONE).value()).isEqualTo("grid");
        assertThat(sheet.winner(list, "grid-template-columns",
                Cascade.Context.PHONE).value()).contains("repeat(3");
        assertThat(sheet.winner(tile, "box-shadow",
                Cascade.Context.PHONE).value().replaceAll("\\s+", " "))
                .as("il fianco da due e il filo di luce")
                .startsWith("var(--edge-lit), var(--lift-edge),");
    }

    /**
     * Aperto anche per il foglio di stile: nessuna regola lo nasconde o lo piega sulla home, con e senza
     * script. Chiesto alla cascata, sulla catena vera della home ({@code main.app-shell}, dove la porta stava).
     */
    @Test
    @DisplayName("la cascata: sulla home il monitor, la testata e le barre si disegnano, con e senza script")
    void theCascadeDrawsIt() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> container = Cascade.chain("html", "body", "main.app-shell", "div#nutrition.nutrition-page");
        List<List<Cascade.El>> parts = List.of(container,
                chain(container, "section.nutrition-today"),
                chain(chain(container, "section.nutrition-today"), "ul.macro-rings"),
                chain(chain(container, "section.nutrition-today"), "div#nutrition-coach"),
                chain(chain(container, "section.nutrition-today"), "div.nutrition-meals"),
                chain(chain(container, "section.nutrition-today"), "div.nutrition-more"));
        for (Cascade.Context where : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            for (List<Cascade.El> part : parts) {
                Cascade.Winner display = css.winner(part, "display", where);
                assertThat(display == null ? "block" : display.value()).as("%s", part).isNotEqualTo("none");
                Cascade.Winner height = css.winner(part, "max-height", where);
                assertThat(height == null ? "none" : height.value()).as("%s, non tagliato", part).isIn("none", "unset");
            }
        }
    }

    private static List<Cascade.El> chain(List<Cascade.El> chain, String spec) {
        List<Cascade.El> longer = new java.util.ArrayList<>(chain);
        longer.add(Cascade.El.of(spec));
        return longer;
    }

    /**
     * La cifra delle calorie uguale sulle due pagine, anche con un allenamento e sotto zero: la testata della
     * home è quella di {@code /diet} carattere per carattere, e le barre pure.
     */
    @Test
    @DisplayName("la testata e le barre della home sono quelle di /diet: senza allenamento, con, e sotto zero")
    void theSameFigureOnBothPages() throws Exception {
        for (int burned : new int[] {0, 389, 1500}) {
            HomePages home = new HomePages();
            when(home.dailyEnergy.today(any(), any())).thenReturn(new DailyEnergy(burned, true));
            String onTheHome = home.render(Map.of());

            BodyPages.Diet diet = new BodyPages.Diet();
            when(diet.food.energy.today(any(), any())).thenReturn(new DailyEnergy(burned, true));
            String onTheFoodPage = BodyPages.render("diet/index", diet.get(Map.of()).model());

            String head = TemplatePages.element(onTheHome, "class=\"nutrition-head");
            assertThat(head).as("la testata sulla home, con %d kcal di allenamento", burned).isNotEmpty()
                    .contains(burned > 0 ? "Calorie effettive" : "Calorie assunte")
                    .containsPattern(">" + (burned > 0 ? 1060 - burned : 1060) + "<");
            // Dal 10/12 la testata e le pastiglie aprono lo storico della pagina in cui stanno (data-opens-history): a meno
            // di quel collegamento, sono le stesse.
            assertThat(toTheFoodPage(head)).isEqualTo(TemplatePages.element(onTheFoodPage, "class=\"nutrition-head"));
            assertThat(toTheFoodPage(TemplatePages.element(onTheHome, "class=\"macro-rings\"")))
                    .isEqualTo(TemplatePages.element(onTheFoodPage, "class=\"macro-rings\""));
        }
    }

    /**
     * Un frammento solo, e la prova che sulla home è lo stesso: il contenitore della home è quello di
     * {@code /diet} parola per parola, tranne la pagina a cui tornano i suoi collegamenti e la forma del pasto -
     * sulla home la casella nel monitor, sempre aperta dal 07/12 con il pasto passato in fondo al box, su {@code /diet} il
     * foglio (27/09, «Registra un pasto deve rimanere in home col monitor come era prima»; lo stesso modulo,
     * {@code TheMealLogIsInTheMonitorTest}).
     */
    @Test
    @DisplayName("il monitor della home è quello di /diet, salvo la pagina a cui torna, la forma del pasto, la carta dei dettagli e il segno della cornice")
    void oneMonitorTwoPages() throws Exception {
        String home = monitor(new HomePages().render(Map.of()));
        String diet = monitor(BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model()));

        assertThat(home).isNotEmpty();
        String fold = TemplatePages.element(home, "<div class=\"meal-log\" id=\"pasto\"");
        String past = TemplatePages.element(home, "<div class=\"meal-past is-bar\"");
        String sheet = TheWeightSheetComesBackAsTypedTest.sheet(diet, "pasto");
        assertThat(fold).isNotEmpty();
        assertThat(past).isNotEmpty();
        // Dal 30/09 sulla home i pasti e le due righe stanno nella piega di «Dettagli alimentazione»: tolta la carta che li
        // avvolge, quello che c'e' dentro e' quello di /diet.
        // Dal 02/11 la carta con la padella è la testata «Alimentazione», e i pasti, le due righe e gli obiettivi stanno nella
        // tessera «Dettagli alimentazione» sopra i due comandi: tolte la testata e la tessera, il resto è quello di /diet.
        String header = TemplatePages.element(home, "class=\"card next-planned week-plan nutrition-details\"");
        String details = TemplatePages.element(home, "<details class=\"nutrition-fold\"");
        assertThat(details).contains("Dettagli alimentazione").contains("id=\"pasti\"").contains("data-sheet-open=\"settimana\"");
        // Gli obiettivi sono l'ultima riga della tessera, e su /diet stanno sotto le barre: si confrontano a parte.
        String targets = TemplatePages.whole(details, details.lastIndexOf("<div class=\"nutrition-more\""));
        assertThat(targets).contains("data-sheet-open=\"obiettivi\"");
        String inside = details.substring(details.indexOf("</summary>") + "</summary>".length(), details.lastIndexOf("</details>"))
                .replace(targets, "");
        // Dal 12/10 la carta dei dettagli è in cima alla sezione, sotto il titolo (Luca: «spostalo sotto al titolo»), e su
        // /diet i pasti restano in fondo: il contenuto della piega è quello di /diet, e tolto lui il resto è lo stesso.
        String flatDiet = flat(withoutBlankLines(diet.replace(sheet, "")));
        String flatInside = flat(withoutBlankLines(toTheFoodPage(inside))).strip();
        assertThat(flatDiet).contains(flatInside);
        String flatTargets = flat(withoutBlankLines(toTheFoodPage(targets))).strip();
        assertThat(flatDiet).as("gli obiettivi sono gli stessi").contains(flatTargets);
        assertThat(flat(withoutBlankLines(toTheFoodPage(home.replace(fold, "").replace(past, "").replace(header, "").replace(details, "")))))
                .isEqualTo(withoutBlankLines(flatDiet.replace(flatInside, "").replace(flatTargets, "")));
    }

    /** I collegamenti della home scritti come quelli di /diet. */
    private static String toTheFoodPage(String markup) {
        // E lo storico (30/10) dice da quale pagina viene: il suo «da» è la pagina.
        // E dal 04/11 il segno della home (`data-on-home`), che le da' la cornice della carta sola.
        return markup.replace(" data-on-home=\"si\"", "").replace("\"/dashboard\"", "\"/diet\"").replace("\"/dashboard?", "\"/diet?")
                .replace("\"/dashboard#", "\"/diet#").replace("storico?da=home", "storico?da=diet")
                // E dall'08/12 il livello del titolo dei pasti (revisione di accessibilita'): sulla home sta sotto l'h2 della carta,
                // su /diet sotto l'h1 della pagina, e li' si legge di secondo livello.
                .replace("<h3 class=\"nutrition-meals-h\">", "<h3 class=\"nutrition-meals-h\" aria-level=\"2\">");
    }

    /** Senza il rientro delle righe: lo stesso frammento incluso a due profondita' diverse. */
    private static String flat(String markup) {
        return markup.replaceAll("(?m)^[ \\t]+", "");
    }

    /** Le righe vuote che un {@code th:if} o un {@code th:block} lascia al posto di quello che non rende. */
    private static String withoutBlankLines(String markup) {
        return markup.replaceAll("(?m)^[ \\t]*\\r?\\n", "");
    }

    /**
     * Ogni id della home una volta sola, ora che il monitor porta i suoi: i fogli si aprono per id
     * ({@code data-sheet-open}, {@code getElementById}) e un indirizzo con l'ancora ci arriva per id. Trovato col
     * dito il 27/09: la pista della settimana si chiamava {@code settimana} come il foglio «I 7 giorni
     * precedenti», e toccare la riga sulla home non apriva niente - lo script prendeva la pista, la prima delle
     * due.
     */
    @Test
    @DisplayName("sulla home ogni id c'è una volta sola: il foglio dei sette giorni non ha un gemello")
    void everyIdOnce() throws Exception {
        String main = new HomePages().render(Map.of());
        Matcher id = Pattern.compile("\\sid=\"([^\"]+)\"").matcher(main);
        java.util.Map<String, Integer> seen = new java.util.TreeMap<>();
        while (id.find()) {
            seen.merge(id.group(1), 1, Integer::sum);
        }
        seen.values().removeIf(times -> times == 1);
        assertThat(seen).as("id ripetuti sulla home").isEmpty();
    }

    @Test
    @DisplayName("la riga «Alimentazione» non c'è più, c'è la barra delle effettive; il pasto si registra nella casella del monitor")
    void theRowAboveIt() throws Exception {
        String main = new HomePages().render(Map.of());

        assertThat(main).as("la riga «Alimentazione» sopra al monitor non c'è più: /diet è nel menu (Luca, 29/09: «non serve a nulla lì»)")
                .doesNotContain("nutrition-door");
        // Dal 01/12 la barra delle effettive con la percentuale sotto al numero (il mock del box); era l'anello accanto.
        assertThat(monitor(main)).as("sotto la cifra, la barra con la percentuale delle calorie effettive")
                .contains("class=\"nutrition-progress").containsPattern(">\\d+% dell");

        assertThat(main).as("sulla home il pasto non è un foglio").doesNotContain("<dialog class=\"checkin-dialog\" id=\"pasto\"");
        String fold = TemplatePages.element(monitor(main), "<div class=\"meal-log\" id=\"pasto\"");
        assertThat(TheWeightSheetComesBackAsTypedTest.opening(TemplatePages.element(fold, "<form class=\"meal-form\"")))
                .as("il pasto dalla home scambia il monitor della home").contains("hx-target=\"#nutrition\"");
        assertThat(fold).contains("name=\"back\" value=\"/dashboard\"").contains("name=\"meal\"");
    }

    @Test
    @DisplayName("senza modello niente casella del pasto e niente foglio")
    void withoutTheModelNoPlus() throws Exception {
        HomePages home = new HomePages();
        when(home.nutrition.isEstimateAvailable()).thenReturn(false);

        String main = home.render(Map.of());

        assertThat(main).doesNotContain("id=\"pasto\"");
        assertThat(monitor(main)).as("il monitor resta").contains("class=\"nutrition-head\"");
    }

    /**
     * Senza script i comandi del monitor della home tornano sulla home: il server apre il foglio chiesto
     * dall'indirizzo, e i collegamenti, le X e i moduli nominano la home.
     */
    @Test
    @DisplayName("senza script: ?pasto, ?obiettivi, ?settimana e ?correggi aprono il loro foglio sulla home")
    void theSheetsOpenFromTheHome() throws Exception {
        String[][] asked = {{"obiettivi", "true", "obiettivi"},
                {"settimana", "true", "settimana"}, {"correggi", BodyPages.Food.RISO.toString(), "fix-" + BodyPages.Food.RISO}};
        for (String[] one : asked) {
            HomePages home = new HomePages();
            when(home.nutrition.recentDays(any())).thenReturn(List.of());
            String main = home.render(Map.of(), one[0], one[1]);
            assertThat(TheWeightSheetComesBackAsTypedTest.opening(TheWeightSheetComesBackAsTypedTest.sheet(main, one[2])))
                    .as("?%s sulla home", one[0]).contains(" open").contains("data-sheet-autoopen=\"1\"");
        }
        // ?pasto porta alla casella del pasto del monitor, che sulla home è dove un pasto si registra (27/09), sempre aperta
        // dal 07/12: non c'è niente da aprire, e il foglio del pasto sulla home non c'è.
        String meal = new HomePages().render(Map.of(), "pasto", "true");
        assertThat(TemplatePages.element(meal, "<div class=\"meal-log\" id=\"pasto\"")).as("?pasto sulla home").isNotEmpty();
        assertThat(meal).doesNotContain("<dialog class=\"checkin-dialog\" id=\"pasto\"");

        String monitor = monitor(new HomePages().render(Map.of()));
        assertThat(monitor).contains("href=\"/dashboard?settimana=true#settimana\"")
                .contains("href=\"/dashboard?obiettivi=true#obiettivi\"")
                .contains("href=\"/dashboard?correggi=" + BodyPages.Food.RISO + "#fix-" + BodyPages.Food.RISO + "\"")
                .doesNotContain("href=\"/diet?").doesNotContain("href=\"/diet\"").doesNotContain("href=\"/diet#");
        // Ogni modulo del monitor dice da dove viene: il pasto, la correzione, la X di un pasto, gli obiettivi.
        Matcher forms = Pattern.compile("<form [^>]*action=\"/nutrition[^\"]*\"").matcher(monitor);
        int seen = 0;
        while (forms.find()) {
            seen++;
            String form = TemplatePages.whole(monitor, forms.start());
            assertThat(form).as(forms.group()).contains("name=\"back\" value=\"/dashboard\"");
        }
        assertThat(seen).as("pasto, due correzioni, due X, obiettivi").isGreaterThanOrEqualTo(6);
    }

    /**
     * Con lo script, un gesto sul monitor della home scambia il monitor della home: il contenitore intero,
     * con la cifra di {@code /diet} (con un allenamento, le effettive) e i collegamenti che tornano alla home.
     */
    @Test
    @DisplayName("con lo script, un pasto dalla home torna nel monitor della home, con la cifra di /diet")
    void aMealFromTheHomeSwapsTheMonitor() throws Exception {
        BodyPages.Food food = new BodyPages.Food();
        when(food.energy.today(any(), any())).thenReturn(new DailyEnergy(389, true));
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.ok());

        MvcResult swap = food.mvc.perform(MockMvcRequestBuilders.multipart("/nutrition")
                .param("meal", "pane e marmellata").param("back", "/dashboard").header("HX-Request", "true")).andReturn();

        assertThat(swap.getModelAndView().getViewName()).isEqualTo("fragments/nutrition-card :: nutritionCard");
        String card = BodyPages.Food.card(swap.getModelAndView().getViewName(), swap.getModelAndView().getModel());
        assertThat(TemplatePages.element(card, "class=\"nutrition-head")).contains("Calorie effettive").contains(">671<");
        assertThat(card).contains("name=\"back\" value=\"/dashboard\"")
                .contains("href=\"/dashboard?obiettivi=true#obiettivi\"").doesNotContain("href=\"/diet?");

        for (var other : List.of(
                MockMvcRequestBuilders.post("/nutrition/" + BodyPages.Food.RISO + "/delete"),
                MockMvcRequestBuilders.post("/nutrition/targets").param("kcal", "2100"))) {
            when(food.users.updateMacroTargets(eq(BodyPages.ATHLETE), any())).thenReturn(null);
            MvcResult answer = food.mvc.perform(other.param("back", "/dashboard").header("HX-Request", "true")).andReturn();
            assertThat(BodyPages.Food.card(answer.getModelAndView().getViewName(), answer.getModelAndView().getModel()))
                    .contains("href=\"/dashboard?obiettivi=true#obiettivi\"");
        }
    }

    /**
     * Senza pasti, la frase dice dove sta il comando: su {@code /diet} è «Aggiungi un pasto» in cima alla pagina,
     * sulla home è «Registra un pasto», la piega in fondo alle cifre subito sopra (fino al 27/09 il {@code +} della
     * riga «Alimentazione»). Visto sul banco il 27/09: la home diceva «con il comando in cima alla pagina», e in cima
     * alla home non c'è.
     */
    @Test
    @DisplayName("senza pasti, sulla home la frase indica «Registra un pasto» qui sopra, non un comando in cima alla pagina")
    void theEmptyDaySaysWhereTheCommandIs() throws Exception {
        HomePages home = new HomePages();
        when(home.nutrition.today(BodyPages.ATHLETE)).thenReturn(new app.myono.dto.NutritionDay(BodyPages.NOW.today(),
                List.of(), new app.myono.dto.NutritionDay.Targets(2200, 280, 120, 65, false, false)));

        String meals = TemplatePages.element(home.render(Map.of()), "<div class=\"nutrition-meals\"");

        assertThat(meals).contains("Niente registrato oggi.").contains("con «Registra un pasto», qui sopra")
                .doesNotContain("in cima alla pagina");
        String diet = TemplatePages.element(BodyPages.render("diet/index", emptyDiet()), "<div class=\"nutrition-meals\"");
        assertThat(diet).contains("in cima alla pagina");
    }

    private static Map<String, Object> emptyDiet() {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.food.nutrition.today(BodyPages.ATHLETE)).thenReturn(new app.myono.dto.NutritionDay(
                BodyPages.NOW.today(), List.of(), new app.myono.dto.NutritionDay.Targets(2200, 280, 120, 65, false, false)));
        return diet.get(Map.of()).model();
    }

    @Test
    @DisplayName("l'avviso del peso apre ancora il foglio della pesata")
    void theWeightBannerStillOpensItsSheet() {
        HomePages due = new HomePages();
        when(due.weights.reminderDue(any())).thenReturn(true);
        List<?> banners = (List<?>) due.model(Map.of()).getAttribute("setupBanners");
        assertThat(banners).extracting(banner -> ((app.myono.dto.SetupBanner) banner).href())
                .contains("/weight?pesa=true#pesa");
    }

    private static int count(String text, String what) {
        int n = 0;
        for (int at = text.indexOf(what); at >= 0; at = text.indexOf(what, at + 1)) {
            n++;
        }
        return n;
    }

    /**
     * La carta del saluto porta il disegno del mock come SVG, uno per tavolozza (Luca, 29/09: «creala come svg con varie varianti e
     * mettila come sfondo della card», «onda segue accento»): quattro file piccoli, ognuno con i colori della sua tavolozza dentro,
     * scelti dalla variabile che ogni tavolozza definisce. Un SVG usato come immagine non legge le variabili del foglio.
     */
    @Test
    @DisplayName("il saluto: un SVG per tavolozza, ben formato, scelto dalla tavolozza; il colore segue l'accento")
    void theGreetingCarriesTheMocksDrawing() throws Exception {
        String css = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        for (String palette : new String[] {"pink", "atomic", "chrome", "neon", "tiffany"}) {
            java.nio.file.Path image = java.nio.file.Path.of("src/main/resources/static/img/home/saluto-onda-" + palette + "-accesa.svg");
            assertThat(image).exists();
            String svg = java.nio.file.Files.readString(image);
            assertThat(java.nio.file.Files.size(image)).as("uno sfondo pesa poco").isLessThan(4_000);
            // Un commento XML non puo' contenere due trattini di seguito: il file non si apre, e la carta resta senza disegno.
            for (String comment : java.util.regex.Pattern.compile("(?s)<!--(.*?)-->").matcher(svg).results().map(m -> m.group(1)).toList()) {
                assertThat(comment).as("commento di %s: niente '--' dentro", palette).doesNotContain("--");
            }
            assertThat(css).as("la tavolozza %s sceglie il suo file", palette)
                    .contains("--greeting-wave: url('/img/home/saluto-onda-" + palette + "-accesa.svg');");
        }
        assertThat(css).contains("background: var(--greeting-wave) right bottom / auto 100% no-repeat;")
                .doesNotContain("saluto-onda-principale").doesNotContain("page-top-wave");
        String home = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/templates/dashboard/index.html"))
                .replaceAll("(?s)<!--/\\*.*?\\*/-->", "");
        assertThat(home).doesNotContain("page-top-wave");
    }
}
