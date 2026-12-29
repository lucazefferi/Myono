package app.myono.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * «Cosa hai allenato» of one gym workout (10/12, Davide): the figure of the athlete's sex, front and back, with every
 * muscle group that worked coloured from sage to red by its share of the workout ({@code MuscleShare}), red for
 * the group that worked most, and the groups in order under it.
 *
 * @param female  the female silhouette; the male one otherwise, also when the profile does not say (Davide, 10/12)
 * @param totalKg the workout's volume, rounded: what the muscles took (body weight where there is no load, twice one side
 *                at a time) plus the written loads of the exercises no muscle takes; the one number of the card, the page
 *                and the story (23/12). For a saved card, what its muscles take
 * @param groups  every group that worked, the one that worked most first; empty means there is nothing to draw
 */
public record MuscleMap(boolean female, long totalKg, List<Group> groups) {

    /** The id of the large view's sheet in the page, and what {@code ?mappa} opens (13/12). */
    public static final String SHEET = "muscoli";

    public MuscleMap {
        groups = List.copyOf(groups);
    }

    /**
     * One muscle group of the workout.
     *
     * @param muscle  the catalogue's group
     * @param kg      its share of the tonnage, rounded
     * @param percent its share of the workout, rounded
     * @param colour  where it sits between sage and red, relative to the group that worked most
     */
    public record Group(CatalogExercise.Muscle muscle, long kg, int percent, String colour) {

        /** The kg in the language of the page: «2.324» in Italian. */
        public String kgLabel(Locale locale) {
            return MuscleMap.kg(kg, locale);
        }
    }

    /**
     * The group a muscle is listed under: the lats and the middle of the back are one, «Dorso» (29/12, Davide: apart, a workout
     * of back read as two groups of little work). The catalogue and the recovery figure of the home keep them apart.
     */
    public static CatalogExercise.Muscle listed(CatalogExercise.Muscle muscle) {
        return muscle == CatalogExercise.Muscle.LATS ? CatalogExercise.Muscle.MIDDLE_BACK : muscle;
    }

    /** The first {@code n} groups, for the list under the figure. */
    public List<Group> top(int n) {
        return groups.subList(0, Math.min(n, groups.size()));
    }

    /** The groups past the first {@code n}, behind «Tutti gli N gruppi». */
    public List<Group> rest(int n) {
        return groups.size() <= n ? List.of() : groups.subList(n, groups.size());
    }

    /**
     * The image of one side of the figure, {@code front} or {@code back}: flat for the card, striated for the large view.
     * A changed image takes a new name: under /img a file stays a year in the cache, and the flat one kept the old white
     * silhouette's name on 13/12, so the phone drew the new muscles on the old body.
     */
    public String image(String view, boolean striped) {
        return "/img/corpo/" + (female ? "femmina-" : "maschio-") + ("back".equals(view) ? "retro" : "fronte")
                + (striped ? "-striato" : "-piatta") + ".png";
    }

    /** The fibres of the striated figure, multiplied onto the colour and its mask (13/12). */
    public String fibres(String view) {
        return "/img/corpo/" + (female ? "femmina-" : "maschio-") + ("back".equals(view) ? "retro" : "fronte")
                + "-fibre.png";
    }

    /** The size of one figure's image, which is the SVG's own coordinates. */
    public int width(String view, boolean striped) {
        return MuscleFigure.drawn(female, "back".equals(view), striped).width();
    }

    public int height(String view, boolean striped) {
        return MuscleFigure.drawn(female, "back".equals(view), striped).height();
    }

    /** The groups that worked on one side of a figure, with their colour; the one that worked most is drawn last, on top. */
    public List<MuscleFigure.Shape> shapes(String view, boolean striped) {
        Map<CatalogExercise.Muscle, String> drawn = MuscleFigure.drawn(female, "back".equals(view), striped).paths();
        List<MuscleFigure.Shape> out = new ArrayList<>();
        for (int i = groups.size() - 1; i >= 0; i--) {
            Group group = groups.get(i);
            drawn.forEach((muscle, path) -> {
                if (listed(muscle) == listed(group.muscle())) {
                    out.add(new MuscleFigure.Shape(group.muscle(), path, group.colour()));
                }
            });
        }
        return out;
    }

    /** One group of the workout, by muscle; null when it did not work. */
    public Group group(CatalogExercise.Muscle muscle) {
        return groups.stream().filter(g -> listed(g.muscle()) == listed(muscle)).findFirst().orElse(null);
    }

    /**
     * Where a group that worked sits on the scale of the Home (the classes {@code is-load-N}): the accent for the one that
     * worked most, towards the detail colour for the others.
     */
    public int step(CatalogExercise.Muscle muscle) {
        return (int) Math.round((double) RecoveryFigure.STEPS * group(muscle).percent() / Math.max(1, first().percent()));
    }

    /** The group the large view shows first: the one that worked most. */
    public Group first() {
        return groups.get(0);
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
     * seduta»): sage, yellow, orange, red (13/12, Luca: «Verde salvia»), blended in OKLab so that no step turns grey on the
     * way. Until 13/12 it ran from blue to red in RGB, and halfway it was grey: «il grigio sembra meno del blu».
     */
    public static String colour(double share, double most) {
        double t = most <= 0 ? 0 : Math.max(0, Math.min(1, share / most));
        for (int i = 1; i < STOPS.length; i++) {
            if (t <= STOPS[i][0] || i == STOPS.length - 1) {
                double[] a = oklab(STOPS[i - 1]);
                double[] b = oklab(STOPS[i]);
                double f = Math.max(0, Math.min(1, (t - STOPS[i - 1][0]) / (STOPS[i][0] - STOPS[i - 1][0])));
                return rgb(a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f);
            }
        }
        return rgb(oklab(STOPS[STOPS.length - 1]));
    }

    /** Where each colour sits, and its red, green and blue. */
    private static final double[][] STOPS = {
        {0, 150, 184, 140}, {0.36, 240, 206, 80}, {0.68, 255, 140, 0}, {1, 232, 28, 36},
    };

    private static double[] oklab(double[] stop) {
        double r = linear(stop[1]);
        double g = linear(stop[2]);
        double b = linear(stop[3]);
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        return new double[] {
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        };
    }

    private static String rgb(double... lab) {
        double l = Math.pow(lab[0] + 0.3963377774 * lab[1] + 0.2158037573 * lab[2], 3);
        double m = Math.pow(lab[0] - 0.1055613458 * lab[1] - 0.0638541728 * lab[2], 3);
        double s = Math.pow(lab[0] - 0.0894841775 * lab[1] - 1.2914855480 * lab[2], 3);
        return String.format(Locale.ROOT, "#%02x%02x%02x",
                gamma(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s),
                gamma(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s),
                gamma(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s));
    }

    private static double linear(double c) {
        double v = c / 255;
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static int gamma(double c) {
        double v = c <= 0.0031308 ? 12.92 * c : 1.055 * Math.pow(c, 1 / 2.4) - 0.055;
        return (int) Math.round(Math.max(0, Math.min(255, v * 255)));
    }
}
