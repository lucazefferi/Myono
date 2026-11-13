package app.myono.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import app.myono.util.SmoothPath;
import java.util.Locale;

/**
 * The weigh-ins as dots joined by a line, on an axis five kilogrammes either side of the athlete, with a
 * rule every two ({@link #HALF_RANGE_KG}, {@link #STEP_KG}).
 *
 * <p>It was bars, each one as tall as its reading's place between the lightest and the heaviest in
 * the window. That is a defensible chart and it was the wrong one here: with three readings inside
 * half a kilo it drew a full-height column, a slightly taller one and a stub, so half a kilo looked
 * like a collapse. Reported in exactly those terms — <i>"non ha senso così, metti grafico a punti con
 * linea che li unisce e metti in scala da 0 a 100 con scarti di 20 kg"</i>.
 *
 * <p><b>An axis that does not scale itself to the readings is the point of the change, not a detail
 * of it.</b> It was 0–100 kg with a line every 20 when this was written; the athlete then asked for
 * ±15, ±10 and finally ±5 kg around their weight with a rule every 2 (see {@link #HALF_RANGE_KG}).
 * Half a kilo still looks like half a kilo, and the line joining a steady week is almost flat, which is
 * what the week actually was. The card already prints the
 * figure, the change over seven and thirty days and the distance from the target — the numbers are
 * where the precision lives, and the drawing is there to say "steady", "climbing" or "falling"
 * without lying about the size of it.
 *
 * <p><b>Geometry computed here, not in the template and not in a script.</b> Our Content-Security
 * Policy allows neither inline styles nor inline JavaScript, so an SVG whose coordinates arrive as
 * plain attributes is the only kind that can be drawn at all — the same reason the readiness ring
 * carries its arc offset as an attribute. Every value in this record is a string already formatted
 * for the attribute it goes into, with {@link Locale#ROOT} so a comma from an Italian locale can
 * never reach a coordinate.
 */
