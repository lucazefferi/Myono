package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DailyCheckInTrendView;
import app.myono.dto.DailyCheckInView;
import app.myono.model.SorenessArea;

/**
 * {@code /check-up} è la pagina 02 del mock (taglio 7, 26/09), resa con il controller vero.
 *
 * <p>La testata fuori dalle carte con il giorno del check-up come occhiello, una riga e il «?»; il titolo
 * scritto una volta nella pagina (era tre: pagina, carta, foglio) e una nel foglio; la carta di oggi
 * senza piega, con cinque cerchi; «Andamento» con i tre intervalli e una carta sola con una riga per
 * segnale, e sotto ogni riga la curva - una curva, mai una spezzata: <i>«tutti i grafici periodizzati in
 * app devono avere andamento tangenziale curvo»</i>.
 */
class TheCheckUpPageReadsLikeTheMockTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 26);

    @Test
    @DisplayName("la testata: il giorno, un titolo solo, una riga e il «?»")
    void theHeading() {
        String main = page(null);

        assertThat(count(main, "<h1")).isEqualTo(1);
        String top = TemplatePages.element(main, "class=\"page-top");
        assertThat(top).contains("sabato 26 settembre").contains("Check-up giornaliero")
                .contains("page-top-explain").contains("explain-mark");
        assertThat(count(main, "Check-up giornaliero"))
                .as("nella testata e nel titolo del foglio, non più anche nella carta")
                .isEqualTo(2);
    }

    @Test
    @DisplayName("la carta di oggi: niente piega, «Oggi», cinque cerchi vuoti, e il comando")
    void todayToDo() {
        String whole = TemplatePages.element(page(null), "id=\"daily-check-in\"");
        String card = whole.substring(0, whole.indexOf("<dialog"));

        assertThat(card).as("la carta, senza il foglio che porta dentro").doesNotContain("<details").contains("Oggi").contains("Da fare");
        assertThat(count(card, "class=\"checkin-snapshot-item\"")).isEqualTo(5);
        assertThat(count(card, "aria-hidden=\"true\">—</span>")).isEqualTo(5);
        assertThat(card).contains("Sonno").contains("Stanchezza").contains("DOMS").contains("Stress").contains("Carica")
                .contains("href=\"/check-up?compila=true\"").contains("Inizia il check-up");
    }

    @Test
    @DisplayName("fatto: i cinque valori nei cerchi, le zone e il comando per correggerlo")
    void todayDone() {
        DailyCheckInView done = new DailyCheckInView(TODAY, 4, 2, 3, 2, 5, Set.of(SorenessArea.LEGS), null,
                Instant.parse("2026-09-26T07:00:00Z"));
        String card = TemplatePages.element(page(done), "id=\"daily-check-in\"");

        assertThat(count(card, "checkin-snapshot-item is-done")).isEqualTo(5);
        assertThat(card).contains("<strong>4</strong><small>/5</small>").contains("<strong>5</strong>")
                .contains("Completato").contains("Gambe").contains("Modifica il check-up di oggi");
    }

    @Test
    @DisplayName("l'andamento: una carta, cinque righe con l'ultimo valore, cinque curve")
    void theTrendIsOneCardOfFiveCurves() {
        String main = page(null);
        String section = TemplatePages.element(main, "id=\"checkup-history\"");
        assertThat(section).contains("Andamento").contains("class=\"checkin-range\"");
        String card = TemplatePages.element(section, "class=\"card checkin-trend-card\"");
        assertThat(count(card, "<article class=\"checkin-trend")).isEqualTo(5);
        assertThat(count(card, "data-chart-touch")).as("il dito su ogni curva (22/11)").isEqualTo(5);
        assertThat(count(card, "class=\"checkin-trend-latest\"")).isEqualTo(5);
        assertThat(card).contains("<span>3</span><small>/5</small>").contains("26 set");
        Matcher path = Pattern.compile("class=\"checkin-chart-line\" d=\"([^\"]+)\"").matcher(card);
        int curves = 0;
        while (path.find()) {
            assertThat(path.group(1)).as("una curva: una cubica per intervallo").contains("C");
            curves++;
        }
        assertThat(curves).isEqualTo(5);
        assertThat(main).as("la nota a piè di carta diceva la stessa cosa del «?»")
                .doesNotContain("checkin-history-footnote");
    }

    /** La pagina con tre check-up negli ultimi giorni, e quello di oggi dato (o nessuno). */
    /**
     * «7 / 30 / 90 giorni» tornano alle curve, non in cima (verifica del browser del taglio 7, 3, 27/09). Dal
     * ridisegno la fila sta sotto la carta di oggi: a 360 chiaro con l'avviso del profilo era a 795 punti,
     * sotto la barra, e ogni tocco ricaricava la pagina a {@code scrollY = 0}, senza un grafico sullo schermo.
     * Il legame sui due lati: ogni intervallo porta l'ancora, e l'ancora è la sezione che li contiene.
     */
    @Test
    @DisplayName("i tre intervalli tornano all'andamento: l'ancora c'è, ed è la sezione delle curve")
    void theRangesComeBackToTheirCurves() {
        String main = page(null);
        String section = TemplatePages.element(main, "id=\"checkup-history\"");
        assertThat(section).as("la sezione dell'andamento, con dentro gli intervalli")
                .startsWith("<section").contains("class=\"checkin-range\"");
        Matcher link = Pattern.compile("<a href=\"(/check-up\\?range=\\d+[^\"]*)\"").matcher(section);
        int ranges = 0;
        while (link.find()) {
            ranges++;
            assertThat(link.group(1)).as("un intervallo torna alle sue curve").endsWith("#checkup-history");
        }
        assertThat(ranges).isEqualTo(3);
    }

    @Test
    @DisplayName("la stanchezza ha due linee, due colori e la legenda; il valore stimato sta accanto al voto")
    void theTirednessHasTwoLines() {
        String card = TemplatePages.element(page(null, Map.of(TODAY.minusDays(1), 18, TODAY, 24)), "checkin-trend--fatigue");
        assertThat(card).contains("Dai tuoi check-up").contains("Stimata da Myono").contains("class=\"chart-line-2\"")
                .contains("class=\"chart-band-2\"").contains("class=\"checkin-trend-night\">2,4</b>")
                .contains("2,1</span>").doesNotContain("10h").doesNotContain("0h ");
        assertThat(TemplatePages.element(page(null), "checkin-trend--fatigue")).doesNotContain("Stimata da Myono");
    }

    static String page(DailyCheckInView today) {
        return page(today, Map.of());
    }

    private static String page(DailyCheckInView today, Map<LocalDate, Integer> tired) {
        CoachPages.CheckUp page = new CoachPages.CheckUp();
        when(page.checkIns.today(CoachPages.ATHLETE)).thenReturn(Optional.ofNullable(today));
        List<DailyCheckInView> rows = List.of(
                new DailyCheckInView(TODAY.minusDays(4), 4, 2, 3, 2, 4, Set.of(), null, Instant.parse("2026-09-22T07:00:00Z")),
                new DailyCheckInView(TODAY.minusDays(2), 4, 2, 3, 2, 4, Set.of(SorenessArea.LEGS), null,
                        Instant.parse("2026-09-24T07:00:00Z")),
                new DailyCheckInView(TODAY, 3, 3, 2, 3, 3, Set.of(), null, Instant.parse("2026-09-26T07:00:00Z")));
        when(page.checkIns.history(eq(CoachPages.ATHLETE), anyInt())).thenReturn(DailyCheckInTrendView.of(30, TODAY, rows, List.of(), tired));
        return CoachPages.render(page.get(Map.of()));
    }

    static int count(String text, String needle) {
        int found = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + 1)) {
            found++;
        }
        return found;
    }
}
