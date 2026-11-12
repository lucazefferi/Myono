package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PhoneHistoryView.Averages;
import app.myono.dto.PhoneHistoryView.Point;
import app.myono.dto.PhoneHistoryView.Range;
import app.myono.dto.PhoneHistoryView.Unit;
import app.myono.model.PhoneFigure;

/**
 * La pagina dell'andamento di calorie, passi e sonno (23/10): i numeri come si leggono, la curva e l'elenco.
 */
class PhoneHistoryViewTest {

    private static final Locale IT = Locale.ITALIAN;
    private static final LocalDate FIRST = LocalDate.parse("2026-09-12");

    private static Point at(String day, int days, int value) {
        return new Point(LocalDate.parse(day), days, BigDecimal.valueOf(value), null);
    }

    private static Averages averages() {
        return new Averages(FIRST, 41, BigDecimal.valueOf(7382), 7, BigDecimal.valueOf(7789), 30,
                BigDecimal.valueOf(7690));
    }

    /** Due settimane, da lunedì: l'asse va dalla prima all'ultima. */
    private static PhoneHistoryView weeks(PhoneFigure figure, Point... points) {
        return new PhoneHistoryView(figure, averages(), List.of(points), Range.ALL, Unit.WEEK, points[0].from(),
                points[points.length - 1].from());
    }

    @Test
    @DisplayName("i passi con il punto delle migliaia, il sonno in ore e minuti, e la differenza col segno")
    void theFiguresReadAsTheyAreSaid() {
        PhoneHistoryView view = weeks(PhoneFigure.STEPS, at("2026-10-12", 7, 7132), at("2026-10-19", 4, 8607));
        assertThat(view.label(BigDecimal.valueOf(8607.4), IT)).isEqualTo("8.607");
        assertThat(view.label(null, IT)).as("nessun giorno negli ultimi sette").isEqualTo("—");
        assertThat(view.deltaLabel(IT)).isEqualTo("+1.475");
        assertThat(view.isUp()).isTrue();

        PhoneHistoryView sleep = weeks(PhoneFigure.SLEEP, at("2026-10-12", 7, 398), at("2026-10-19", 5, 393));
        assertThat(sleep.label(BigDecimal.valueOf(365), IT)).isEqualTo("6h 05m");
        assertThat(sleep.deltaLabel(IT)).isEqualTo("−5 min");
        assertThat(sleep.isDown()).isTrue();
    }

    @Test
    @DisplayName("i giorni, le settimane anche a cavallo di due mesi, e i mesi per nome")
    void thePeriodsAreNamed() {
        PhoneHistoryView view = weeks(PhoneFigure.STEPS, at("2026-09-28", 7, 7245), at("2026-10-19", 4, 8607));
        assertThat(view.periodLabel(view.points().get(0), IT)).isEqualTo("28 set–4 ott");
        assertThat(view.periodLabel(view.points().get(1), IT)).isEqualTo("19–25 ott");
        assertThat(view.newestFirst().get(0).from()).isEqualTo(LocalDate.parse("2026-10-19"));

        PhoneHistoryView days = new PhoneHistoryView(PhoneFigure.STEPS, averages(),
                List.of(at("2026-10-16", 1, 8237), at("2026-10-22", 1, 10567)), Range.WEEK, Unit.DAY,
                LocalDate.parse("2026-10-16"), LocalDate.parse("2026-10-22"));
        assertThat(days.periodLabel(days.points().get(1), IT)).isEqualTo("gio 22 ott");

        PhoneHistoryView months = new PhoneHistoryView(PhoneFigure.STEPS, averages(),
                List.of(at("2026-09-01", 30, 7000), at("2026-10-01", 22, 8000)), Range.ALL, Unit.MONTH,
                LocalDate.parse("2026-09-01"), LocalDate.parse("2026-10-01"));
        assertThat(months.periodLabel(months.points().get(1), IT)).isEqualTo("ottobre 2026");
    }

