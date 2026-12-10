package app.myono.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * Where each muscle group sits on the silhouettes of «Muscoli al lavoro» (10/12, the drawings Davide sent). Every spot is
 * an ellipse in fractions of the figure, mirrored for the two sides of the body; the page blurs them so that neighbouring
 * groups blend, and lays them on the white figure.
 *
 * <p>The images are the four figures cut out of Davide's drawing, 700 tall, in {@code static/img/corpo}; the fractions
 * were placed on them by eye and checked in the mock of 10/12.
 */
public final class MuscleFigure {

    public static final int MALE_WIDTH = 245;
    public static final int FEMALE_WIDTH = 226;
    public static final int HEIGHT = 700;
    /** The transparent border around the figure in the image. */
    private static final double PAD = 2.3;

    private MuscleFigure() {
    }

    /**
     * One coloured ellipse, in the SVG's coordinates.
     *
     * @param angle  degrees, clockwise
     * @param colour null until a group of the workout gives it one
     */
    public record Spot(CatalogExercise.Muscle muscle, double cx, double cy, double rx, double ry, double angle,
            String colour) {

        Spot coloured(String colour) {
            return new Spot(muscle, cx, cy, rx, ry, angle, colour);
        }

        /** The transform attribute: a rotation around the centre, or nothing. */
        public String transform() {
            return angle == 0 ? null
                    : String.format(java.util.Locale.ROOT, "rotate(%.1f %.1f %.1f)", angle, cx, cy);
        }
    }

    private record Place(CatalogExercise.Muscle muscle, double fx, double fy, double rx, double ry, double angle) {
    }

    private static final List<Place> FRONT = List.of(
            new Place(CatalogExercise.Muscle.SHOULDERS, .15, .235, .07, .045, 0),
            new Place(CatalogExercise.Muscle.CHEST, .37, .30, .13, .045, 0),
            new Place(CatalogExercise.Muscle.BICEPS, .12, .335, .045, .06, 8),
            new Place(CatalogExercise.Muscle.FOREARMS, .07, .45, .04, .07, 10),
            new Place(CatalogExercise.Muscle.ABDOMINALS, .5, .40, .11, .10, 0),
            new Place(CatalogExercise.Muscle.ADDUCTORS, .45, .61, .035, .06, 0),
            new Place(CatalogExercise.Muscle.ABDUCTORS, .29, .56, .04, .05, 0),
            new Place(CatalogExercise.Muscle.QUADRICEPS, .37, .66, .10, .13, 4),
            new Place(CatalogExercise.Muscle.TIBIALIS, .37, .86, .035, .07, 0),
            new Place(CatalogExercise.Muscle.NECK, .45, .155, .04, .025, 0));

    private static final List<Place> BACK = List.of(
            new Place(CatalogExercise.Muscle.TRAPS, .5, .24, .15, .06, 0),
            new Place(CatalogExercise.Muscle.SHOULDERS, .14, .235, .07, .045, 0),
            new Place(CatalogExercise.Muscle.MIDDLE_BACK, .42, .31, .07, .06, 0),
            new Place(CatalogExercise.Muscle.LATS, .32, .37, .09, .08, -15),
            new Place(CatalogExercise.Muscle.LOWER_BACK, .5, .46, .07, .05, 0),
            new Place(CatalogExercise.Muscle.TRICEPS, .11, .335, .045, .065, 8),
            new Place(CatalogExercise.Muscle.FOREARMS, .07, .45, .04, .07, 10),
            new Place(CatalogExercise.Muscle.GLUTES, .38, .55, .12, .065, 0),
            new Place(CatalogExercise.Muscle.ABDUCTORS, .27, .52, .04, .05, 0),
            new Place(CatalogExercise.Muscle.HAMSTRINGS, .37, .69, .08, .11, 4),
            new Place(CatalogExercise.Muscle.CALVES, .37, .84, .065, .075, 0),
            new Place(CatalogExercise.Muscle.NECK, .5, .16, .05, .03, 0));

    /** The spots of one side for a figure this wide, both sides of the body, without colour. */
    static List<Spot> spots(boolean back, int width) {
        double w = width - 2 * PAD;
        double h = HEIGHT - 2 * PAD;
        List<Spot> out = new ArrayList<>();
        for (Place place : back ? BACK : FRONT) {
            boolean centre = Math.abs(place.fx() - .5) < .01;
            for (double fx : centre ? new double[] {place.fx()} : new double[] {place.fx(), 1 - place.fx()}) {
                double angle = fx < .5 ? place.angle() : -place.angle();
                out.add(new Spot(place.muscle(), PAD + fx * w, PAD + place.fy() * h, place.rx() * w,
                        place.ry() * h, angle, null));
            }
        }
        return out;
    }

    /** The blur of the spots, in the SVG's coordinates: neighbouring groups blend, and a group still reads as one. */
    public static final double BLUR = 4.2;
}
