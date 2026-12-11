package app.myono.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * «Muscoli al lavoro» of one gym workout (10/12, Davide): the silhouette of the athlete's sex, front and back, with every
 * muscle group that worked coloured from blue to red by its share of the workout's tonnage, red for the group that worked
 * most, and the groups in order under it.
 *
 * @param female  the female silhouette; the male one otherwise, also when the profile does not say (Davide, 10/12)
 * @param totalKg the tonnage of the workout that the catalogue could place on muscles, rounded
 * @param groups  every group that worked, heaviest first; empty means there is nothing to draw
 */
public record MuscleMap(boolean female, long totalKg, List<Group> groups) {

    public MuscleMap {
        groups = List.copyOf(groups);
    }

    /**
     * One muscle group of the workout.
     *
     * @param muscle  the catalogue's group
     * @param kg      its share of the tonnage, rounded
     * @param percent its share of the total, rounded
     * @param colour  where it sits between blue and red, relative to the group that worked most
     */
    public record Group(CatalogExercise.Muscle muscle, long kg, int percent, String colour) {

        /** The kg in the language of the page: «2.324» in Italian. */
        public String kgLabel(Locale locale) {
            return MuscleMap.kg(kg, locale);
        }
    }

    /** The softening of the shapes' edges, for the page. */
    public double blur() {
        return MuscleFigure.BLUR;
    }

    /** The first {@code n} groups, for the list under the figure. */
    public List<Group> top(int n) {
        return groups.subList(0, Math.min(n, groups.size()));
    }

    /** The groups past the first {@code n}, behind «Tutti gli N gruppi». */
    public List<Group> rest(int n) {
        return groups.size() <= n ? List.of() : groups.subList(n, groups.size());
    }

    /** The image of one side of the silhouette, {@code front} or {@code back}. */
    public String image(String view) {
        return "/img/corpo/" + (female ? "femmina-" : "maschio-") + ("back".equals(view) ? "retro" : "fronte") + ".png";
    }

    /** The silhouette's width in the SVG, the image's own pixels: 245 male, 226 female, both 700 tall. */
    public int width() {
        return female ? MuscleFigure.FEMALE_WIDTH : MuscleFigure.MALE_WIDTH;
    }

    public int height() {
        return MuscleFigure.HEIGHT;
    }

    /** The groups that worked on one side of the figure, with their colour; the heaviest is drawn last, on top. */
    public List<MuscleFigure.Shape> shapes(String view) {
        Map<CatalogExercise.Muscle, String> drawn = MuscleFigure.shapes(female, "back".equals(view));
        List<MuscleFigure.Shape> out = new ArrayList<>();
        for (int i = groups.size() - 1; i >= 0; i--) {
            Group group = groups.get(i);
            String path = drawn.get(group.muscle());
            if (path != null) {
                out.add(new MuscleFigure.Shape(group.muscle(), path, group.colour()));
            }
        }
        return out;
    }

    /** The whole tonnage in the language of the page, for the head of the card (11/12). */
    public String totalLabel(Locale locale) {
        return kg(totalKg, locale);
    }

    /** The kg in the language of the page: «2.324» in Italian. */
    public static String kg(long kg, Locale locale) {
        java.text.NumberFormat format = java.text.NumberFormat.getIntegerInstance(locale);
        format.setGroupingUsed(true);
        return format.format(kg);
    }

    /**
     * The colour of a share, relative to the group that worked most (Davide: «il gruppo che ha lavorato di più in quella
     * seduta»): blue, yellow, orange, red, blended in between.
     */
    public static String colour(double share, double most) {
        double t = most <= 0 ? 0 : Math.max(0, Math.min(1, share / most));
        for (int i = 1; i < STOPS.length; i++) {
            if (t <= STOPS[i][0] || i == STOPS.length - 1) {
                double[] a = STOPS[i - 1];
                double[] b = STOPS[i];
                double f = (t - a[0]) / (b[0] - a[0]);
                return String.format(Locale.ROOT, "#%02x%02x%02x", mix(a[1], b[1], f), mix(a[2], b[2], f),
                        mix(a[3], b[3], f));
            }
        }
        return "#f01e32";
    }

    private static int mix(double a, double b, double f) {
        return (int) Math.round(a + (b - a) * Math.max(0, Math.min(1, f)));
    }

    /** Where each colour sits, and its red, green and blue. */
    private static final double[][] STOPS = {
        {0, 61, 123, 255}, {0.35, 255, 200, 40}, {0.68, 255, 128, 30}, {1, 240, 30, 50},
    };
}
