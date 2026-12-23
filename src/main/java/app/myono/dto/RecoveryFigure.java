package app.myono.dto;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import app.myono.dto.CatalogExercise.Muscle;
import app.myono.model.BodyArea;

/**
 * «I tuoi muscoli» on the Vetro home (22/12, Luca: «gli ultimi allenati sono colorati in base a quanto e dove ha caricato
 * l'allenamento e gradualmente col recupero il colore torna verso il grigio»): the silhouette with what each group still
 * carries, the DOMS, the pains and the injuries of today. Counted by {@code MuscleRecovery}; here only where to draw it.
 *
 * @param female the female silhouette, the male one otherwise
 * @param loads  the groups that have not recovered yet, the most loaded first
 * @param sores  the places that hurt today
 */
public record RecoveryFigure(boolean female, List<Load> loads, List<Sore> sores) {

    public RecoveryFigure {
        loads = List.copyOf(loads);
        sores = List.copyOf(sores);
    }

    /**
     * What one group still carries.
     *
     * @param share from 0, recovered, to 1
     * @param ready when it is recovered; null for a group that only the DOMS keep lit
     * @param doms  whether the athlete said it is sore
     */
    public record Load(Muscle muscle, double share, Instant ready, boolean doms) {

        /** The length of its bar. */
        public int percent() {
            return (int) Math.round(share * 100);
        }

        /** How strong the accent is over the grey muscle, never so faint that a loaded one looks recovered. */
        public String opacity() {
            return String.format(Locale.ROOT, "%.2f", .25 + .75 * share);
        }
    }

    /**
     * A place that hurts: a pain with its number, or an injury.
     *
     * @param intensity  from 1 to 10; 0 for an injury, which has none
     * @param collarbone on the collarbone, not on the muscle of its area: the dot is there, and nothing is hatched (Luca, 23/12)
     */
    public record Sore(BodyArea area, BodyArea.Side side, int intensity, boolean injury, boolean collarbone) {
    }

    /**
     * One group on a drawing.
     *
     * @param dots where its DOMS are drawn: the whole group, less the side that hurts, which is hatched; empty without DOMS
     */
    public record Shape(String path, String opacity, String dots) {
    }

    /** A dot on a drawing, where it hurts. */
    public record Spot(int x, int y, boolean injury) {
    }

    /**
     * Where an area is on the drawings.
     *
     * @param paired whether the body has two of it; the others sit on the middle when no side was said
     * @param front  whether it is seen from the front, and {@code back} from behind
     * @param x      how far from the middle of the body, and {@code y} from the top, on the male figure; then on the female one
     */
    private record Place(boolean paired, boolean front, boolean back, int x, int y, int femaleX, int femaleY) {
    }

    private static final Map<BodyArea, Place> PLACES = new EnumMap<>(Map.ofEntries(
            Map.entry(BodyArea.NECK, new Place(false, true, true, 12, 118, 10, 142)),
            Map.entry(BodyArea.SHOULDER, new Place(true, true, true, 86, 158, 62, 178)),
            Map.entry(BodyArea.CHEST, new Place(false, true, false, 40, 172, 30, 192)),
            Map.entry(BodyArea.UPPER_BACK, new Place(false, false, true, 40, 186, 30, 204)),
            Map.entry(BodyArea.LOWER_BACK, new Place(false, false, true, 16, 278, 14, 290)),
            Map.entry(BodyArea.BICEPS, new Place(true, true, false, 90, 218, 66, 226)),
            Map.entry(BodyArea.TRICEPS, new Place(true, false, true, 90, 206, 66, 218)),
            Map.entry(BodyArea.ELBOW, new Place(true, true, true, 96, 262, 74, 268)),
            Map.entry(BodyArea.WRIST, new Place(true, true, true, 110, 346, 94, 348)),
            Map.entry(BodyArea.CORE, new Place(false, true, false, 14, 258, 12, 262)),
            Map.entry(BodyArea.HIP, new Place(true, true, true, 50, 312, 40, 322)),
            Map.entry(BodyArea.GLUTES, new Place(true, false, true, 32, 344, 32, 352)),
            Map.entry(BodyArea.QUADS, new Place(true, true, false, 48, 410, 42, 410)),
            Map.entry(BodyArea.HAMSTRINGS, new Place(true, false, true, 42, 440, 36, 440)),
            Map.entry(BodyArea.KNEE, new Place(true, true, true, 54, 478, 44, 484)),
            Map.entry(BodyArea.CALF, new Place(true, true, true, 54, 534, 42, 538)),
            Map.entry(BodyArea.ANKLE_FOOT, new Place(true, true, true, 62, 640, 47, 648))));

    /** The outer end of the collarbone, where Luca put it on his own silhouette (23/12). */
    private static final Place COLLARBONE = new Place(true, true, true, 47, 140, 34, 162);

    private static final List<Integer> BOTH = List.of(-1, 1);

    /** The drawing of one side, {@code front} or {@code back}: the flat one of the cards. */
    public String image(String view) {
        return "/img/corpo/" + (female ? "femmina-" : "maschio-") + (back(view) ? "retro" : "fronte") + "-piatta.png";
    }

