package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;

import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;

/**
 * La testata «In programma» e le carte sotto (Luca, 02/11, mock B): la carta con il calendario e la riga che il server
 * scrive, sopra il check-up, i risultati, la gara e le sedute del giorno; le carte sotto rientrate di 16 per lato con il nome
 * a 0,92 em; e nell'angolo di ognuna il triangolo del suo colore, dentro al bordo - nero la seduta, giallo la gara, arancione
 * il risultato, azzurro il check-up, uguali in ogni tavolozza. Le misure e i colori si chiedono alla cascata.
 */
class TheComingUpHeadTest {

    @AfterEach
    void forgetTheLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    @DisplayName("la testata sta sopra le carte, con la riga scritta dal server da quello che le carte mostrano")
    void theHeadSaysWhatIsBelow() throws Exception {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        HomePages home = new HomePages();
        LocalDate today = BodyPages.NOW.today();
        PlannedSessionView run = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, today, null, null, null,
                null, null, null, PlannedStatus.PLANNED, null, null);
        when(home.planned.next(any())).thenReturn(List.of(run));
        when(home.planned.plannedBetween(any(), any(), any())).thenReturn(List.of(run));

        String main = home.render(Map.of());
        String head = TemplatePages.element(main, "class=\"card next-planned week-plan coming-up\"");
        assertThat(head).as("la testata c'e', con il calendario").contains("data-photo=\"calendar\"")
                .contains("In programma").contains("Settimana")
                .contains("<p class=\"coming-up-line\">Oggi la corsa · il check-up da fare</p>");
        int at = main.indexOf("coming-up\"");
        assertThat(at).as("sopra il check-up e le sedute di oggi")
                .isLessThan(main.indexOf("checkup-card")).isLessThan(main.indexOf("class=\"week-today\""))
                .isGreaterThan(main.indexOf("coming-up-box"));
    }

    /**
     * Luca, 03/11, con il mock C: <i>«Nella scheda in programma mostri sempre la prossima seduta in programma, togli la scritta
     * blu in programma, togli il numero a fianco al giorno e lasci solo la scritta del giorno al posto di in programma. E poi
     * metti sotto una scritta bianca [...] allineata a sinistra alle schede, con scritto [...] seduta successiva e la seduta che
     * viene dopo, quella programmata»</i>, e <i>«Le schede delle discipline vanno sempre sopra a quelle delle gare e dei
     * risultati delle gare»</i>. La seduta dopo e' quella del primo giorno programmato dopo il giorno in cima.
     */
    @Test
    @DisplayName("in cima la prossima seduta col solo giorno, poi la seduta dopo, senza scritte sopra, sopra i risultati e la gara")
    void theNextSessionFollows() throws Exception {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        HomePages home = new HomePages();
        LocalDate today = BodyPages.NOW.today();
        PlannedSessionView run = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, today, null, null, null,
                null, null, null, PlannedStatus.PLANNED, null, null);
        // La settimana della prova finisce domenica, e oggi e' sabato: la seduta dopo e' domani.
        PlannedSessionView gym = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, today.plusDays(1), null, null,
                null, null, null, null, PlannedStatus.PLANNED, null, null);
        when(home.planned.next(any())).thenReturn(List.of(run, gym));
        when(home.planned.plannedBetween(any(), any(), any())).thenReturn(List.of(run, gym));

        String main = home.render(Map.of());
        String top = TemplatePages.element(main, "class=\"week-today\"");
        assertThat(top).as("niente «In programma» blu nelle carte in cima").doesNotContain("next-planned-eyebrow");
        assertThat(top).contains(">oggi<").contains("Corsa");
        assertThat(top).as("la seduta dopo").contains(">domani<").contains("Palestra");
        assertThat(top.indexOf("Corsa")).isLessThan(top.indexOf("Palestra"));
        // La scritta sopra la seduta dopo e' tolta il 07/11 (Luca, cerchiandola: «Elimina anche questo»).
        String box = TemplatePages.element(main, "class=\"card coming-up-box\"");
        assertThat(box).as("dentro la scheda unica").contains("Palestra").doesNotContain("Seduta successiva")
                .doesNotContain("week-next-label");
    }

    @Test
    @DisplayName("in cima un giorno che non e' oggi ne' domani si dice col solo nome, senza la data; sotto la settimana con la data")
    void theDayWithoutItsNumber() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        LocalDate day = LocalDate.of(2026, 11, 6);
        PlannedSessionView run = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, day, null, null, null,
                null, null, null, PlannedStatus.PLANNED, null, null);
        Map<String, Object> model = new java.util.HashMap<>();
        model.put("plan", new app.myono.dto.DayPlan(day, List.of(run)));
        model.put("today", LocalDate.of(2026, 11, 3));
        String lead = TemplatePages.view("fragments/week-strip :: dayCards(plan=${plan}, lead=true)", model);
        assertThat(lead).as("l'occhiello: il giorno senza la data (la data resta nella piega, nella casella «Giorno»)").contains(">venerdì<").doesNotContain("venerdì 06/11").doesNotContain("next-planned-eyebrow")
                .contains("is-day-only");
        String below = TemplatePages.view("fragments/week-strip :: dayCards(plan=${plan}, lead=false)", model);
        assertThat(below).contains("venerdì 06/11").contains("next-planned-eyebrow");
    }

    @Test
    @DisplayName("l'ordine sotto la testata: il check-up, la prossima seduta, il risultato da scrivere, la prossima gara")
    void theOrderUnderTheHead() throws IOException {
        // Luca, 02/11 sera: «deve esserci sempre per primo il checkup giornaliero che poi sparisce una volta fatto, per secondo
        // [...] la prossima attività di allenamento programmata che una volta sparito il checkup va per prima, poi sotto la gara
        // da cui inserire i risultati se c'è e sotto ancora la prossima gara». Le carte si rendono nell'ordine del modello della
        // home: si guarda l'ordine dei quattro frammenti che le disegnano.
        String home = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/templates/dashboard/index.html"));
        int checkUp = home.indexOf("~{fragments/daily-check-in :: programCard}");
        int today = home.indexOf("~{fragments/week-strip :: today}");
        int results = home.indexOf("~{fragments/week-strip :: resultCards}");
        int race = home.indexOf("~{fragments/week-strip :: raceCard}");
        assertThat(checkUp).isPositive().isLessThan(today);
        assertThat(today).isLessThan(results);
        assertThat(results).isLessThan(race);
    }

    /** Dal 03/11 le carte stanno nella scheda unica (mock A), non piu' nella colonna. */
    private static final String BOX = "section.card.coming-up-box";

    private static List<Cascade.El> card(String card) {
        return Cascade.chain("html", "body", "main.app-shell", BOX, card);
    }

    private static List<Cascade.El> planned() {
        return Cascade.chain("html", "body", "main.app-shell", BOX, "div.week-today", "div.week-plan-day",
                "div.card.next-planned.week-plan");
    }

    private static String afterOf(List<Cascade.El> chain, String property) throws IOException {
        Cascade.Winner winner = Cascade.app().winner(chain, property, Cascade.Context.PHONE, "::after");
        return winner == null ? null : winner.value();
    }

    /** Quanto manca a un test o a una gara, bianco per ogni data (07/11, Luca: «"tra 3 giorni" falla in bianco sempre»). */
    @Test
    @DisplayName("«fra 3 giorni» su un test e su una gara e' bianco, il punto davanti resta grigio")
    void howFarIsWhite() throws IOException {
        for (String kind : List.of("div.card.next-planned.week-plan.race-card.test-card", "div.card.next-planned.week-plan.race-card")) {
            List<Cascade.El> when = new java.util.ArrayList<>(card(kind));
            when.addAll(Cascade.chain("div.card-head", "span.card-eyebrow.next-planned-head", "span.next-planned-when"));
            Cascade.Winner colour = Cascade.app().winner(when, "color", Cascade.Context.PHONE);
            assertThat(colour == null ? null : colour.value()).as(kind).isEqualTo("var(--ink)");
            Cascade.Winner dot = Cascade.app().winner(when, "color", Cascade.Context.PHONE, "::before");
            assertThat(dot == null ? null : dot.value()).as(kind + " il punto").isEqualTo("var(--mut2)");
        }
    }

    @Test
    @DisplayName("il triangolo: in basso a sinistra, dentro al bordo, 28 per 28, tagliato in diagonale, del colore di cosa e' la carta")
    void theCornerIsTheKindsColour() throws IOException {
        Map<String, List<Cascade.El>> cards = Map.of(
                "var(--corner-checkup)", card("a.card.next-planned.week-plan.checkup-card"),
                "var(--corner-result)", card("div.card.next-planned.week-plan.race-card.result-card"),
                "var(--corner-test)", card("div.card.next-planned.week-plan.race-card.test-card"),
                "var(--corner-race)", card("div.card.next-planned.week-plan.race-card"),
                "var(--corner-plan)", planned());
        for (var each : cards.entrySet()) {
            List<Cascade.El> chain = each.getValue();
            assertThat(afterOf(chain, "background-color")).as(each.getKey()).isEqualTo(each.getKey());
            // L'ombra della carta sul triangolo, come una fetta tagliata (Luca, 02/11, mock A «lieve»): sopra al colore, e non la
            // cancella una regola di colore scritta con la scorciatoia `background`.
            assertThat(afterOf(chain, "background-image")).as(each.getKey())
                    .isEqualTo("linear-gradient(to bottom left, transparent 50%, rgb(0 0 0 / .55) 50%, rgb(0 0 0 / 0) 72%)");
            assertThat(afterOf(chain, "position")).isEqualTo("absolute");
            assertThat(afterOf(chain, "bottom")).isEqualTo("1px");
            assertThat(afterOf(chain, "left")).isEqualTo("1px");
            assertThat(afterOf(chain, "width")).isEqualTo("28px");
            assertThat(afterOf(chain, "height")).isEqualTo("28px");
            assertThat(afterOf(chain, "clip-path")).isEqualTo("polygon(0 0, 0 100%, 100% 100%)");
            assertThat(afterOf(chain, "border-bottom-left-radius")).isEqualTo("calc(var(--r) - 2px)");
            assertThat(afterOf(chain, "pointer-events")).isEqualTo("none");
        }
        assertThat(afterOf(Cascade.chain("html", "body", "main.app-shell", "section.card.home-section",
                "section.next-workout", "div.week-plans", "div.week-plan-day", "div.card.next-planned.week-plan"), "content"))
                .as("sotto la settimana le carte del giorno non hanno il triangolo").isNull();
    }

    @Test
    @DisplayName("i quattro colori sono gettoni scritti una volta, in :root, e nessuna tavolozza li cambia")
    void theColoursAreFixed() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        Map<String, String> wanted = Map.of("--corner-plan", "#c9ccd1", "--corner-race", "#e53935",
                "--corner-result", "#ff7a1a", "--corner-checkup", "#4fc3f7", "--corner-test", "#f5c518");
        String root = css.substring(css.indexOf(":root {"), css.indexOf('}', css.indexOf(":root {")));
        for (var token : wanted.entrySet()) {
            Matcher declared = Pattern.compile("(?<![\\w-])" + token.getKey() + "\\s*:").matcher(css);
            int count = 0;
            while (declared.find()) {
                count++;
            }
            assertThat(count).as(token.getKey() + " dichiarato una volta sola").isEqualTo(1);
            assertThat(root).contains(token.getKey() + ": " + token.getValue() + ";");
        }
    }

    @Test
    @DisplayName("le carte sotto la testata: 16 per lato, il nome a 28 per tutte; la testata col titolo a 24")
    void theCardsBelowAreALittleSmaller() throws IOException {
        Cascade css = Cascade.app();
        for (List<Cascade.El> chain : List.of(card("a.card.next-planned.week-plan.checkup-card"),
                card("div.card.next-planned.week-plan.race-card"),
                Cascade.chain("html", "body", "main.app-shell", BOX, "div.week-today"))) {
            assertThat(css.winner(chain, "margin-left", Cascade.Context.PHONE).value()).isEqualTo("16px");
            assertThat(css.winner(chain, "margin-right", Cascade.Context.PHONE).value()).isEqualTo("16px");
        }
        for (List<Cascade.El> chain : List.of(card("a.card.next-planned.week-plan.checkup-card"),
                card("div.card.next-planned.week-plan.race-card"), planned())) {
            List<Cascade.El> title = new java.util.ArrayList<>(chain);
            title.add(Cascade.El.of("div.card-head"));
            title.add(Cascade.El.of("h3.next-planned-title"));
            // Era 0,92 em, «un pelino più piccole» (02/11); dal 09/11 la stessa misura per tutte, grande (Luca: «stesse dimensioni
            // del font per il titolo di tutte le card»). La misura per tipo di carta la tiene TheDisciplineIsBigTest.
            assertThat(css.winner(title, "font-size", Cascade.Context.PHONE).value()).isEqualTo("28px");
        }
        List<Cascade.El> head = Cascade.chain("html", "body", "main.app-shell", BOX,
                "div.card.next-planned.week-plan.coming-up", "div.card-head", "h2.next-planned-title");
        assertThat(css.winner(head, "font-size", Cascade.Context.PHONE).value()).isEqualTo("24px");
        assertThat(css.winner(Cascade.chain("html", "body", "main.app-shell", "section.card.home-section",
                "section.next-workout", "div.week-plans", "div.week-plan-day", "div.card.next-planned.week-plan",
                "div.card-head", "h3.next-planned-title"), "font-size", Cascade.Context.PHONE).value())
                .as("sotto la settimana il nome resta quello di sempre").isEqualTo("21px");
    }

    @Test
    @DisplayName("la scheda unica: la testata ne e' la cima, e le carte dentro restano carte")
    void oneCardHoldsThemAll() throws Exception {
        // Luca, 03/11, mock A: «una scheda unica che larga come la card iniziale che racchiude tutte le card in programma».
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        HomePages home = new HomePages();
        String main = home.render(Map.of());
        String box = TemplatePages.element(main, "class=\"card coming-up-box\"");
        assertThat(box).as("la testata e il check-up sono dentro la scheda")
                .contains("coming-up\"").contains("checkup-card");

        Cascade css = Cascade.app();
        // La faccia e il contorno di una carta della pagina: `.card .card` li toglie a una carta dentro un'altra.
        List<Cascade.El> page = Cascade.chain("html", "body", "main.app-shell", "section.card");
        String face = css.winner(page, "background", Cascade.Context.PHONE).value().replaceAll("\\s+", " ");
        for (List<Cascade.El> chain : List.of(card("a.card.next-planned.week-plan.checkup-card"),
                card("div.card.next-planned.week-plan.race-card"),
                card("div.card.next-planned.week-plan.race-card.result-card"), planned())) {
            String which = String.valueOf(chain.get(chain.size() - 1));
            assertThat(css.winner(chain, "background", Cascade.Context.PHONE).value().replaceAll("\\s+", " "))
                    .as("la faccia di %s", which).isEqualTo(face);
            assertThat(css.winner(chain, "border", Cascade.Context.PHONE).value()).as("il bordo di %s", which)
                    .isEqualTo("1px solid var(--line)");
            assertThat(css.winner(chain, "border-radius", Cascade.Context.PHONE).value()).isEqualTo("var(--r)");
            assertThat(css.winner(chain, "box-shadow", Cascade.Context.PHONE).value().replaceAll("\\s+", " "))
                    .as("il fianco e l'ombra di %s", which).startsWith("var(--edge-lit), var(--lift-edge),");
            for (String side : List.of("padding-top", "padding-bottom", "padding-left", "padding-right")) {
                assertThat(css.winner(chain, side, Cascade.Context.PHONE).value()).as("%s di %s", side, which)
                        .isEqualTo("16px");
            }
        }
        assertThat(css.winner(card("div.card.next-planned.week-plan.race-card"), "border-color", Cascade.Context.PHONE)
                .value()).as("la gara tiene il bordo nell'accento").contains("var(--accent)");

        // La testata: a filo della scheda, senza contorno ne' ombra sua, la faccia della scheda; e dal 03/11 nessuna riga sotto
        // (Luca, cerchiandola: «Togli questa riga»).
        List<Cascade.El> head = card("div.card.next-planned.week-plan.coming-up");
        // Il margine sopra lo dicono anche le regole fra fratelli (`.card h3 + ul`), che la cascata di prova non sa valutare:
        // lo si guarda in Chromium, con la scheda a filo della testata.
        for (String side : List.of("margin-left", "margin-right", "margin-bottom")) {
            assertThat(css.winner(head, side, Cascade.Context.PHONE).value()).as(side).isEqualTo("0");
        }
        assertThat(css.winner(head, "border", Cascade.Context.PHONE).value()).isEqualTo("0");
        Cascade.Winner below = css.winner(head, "border-bottom", Cascade.Context.PHONE);
        assertThat(below == null ? "0" : below.value()).as("nessuna riga sotto la testata: vale il `border: 0`")
                .isEqualTo("0");
        assertThat(css.winner(head, "box-shadow", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(css.winner(head, "background", Cascade.Context.PHONE).value()).isEqualTo("inherit");
        assertThat(css.winner(head, "border-radius", Cascade.Context.PHONE).value())
                .isEqualTo("calc(var(--r) - 1px) calc(var(--r) - 1px) 0 0");

        // La scheda: nessun rientro sopra e ai lati (la testata e' la cima), 16 sotto l'ultima carta.
        List<Cascade.El> outer = Cascade.chain("html", "body", "main.app-shell", BOX);
        assertThat(css.winner(outer, "padding-top", Cascade.Context.PHONE).value()).isEqualTo("0");
        assertThat(css.winner(outer, "padding-left", Cascade.Context.PHONE).value()).isEqualTo("0");
        assertThat(css.winner(outer, "padding-bottom", Cascade.Context.PHONE).value()).isEqualTo("16px");
        assertThat(css.winner(Cascade.chain("html", "body", "main.app-shell", BOX, "div.week-today"), "margin-top",
                Cascade.Context.PHONE).value()).as("le sedute a 16 dalla carta sopra").isEqualTo("16px");
    }

    @Test
    @DisplayName("le due foto nuove hanno un nome nuovo, e il file c'e'")
    void theNewPhotos() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        for (String photo : List.of("programma-calendario-scrivania.webp", "piano-cronometro-tavolo.webp")) {
            assertThat(css).contains("url('/img/home/" + photo + "')");
            assertThat(Path.of("src/main/resources/static/img/home", photo)).exists();
        }
    }
}
