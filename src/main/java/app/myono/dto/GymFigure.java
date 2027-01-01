package app.myono.dto;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The silhouettes of «Come vuoi le schede?» (01/01): every muscle of the two flat drawings, to be touched.
 *
 * @param female the female drawing, the male one otherwise
 * @param front  the front view
 * @param back   the back view
 */
public record GymFigure(boolean female, View front, View back) {

    /**
     * @param image the file under {@code /img/corpo}
     * @param parts the muscles on this side, in the order of their names
     */
    public record View(String id, String image, int width, int height, List<Part> parts) {

        public View {
            parts = List.copyOf(parts);
        }
    }

    public record Part(CatalogExercise.Muscle muscle, String path) {
    }

    public static GymFigure of(boolean female) {
        return new GymFigure(female, view(female, false), view(female, true));
    }

    public List<View> views() {
        return List.of(front, back);
    }

    /** Every muscle that can be touched, once. */
    public List<CatalogExercise.Muscle> muscles() {
        return Stream.concat(front.parts().stream(), back.parts().stream()).map(Part::muscle).distinct().sorted().toList();
    }

    private static View view(boolean female, boolean back) {
        MuscleFigure.Drawn drawn = MuscleFigure.drawn(female, back, false);
        return new View(back ? "back" : "front", (female ? "femmina" : "maschio") + (back ? "-retro" : "-fronte") + "-piatta.png",
                drawn.width(), drawn.height(), drawn.paths().entrySet().stream().sorted(Map.Entry.comparingByKey())
                        .map(one -> new Part(one.getKey(), one.getValue())).toList());
    }
}
