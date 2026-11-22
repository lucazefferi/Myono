package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.GoalsForm;
import app.myono.dto.WeightChart;
import app.myono.dto.WeightTrend;

/**
 * {@code /weight} è la pagina 14 del mock (taglio 6, 26/09), con il controller vero.
 *
 * <p>La testata fuori dalle carte con una riga; «Registra il peso» pieno sotto il titolo (il default del
 * PIANO: il bottone principale nel flusso, non fermo in fondo come nel mock), che è un collegamento a
 * {@code ?pesa} - senza script il server manda il foglio aperto; la carta di oggi con il numero grande,
 * i due cambi come pastiglie con la freccia e la frase dell'obiettivo sotto un filo; il grafico
 * <b>identico</b> (la richiesta: ±5 kg, la curva, l'obiettivo che corre); le impostazioni come righe in
 * una carta - il peso obiettivo (*«nella pagina peso ci deve essere un collegamento rapido al peso
 * target»*) e il promemoria, che apre il suo foglio e dice i giorni scelti.
 */
class TheWeightPageReadsLikeTheMockTest {

    @Test
    @DisplayName("la testata, il comando sotto il titolo, la carta di oggi, il grafico, le impostazioni, in quest'ordine")
    void theOrder() {
        String page = BodyPages.render("weight/index", new BodyPages.Weight().get(Map.of()).model());

        assertThat(page).containsPattern("<header class=\"page-top\">\\s*<h1 class=\"page-title\">Monitoraggio peso</h1>"
                + "\\s*<p class=\"muted\">Una pesata al giorno, sempre alla stessa ora.</p>");
        assertThat(page).contains("<a class=\"btn btn-primary weight-new\" href=\"/weight?pesa=true#pesa\" data-sheet-open=\"pesa\">Registra il peso</a>");
        assertInOrder(page, "class=\"page-top\"", "weight-new", "class=\"card weight-today\"",
                "class=\"card weight-trend\"", "id=\"impostazioni\"", "<dialog class=\"checkin-dialog\" id=\"pesa\"");
        assertThat(page).as("niente più la piega del promemoria in cima, né la carta del modulo")
                .doesNotContain("weight-reminder-card").doesNotContain("id=\"weight-entry\"").doesNotContain("sync-line");
    }

    @Test
    @DisplayName("la carta di oggi: «Ultima pesata · 25/09», il peso, le due pastiglie, l'obiettivo sotto un filo")
    void theTodayCard() {
        String card = TemplatePages.element(BodyPages.render("weight/index", new BodyPages.Weight().get(Map.of()).model()),
                "class=\"card weight-today\"");

        assertThat(card).contains("<p class=\"weight-eyebrow\">Ultima pesata · 25/09</p>");
        assertThat(card).containsPattern("class=\"weight-now-value\"[^>]*>62,0<");
        List<String> pills = TemplatePages.element(card, "<ul class=\"weight-changes\"").lines()
                .filter(line -> line.contains("weight-change\"")).toList();
        assertThat(pills).hasSize(2);
        String week = TemplatePages.element(card, "<li class=\"weight-change\"");
        assertThat(week).contains("<b>0,2 kg</b>").contains("in 7 giorni")
                .as("la freccia non si legge: la parola sì, per chi ascolta").contains("<span class=\"sr-only\">sceso di</span>");
        assertThat(card).contains("in 30 giorni").contains("<b>1,1 kg</b>");
        assertThat(card).contains("<p class=\"weight-target\">Obiettivo 60,0 kg — mancano 2,0 kg</p>");
    }

    @Test
    @DisplayName("pesata oggi: «Oggi»; stabile: la parola, senza freccia; una pesata sola: la frase, niente pastiglie")
    void theTodayCardStates() {
        BodyPages.Weight today = new BodyPages.Weight();
        when(today.weights.trendFor(BodyPages.ATHLETE)).thenReturn(new WeightTrend(LocalDate.of(2026, 9, 26),
                new BigDecimal("62.00"), new BigDecimal("-0.05"), null, null, 3));
        String card = TemplatePages.element(BodyPages.render("weight/index", today.get(Map.of()).model()),
                "class=\"card weight-today\"");
        assertThat(card).contains("<p class=\"weight-eyebrow\">Oggi</p>");
        String steady = TemplatePages.element(card, "<li class=\"weight-change");
        assertThat(steady).contains("stabile").contains("in 7 giorni").doesNotContain("<svg");
        assertThat(card).doesNotContain("weight-target");

        BodyPages.Weight once = new BodyPages.Weight();
        when(once.weights.trendFor(BodyPages.ATHLETE)).thenReturn(new WeightTrend(LocalDate.of(2026, 9, 26),
                new BigDecimal("62.00"), null, null, null, 1));
        String first = TemplatePages.element(BodyPages.render("weight/index", once.get(Map.of()).model()),
                "class=\"card weight-today\"");
        assertThat(first).doesNotContain("weight-changes").contains("Per ora c’è una misura sola");
    }

