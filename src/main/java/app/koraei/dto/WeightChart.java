package app.koraei.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The weigh-ins as dots joined by a line, on an axis from 0 to 100 kg.
 *
 * <p>It was bars, each one as tall as its reading's place between the lightest and the heaviest in
 * the window. That is a defensible chart and it was the wrong one here: with three readings inside
 * half a kilo it drew a full-height column, a slightly taller one and a stub, so half a kilo looked
 * like a collapse. Reported in exactly those terms — <i>"non ha senso così, metti grafico a punti con
 * linea che li unisce e metti in scala da 0 a 100 con scarti di 20 kg"</i>.
 *
 * <p><b>A fixed axis is the point of the change, not a detail of it.</b> On 0–100 kg with a line
 * every 20, half a kilo looks like half a kilo: the dots sit just above the 80 line and the line
 * joining them is almost flat, which is what the week actually was. The card already prints the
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
public record WeightChart(List<Dot> dots, String line, List<Grid> grid) {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");

    /** The drawing's own coordinate space. Wider than tall, like the card it sits in. */
    private static final int WIDTH = 320;
    private static final int HEIGHT = 140;
    /** Room on the left for "100", "80"… and a little air at top and bottom for the dots. */
    private static final double LEFT = 30;
    private static final double RIGHT = WIDTH - 8;
    private static final double TOP = 12;
    private static final double BOTTOM = HEIGHT - 22;

    /**
     * The axis the athlete asked for: forty to a hundred kilogrammes, a line every ten.
     *
     * <p>It started at nought, which was the first answer to a chart whose axis moved with the
     * readings — and nought is a weight nobody has. Sixty kilogrammes of empty space under the line
     * pushed every dot into the top third and threw away most of the drawing. Forty is still well
     * below any adult on this application, so the line cannot be mistaken for a scale that flatters
     * a change, and it gives back three fifths of the height: half a kilo is now a little under one
     * per cent of the drawing instead of half of one.
     *
     * <p>Ten rather than twenty for the same reason — with a shorter axis, a rule every twenty would
     * be four lines in the whole chart, and the rules are what let somebody read a height off it.
     */
    public static final int TOP_KG = 100;
    public static final int BOTTOM_KG = 40;
    public static final int STEP_KG = 10;

    /** One weigh-in: a dot on the line, with its day and figure for the tooltip. */
    public record Dot(String cx, String cy, String day, String kg) {}

    /** One horizontal rule and the number printed at its left end. */
    public record Grid(int kg, String y) {}

    public boolean isEmpty() {
        return dots.isEmpty();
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
    public static WeightChart of(List<LocalDate> days, List<BigDecimal> kilos) {
        List<Grid> grid = new ArrayList<>();
        for (int kg = TOP_KG; kg >= BOTTOM_KG; kg -= STEP_KG) {
            grid.add(new Grid(kg, coordinate(yOf(kg))));
        }
        if (days.isEmpty() || days.size() != kilos.size()) {
            return new WeightChart(List.of(), "", grid);
        }

        List<Dot> dots = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < days.size(); i++) {
            double x = xOf(i, days.size());
            double y = yOf(kilos.get(i).doubleValue());
            dots.add(new Dot(coordinate(x), coordinate(y), DAY.format(days.get(i)),
                    kilos.get(i).toPlainString()));
            if (i > 0) {
                line.append(' ');
            }
            line.append(coordinate(x)).append(',').append(coordinate(y));
        }
        return new WeightChart(List.copyOf(dots), dots.size() > 1 ? line.toString() : "", grid);
    }

    private static double xOf(int index, int count) {
        return count == 1 ? (LEFT + RIGHT) / 2
                : LEFT + (RIGHT - LEFT) * index / (double) (count - 1);
    }

    /**
     * Kilogrammes to a vertical coordinate, with the axis pinned at forty and a hundred.
     *
     * <p>Clamped at both ends rather than allowed off the drawing: a reading outside the axis would
     * otherwise be plotted above or below the box and clipped away, which draws a line that appears
     * to stop for no reason. A dot outside sits on the nearest rule instead, and the figure printed
     * above the chart — which is the exact one — says what it really was.
     */
    private static double yOf(double kg) {
        double share = (kg - BOTTOM_KG) / (double) (TOP_KG - BOTTOM_KG);
        return BOTTOM - (BOTTOM - TOP) * Math.max(0, Math.min(1, share));
    }

    /** Two decimals is plenty for a 320-unit box, and the root locale keeps the dot a dot. */
    private static String coordinate(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
