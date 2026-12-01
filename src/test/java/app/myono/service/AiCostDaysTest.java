package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.AdminCostsPage;
import app.myono.dto.AdminCostsPage.Grain;
import app.myono.dto.AdminCostsPage.Period;
import app.myono.repository.AiCostDayRepository;
import app.myono.repository.AiCostDayRepository.DayModelSpend;
import app.myono.repository.AiCostDayRepository.Totals;
import app.myono.security.AdminAccounts;

/**
 * La spesa del modello giorno per giorno (01/12, la pagina «Costi» degli admin; DECISIONI 2026-12-01 (15)): la notte scrive
 * ieri con i Pro e riempie i giorni del registro senza; la pagina mette insieme i giorni scritti e quelli contati dal vivo,
 * dice l'ultimo giorno finito, il mese, la stima, e un grafico con i Pro a tratti dove non si sanno. I prezzi sono quelli di
 * {@link AiSpendMeter}: un milione di token in entrata di gpt-6-luna costa 0,10 $.
 */
class AiCostDaysTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final PlanCaps.Caps PRO = new PlanCaps.Caps(0, 0, 0, 0, 0, 0, new BigDecimal("2.00"));
    private static final PlanCaps.Caps FREE = new PlanCaps.Caps(0, 0, 0, 0, 0, 0, new BigDecimal("0.20"));

    private final AiCostDayRepository days = mock(AiCostDayRepository.class);

    private AiCostDays at(String instant) {
        return new AiCostDays(days, new AiSpendMeter(null, null, "gpt-6-luna"), AdminAccounts.none(),
                new PlanCaps(FREE, PRO, PRO, PRO), Clock.fixed(Instant.parse(instant), ROME));
    }

    /** Un milione di token in entrata, a 0,10 $; con il modello nullo al prezzo della chat. */
    private static DayModelSpend million(LocalDate day, String model) {
        return new DayModelSpend(day, model, 1_000_000, 0, 0, 3);
    }

    @Test
    @DisplayName("la notte: ieri con i Pro di adesso, prezzi del menu, e i giorni del registro che mancano senza i Pro")
    void theNightWritesYesterdayAndFillsTheRest() {
        AiCostDays costs = at("2026-12-02T02:20:00Z"); // le 03:20 di Roma del 2 dicembre
        LocalDate yesterday = LocalDate.of(2026, 12, 1);
        when(days.countProUsers(anyList())).thenReturn(7);
        when(days.spendByDayAndModel(Instant.parse("2026-11-30T23:00:00Z"), Instant.parse("2026-12-01T23:00:00Z")))
                .thenReturn(List.of(million(yesterday, "gpt-6-luna"), million(yesterday, null)));
        LocalDate first = LocalDate.of(2026, 12, 2).minusDays(89);
        LocalDate last = LocalDate.of(2026, 11, 30);
        List<LocalDate> written = new ArrayList<>();
        for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            written.add(day);
        }
        LocalDate withCalls = LocalDate.of(2026, 11, 20);
        LocalDate quiet = LocalDate.of(2026, 11, 21);
        written.remove(withCalls);
        written.remove(quiet);
        when(days.writtenDays(first, last)).thenReturn(written);
        when(days.spendByDayAndModel(RenewalMonth.startOf(first), RenewalMonth.startOf(last.plusDays(1))))
                .thenReturn(List.of(million(withCalls, "gpt-6-luna")));
        when(days.fillDay(any(), any())).thenReturn(true);

        costs.snapshot();

        ArgumentCaptor<Totals> yesterdays = ArgumentCaptor.forClass(Totals.class);
        verify(days).writeDay(eq(yesterday), yesterdays.capture(), eq(7));
        assertThat(yesterdays.getValue().dollars()).as("due milioni a 0,10 $, la riga senza modello al prezzo della chat")
                .isEqualByComparingTo("0.20");
        assertThat(yesterdays.getValue().calls()).isEqualTo(6);
        ArgumentCaptor<Totals> filled = ArgumentCaptor.forClass(Totals.class);
        verify(days).fillDay(eq(withCalls), filled.capture());
        assertThat(filled.getValue().dollars()).isEqualByComparingTo("0.10");
        verify(days).fillDay(quiet, Totals.NOTHING);
    }

    @Test
    @DisplayName("la notte con tutto scritto non rilegge tre mesi di registro")
    void aCompleteTableIsNotFilledAgain() {
        AiCostDays costs = at("2026-12-02T02:20:00Z");
        LocalDate first = LocalDate.of(2026, 12, 2).minusDays(89);
        LocalDate last = LocalDate.of(2026, 11, 30);
        List<LocalDate> written = new ArrayList<>();
        for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            written.add(day);
        }
        when(days.writtenDays(first, last)).thenReturn(written);
        when(days.spendByDayAndModel(any(), any())).thenReturn(List.of());

        costs.snapshot();

        verify(days).spendByDayAndModel(any(), any());
        verify(days, never()).fillDay(any(), any());
    }

    @Test
    @DisplayName("la pagina: ieri e oggi dal vivo con i Pro di adesso, il mese, la stima al passo, i mesi dal più recente")
    void thePage() {
        AiCostDays costs = at("2026-12-15T11:00:00Z"); // mezzogiorno del 15 a Roma
        LocalDate today = LocalDate.of(2026, 12, 15);
        LocalDate yesterday = today.minusDays(1);
        when(days.countProUsers(anyList())).thenReturn(8);
        List<LocalDate> written = new ArrayList<>();
        for (LocalDate day = today.minusDays(89); day.isBefore(yesterday); day = day.plusDays(1)) {
            written.add(day);
        }
        when(days.writtenDays(today.minusDays(89), today)).thenReturn(written);
        when(days.spendByDayAndModel(RenewalMonth.startOf(yesterday), RenewalMonth.startOf(today.plusDays(1))))
                .thenReturn(List.of(million(yesterday, "gpt-6-luna"), million(today, "gpt-6-luna")));
        // Scritti: tre giorni di dicembre, uno senza Pro in mezzo.
        when(days.periods(eq(Grain.DAY), any(), any())).thenReturn(List.of(
                new Period(LocalDate.of(2026, 12, 11), new BigDecimal("0.30"), 6),
                new Period(LocalDate.of(2026, 12, 12), new BigDecimal("0.30"), null),
                new Period(LocalDate.of(2026, 12, 13), new BigDecimal("0.40"), 7)));
        when(days.periods(eq(Grain.MONTH), any(), any())).thenReturn(List.of(
                new Period(LocalDate.of(2026, 11, 1), new BigDecimal("5.00"), 5),
                new Period(LocalDate.of(2026, 12, 1), new BigDecimal("1.25"), 7)));

        AdminCostsPage page = costs.page(AdminCostsPage.Range.G);

        assertThat(page.latest().day()).isEqualTo(yesterday);
        assertThat(page.latest().dollars()).isEqualByComparingTo("0.10");
        assertThat(page.latest().pro()).as("ieri, prima della notte: i Pro di adesso, quelli che la notte scriverà")
                .isEqualTo(8);
        assertThat(page.month().dollars()).as("il mese scritto e i due giorni dal vivo").isEqualByComparingTo("1.45");
        assertThat(page.month().pro()).isEqualTo(8);
        assertThat(page.month().perPro()).isEqualByComparingTo("0.1813");
        // 14 giorni e mezzo su 31: 1,45 / (14,5/31) = 3,10.
        assertThat(page.month().estimate()).isEqualByComparingTo("3.1000");
        assertThat(page.month().capShare()).as("0,18 $ su un tetto di 2 $").isEqualTo(9);
        assertThat(page.months()).extracting(AdminCostsPage.MonthRow::month, AdminCostsPage.MonthRow::pro)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(LocalDate.of(2026, 12, 1), 8),
                        org.assertj.core.groups.Tuple.tuple(LocalDate.of(2026, 11, 1), 5));

        AdminCostsPage.Chart chart = page.chart();
        assertThat(chart.points()).as("trenta giorni, uno per punto, anche quelli senza chiamate").hasSize(30);
        assertThat(chart.points().get(0).dollars()).isEqualByComparingTo("0");
        assertThat(chart.points().get(29).start()).isEqualTo(today);
        assertThat(chart.points().get(26).y2()).as("il 12 non sa i Pro: un buco, non uno zero").isNull();
        assertThat(chart.points().get(25).y2()).isNotNull();
        assertThat(chart.proLines()).as("l'11 da solo non fa un tratto; dal 13 a oggi sì").hasSize(1);
        assertThat(chart.knowsPro()).isTrue();
    }

    @Test
    @DisplayName("la stima a fine mese parte dal secondo giorno; un periodo sconosciuto è «G»")
    void theFirstDayHasNoEstimate() {
        Instant firstMorning = Instant.parse("2026-12-01T09:00:00Z");
        assertThat(AiCostDays.estimate(new BigDecimal("0.50"), LocalDate.of(2026, 12, 1), firstMorning)).isNull();
        assertThat(AiCostDays.estimate(new BigDecimal("1.00"), LocalDate.of(2026, 12, 1),
                Instant.parse("2026-12-16T11:00:00Z"))).as("metà dicembre: il doppio").isEqualByComparingTo("2.0000");
        assertThat(AdminCostsPage.Range.ofCode("boh")).isEqualTo(AdminCostsPage.Range.G);
        assertThat(AdminCostsPage.Range.ofCode(null)).isEqualTo(AdminCostsPage.Range.G);
        assertThat(AdminCostsPage.Range.ofCode("tutto")).isEqualTo(AdminCostsPage.Range.TUTTO);
    }

    @Test
    @DisplayName("le scale partono da zero e hanno numeri tondi; i Pro a destra pari, così la metà è intera")
    void theScales() {
        assertThat(AdminCostsPage.Chart.scaleTop(new BigDecimal("0.37"))).isEqualByComparingTo("0.4");
        assertThat(AdminCostsPage.Chart.scaleTop(new BigDecimal("3.10"))).isEqualByComparingTo("4");
        assertThat(AdminCostsPage.Chart.scaleTop(BigDecimal.ZERO)).isEqualByComparingTo("0.01");
        assertThat(AdminCostsPage.Chart.proTop(7)).isEqualTo(8);
        assertThat(AdminCostsPage.Chart.proTop(8)).isEqualTo(10);
        assertThat(AdminCostsPage.Chart.proTop(0)).isEqualTo(2);
    }
}
