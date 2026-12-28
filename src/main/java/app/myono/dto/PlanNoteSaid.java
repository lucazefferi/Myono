package app.myono.dto;

import app.myono.model.SportType;
import java.io.Serializable;
import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

/**
 * One thing the plan took from the athlete's words (05/11), as the proposal says it: the key ({@code trainingPlan.note.rule.*}),
 * the weekday in their language, the sport's key and, since 28/12, a number («Corsa: 3 volte a settimana»).
 *
 * @param kinds the keys of the hard runs of the turn they asked for ({@code run.write.kind.*}); empty for every other rule
 */
public record PlanNoteSaid(String key, String day, String sportKey, List<String> kinds, Integer number) implements Serializable {

    private static final long serialVersionUID = 1L;

    public PlanNoteSaid {
        kinds = kinds == null ? List.of() : List.copyOf(kinds);
    }

    public PlanNoteSaid(String key, String day, String sportKey) {
        this(key, day, sportKey, List.of(), null);
    }

    /** What changed of the plan first, then the rules in the order of the week, and the turn of the hard runs last. */
    public static List<PlanNoteSaid> of(PlanWishes wishes, PlanChange change, Locale locale) {
        List<PlanNoteSaid> said = new ArrayList<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            if (change.on().contains(day)) {
                said.add(new PlanNoteSaid(rule("on"), dayName(day, locale), null));
            }
        }
        if (change.total() != null) {
            said.add(new PlanNoteSaid(rule("total"), null, null, null, change.total()));
        }
        for (SportType sport : SportType.values()) {
            if (change.times().containsKey(sport)) {
                said.add(new PlanNoteSaid(rule("times"), null, sportKey(sport), null, change.times().get(sport)));
            }
        }
        if (change.km() != null) {
            said.add(new PlanNoteSaid(rule("km"), null, null, null, change.km()));
        }
        if (change.minutes() != null) {
            said.add(new PlanNoteSaid(rule("minutes"), null, null, null, change.minutes()));
        }
        if (change.weeks() != null) {
            said.add(new PlanNoteSaid(rule("weeks"), null, null, null, change.weeks()));
        }
        if (change.place() != null) {
            said.add(new PlanNoteSaid(rule("place"), null, "gym.place." + change.place().id()));
        }
        if (change.gym()) {
            said.add(new PlanNoteSaid(rule("gym"), null, null));
        }
        if (wishes.nextWeek()) {
            said.add(new PlanNoteSaid(rule("nextWeek"), null, null));
        }
        for (DayOfWeek day : DayOfWeek.values()) {
            if (wishes.off().contains(day)) {
                said.add(new PlanNoteSaid(rule("off"), dayName(day, locale), null));
            }
            if (wishes.sports().containsKey(day)) {
                said.add(new PlanNoteSaid(rule("sport"), dayName(day, locale), sportKey(wishes.sports().get(day))));
            }
            if (wishes.easy().contains(day)) {
                said.add(new PlanNoteSaid(rule("easy"), dayName(day, locale), null));
            }
            for (SportType sport : EnumSet.copyOf(wishes.never().getOrDefault(day, EnumSet.noneOf(SportType.class)))) {
                said.add(new PlanNoteSaid(rule("never"), dayName(day, locale), sportKey(sport)));
            }
        }
        if (wishes.apart()) {
            said.add(new PlanNoteSaid(rule("apart"), null, null));
        }
        if (!wishes.runs().isEmpty()) {
            said.add(new PlanNoteSaid(rule("runs"), null, null,
                    wishes.runs().stream().map(run -> "run.write.kind." + run.name()).toList(), null));
        }
        return List.copyOf(said);
    }

    private static String rule(String name) {
        return "trainingPlan.note.rule." + name;
    }

    private static String sportKey(SportType sport) {
        return "sport." + sport.name().toLowerCase(Locale.ROOT);
    }

    private static String dayName(DayOfWeek day, Locale locale) {
        Locale spoken = locale == null ? Locale.ITALIAN : locale;
        String name = day.getDisplayName(TextStyle.FULL, spoken);
        return name.substring(0, 1).toUpperCase(spoken) + name.substring(1);
    }
}
