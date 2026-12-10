package app.myono.dto;

import java.util.Map;

/**
 * The four silhouettes of «Muscoli al lavoro» (10/12, the drawing Davide sent): their size, and the shape of each muscle
 * group on them ({@link MuscleShapes}), traced along the lines of the drawing. The page fills the shapes of the groups that
 * worked, softens their edges a little so that neighbours blend, and lays them on the white figure.
 *
 * <p>The images are the four figures cut out of the drawing, 700 tall, in {@code static/img/corpo}. Until the evening of
 * 10/12 the groups were blurred ellipses placed by eye; Davide: «devono essere aderenti alle linee presenti nel disegno».
 */
public final class MuscleFigure {

    public static final int MALE_WIDTH = 245;
    public static final int FEMALE_WIDTH = 226;
    public static final int HEIGHT = 700;
    /** The softening of the edges, in the SVG's coordinates: the group keeps its drawn shape, a neighbour blends in. */
    public static final double BLUR = 1.6;

    private MuscleFigure() {
    }

    /**
     * One group, filled.
     *
     * @param path   the SVG path, both sides of the body
     * @param colour where the group sits between blue and red
     */
    public record Shape(CatalogExercise.Muscle muscle, String path, String colour) {
    }

    /** The shapes of one figure, by group. */
    static Map<CatalogExercise.Muscle, String> shapes(boolean female, boolean back) {
        if (female) {
            return back ? MuscleShapes.FEMALE_BACK : MuscleShapes.FEMALE_FRONT;
        }
        return back ? MuscleShapes.MALE_BACK : MuscleShapes.MALE_FRONT;
    }
}
