package app.myono.dto;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.myono.dto.CatalogExercise.Muscle;
import app.myono.model.BodyArea;
import app.myono.model.BodyPlace;

/**
 * «I tuoi muscoli» on the Vetro home (22/12, Luca: «gli ultimi allenati sono colorati in base a quanto e dove ha caricato
 * l'allenamento e gradualmente col recupero il colore torna verso il grigio»): the silhouette with what each group still
 * carries, the DOMS, the pains and the injuries of today. Counted by {@code MuscleRecovery}; here only where to draw it.
 *
 * @param female the female silhouette, the male one otherwise
 * @param loads  the groups that have not recovered yet, the most loaded first
 * @param sores  the places that hurt today
 * @param fever  whether the forehead wears the red halo of a fever (02/01, Davide)
 */
public record RecoveryFigure(boolean female, List<Load> loads, List<Sore> sores, boolean fever) {

    public RecoveryFigure {
        loads = List.copyOf(loads);
        sores = List.copyOf(sores);
    }

    /** Without a fever. */
    public RecoveryFigure(boolean female, List<Load> loads, List<Sore> sores) {
        this(female, loads, sores, false);
    }

    /** The same silhouette, with the fever of the condition or without. */
    public RecoveryFigure withFever(boolean feverNow) {
        return new RecoveryFigure(female, loads, sores, feverNow);
    }

    /**
     * The middle of the forehead on the flat drawings, and the same height from behind (02/01, Davide: «alone rosso sulla fronte non
     * sulla faccia»). The halo is {@link #HALO_HIGH} on either side of it, and is out above the eyes.
     */
    public int foreheadY() {
        return female ? 58 : 36;
    }