    @Test
    @DisplayName("un giorno senza lettura lascia il suo buco sull'asse, invece di stringere la curva")
    void aMissingDayKeepsItsPlace() {
        // Sette giorni, letti il primo, il secondo e l'ultimo: l'ultimo sta in fondo, il secondo a un sesto.
        PhoneHistoryView days = new PhoneHistoryView(PhoneFigure.STEPS, averages(),
                List.of(at("2026-10-16", 1, 8000), at("2026-10-17", 1, 9000), at("2026-10-22", 1, 7000)),
                Range.WEEK, Unit.DAY, LocalDate.parse("2026-10-16"), LocalDate.parse("2026-10-22"));
        assertThat(days.dots()).extracting(dot -> Math.round(dot.x())).containsExactly(36L, 80L, 300L);
    }

    @Test
    @DisplayName("la curva sta nel riquadro del trend carichi, e sul sonno la scala comprende le sette ore")
    void theChartStaysInItsBox() {
        PhoneHistoryView view = weeks(PhoneFigure.STEPS, at("2026-10-05", 7, 6000), at("2026-10-12", 7, 9000),
                at("2026-10-19", 4, 7500));
        assertThat(view.dots()).allSatisfy(dot -> assertThat(dot.y()).isBetween(18.0, 92.0));
        assertThat(view.dots().get(0).x()).isEqualTo(36.0);
        assertThat(view.lastDot().x()).isEqualTo(300.0);
        assertThat(view.grid(IT)).extracting(PhoneHistoryView.Rule::label).containsExactly("9.000", "7.500", "6.000");
        assertThat(view.guideY()).as("la linea guida c'è solo sul sonno").isNull();

        // Tutte le notti sopra le sette ore: la linea delle sette ore resta dentro al disegno, e l'asse la segna.
        PhoneHistoryView sleep = weeks(PhoneFigure.SLEEP, at("2026-10-12", 7, 470), at("2026-10-19", 5, 500));
        assertThat(sleep.guideY()).isBetween(18.0, 92.0);
        assertThat(sleep.grid(IT)).extracting(PhoneHistoryView.Rule::label).last().isEqualTo("7h 00m");
    }

    /** La cattura del 23/10: due settimane a 2.247 e 2.236 kcal, e le tre etichette dell'asse una sopra l'altra. */
    @Test
    @DisplayName("due valori vicini non schiacciano le righe dell'asse una sull'altra")
    void closeValuesKeepTheAxisReadable() {
        PhoneHistoryView view = weeks(PhoneFigure.CALORIES, at("2026-10-12", 2, 2247), at("2026-10-19", 4, 2236));
        List<PhoneHistoryView.Rule> rules = view.grid(IT);
        assertThat(rules.get(2).y() - rules.get(1).y()).as("almeno venti unità fra due righe").isGreaterThan(20);
        assertThat(rules).extracting(PhoneHistoryView.Rule::label).doesNotHaveDuplicates();
        assertThat(Math.abs(view.dots().get(0).y() - view.dots().get(1).y()))
                .as("e undici kcal restano una linea quasi piatta, non una discesa da un capo all'altro del grafico")
                .isLessThan(10);
    }

    @Test
    @DisplayName("il periodo arriva dall'indirizzo, e senza (o con una parola sbagliata) è la settimana")
    void theRangeComesFromTheAddress() {
        assertThat(Range.ofParam("m")).isEqualTo(Range.MONTH);
        assertThat(Range.ofParam("all")).isEqualTo(Range.ALL);
        assertThat(Range.ofParam(null)).isEqualTo(Range.WEEK);
        assertThat(Range.ofParam("anno")).isEqualTo(Range.WEEK);
    }

    @Test
    @DisplayName("senza giorni letti la pagina è vuota, con un punto solo non c'è curva")
    void emptyAndOnePoint() {
        assertThat(PhoneHistoryView.empty(PhoneFigure.SLEEP, Range.WEEK).hasData()).isFalse();
        assertThat(weeks(PhoneFigure.STEPS, at("2026-10-19", 4, 8607)).hasTrend()).isFalse();
    }
}