public record WeightChart(List<Dot> dots, String line, List<Grid> grid, String targetY) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public WeightChart {
        dots = dots == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(dots));
        grid = grid == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(grid));
    }

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");

    /** The drawing's own coordinate space. Wider than tall, like the card it sits in. */
    private static final int WIDTH = 320;
    private static final int HEIGHT = 140;
    /** Room on the left for "77,5" — four glyphs, not two — and air at top and bottom for the dots. */
    private static final double LEFT = 34;
    private static final double RIGHT = WIDTH - 8;
    private static final double TOP = 12;
    private static final double BOTTOM = HEIGHT - 22;

    /**
     * The axis: five kilogrammes either side of where the athlete is now (26/09: the sentence said
     * fifteen, three requests after it stopped being true).
     *
     * <p>Three goes at this, and the last one is the right one. It began by scaling itself to the
     * lightest and heaviest reading in the window, which turned half a kilo into a cliff. Then it was
     * pinned at 0–100, which is honest and mostly empty — nought is a weight nobody has. Then 40–100,
     * which is still forty kilogrammes of nothing under the line for somebody at eighty-two.
     *
     * <p>Now it follows the athlete: <i>"uno scarto da -15 kg a +15 kg del peso attuale"</i>, then
     * <i>"anzi ±10 kg con scarti da 2,5 kg"</i>, and finally <i>"imposta limiti a ±5 kg con
     * intervalli da 2 kg"</i>. The middle of the drawing is where they are, and ten kilogrammes is
     * the width at which a week's worth of change is legible without being invented.
     *
     * <p><b>Rounded, so the axis holds still.</b> A median taken straight from the scales would
     * shift by a hundred grammes every morning, so the same week would be drawn against a different
     * set of rules from one day to the next and two screenshots could not be compared. Rounding is
     * what stops that: it moves only when the athlete has genuinely moved.
     *
     * <p><b>To the nearest two, and that had to change with the range.</b> It was tens, which was
     * right for an axis thirty or twenty kilogrammes wide and is wrong for one that is ten: somebody
     * at 84,9 kg would get a median of 80 and sit on the very top rule of their own chart, and a
     * hundred grammes more would flip the whole drawing to 85–95 and put them on the bottom one. On
     * twos the athlete is never more than a kilogramme from the middle, the axis still moves in
     * steps rather than continuously, and the median always lands exactly on a rule — because the
     * rules are on the same two-kilogramme grid.
     *
     * <p>The rules are drawn every two across the ten: five of them, the middle one under the
     * athlete, and a kilogramme of air above the top rule and below the bottom one so the dots never
     * touch the edge of the drawing.
     */
    public static final BigDecimal HALF_RANGE_KG = new BigDecimal("5");
    /** The median is rounded to a multiple of this, which is also the spacing of the rules. */
    public static final int MEDIAN_STEP_KG = 2;
    /** And the rules are drawn every this many kilogrammes across the range. */
    public static final BigDecimal STEP_KG = new BigDecimal("2");

    /**
     * One weigh-in: a dot on the line, its day and figure, and when it lights up.
     *
     * @param lightsAt the class carrying this dot's share of the two seconds the line takes to run,
     *                 so it appears as the line arrives at it rather than before
     */
    public record Dot(String cx, String cy, String day, String lightsAt) {}

    /**
     * One horizontal rule and the number printed at its left end.
     *
     * <p>The figure is kept as a number rather than pre-printed, because a rule every two and a half
     * kilogrammes puts halves on the axis — "77,5" for one athlete and "77.5" for another — and the
     * separator belongs to the language of whoever is looking, which is a property of the request
     * and not of the chart.
     */
    public record Grid(BigDecimal kg, String y) {

        /** Written the way distances are written everywhere else here: one decimal, none if whole. */
        public String kgLabel(java.util.Locale locale) {
            return PlannedSessionView.kilometres(kg, locale);
        }
    }

    public boolean isEmpty() {
        return dots.isEmpty();
    }

    /**
     * Whether there is a goal to draw across the chart.
     *
     * <p>False when none is set, and also when the goal is outside the twenty kilogrammes on show:
     * a line pinned to the top edge would read as "the goal is up there somewhere", which is a claim
     * about the distance rather than a drawing of it. Somebody thirty kilogrammes from their goal
     * has the figure written above the chart, in words, where it can say how far without pretending
     * to be a position.
     */
    public boolean hasTarget() {
        return targetY != null;
    }

    /** The viewBox, so the template names no number of its own. */
    public String viewBox() {
        return "0 0 " + WIDTH + " " + HEIGHT;
    }

    /** Where the rules start and end, which is also where the plot does. */
    public String gridLeft() {
        return coordinate(LEFT);
    }

    public String gridRight() {
        return coordinate(RIGHT);
    }

    /**
     * Builds the drawing from the readings, oldest first.
     *
     * <p>A single reading gets a dot in the middle and no line: two points make a line, one makes a
     * measurement, and a horizontal stroke drawn through one dot would claim a week of stability
     * that has not been observed.
     */
    public static WeightChart of(List<LocalDate> days, List<BigDecimal> kilos, BigDecimal targetKg) {
        if (days.isEmpty() || days.size() != kilos.size()) {
            // No axis either: without a reading there is no "now" to centre it on, and a chart of
            // rules around a weight nobody has entered would be furniture.
            return new WeightChart(List.of(), "", List.of(), null);
        }

        // "Il peso attuale": the newest reading, which is the last one in a list that arrives oldest
        // first. Not the mean of the window - the athlete is standing at the latest figure, and that
        // is the one the drawing should be built around.
        BigDecimal median = roundToStep(kilos.get(kilos.size() - 1));
        BigDecimal bottom = median.subtract(HALF_RANGE_KG);
        BigDecimal top = median.add(HALF_RANGE_KG);

        // In BigDecimal and not in doubles: stepping by 2,5 in floating point drifts, and the axis
        // would print "77,499999" on the day the drift crossed a rounding boundary.
        // Dalla mediana in fuori, non dal limite in dentro: cosi' la riga centrale cade sempre
        // esattamente sulla mediana, e i limiti restano quelli chiesti anche quando non sono
        // multipli del passo - sopra la riga piu' alta e sotto la piu' bassa resta un chilo d'aria,
        // che e' anche cio' che tiene i punti staccati dal bordo del disegno.
        List<Grid> grid = new ArrayList<>();
        for (BigDecimal kg = median.add(HALF_RANGE_KG.divideToIntegralValue(STEP_KG).multiply(STEP_KG));
                kg.compareTo(bottom) >= 0; kg = kg.subtract(STEP_KG)) {
            grid.add(new Grid(kg.stripTrailingZeros(),
                    coordinate(yOf(kg.doubleValue(), bottom, top))));
        }

        List<Dot> dots = new ArrayList<>();
        List<SmoothPath.Point> punti = new ArrayList<>();
        for (int i = 0; i < days.size(); i++) {
            double x = xOf(i, days.size());
            double y = yOf(kilos.get(i).doubleValue(), bottom, top);
            dots.add(new Dot(coordinate(x), coordinate(y), DAY.format(days.get(i)),
                    lightsAt(i, days.size())));
            punti.add(new SmoothPath.Point(x, y));
        }
        // La riga dell'obiettivo, verde, per tutta la larghezza - ma solo se l'obiettivo cade
        // dentro all'asse. Fuori, la si disegnerebbe schiacciata contro un bordo, dove direbbe
        // "l'obiettivo e' da quella parte" invece di dire dov'e': la frase sopra al grafico lo dice
        // in chilogrammi, che e' il modo giusto di dire una distanza che non ci sta nel disegno.
        String targetY = null;
        if (targetKg != null && targetKg.compareTo(bottom) >= 0 && targetKg.compareTo(top) <= 0) {
            targetY = coordinate(yOf(targetKg.doubleValue(), bottom, top));
        }

        // UNA CURVA E NON UNA SPEZZATA: "tutti i grafici periodizzati in app devono avere andamento
        // tangenziale curvo, non a linee rette". Monotona, quindi fra due pesate non disegna un
        // peso che non e' mai stato sulla bilancia - vedi SmoothPath.
        return new WeightChart(List.copyOf(dots), SmoothPath.through(punti),
                List.copyOf(grid), targetY);
    }

    /** To the nearest ten, away from zero, which for a body weight is simply "up on a five". */
    private static BigDecimal roundToStep(BigDecimal kg) {
        return BigDecimal.valueOf(
                Math.round(kg.doubleValue() / MEDIAN_STEP_KG) * (long) MEDIAN_STEP_KG);
    }

    /**
     * The class that says when this dot lights up, in twentieths of the line's run.
     *
     * <p>A delay per dot cannot be a style attribute — our Content-Security Policy forbids those —
     * so it is a class, and the stylesheet holds twenty-one of them. It is the same device as the
     * {@code line-N} heights used by every other chart here, and for exactly the same reason.
     *
     * <p>Twentieths because the dots are evenly spaced across the drawing and the line is close to
     * horizontal, so how far along the line a dot sits is very nearly how far across it sits. Five
     * per cent of two seconds is a tenth of a second: finer than that is below what anybody sees.
     */
    private static String lightsAt(int index, int count) {
        int percent = count <= 1 ? 0 : (int) Math.round(index * 100.0 / (count - 1));
        return "lights-" + (Math.round(percent / 5.0) * 5);
    }

    private static double xOf(int index, int count) {
        return count == 1 ? (LEFT + RIGHT) / 2
                : LEFT + (RIGHT - LEFT) * index / (double) (count - 1);
    }

    /**
     * Kilogrammes to a vertical coordinate, against the axis this athlete's chart was built with.
     *
     * <p>Clamped at both ends rather than allowed off the drawing: a reading outside the axis would
     * otherwise be plotted above or below the box and clipped away, which draws a line that appears
     * to stop for no reason. A dot outside sits on the nearest rule instead, and the figure printed
     * above the chart — which is the exact one — says what it really was.
     *
     * <p>Outside is a real case now that the axis is twenty kilogrammes wide: somebody who has lost
     * twenty since the first reading in the window will have that first dot on the top rule. It is
     * the price of an axis that shows this week rather than this year, and the two dates under the
     * chart say which window is being drawn.
     */
    private static double yOf(double kg, BigDecimal bottomKg, BigDecimal topKg) {
        double low = bottomKg.doubleValue();
        double share = (kg - low) / (topKg.doubleValue() - low);
        return BOTTOM - (BOTTOM - TOP) * Math.max(0, Math.min(1, share));
    }

    /** Two decimals is plenty for a 320-unit box, and the root locale keeps the dot a dot. */
    private static String coordinate(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
