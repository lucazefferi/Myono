package app.myono.dto;

import java.util.Map;

/**
 * The figures of «Cosa hai allenato» (13/12, Luca's two drawings): flat for the card, where each muscle is a grey piece
 * between white lines and the groups that worked are filled solid; striated for the large view, where the colour is laid
 * under the drawing's fibres. The images are in {@code static/img/corpo}, the shape of each group in {@link MuscleShapes}.
 */
public final class MuscleFigure {

    private MuscleFigure() {
    }

    /**
     * One figure as drawn: the size of its image and the path of each muscle group on it.
     *
     * @param paths the SVG path of each group, both sides of the body
     */
    public record Drawn(int width, int height, Map<CatalogExercise.Muscle, String> paths) {

        public Drawn {
            paths = Map.copyOf(paths);
        }
    }

    /**
     * One group, filled.
     *
     * @param path   the SVG path, both sides of the body
     * @param colour where the group sits between sage and red
     */
    public record Shape(CatalogExercise.Muscle muscle, String path, String colour) {
    }

    /** One figure: the flat one of the card, or the striated one of the large view. */
    static Drawn drawn(boolean female, boolean back, boolean striped) {
        if (striped) {
            if (female) {
                return back ? MuscleShapes.FEMALE_BACK_STRIPED : MuscleShapes.FEMALE_FRONT_STRIPED;
            }
            return back ? MuscleShapes.MALE_BACK_STRIPED : MuscleShapes.MALE_FRONT_STRIPED;
        }
        if (female) {
            return back ? MuscleShapes.FEMALE_BACK : MuscleShapes.FEMALE_FRONT;
        }
        return back ? MuscleShapes.MALE_BACK : MuscleShapes.MALE_FRONT;
    }
}
