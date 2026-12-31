package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.ActivitySummary;
import app.myono.dto.CatalogExercise;
import app.myono.dto.HeartPreview;
import app.myono.dto.LastSessionCard;
import app.myono.dto.MuscleMap;
import app.myono.dto.StoryCard;
import app.myono.dto.StoryCard.Stat;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The Racing card of a shared workout (22/12, Luca, on the mock-ups he approved): <i>«Racing, al posto della carta App»</i>,
 * <i>«Anche le corsa e altri sport»</i>, the background <i>«molto sfumato»</i>, and <i>«rimpicciolita non deve mostrare contorni,
 * linea battito [...] colore della palette selezionata e anche icona alta»</i>.
 *
 * <p>The drawing was looked at in Chromium, on a dark photo and on snow, full size and shrunk, and the saved file beside the
 * screen (DECISIONI 2026-12-22). The tests have no JavaScript engine: here is what the server writes, and the shapes of the
 * script that drawing stands on.
 */
class TheRacingCardTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/story.js");
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 18);

    private static ActivitySummary workout(String sport, Integer heartRate) {
        return new ActivitySummary(UUID.randomUUID(), DAY.atTime(14, 7).atZone(ROME).toInstant(), sport, "Corsa", 2900, 10_020.0,
                null, heartRate, null, null, null, null, 712, "IN_APP", UUID.randomUUID(), null, null, null, null, "HEALTH_CONNECT",
                "garmin");
    }

    private static String sheet(LastSessionCard block, List<Stat> racing) {
        Map<String, Object> model = new HashMap<>();
        model.put("card", new StoryCard(List.of(new Stat("Tempo", "48:20")), false, racing));
        model.put("block", block);
        model.put("muscles", block.muscles());
        model.put("when", new AvailableInTheAppTest.Clock(ROME));
        model.put("today", DAY);
        return TemplatePages.view("fragments/story :: sheet", model);
    }

    @Test
    @DisplayName("una corsa porta i suoi numeri con il più grande per primo, e il battito con la media")
    void aRunCarriesItsFiguresAndItsHeart() {
        HeartPreview line = new HeartPreview("M4 40 L60 12 L116 24");
        String html = sheet(new LastSessionCard(workout("RUNNING", 148), null, null, null, null).withHeart(line),
                List.of(new Stat("Distanza", "10,02 km"), new Stat("Tempo", "48:20"), new Stat("Passo medio", "4:49/km"),
                        new Stat("Calorie", "712 kcal")));
        String face = TemplatePages.element(html, "data-story-face");
        assertThat(face).as("26/12: «Togli la data da racing»").doesNotContain("data-face-day");
        assertThat(TemplatePages.element(face, "data-face-racing"))
                .containsSubsequence("data-value=\"10,02 km\"", "data-value=\"48:20\"", "data-value=\"4:49/km\"",
                        "data-value=\"712 kcal\"");
        assertThat(face).as("31/12: «togliamo fc media», la linea resta").contains("data-face-heart")
                .doesNotContain("data-average");
    }

    @Test
    @DisplayName("la carta App non c'è più: si parte da Racing, che ha le tavolozze e non la griglia")
    void racingTakesThePlaceOfTheAppCard() {
        MuscleMap map = new MuscleMap(false, 3000, List.of(
                new MuscleMap.Group(CatalogExercise.Muscle.CHEST, 2000, 66, MuscleMap.colour(66, 66))));
        String html = sheet(new LastSessionCard(workout("STRENGTH", null), null, null, 3000, null, map), List.of());
        assertThat(html).containsPattern("name=\"story-card-look\"[^>]*value=\"racing\"[^>]*checked")
                .doesNotContain("value=\"app\"").contains("data-look=\"racing\"").contains("data-story-shade");
        assertThat(html).containsPattern("(?s)data-for=\"racing\">\\s*<legend[^>]*>Colore")
                .containsPattern("(?s)data-for=\"bn\">\\s*<legend[^>]*>Valori");
    }

    @Test
    @DisplayName("il buio non ha lati: largo quanto la cartolina, segue la carta, e nell'immagine sta sotto al marchio")
    void theDarkHasNoSides() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        assertThat(function(script, "racingShade")).contains("c.fillRect(0, from, G.W, end - from)").contains("* o.s")
                .contains("o.via");
        assertThat(function(script, "racingCard")).as("nessun bordo, nessun riquadro").doesNotContain("stroke").doesNotContain("roundedRect");
        assertThat(function(script, "posa")).as("a ogni movimento del dito").contains("showShade();");
        assertThat(function(script, "sopraLaFoto")).containsSubsequence("racingShade(c);", "c.drawImage(canvas, 0, 0);");
    }

    @Test
    @DisplayName("la vignettatura non spegne la foto: angoli al più al 60%, e sotto la carta il buio non passa il 75%")
    void theVignetteLeavesThePhotoAlive() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        double corner = number(function(script, "vignetta"), "addColorStop\\(1, \"rgba\\(0,0,0,([.0-9]+)\\)");
        double shade = number(script, "var SHADE = ([.0-9]+);");
        assertThat(corner).as("Luca, 23/12: «troppa vignettatura», era 0.85").isBetween(0.3, 0.6);
        assertThat(shade).as("sulla neve le parole bianche si leggono ancora, e la foto sotto le scritte resta viva")
                .isBetween(0.7, 0.75);
    }

    @Test
    @DisplayName("in fondo alla carta Racing il nero sfumato: al bordo il buio supera il 90%, e senza foto si vede lo stesso")
    void theFootOfTheRacingCardIsBlack() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        double shade = number(script, "var SHADE = ([.0-9]+);");
        double foot = number(script, "var FOOT = ([.0-9]+);");
        assertThat(1 - (1 - shade) * (1 - foot)).as("26/12: «rimetti il nero sfumato in basso alla card racing»")
                .isGreaterThan(0.9);
        assertThat(function(script, "racingShade")).as("il piede segue la carta come il resto del buio")
                .contains("FOOT * left * softStep(").contains("c.fillRect(0, footFrom, G.W, G.H - footFrom)");
        assertThat(function(script, "sfondo")).as("senza foto il fondo della cartolina coprirebbe il buio")
                .contains("!groundUnderTheShade()");
        assertThat(function(script, "disegnaFoto")).as("e va sulla tela della foto, sotto il buio")
                .contains("var under = !!photo || groundUnderTheShade();").contains("fotoTela.hidden = !under;")
                .contains("canvas.classList.toggle(\"has-photo\", under);");
    }

    @Test
    @DisplayName("ogni parola e ogni numero sullo stesso bordo, l'icona dal lato interno, senza «Distanza», e a destra «km 7,00»")
    void everythingStartsOnOneEdge() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        String card = function(script, "racingCard");
        assertThat(card).as("31/12: «tutti i numeri e font allineati al bordo dx o al bordo sx uguali»")
                .contains("var right = allineamento === \"destra\";").contains("var edge = right ? x + w : x;")
                .contains("racingWords(faccia.title.toUpperCase(), edge, y + 64, 80, w - 96, white, 800);")
                .contains("iconIn(faccia.img, accent, right ? edge - titleW - 96 : edge + titleW + 24, y + 2, 72);")
                .contains("numberWithUnit(hero.value, right ? edge - RACING_SLANT : x - 4,")
                .doesNotContain("hero.label").doesNotContain("faccia.day");
        assertThat(function(script, "numberWithUnit")).contains("var at = endsAtX ? x - unitWidth() : x;")
                .as("31/12: «allineati a dx metti km e poi il numero»")
                .containsSubsequence("if (endsAtX && parts.u) {", "ctx.fillText(parts.u, at, y);",
                        "ctx.fillText(parts.n, at + uw + s * 0.1, y);");
        assertThat(function(script, "firmaDelVideo")).as("cambiare lato rifà il video").contains("allineamento");
    }

    @Test
    @DisplayName("con il battito: tempo sopra passo sul bordo, la linea nel resto, «Battito» sul bordo opposto, niente media né calorie")
    void timeAndPaceStandBesideTheHeart() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        String card = function(script, "racingCard");
        assertThat(card).as("31/12: «togliamo fc media e kcal e mettiamo tempo e passo dove ora c'è fc media»")
                .contains("faccia.racing.slice(1).filter(function (f) { return !isCalories(f); }).slice(0, 2)")
                .contains("var row = heart ? [] : faccia.racing.slice(1, 4);").doesNotContain("average");
        String foot = function(script, "racingHeart");
        assertThat(foot).as("«uno sopra l'altro [...] stessi margini»: fra i numeri e la linea quanto sotto")
                .contains("var lineW = aside.length ? w - stackW - RACING_GAP : w;")
                .contains("var ty = y + i * 128;")
                .contains("numberWithUnit(figure.value, right ? edge - RACING_SLANT : edge, ty + 104, 88, stackW,");
        assertThat(foot).as("«Battito [...] spostalo a dx nell'allineamento a sx e viceversa», «solo il testo»")
                .contains("ctx.textAlign = right ? \"left\" : \"right\";")
                .contains("racingWords(heart.label, right ? lineX : lineX + lineW,")
                .contains("heartLine(heart, lineX, y + 48, lineW, tall - 48, accent);");
        assertThat(card).as("«la linea è attaccata a km e c'è troppo margine sotto»: la riga staccata dai km, niente sotto")
                .contains("RACING_RULE + 2 + RACING_UNDER_RULE + Math.max(").contains("top + (heart ? RACING_RULE : 32)");
        assertThat(number(script, "var RACING_RULE = ([0-9]+);")).as("«meno margine sopra e sotto linea»").isBetween(33.0, 56.0);
        assertThat(number(script, "var RACING_UNDER_RULE = ([0-9]+);")).isBetween(24.0, 56.0);
        assertThat(number(script, "var RACING_HERO = ([0-9]+);")).as("«abbassa i km»: era 200").isGreaterThan(200.0);
    }

    @Test
    @DisplayName("una riga di valori non esce dalla carta: le caselle larghe quanto serve, e se non basta tutto più piccolo insieme")
    void aRowOfFiguresStaysOnTheCard() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        assertThat(function(script, "rowCells")).as("31/12: «Zona 4 · 147 bpm» fuori dalla Scheda tecnica e dal Biglietto")
                .contains("var scale = Math.min(1, w / total);").contains("widths.push(n * scale + spare);");
        assertThat(function(script, "figureTable")).contains("var row = inRow ? rowCells(values, w, look) : null;")
                .contains("look.label * k * (row ? row.scale : 1)").contains("look.rowValue * row.scale");
    }

    @Test
    @DisplayName("aprire la scheda «Carta» mostra la carta, senza dover toccare un colore")
    void theCardsToolShowsTheCard() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        assertThat(function(script, "showTheCard")).as("26/12: «quando tocco icona card non la mostra»")
                .contains("[data-story-layout][value=\\\"carta\\\"]").contains("disposizione = \"carta\";");
        assertThat(script).as("26/12, the tabs under the postcard").contains("if (name === \"carta\" && showTheCard()) {");
    }

    @Test
    @DisplayName("si aspettano le lettere della carta, e cambiare carta rifà il video")
    void theLettersAndTheVideo() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        assertThat(function(script, "pronti")).contains("italic 700 20px 'Barlow Condensed'").contains("italic 800 20px 'Barlow Condensed'");
        assertThat(function(script, "firmaDelVideo")).contains("cardLook").contains("cardPalette");
    }

    private static double number(String text, String pattern) {
        Matcher found = Pattern.compile(pattern).matcher(text);
        assertThat(found.find()).as("%s", pattern).isTrue();
        return Double.parseDouble(found.group(1));
    }

    private static String function(String script, String name) {
        int from = script.indexOf("function " + name + "(");
        assertThat(from).as("function %s", name).isPositive();
        return script.substring(from, script.indexOf("\n  }\n", from));
    }
}
