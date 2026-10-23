package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PhoneHistoryView.Averages;
import app.hybrx.dto.PhoneHistoryView.Point;
import app.hybrx.model.PhoneFigure;

/**
 * La pagina dell'andamento di calorie, passi e sonno (23/10): i numeri come si leggono, la curva e l'elenco.
 */
class PhoneHistoryViewTest {

    private static final Locale IT = Locale.ITALIAN;
    private static final LocalDate FIRST = LocalDate.parse("2026-09-12");

    private static Point week(String monday, int days, int value) {
        return new Point(LocalDate.parse(monday), days, BigDecimal.valueOf(value), null);
    }

    private static Averages averages() {
        return new Averages(FIRST, 41, BigDecimal.valueOf(7382), 7, BigDecimal.valueOf(7789), 30,
                BigDecimal.valueOf(7690));
    }

    private static PhoneHistoryView steps(List<Point> points) {
        return new PhoneHistoryView(PhoneFigure.STEPS, averages(), points, false);
    }

    @Test
    @DisplayName("i passi con il punto delle migliaia, il sonno in ore e minuti, e la differenza col segno")
    void theFiguresReadAsTheyAreSaid() {
        PhoneHistoryView view = steps(List.of(week("2026-10-12", 7, 7132), week("2026-10-19", 4, 8607)));
        assertThat(view.label(BigDecimal.valueOf(8607.4), IT)).isEqualTo("8.607");
        assertThat(view.label(null, IT)).as("nessun giorno negli ultimi sette").isEqualTo("—");
        assertThat(view.deltaLabel(IT)).isEqualTo("+1.475");
        assertThat(view.isUp()).isTrue();

        PhoneHistoryView sleep = new PhoneHistoryView(PhoneFigure.SLEEP, averages(),
                List.of(week("2026-10-12", 7, 398), week("2026-10-19", 5, 393)), false);
        assertThat(sleep.label(BigDecimal.valueOf(365), IT)).isEqualTo("6h 05m");
        assertThat(sleep.deltaLabel(IT)).isEqualTo("−5 min");
        assertThat(sleep.isDown()).isTrue();
    }

    @Test
    @DisplayName("le settimane si dicono da lunedì a domenica, anche a cavallo di due mesi; i mesi per nome")
    void thePeriodsAreNamed() {
        PhoneHistoryView view = steps(List.of(week("2026-09-28", 7, 7245), week("2026-10-19", 4, 8607)));
        assertThat(view.periodLabel(view.points().get(0), IT)).isEqualTo("28 set–4 ott");
        assertThat(view.periodLabel(view.points().get(1), IT)).isEqualTo("19–25 ott");
        assertThat(view.newestFirst().get(0).from()).isEqualTo(LocalDate.parse("2026-10-19"));

        PhoneHistoryView months = new PhoneHistoryView(PhoneFigure.STEPS, averages(),
                List.of(week("2026-09-01", 30, 7000), week("2026-10-01", 22, 8000)), true);
        assertThat(months.periodLabel(months.points().get(1), IT)).isEqualTo("ottobre 2026");
    }

    @Test
    @DisplayName("la curva sta nel riquadro del trend carichi, e sul sonno la scala comprende le sette ore")
    void theChartStaysInItsBox() {
        PhoneHistoryView view = steps(List.of(week("2026-10-05", 7, 6000), week("2026-10-12", 7, 9000),
                week("2026-10-19", 4, 7500)));
        assertThat(view.dots()).allSatisfy(dot -> assertThat(dot.y()).isBetween(18.0, 92.0));
        assertThat(view.dots().get(0).x()).isEqualTo(36.0);
        assertThat(view.lastDot().x()).isEqualTo(300.0);
        assertThat(view.grid(IT)).extracting(PhoneHistoryView.Rule::label).containsExactly("9.000", "7.500", "6.000");
        assertThat(view.guideY()).as("la linea guida c'è solo sul sonno").isNull();

        // Tutte le notti sopra le sette ore: la linea delle sette ore resta dentro al disegno, e l'asse la segna.
        PhoneHistoryView sleep = new PhoneHistoryView(PhoneFigure.SLEEP, averages(),
                List.of(week("2026-10-12", 7, 470), week("2026-10-19", 5, 500)), false);
        assertThat(sleep.guideY()).isBetween(18.0, 92.0);
        assertThat(sleep.grid(IT)).extracting(PhoneHistoryView.Rule::label).last().isEqualTo("7h 00m");
    }

    @Test
    @DisplayName("senza giorni letti la pagina è vuota, con un punto solo non c'è curva")
    void emptyAndOnePoint() {
        assertThat(PhoneHistoryView.empty(PhoneFigure.SLEEP).hasData()).isFalse();
        assertThat(steps(List.of(week("2026-10-19", 4, 8607))).hasTrend()).isFalse();
    }
}
