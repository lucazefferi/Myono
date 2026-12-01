package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AdminCostsPage;
import app.myono.dto.AdminCostsPage.Grain;
import app.myono.dto.AdminCostsPage.Period;

/**
 * «Costi» degli admin (01/12, DECISIONI 2026-12-01 (15)) resa intera con i messaggi veri, in ogni periodo: un'espressione
 * sbagliata ferma Thymeleaf a metà pagina con uno stato 200 (src/main/resources/templates/CLAUDE.md), e i punti del dito
 * devono dire la data, la spesa e i Pro con le parole del server.
 */
class TheCostsPageRendersTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 15);

    private static AdminCostsPage page(AdminCostsPage.Range range, List<Period> periods, Integer latestPro) {
        LocalDate from = periods.isEmpty() ? TODAY : periods.get(0).start();
        return new AdminCostsPage(range, new AdminCostsPage.Day(TODAY.minusDays(1), new BigDecimal("0.42"), latestPro),
                new AdminCostsPage.Month(TODAY.withDayOfMonth(1), new BigDecimal("6.30"), 8, new BigDecimal("13.02"),
                        new BigDecimal("2.81")),
                AdminCostsPage.Chart.of(range.grain(), periods, from, TODAY),
                List.of(new AdminCostsPage.MonthRow(LocalDate.of(2026, 12, 1), 8, new BigDecimal("6.30")),
                        new AdminCostsPage.MonthRow(LocalDate.of(2026, 11, 1), null, new BigDecimal("4.10"))));
    }

    /** Le date nella lingua della pagina: {@code formatDate} la legge da {@code LocaleContextHolder}, come nella richiesta. */
    private static String render(AdminCostsPage costs) {
        org.springframework.context.i18n.LocaleContextHolder.setLocale(Locale.ITALIAN);
        try {
            return rendered(costs);
        } finally {
            org.springframework.context.i18n.LocaleContextHolder.resetLocaleContext();
        }
    }

    private static String rendered(AdminCostsPage costs) {
        return TheConsentsPageTest.render("admin/costs", Set.of("main"), model -> {
            model.setVariable("costs", costs);
            model.setVariable("ranges", AdminCostsPage.Range.values());
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        });
    }

    private static List<Period> days() {
        List<Period> days = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            LocalDate day = TODAY.minusDays(29 - i);
            days.add(new Period(day, new BigDecimal("0.20").add(BigDecimal.valueOf(i, 2)), i < 20 ? null : 6 + i % 3));
        }
        return days;
    }

    @Test
    @DisplayName("«G»: ieri, la legenda, il grafico con le due serie e il dito, il mese, la tabella dei mesi, la frase sotto")
    void theDays() {
        String html = render(page(AdminCostsPage.Range.G, days(), 8));

        assertThat(html.strip()).as("la pagina intera, non fermata a metà").endsWith("</main>");
        assertThat(html).contains(">Costi<").contains("0,42 $").contains("ieri, lun 14 dic")
                .contains("8 Pro · 0,052 $ per Pro")
                .contains(">Costo<").contains("class=\"is-detail\">Utenti Pro<")
                .containsPattern("href=\"/admin/costi\\?vista=g#andamento\"\\s+aria-current=\"page\"")
                .contains("href=\"/admin/costi?vista=tutto#andamento\"")
                .contains("class=\"cost-pro-line\"").contains("class=\"trend-line\"")
                .contains("data-chart-touch").contains("class=\"chart-hit chart-hit-2\"");
        assertThat(html).as("il dito: data, spesa, Pro e spesa per Pro").contains("<span data-when>mar 15 dic</span>")
                .contains("<span data-value>0,49 $</span>").contains("<span data-value-2>8 Pro</span>")
                .contains("0,061 $ per Pro")
                .as("un giorno senza Pro lo dice").contains("<span data-sub>Pro: non si sa</span>");
        assertThat(html).as("il mese").contains("Questo mese, dicembre 2026").contains("6,30 $").contains("0,788 $")
                .contains("13,02 $").contains("Per ogni Pro si è speso finora il 28% del tetto del mese di un Pro (2,81 $).");
        assertThat(html).as("i mesi, dal più recente, con il trattino dove i Pro non si sanno")
                .containsPattern("(?s)<th scope=\"row\">dic 2026</th>\\s*<td>8</td>\\s*<td>6,30 \\$</td>\\s*<td>0,788 \\$</td>")
                .containsPattern("(?s)<th scope=\"row\">nov 2026</th>\\s*<td>—</td>\\s*<td>4,10 \\$</td>\\s*<td>—</td>")
                .contains("Gli utenti Pro si contano una volta a notte da quando c&#39;è questa pagina");
    }

    @Test
    @DisplayName("«S», «M» e «Tutto»: la settimana e il mese nel fumetto; un punto solo lo dice; ieri senza Pro lo dice")
    void theWeeksAndMonths() {
        List<Period> weeks = List.of(new Period(LocalDate.of(2026, 11, 30), new BigDecimal("2.10"), null),
                new Period(LocalDate.of(2026, 12, 7), new BigDecimal("2.40"), 7),
                new Period(LocalDate.of(2026, 12, 14), new BigDecimal("0.80"), 8));
        String html = render(page(AdminCostsPage.Range.S, weeks, null));
        assertThat(html.strip()).endsWith("</main>");
        assertThat(html).contains("<span data-when>Settimana del 7 dic</span>")
                .contains("Un punto per settimana, dal lunedì")
                .contains("Quanti erano i Pro quel giorno non si sa.");

        String months = render(page(AdminCostsPage.Range.TUTTO, List.of(
                new Period(LocalDate.of(2026, 11, 1), new BigDecimal("4.10"), null),
                new Period(LocalDate.of(2026, 12, 1), new BigDecimal("6.30"), 8)), 8));
        assertThat(months.strip()).endsWith("</main>");
        assertThat(months).contains("<span data-when>dicembre 2026</span>").contains("Un punto per mese di calendario");

        String one = render(page(AdminCostsPage.Range.M, List.of(
                new Period(LocalDate.of(2026, 12, 1), new BigDecimal("6.30"), 8)), 8));
        assertThat(one.strip()).endsWith("</main>");
        assertThat(one).contains("Un punto solo per ora").doesNotContain("data-chart-touch");
    }
}
