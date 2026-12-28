package app.myono.service;

import java.util.List;

import app.myono.dto.YearRecap;
import app.myono.dto.YearRecap.Kind;
import app.myono.dto.YearRecap.Portrait;

/**
 * What kind of athlete the year says somebody is (28/12, Luca: «sei uno sportivo prudente, sei rimasto in zona 2 per il 77%»):
 * from the time in the five heart rate zones, or, without a heart rate, from the weeks and the sports. Every year has one kind,
 * and the number shown is always the one the kind was decided on.
 */
final class AthletePortraits {

    private static final int HALF = 50;

    /** The rows of weeks that make somebody unshakeable: three months, and half of the time told. */
    private static final int A_LONG_ROW = 12;

    private AthletePortraits() {
    }

    /**
     * @param zones the whole percents of the five zones, lightest first, which add up to 100
     */
    static Portrait ofZones(List<Integer> zones, long hours) {
        int easy = zones.get(0) + zones.get(1);
        int middle = zones.get(2);
        int hard = zones.get(3) + zones.get(4);
        YearRecap.Effort effort = new YearRecap.Effort(hours, hard, zones);
        if (zones.get(4) >= 25) {
            return told(Kind.FEARLESS, 5, 5, effort);
        }
        if (hard >= HALF) {
            return zones.get(3) >= HALF ? told(Kind.ALL_OUT, 4, 4, effort) : told(Kind.ALL_OUT, 4, 5, effort);
        }
        if (middle >= HALF) {
            return told(Kind.RHYTHM, 3, 3, effort);
        }
        if (easy >= 60 && hard >= 12 && hard > middle) {
            return told(Kind.STRATEGIC, 1, 2, effort);
        }
        if (zones.get(0) >= HALF) {
            return told(Kind.RELAXED, 1, 1, effort);
        }
        if (hard < 20 && (zones.get(1) >= HALF || easy >= 60)) {
            return zones.get(1) >= HALF ? told(Kind.CAREFUL, 2, 2, effort) : told(Kind.CAREFUL, 1, 2, effort);
        }
        if (hard < 10) {
            return told(Kind.PATIENT, 2, 3, effort);
        }
        if (easy < 25) {
            return told(Kind.GRITTY, 3, 5, effort);
        }
        int most = 1;
        for (int zone = 2; zone <= zones.size(); zone++) {
            most = zones.get(zone - 1) > zones.get(most - 1) ? zone : most;
        }
        return told(Kind.COMPLETE, most, most, effort);
    }

    private static Portrait told(Kind kind, int from, int to, YearRecap.Effort effort) {
        int share = effort.zones().subList(from - 1, to).stream().mapToInt(Integer::intValue).sum();
        return new Portrait(kind, share, from, to, null, null, effort);
    }

    /** Null only when no sport has a name and the weeks have no row: there is nothing true to say. */
    static Portrait ofSports(List<YearRecap.Discipline> disciplines, YearRecap.Totals totals, int daysElapsed) {
        if (totals.weeksInARow() >= A_LONG_ROW && totals.weeksInARow() * 14 >= daysElapsed) {
            return told(Kind.UNSHAKEABLE, totals.weeksInARow(), null, null);
        }
        List<YearRecap.Discipline> named = disciplines.stream().filter(sport -> sport.sport() != null).toList();
        if (named.isEmpty()) {
            return null;
        }
        YearRecap.Discipline first = named.getFirst();
        if (first.percent() < 75 && named.size() > 1 && first.percent() + named.get(1).percent() >= 75) {
            return told(Kind.HYBRID, first.percent() + named.get(1).percent(), first.sport(), named.get(1).sport());
        }
        if (first.percent() < 75 && named.size() > 2) {
            return told(Kind.CURIOUS, totals.sports(), null, null);
        }
        return first.percent() < HALF ? null : told(Kind.LOYAL, first.percent(), first.sport(), null);
    }

    private static Portrait told(Kind kind, int number, String sport, String other) {
        return new Portrait(kind, number, 0, 0, sport, other, null);
    }
}
