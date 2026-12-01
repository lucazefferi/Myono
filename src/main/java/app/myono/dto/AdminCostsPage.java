package app.myono.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.myono.util.SmoothPath;

/**
 * La pagina «Costi» degli admin (01/12, Davide: «un grafico con storico che mette sia numero di utenti pro e costo
 * giornaliero, settimanale, mensile»; DECISIONI 2026-12-01 (15)): l'ultimo giorno finito, l'andamento del periodo scelto,
 * il mese di calendario in corso e i mesi uno per riga. I numeri li scrive {@code AiCostDays}; qui solo la loro forma, e la
 * geometria del grafico, calcolata in Java come per il peso e il telefono ({@link SmoothPath}).
 *
 * @param range   il periodo del grafico
 * @param latest  l'ultimo giorno finito (ieri)
 * @param month   il mese di calendario in corso, a Roma
 * @param chart   il grafico del periodo
 * @param months  un mese per riga, dal più recente
 */
public record AdminCostsPage(Range range, Day latest, Month month, Chart chart, List<MonthRow> months) {

    public AdminCostsPage {
        months = months == null ? null : Collections.unmodifiableList(new ArrayList<>(months));
    }

    /** I quattro periodi: un punto per giorno (30), per settimana (26), per mese (12), e tutto per mese. */
    public enum Range {
        G("g", Grain.DAY), S("s", Grain.WEEK), M("m", Grain.MONTH), TUTTO("tutto", Grain.MONTH);

        private final String code;
        private final Grain grain;

        Range(String code, Grain grain) {
            this.code = code;
            this.grain = grain;
        }

        /** Il valore di {@code ?vista=} e il suffisso delle sue parole. */
        public String code() {
            return code;
        }

        public Grain grain() {
            return grain;
        }

        /** Il periodo di un parametro; uno sconosciuto o mancante è il primo, {@link #G}. */
        public static Range ofCode(String code) {
            for (Range range : values()) {
                if (range.code.equals(code)) {
                    return range;
                }
            }
            return G;
        }
    }

    /** Di quanto è fatto un punto: un giorno, una settimana dal lunedì, un mese di calendario. */
    public enum Grain {
        DAY, WEEK, MONTH
    }

    /** Un periodo con la sua spesa e i Pro dell'ultimo giorno che li sa (null: non si sa). */
    public record Period(LocalDate start, BigDecimal dollars, Integer pro) {

        /** La spesa per utente Pro, o null senza Pro saputi. */
        public BigDecimal perPro() {
            return AdminCostsPage.perPro(dollars, pro);
        }
    }

    /** L'ultimo giorno finito: la data, la spesa, i Pro di quel giorno e la spesa per Pro. */
    public record Day(LocalDate day, BigDecimal dollars, Integer pro) {

        public BigDecimal perPro() {
            return AdminCostsPage.perPro(dollars, pro);
        }
    }

    /**
     * Il mese in corso: quanto si è speso finora (oggi compreso), i Pro adesso, la spesa per Pro, la stima della fine del
     * mese al passo di adesso (null il primo giorno: un'ora non è un passo), e il tetto del mese di un Pro ({@code PlanCaps}),
     * null se il Pro non ha un tetto in dollari.
     */
    public record Month(LocalDate first, BigDecimal dollars, int pro, BigDecimal estimate, BigDecimal proCap) {

        public BigDecimal perPro() {
            return AdminCostsPage.perPro(dollars, pro);
        }

        /** Quanta parte del tetto di un Pro è la spesa per Pro, in percentuale intera; null senza Pro o senza tetto. */
        public Integer capShare() {
            BigDecimal each = perPro();
            if (each == null || proCap == null || proCap.signum() <= 0) {
                return null;
            }
            return each.multiply(BigDecimal.valueOf(100)).divide(proCap, 0, RoundingMode.HALF_UP).intValue();
        }
    }

    /** Una riga della tabella dei mesi: il mese, i Pro (l'ultimo valore saputo, o null), la spesa e la spesa per Pro. */
    public record MonthRow(LocalDate month, Integer pro, BigDecimal dollars) {

        public BigDecimal perPro() {
            return AdminCostsPage.perPro(dollars, pro);
        }
    }

    static BigDecimal perPro(BigDecimal dollars, Integer pro) {
        if (dollars == null || pro == null || pro <= 0) {
            return null;
        }
        return dollars.divide(BigDecimal.valueOf(pro), 4, RoundingMode.HALF_UP);
    }

