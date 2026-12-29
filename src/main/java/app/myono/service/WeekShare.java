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
 * How the athlete's days are shared among their sports (28/12, «Che giorni puoi? Al resto pensa Myono»). The plan used to ask,
 * for each sport, how many times a week: testers did not know what to answer.
 *
 * <p>Every sport has its day first, then the days left go one at a time to the sport that has least. Running wins a tie, and
 * the gym with «Diventare più forte». Never every day: the guide keeps a day of rest, two for who is starting ({@code
 * CORE.md}, «Giorni di riposo»); and never more sessions of a sport than its level carries. Running and trail are the same
 * legs: together they have the sessions of one.
 */
public final class WeekShare {

    /** Towards what the days lean when they are not enough for a balance. */
    public enum Lean { EVEN, RUN, GYM }

    /** The sessions of a week, at most: a day of rest stays, and two for who is starting. */
    static final int MOST = 6;
    static final int MOST_STARTING = 5;

    private WeekShare() {
    }

    /**
     * The sessions of each sport in a week.
     *
     * @param sports the athlete's sports, each once; the ones {@code days} are too few for are left out
     * @param days   the days the athlete can train
     * @param years  how long they have practised a sport, or null for a sport they have not said
     * @param asked  the sessions the athlete asked for by name («corri tre volte»): theirs come first, within the days
     * @param placed the days they gave a sport («domenica corsa»): at least those sessions, and more if there is room
     */
    public static List<DisciplineMix.Part> of(List<SportType> sports, int days, Lean lean,
            Function<SportType, Experience> years, Map<SportType, Integer> asked, Map<SportType, Integer> placed) {
        List<SportType> order = inOrder(sports, days, lean);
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
                    .min(Comparator.comparingDouble((SportType sport) -> times.get(sport) / weight(sport, lean))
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

    /** Running, the gym, then the others as the athlete chose them; the gym first for who wants strength, or has one day and no race. */
    private static List<SportType> inOrder(List<SportType> sports, int days, Lean lean) {
        List<SportType> order = new ArrayList<>(sports);
        boolean gymFirst = lean == Lean.GYM || days <= 1 && lean != Lean.RUN;
        order.sort(Comparator.comparingInt(sport -> sport.isRun() ? 1 : sport == SportType.STRENGTH ? gymFirst ? 0 : 2 : 3));
        return order;
    }

    private static double weight(SportType sport, Lean lean) {
        return lean == Lean.RUN && sport.isRun() || lean == Lean.GYM && sport == SportType.STRENGTH ? 2 : 1;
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