    @Test
    @DisplayName("il grafico è quello di prima: il viewBox, la curva che corre, i punti, l'obiettivo")
    void theChartIsUntouched() {
        String trend = TemplatePages.element(BodyPages.render("weight/index", new BodyPages.Weight().get(Map.of()).model()),
                "class=\"card weight-trend\"");

        assertThat(trend).contains("<h2 class=\"card-h\">Andamento</h2>").contains("svg class=\"weight-chart\"")
                .contains("path class=\"weight-line\"").contains("pathLength=\"100\"")
                .contains("line class=\"weight-target-line\"").contains("class=\"weight-dot")
                .contains("class=\"weight-span\"");
    }

    @Test
    @DisplayName("le impostazioni: il peso obiettivo porta agli obiettivi, il promemoria apre il suo foglio e dice i giorni")
    void theSettings() {
        String settings = TemplatePages.element(BodyPages.render("weight/index", new BodyPages.Weight().get(Map.of()).model()),
                "id=\"impostazioni\"");

        assertThat(settings).containsPattern("<li class=\"record-tile body-row\">\\s*<a class=\"record-open\" href=\"/goals#goals-weight\">");
        assertThat(settings).contains("<span class=\"record-what\">Peso obiettivo</span>")
                .contains("<span class=\"record-sub\">Si cambia negli obiettivi</span>")
                .contains("<span class=\"record-state\">60,0 kg</span>");
        assertThat(settings).contains("href=\"/weight?promemoria=true#promemoria\" data-sheet-open=\"promemoria\"")
                .contains("<span class=\"record-what\">Promemoria</span>")
                .contains("<span class=\"record-state\">Spento</span>");
    }

    @Test
    @DisplayName("i giorni del promemoria detti in corto: nessuno, uno, due, tre, tutti")
    void theReminderSummary() {
        Map<Set<DayOfWeek>, String> said = Map.of(
                EnumSet.noneOf(DayOfWeek.class), "Spento",
                EnumSet.of(DayOfWeek.MONDAY), "Lun",
                EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), "Lun, Gio",
                EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY), "3 giorni",
                EnumSet.allOf(DayOfWeek.class), "Ogni giorno");
        said.forEach((days, words) -> {
            BodyPages.Weight server = new BodyPages.Weight();
            when(server.weights.reminderDays(BodyPages.ATHLETE)).thenReturn(days);
            String settings = TemplatePages.element(BodyPages.render("weight/index", server.get(Map.of()).model()),
                    "id=\"impostazioni\"");
            assertThat(settings).as("%s", days).contains("<span class=\"record-state\">" + words + "</span>");
        });
    }

    @Test
    @DisplayName("senza obiettivo: la riga lo dice, e a destra «—»; senza pesate: la frase, il comando c'è")
    void theEmptyStates() {
        BodyPages.Weight noTarget = new BodyPages.Weight();
        when(noTarget.users.getGoalsForm(BodyPages.ATHLETE)).thenReturn(GoalsForm.of(List.of(), null));
        String settings = TemplatePages.element(BodyPages.render("weight/index", noTarget.get(Map.of()).model()),
                "id=\"impostazioni\"");
        assertThat(settings).contains("<span class=\"record-sub\">Non l&#39;hai ancora scelto</span>")
                .contains("<span class=\"record-state\">—</span>");

        BodyPages.Weight empty = new BodyPages.Weight();
        when(empty.weights.trendFor(BodyPages.ATHLETE)).thenReturn(WeightTrend.none());
        when(empty.weights.history(org.mockito.ArgumentMatchers.eq(BodyPages.ATHLETE), org.mockito.ArgumentMatchers.any()))
                .thenReturn(WeightChart.of(WeightChart.Range.D30, List.of(), null, java.time.LocalDate.of(2026, 9, 26)));
        String page = BodyPages.render("weight/index", empty.get(Map.of()).model());
        assertThat(page).doesNotContain("weight-today").doesNotContain("weight-trend")
                .contains("weight-new").contains("class=\"muted weight-empty\"")
                .doesNotContain("qui sopra");
    }

    /** Revisione del 22/11: l'ultima pesata di 45 giorni fa, e a 30 giorni la carta aveva il titolo e i pulsanti, nient'altro. */
    @Test
    @DisplayName("un periodo senza pesate lo dice, e i pulsanti per sceglierne un altro restano")
    void anEmptyPeriodSaysSo() {
        BodyPages.Weight server = new BodyPages.Weight();
        when(server.weights.history(org.mockito.ArgumentMatchers.eq(BodyPages.ATHLETE), org.mockito.ArgumentMatchers.any()))
                .thenReturn(WeightChart.of(WeightChart.Range.D30, List.of(new WeightChart.Reading(
                        LocalDate.of(2026, 8, 12), new BigDecimal("62.0"))), null, LocalDate.of(2026, 9, 26)));
        String trend = TemplatePages.element(BodyPages.render("weight/index", server.get(Map.of()).model()),
                "class=\"card weight-trend\"");

        assertThat(trend).contains("class=\"muted weight-range-empty\"")
                .contains("Nessuna pesata in questo periodo").contains("weight-ranges")
                .doesNotContain("data-chart-touch");
    }

    static void assertInOrder(String page, String... markers) {
        int previous = -1;
        for (String marker : markers) {
            int at = page.indexOf(marker);
            assertThat(at).as("%s c'è", marker).isGreaterThan(-1);
            assertThat(at).as("%s viene dopo quello che lo precede", marker).isGreaterThan(previous);
            previous = at;
        }
    }
}