    /**
     * Il grafico: la spesa nell'accento sull'asse di sinistra, i Pro nel colore di dettaglio su quello di destra (la regola
     * dei grafici, src/main/resources/CLAUDE.md). Le due scale partono da zero: una spesa e un numero di persone non hanno un
     * fondo diverso, e un asse che parte da 40 Pro farebbe di un Pro in più una salita.
     *
     * @param grain  di quanto è fatto un punto
     * @param points i punti, dal più vecchio
     */
    public record Chart(Grain grain, List<Point> points, List<Rule> grid, String costLine, List<String> proLines,
            LocalDate from, LocalDate to) {

        public Chart {
            points = points == null ? null : Collections.unmodifiableList(new ArrayList<>(points));
            grid = grid == null ? null : Collections.unmodifiableList(new ArrayList<>(grid));
            proLines = proLines == null ? null : Collections.unmodifiableList(new ArrayList<>(proLines));
        }

        static final double LEFT = 40;
        static final double RIGHT = 284;
        static final double TOP = 12;
        static final double BOTTOM = 96;

        /** Se c'è una curva da disegnare: almeno due punti. */
        public boolean hasLine() {
            return points.size() >= 2;
        }

        /** Se qualche punto sa i Pro: altrimenti la legenda e l'asse di destra non ci sono. */
        public boolean knowsPro() {
            return points.stream().anyMatch(point -> point.pro() != null);
        }

        /** L'ultimo punto, quello acceso. */
        public Point last() {
            return points.isEmpty() ? null : points.get(points.size() - 1);
        }

        /**
         * La geometria di un periodo: ogni punto al suo giorno sull'asse (un periodo vuoto lascia il suo posto), la spesa
         * come curva che non inventa, i Pro a tratti - un tratto per ogni fila di punti che li sanno, e un buco dove non si
         * sanno, mai uno zero.
         */
        public static Chart of(Grain grain, List<Period> periods, LocalDate from, LocalDate to) {
            List<Period> sorted = periods == null ? List.of() : periods;
            BigDecimal topDollars = scaleTop(sorted.stream().map(Period::dollars).filter(d -> d != null)
                    .max(BigDecimal::compareTo).orElse(BigDecimal.ZERO));
            int topPro = proTop(sorted.stream().map(Period::pro).filter(p -> p != null).mapToInt(Integer::intValue)
                    .max().orElse(0));
            LocalDate first = sorted.isEmpty() ? from : sorted.get(0).start();
            LocalDate lastDay = sorted.isEmpty() ? to : sorted.get(sorted.size() - 1).start();
            long span = ChronoUnit.DAYS.between(first, lastDay);

            List<Point> points = new ArrayList<>(sorted.size());
            for (Period period : sorted) {
                double x = span <= 0 ? (LEFT + RIGHT) / 2
                        : LEFT + (RIGHT - LEFT) * ChronoUnit.DAYS.between(first, period.start()) / (double) span;
                double y = y(period.dollars() == null ? 0 : period.dollars().doubleValue(), topDollars.doubleValue());
                Double y2 = period.pro() == null ? null : y(period.pro(), topPro);
                points.add(new Point(round(x), round(y), y2 == null ? null : round(y2), period.start(), period.dollars(),
                        period.pro()));
            }

            List<SmoothPath.Point> cost = points.stream().map(p -> new SmoothPath.Point(p.x(), p.y())).toList();
            List<String> proLines = new ArrayList<>();
            List<SmoothPath.Point> run = new ArrayList<>();
            for (Point point : points) {
                if (point.y2() == null) {
                    proLines.add(SmoothPath.through(run));
                    run = new ArrayList<>();
                } else {
                    run.add(new SmoothPath.Point(point.x(), point.y2()));
                }
            }
            proLines.add(SmoothPath.through(run));
            proLines.removeIf(String::isEmpty);

            BigDecimal half = topDollars.divide(BigDecimal.valueOf(2), 4, RoundingMode.HALF_UP);
            List<Rule> grid = List.of(new Rule(TOP, topDollars, topPro), new Rule((TOP + BOTTOM) / 2, half, topPro / 2),
                    new Rule(BOTTOM, BigDecimal.ZERO, 0));
            return new Chart(grain, points, grid, SmoothPath.through(cost), proLines, first, lastDay);
        }

        private static double y(double value, double top) {
            return top <= 0 ? BOTTOM : BOTTOM - (BOTTOM - TOP) * value / top;
        }

        private static double round(double value) {
            return Math.round(value * 100) / 100.0;
        }

        /**
         * La cima della scala dei dollari: due passi tondi (1, 2 o 5 per una potenza di dieci) sopra al più alto, così la
         * riga di mezzo è anche lei un numero tondo. Mai sotto un centesimo.
         */
        public static BigDecimal scaleTop(BigDecimal highest) {
            double half = Math.max(highest.doubleValue() / 2, 0.005);
            double power = Math.pow(10, Math.floor(Math.log10(half)));
            double step = power;
            for (double factor : new double[] {1, 2, 5, 10}) {
                step = factor * power;
                if (step >= half) {
                    break;
                }
            }
            return BigDecimal.valueOf(step * 2).setScale(Math.max(0, 2 - (int) Math.floor(Math.log10(step * 2))),
                    RoundingMode.HALF_UP).stripTrailingZeros();
        }

        /** La cima della scala dei Pro: pari, così la metà è un numero intero, e almeno due. */
        public static int proTop(int highest) {
            int top = Math.max(2, highest + (highest % 2));
            return top == highest ? top + 2 : top;
        }
    }

    /**
     * Un punto: dove cade la spesa ({@code y}) e dove i Pro ({@code y2}, null se non si sanno), nelle coordinate del
     * {@code viewBox}, e i valori che il fumetto dice.
     */
    public record Point(double x, double y, Double y2, LocalDate start, BigDecimal dollars, Integer pro) {

        public BigDecimal perPro() {
            return AdminCostsPage.perPro(dollars, pro);
        }
    }

    /** Una riga dell'asse: dove cade, i dollari a sinistra e i Pro a destra. */
    public record Rule(double y, BigDecimal dollars, int pro) {
    }
}