    /** Half the height of the halo of a fever, on the flat drawings. */
    public static final int HALO_HIGH = 28;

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
    }

    /**
     * A place that hurts: a pain with its number, or an injury.
     *
     * @param place     where the dot is; a bone or a joint has no muscle of its own, and nothing is hatched (Luca, 23/12)
     * @param intensity from 1 to 10; 0 for an injury, which has none
     */
    public record Sore(BodyPlace place, BodyArea.Side side, int intensity, boolean injury) {
    }

    /**
     * One group on a drawing.
     *
     * @param step where it is on the scale, as {@link #step(Load)} counts it
     * @param dots where its DOMS are drawn: the whole group, less the side that hurts, which is hatched; empty without DOMS
     */
    public record Shape(String path, int step, String dots) {
    }

    /** A dot on a drawing, where it hurts. */
    public record Spot(int x, int y, boolean injury) {
    }

    /**
     * Where a place is on the drawings.
     *
     * @param paired whether the body has two of it; the others sit on the middle when no side was said
     * @param front  whether it is seen from the front, and {@code back} from behind
     * @param x      how far from the middle of the body, and {@code y} from the top, on the male figure; then on the female one
     */
    private record Place(boolean paired, boolean front, boolean back, int x, int y, int femaleX, int femaleY) {
    }

    /**
     * Every place but {@link BodyPlace#NOWHERE}, looked at on the four drawings ({@code RecoveryFigureTest} asks for all of
     * them). The collarbone is its outer end, where Luca put it on his own silhouette (23/12).
     */
    private static final Map<BodyPlace, Place> PLACES = new EnumMap<>(Map.ofEntries(
            Map.entry(BodyPlace.HEAD, new Place(false, true, true, 0, 32, 0, 56)),
            Map.entry(BodyPlace.FACE, new Place(false, true, false, 0, 64, 0, 84)),
            Map.entry(BodyPlace.NECK, new Place(false, true, true, 12, 118, 10, 142)),
            Map.entry(BodyPlace.SHOULDER, new Place(true, true, true, 86, 158, 62, 178)),
            Map.entry(BodyPlace.COLLARBONE, new Place(true, true, true, 47, 140, 34, 162)),
            Map.entry(BodyPlace.SHOULDER_BLADE, new Place(true, false, true, 46, 168, 34, 188)),
            Map.entry(BodyPlace.CHEST, new Place(false, true, false, 40, 172, 30, 192)),
            Map.entry(BodyPlace.STERNUM, new Place(false, true, false, 0, 168, 0, 190)),
            Map.entry(BodyPlace.RIBS, new Place(true, true, true, 42, 216, 30, 228)),
            Map.entry(BodyPlace.UPPER_BACK, new Place(false, false, true, 40, 186, 30, 204)),
            Map.entry(BodyPlace.LOWER_BACK, new Place(false, false, true, 16, 278, 14, 290)),
            Map.entry(BodyPlace.TAILBONE, new Place(false, false, true, 0, 312, 0, 316)),
            Map.entry(BodyPlace.CORE, new Place(false, true, false, 14, 258, 12, 262)),
            Map.entry(BodyPlace.UPPER_ARM, new Place(true, true, true, 90, 212, 66, 222)),
            Map.entry(BodyPlace.BICEPS, new Place(true, true, false, 90, 218, 66, 226)),
            Map.entry(BodyPlace.TRICEPS, new Place(true, false, true, 90, 206, 66, 218)),
            Map.entry(BodyPlace.ELBOW, new Place(true, true, true, 96, 262, 74, 268)),
            Map.entry(BodyPlace.FOREARM, new Place(true, true, true, 103, 304, 84, 308)),
            Map.entry(BodyPlace.WRIST, new Place(true, true, true, 110, 346, 94, 348)),
            Map.entry(BodyPlace.HAND, new Place(true, true, true, 112, 374, 97, 378)),
            Map.entry(BodyPlace.HIP, new Place(true, true, true, 50, 312, 40, 322)),
            Map.entry(BodyPlace.GROIN, new Place(true, true, false, 20, 352, 16, 358)),
            Map.entry(BodyPlace.GLUTES, new Place(true, false, true, 32, 344, 32, 352)),
            Map.entry(BodyPlace.THIGH, new Place(true, true, true, 46, 425, 39, 425)),
            Map.entry(BodyPlace.QUADS, new Place(true, true, false, 48, 410, 42, 410)),
            Map.entry(BodyPlace.HAMSTRINGS, new Place(true, false, true, 42, 440, 36, 440)),
            Map.entry(BodyPlace.KNEE, new Place(true, true, true, 54, 478, 44, 484)),
            Map.entry(BodyPlace.SHIN, new Place(true, true, false, 47, 560, 40, 566)),
            Map.entry(BodyPlace.CALF, new Place(true, true, true, 54, 534, 42, 538)),
            Map.entry(BodyPlace.ACHILLES, new Place(true, false, true, 59, 612, 45, 620)),
            Map.entry(BodyPlace.ANKLE_FOOT, new Place(true, true, true, 62, 640, 47, 648)),
            Map.entry(BodyPlace.FOOT, new Place(true, true, true, 66, 672, 50, 676))));

    /** The muscles hatched for a place finer than the areas; the others of those are bones and joints, and keep the dot alone. */
    private static final Map<BodyPlace, Set<Muscle>> FINER = Map.of(BodyPlace.FOREARM, Set.of(Muscle.FOREARMS),
            BodyPlace.GROIN, Set.of(Muscle.ADDUCTORS), BodyPlace.SHIN, Set.of(Muscle.TIBIALIS));

    private static final List<Integer> BOTH = List.of(-1, 1);

    /** The colours of the drawing, one every fifth of the load, from 1 to this one (the classes {@code is-load-N}). */
    public static final int STEPS = 5;

    /** The scale is never stretched to less than half a load: see {@link #step(Load)}. */
    private static final double LEAST_TOP = .5;

    /**
     * The drawing of one side, {@code front} or {@code back}: the flat one of the card, or the striated one that the command
     * of the card puts in its place (24/12, Luca: «sostituiscilo con la silouette dettagliata [...] quella più anatomica»).
     */
    public String image(String view, boolean striped) {
        return picture(view, striped ? "striato" : "piatta");
    }

    /** The fibres of the striated drawing: the mask of the colour under them, and laid over it. */
    public String fibres(String view) {
        return picture(view, "fibre");
    }

    private String picture(String view, String kind) {
        return "/img/corpo/" + (female ? "femmina-" : "maschio-") + (back(view) ? "retro-" : "fronte-") + kind + ".png";
    }

    public int width(String view, boolean striped) {
        return drawn(view, striped).width();
    }

    public int height(String view, boolean striped) {
        return drawn(view, striped).height();
    }

    /**
     * Which of the five colours a group has. Against the most loaded group, so the whole scale is used whatever the workout
     * was; but never against less than half a load, so the groups cool down to the first colour before they go back to grey.
     */
    public int step(Load load) {
        double top = Math.max(LEAST_TOP, loads.stream().mapToDouble(Load::share).max().orElse(0));
        return step(load.share() / top);
    }

    /** The colour of a share from 0 to 1; the hair taken off keeps a share on an edge, such as .28 / .7, in its own fifth. */
    static int step(double share) {
        return Math.max(1, (int) Math.ceil(STEPS * Math.min(1, share) - 1e-9));
    }

    /** The groups that still carry something, on one side. */
    public List<Shape> shapes(String view, boolean striped) {
        Map<Muscle, Set<Integer>> halves = hurtingHalves(view);
        List<Shape> shapes = new ArrayList<>();
        for (Load load : loads) {
            String path = drawn(view, striped).paths().get(load.muscle());
            if (path != null) {
                Set<Integer> quiet = load.doms() ? new HashSet<>(BOTH) : new HashSet<>();
                quiet.removeAll(halves.getOrDefault(load.muscle(), Set.of()));
                shapes.add(new Shape(path, step(load), half(path, quiet, width(view, striped) / 2.0)));
            }
        }
        return shapes;
    }

    /**
     * The muscles where it hurts, on their side of the body: the hatched zones, of a pain as of an injury (Luca, 23/12, with a
     * pain in the calves: «dovrebbero essere colorati con le righe»). Each muscle once, whatever hurts there; a knee, a
     * collarbone and the ribs have none of their own, and keep the dot alone.
     */
    public List<String> hurting(String view, boolean striped) {
        Map<Muscle, String> paths = drawn(view, striped).paths();
        return hurtingHalves(view).entrySet().stream().filter(hurt -> paths.containsKey(hurt.getKey()))
                .map(hurt -> half(paths.get(hurt.getKey()), hurt.getValue(), width(view, striped) / 2.0))
                .filter(path -> !path.isEmpty()).toList();
    }

    private Map<Muscle, Set<Integer>> hurtingHalves(String view) {
        Map<Muscle, Set<Integer>> halves = new EnumMap<>(Muscle.class);
        sores.forEach(sore -> muscles(sore.place()).forEach(muscle ->
                halves.computeIfAbsent(muscle, first -> new HashSet<>()).addAll(sides(sore, view))));
        // The outer band of the lower leg is in the drawing of both (tools/muscle-shapes.py): the calves have it already.
        halves.getOrDefault(Muscle.TIBIALIS, new HashSet<>()).removeAll(halves.getOrDefault(Muscle.CALVES, Set.of()));
        return halves;
    }

    /** The dots of the places that hurt and are seen from this side, the injuries on top: where they are on the flat drawing. */
    public List<Spot> spots(String view) {
        return spots(view, false);
    }

    /** @param hidden whether the places seen only from the other side are there too, at their height on this one */
    private List<Spot> spots(String view, boolean hidden) {
        List<Spot> spots = new ArrayList<>();
        for (Sore sore : sores) {
            Place place = PLACES.get(sore.place());
            if (place == null || !hidden && !(back(view) ? place.back() : place.front())) {
                continue;
            }
            int middle = width(view, false) / 2;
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

    /**
     * The side the condition sheet shows, which has one drawing: the front, or the back when what hurts is only seen from
     * behind.
     */
    public String tellingView() {
        return spots("front").isEmpty() && !spots("back").isEmpty() ? "back" : "front";
    }

    /** Where a line of the condition sheet ends, in thousandths of the anatomical drawing. */
    public record Aim(int x, int y) {
    }

    /**
     * The places of the body an instrument of that sheet speaks of: the head for the sleep, the chest for the check-up, the
     * belly for the energy, the calf for the steps, and for the pains every one of them (30/12, Davide: «tutti i dolori
     * devono essere collegati con una linea alla voce dolori»), one seen only from the other side too; the thigh with none.
     */
    public List<Aim> aims(String part) {
        return switch (part) {
            case "SLEEP" -> List.of(aim(BodyPlace.HEAD, -1));
            case "CHECK_UP" -> List.of(aim(BodyPlace.CHEST, 1));
            case "ENERGY" -> List.of(aim(BodyPlace.CORE, -1));
            case "STEPS" -> List.of(aim(BodyPlace.CALF, -1));
            default -> {
                List<Aim> hurting = spots(tellingView(), true).stream().map(spot -> aim(spot.x(), spot.y())).distinct().toList();
                yield hurting.isEmpty() ? List.of(aim(BodyPlace.THIGH, 1)) : hurting;
            }
        };
    }

    /** {@link #aims} as the page carries them: «480,52 310,790». */
    public String aimsOf(String part) {
        return aims(part).stream().map(aim -> aim.x() + "," + aim.y()).collect(java.util.stream.Collectors.joining(" "));
    }

    private Aim aim(BodyPlace name, int side) {
        Place place = PLACES.get(name);
        return aim(width(tellingView(), false) / 2 + side * (female ? place.femaleX() : place.x()),
                female ? place.femaleY() : place.y());
    }

    /** From the flat drawing, where the places were measured, to the anatomical one: the same body around its own middle. */
    private Aim aim(int x, int y) {
        String view = tellingView();
        double taller = height(view, true) / (double) height(view, false);
        double fromMiddle = taller * (x - width(view, false) / 2.0);
        return new Aim((int) Math.round(500 + 1000 * fromMiddle / width(view, true)),
                (int) Math.round(1000.0 * y / height(view, false)));
    }

    /**
     * What carries the dots onto the anatomical drawing, as an SVG transform: it is the same body, taller, around its own
     * middle. Null on the flat one, where the places were measured.
     */
    public String carried(String view, boolean striped) {
        if (!striped) {
            return null;
        }
        double taller = height(view, true) / (double) height(view, false);
        double moved = width(view, true) / 2.0 - taller * (width(view, false) / 2.0);
        return String.format(java.util.Locale.ROOT, "translate(%.1f 0) scale(%.4f)", moved, taller);
    }

    /** The first {@code n} groups, for the list. */
    public List<Load> top(int n) {
        return loads.subList(0, Math.min(n, loads.size()));
    }

    /** The zone of the most loaded group, for the headline; null when everything has recovered. */
    public CatalogExercise.Zone zone() {
        return loads.isEmpty() ? null : loads.get(0).muscle().zone();
    }

    /** The groups hatched where a place hurts: those of its area, or those of a place finer than the areas. */
    private static Set<Muscle> muscles(BodyPlace place) {
        BodyArea area = place.area();
        return area != null ? of(Set.of(area)) : FINER.getOrDefault(place, Set.of());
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

    private MuscleFigure.Drawn drawn(String view, boolean striped) {
        return MuscleFigure.drawn(female, back(view), striped);
    }
}
