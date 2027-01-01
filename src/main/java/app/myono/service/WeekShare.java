package app.myono.service;

import app.myono.dto.DisciplineMix;
import app.myono.model.Experience;
import app.myono.model.SportType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * How the sessions of a week are shared among the athlete's sports. Since 01/01 the athlete says how many and which sport is
 * the main one, and the rule is {@link #even}; towards a race that is run the race leads ({@link #towardsARun}): the run weighs
 * twice, and never more sessions of it than its level carries.
 */
public final class WeekShare {

    /** The sessions of a week, at most: a day of rest stays, and two for who is starting. */
    static final int MOST = 6;
    static final int MOST_STARTING = 5;

    private WeekShare() {
    }

    /**
     * The sessions of each sport towards a race that is run: every sport has its day, then the days left go one at a time to the
     * sport that has least, and the run weighs twice. Running and trail are the same legs: together they have the sessions of one.
     *
     * @param sports the athlete's sports, each once; the ones {@code days} are too few for are left out
     * @param days   the sessions of the week
     * @param years  how long they have practised a sport, or null for a sport they have not said
     * @param asked  the sessions the athlete asked for by name («corri tre volte»): theirs come first, within the days
     * @param placed the days they gave a sport («domenica corsa»): at least those sessions, and more if there is room
     */
    public static List<DisciplineMix.Part> towardsARun(List<SportType> sports, int days,
            Function<SportType, Experience> years, Map<SportType, Integer> asked, Map<SportType, Integer> placed) {
        List<SportType> order = inOrder(sports, false);
        Map<SportType, Integer> named = new EnumMap<>(SportType.class);
        named.putAll(placed);
        named.putAll(asked);
        int left = Math.max(most(order, days, years), Math.min(days, order.stream().mapToInt(one -> named.getOrDefault(one, 0)).sum()));
        Map<SportType, Integer> times = new EnumMap<>(SportType.class);
        // The ones named come first: «una camminata il venerdì», in two days, had left the walk out.
        for (SportType sport : order.stream().sorted(Comparator.comparing(one -> !named.containsKey(one))).toList()) {
            if (left > 0) {
                int first = Math.max(1, Math.min(left, Math.min(named.getOrDefault(sport, 1), DisciplineMix.MOST_PER_DISCIPLINE)));
                times.put(sport, first);
                left -= first;
            }
        }
        boolean alone = times.size() == 1 || times.keySet().stream().allMatch(SportType::isRun);
        while (left > 0) {
            SportType least = times.keySet().stream().filter(sport -> !asked.containsKey(sport)
                            && onItsLegs(sport, times) < carries(sport, years.apply(sport), alone))
                    .min(Comparator.comparingDouble((SportType sport) -> times.get(sport) / (sport.isRun() ? 2d : 1))
                            .thenComparingInt(order::indexOf))
                    .orElse(null);
            if (least == null) {
                break;
            }
            times.merge(least, 1, Integer::sum);
            left--;
        }
        return order.stream().filter(times::containsKey).map(sport -> new DisciplineMix.Part(sport, times.get(sport))).toList();
    }

    /**
     * The sessions of a week the athlete counted (01/01, Davide: «Pari divisione equità, dispari a favore del principale»): the
     * same number for each sport, and what is left over to the main one: two sports in five are 3 and 2, three are 3, 1 and 1.
     * What the words ask of a sport comes first, and then the others share the rest in the same way. The level sets no limit
     * here: the number is the athlete's.
     *
     * @param main     «Qual è lo sport principale?»: first also when the sessions are fewer than the sports
     * @param sessions «Sedute a settimana»
     * @param asked    the sessions asked for by name
     * @param placed   the days given to a sport: at least those sessions
     */
    public static List<DisciplineMix.Part> even(List<SportType> sports, SportType main, int sessions,
            Map<SportType, Integer> asked, Map<SportType, Integer> placed) {
        List<SportType> order = new ArrayList<>(inOrder(sports, main == SportType.STRENGTH));
        order.sort(Comparator.comparing(sport -> sport != main));
        Map<SportType, Integer> times = new EnumMap<>(SportType.class);
        int left = Math.min(sessions, MOST);
        for (SportType sport : order.stream().filter(asked::containsKey).toList()) {
            int its = Math.min(left, Math.min(asked.get(sport), order.size() == 1 ? MOST : DisciplineMix.MOST_PER_DISCIPLINE));
            if (its > 0) {
                times.put(sport, its);
                left -= its;
            }
        }
        // A day given to a sport raises its part; the others share what is left.
        List<SportType> rest = new ArrayList<>(order.stream().filter(sport -> !asked.containsKey(sport)).toList());
        for (boolean moved = true; moved && !rest.isEmpty();) {
            moved = false;
            for (SportType sport : List.copyOf(rest)) {
                int given = Math.min(left, placed.getOrDefault(sport, 0));
                if (given > partOf(rest, sport, left)) {
                    times.put(sport, given);
                    left -= given;
                    rest.remove(sport);
                    moved = true;
                    break;
                }
            }
        }
        for (SportType sport : rest) {
            int its = partOf(rest, sport, left);
            if (its > 0) {
                times.put(sport, its);
            }
        }
        return order.stream().filter(times::containsKey).map(sport -> new DisciplineMix.Part(sport, times.get(sport))).toList();
    }

    /** The part of one of these sports, the main one first among them. */
    private static int partOf(List<SportType> sports, SportType sport, int sessions) {
        int each = sessions / sports.size();
        int over = sessions % sports.size();
        int at = sports.indexOf(sport);
        return each == 0 ? at < over ? 1 : 0 : Math.min(DisciplineMix.MOST_IN_A_WEEK, each + (at == 0 ? over : 0));
    }

    /** The sessions of a sport so far; of every run, for the road and the trail. */
    private static int onItsLegs(SportType sport, Map<SportType, Integer> times) {
        return !sport.isRun() ? times.get(sport)
                : times.entrySet().stream().filter(one -> one.getKey().isRun()).mapToInt(Map.Entry::getValue).sum();
    }

    /** The sessions a week of these sports carries on that many days. */
    static int most(List<SportType> sports, int days, Function<SportType, Experience> years) {
        boolean starting = !sports.isEmpty()
                && sports.stream().map(years).allMatch(said -> said != null && said.isNew());
        return Math.min(days, starting ? MOST_STARTING : MOST);
    }

    /** Running, the gym, then the others as the athlete chose them. */
    private static List<SportType> inOrder(List<SportType> sports, boolean gymFirst) {
        List<SportType> order = new ArrayList<>(sports);
        order.sort(Comparator.comparingInt(sport -> sport.isRun() ? 1 : sport == SportType.STRENGTH ? gymFirst ? 0 : 2 : 3));
        return order;
    }

    /**
     * The sessions a week the page starts from, and the ones of a race: three for who is starting, four from a year of practice,
     * five with more; never fewer than the sports, up to five.
     */
    public static int suggested(List<SportType> sports, Function<SportType, Experience> years) {
        Experience best = sports.stream().map(years).filter(java.util.Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
        int times = best == null ? 4 : best.isNew() ? 3 : best == Experience.ONE_TO_TWO ? 4 : 5;
        return Math.max(times, Math.min(MOST_STARTING, sports.size()));
    }

    /**
     * How many times a week a level carries the same sport (MODULO-CORSA §1, MODULO-PALESTRA §3): a walk every day the plan
     * trains, whatever the level.
     */
    private static int carries(SportType sport, Experience years, boolean alone) {
        int most = sport == SportType.WALKING ? MOST : years == null ? 4 : switch (years) {
            case JUST_STARTED, UNDER_A_YEAR -> 3;
            case ONE_TO_TWO -> 4;
            case TWO_TO_FOUR -> 5;
            case OVER_FIVE -> 6;
        };
        return alone ? most : Math.min(most, DisciplineMix.MOST_PER_DISCIPLINE);
    }
}