    public int width(String view) {
        return drawn(view).width();
    }

    public int height(String view) {
        return drawn(view).height();
    }

    /** The groups that still carry something, on one side. */
    public List<Shape> shapes(String view) {
        Map<Muscle, Set<Integer>> halves = hurtingHalves(view);
        List<Shape> shapes = new ArrayList<>();
        for (Load load : loads) {
            String path = drawn(view).paths().get(load.muscle());
            if (path != null) {
                Set<Integer> quiet = load.doms() ? new HashSet<>(BOTH) : new HashSet<>();
                quiet.removeAll(halves.getOrDefault(load.muscle(), Set.of()));
                shapes.add(new Shape(path, load.opacity(), half(path, quiet, width(view) / 2.0)));
            }
        }
        return shapes;
    }

    /**
     * The muscles where it hurts, on their side of the body: the hatched zones, of a pain as of an injury (Luca, 23/12, with a
     * pain in the calves: «dovrebbero essere colorati con le righe»). Each muscle once, whatever hurts there; a knee and a
     * collarbone have none of their own, and keep the dot alone.
     */
    public List<String> hurting(String view) {
        Map<Muscle, String> paths = drawn(view).paths();
        return hurtingHalves(view).entrySet().stream().filter(hurt -> paths.containsKey(hurt.getKey()))
                .map(hurt -> half(paths.get(hurt.getKey()), hurt.getValue(), width(view) / 2.0))
                .filter(path -> !path.isEmpty()).toList();
    }

    private Map<Muscle, Set<Integer>> hurtingHalves(String view) {
        Map<Muscle, Set<Integer>> halves = new EnumMap<>(Muscle.class);
        sores.stream().filter(sore -> !sore.collarbone()).forEach(sore -> of(Set.of(sore.area())).forEach(muscle ->
                halves.computeIfAbsent(muscle, first -> new HashSet<>()).addAll(sides(sore, view))));
        // The outer band of the lower leg is in the drawing of both (tools/muscle-shapes.py): the calves have it already.
        halves.getOrDefault(Muscle.TIBIALIS, new HashSet<>()).removeAll(halves.getOrDefault(Muscle.CALVES, Set.of()));
        return halves;
    }

    /** The dots of the places that hurt and are seen from this side, the injuries on top. */
    public List<Spot> spots(String view) {
        List<Spot> spots = new ArrayList<>();
        for (Sore sore : sores) {
            Place place = sore.collarbone() ? COLLARBONE : PLACES.get(sore.area());
            if (!(back(view) ? place.back() : place.front())) {
                continue;
            }
            int middle = width(view) / 2;
            int away = female ? place.femaleX() : place.x();
            int y = female ? place.femaleY() : place.y();
            if (!place.paired() && sore.side() == BodyArea.Side.NONE) {
                spots.add(new Spot(middle, y, sore.injury()));
                continue;
            }
            for (int side : sides(sore, view)) {
                spots.add(new Spot(middle + side * away, y, sore.injury()));
            }
        }
        spots.sort(java.util.Comparator.comparing(Spot::injury));
        return spots;
    }

    /** The first {@code n} groups, for the list. */
    public List<Load> top(int n) {
        return loads.subList(0, Math.min(n, loads.size()));
    }

    /** The zone of the most loaded group, for the headline; null when everything has recovered. */
    public CatalogExercise.Zone zone() {
        return loads.isEmpty() ? null : loads.get(0).muscle().zone();
    }

    /** The groups that work in these areas of the body. */
    public static Set<Muscle> of(Collection<BodyArea> areas) {
        Set<Muscle> muscles = EnumSet.noneOf(Muscle.class);
        for (Muscle muscle : Muscle.values()) {
            if (muscle.areas().stream().anyMatch(areas::contains)) {
                muscles.add(muscle);
            }
        }
        return muscles;
    }

    /**
     * Which halves of the drawing a place is on, -1 the left one and 1 the right one: from the front the athlete's right is
     * on the left, from behind it is on the right. Both when no side was said.
     */
    private static List<Integer> sides(Sore sore, String view) {
        int right = back(view) ? 1 : -1;
        return switch (sore.side()) {
            case RIGHT -> List.of(right);
            case LEFT -> List.of(-right);
            case BOTH, NONE -> BOTH;
        };
    }

    /** The pieces of a group on these halves: its path has a closed piece for each part of the muscle, both sides of the body. */
    private static String half(String path, Collection<Integer> sides, double middle) {
        StringBuilder kept = new StringBuilder();
        for (String piece : path.split("(?=M)")) {
            if (!piece.isBlank()) {
                double x = Double.parseDouble(piece.substring(1).strip().split("[ ,]", 2)[0]);
                if (sides.contains(x < middle ? -1 : 1)) {
                    kept.append(piece);
                }
            }
        }
        return kept.toString();
    }

    private static boolean back(String view) {
        return "back".equals(view);
    }

    private MuscleFigure.Drawn drawn(String view) {
        return MuscleFigure.drawn(female, back(view), false);
    }
}
