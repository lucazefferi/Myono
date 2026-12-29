package app.myono.dto;

import app.myono.model.PlanRace;
import app.myono.model.PlanReason;
import app.myono.model.SportType;
import java.io.Serializable;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import java.util.Set;
import java.util.UUID;

/**
 * The answers of «Nuovo piano» (28/12), kept in the session as each one is given: «Indietro» finds them, and so does who comes
 * back from the proposal to change a day. Nothing here is saved until the plan is.
 *
 * @param userId    whose answers they are: a session never hands them to another athlete
 * @param reason    «Perché ti alleni?», or null before the first answer
 * @param race      «Quale gara?», or null for a race already marked and for a plan without one
 * @param raceName  the name written for a race that is none of ours
 * @param months    «Fra quanto?», when the day is not known
 * @param raceOn    the day of the race, when it is known
 * @param eventId   the date of the calendar the plan is for: a race already marked, or the return it was opened from
 * @param days      «Che giorni puoi?», in the order of the week
 * @param sports    «Cosa vuoi allenare?», the sports of this plan; empty for the ones of the profile, as they were found there
 * @param sportName the name of a sport the app does not have, beside {@link SportType#OTHER} in {@code sports}
 * @param cards     the athlete's own gym cards, or empty when Myono writes them
 * @param gymWords  what the athlete asked of the gym sessions under the proposal, in their words, or null
 * @param wishes    the rules of the week they asked there
 * @param change    what their words change of the answers above
 */
public record PlanAnswers(UUID userId, PlanReason reason, PlanRace race, String raceName, Integer months, LocalDate raceOn,
        UUID eventId, List<DayOfWeek> days, List<SportType> sports, String sportName, List<UUID> cards, String gymWords,
        PlanWishes wishes, PlanChange change) implements Serializable {

    private static final long serialVersionUID = 1L;

    /** The choices of «Fra quanto?», in months. */
    public static final List<Integer> MONTHS = List.of(2, 3, 6);

    public PlanAnswers {
        days = days == null ? List.of() : List.copyOf(new TreeSet<>(days));
        sports = sports == null ? List.of() : List.copyOf(new LinkedHashSet<>(sports));
        cards = cards == null ? List.of() : List.copyOf(new LinkedHashSet<>(cards));
        wishes = wishes == null ? PlanWishes.NONE : wishes;
        change = change == null ? PlanChange.NONE : change;
    }

    /** Nothing answered yet. */
    public static PlanAnswers none(UUID userId) {
        return new PlanAnswers(userId, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    /**
     * The first answer: a plan that is not for a race has no race left from before. Another reason is another plan: what was
     * asked under the proposal of the one before does not follow, except the days, which are the athlete's.
     */
    public PlanAnswers because(PlanReason why) {
        boolean race = why == PlanReason.RACE;
        boolean same = why == reason;
        return new PlanAnswers(userId, why, race ? this.race : null, race ? raceName : null, race ? months : null,
                race ? raceOn : null, null, same ? days : List.copyOf(trainable()), sports, sportName, cards,
                same ? gymWords : null, same ? wishes : null, same ? change : null);
    }

    /** A race that is not in the calendar yet: its day, or in how many months. */
    public PlanAnswers towards(PlanRace chosen, String name, Integer inMonths, LocalDate on) {
        return new PlanAnswers(userId, PlanReason.RACE, chosen, chosen == PlanRace.OTHER ? name : null,
                on == null ? inMonths : null, on, null, days, sports, sportName, cards, gymWords, wishes, change);
    }

    /** A date of the calendar: the race the plan ends on, or the return it starts from. The words follow as in {@link #because}. */
    public PlanAnswers forTheDate(PlanReason why, UUID event) {
        PlanAnswers one = because(why);
        return new PlanAnswers(userId, why, null, null, null, null, event, one.days, sports, sportName, cards, one.gymWords,
                one.wishes, one.change);
    }

    /** The sports of this plan. Others than before are another week: the days stay, how many sessions were asked for does not. */
    public PlanAnswers training(List<SportType> trained, String written) {
        return Set.copyOf(trained).equals(Set.copyOf(sports)) && Objects.equals(written, sportName) ? this
                : on(List.copyOf(trainable()), trained, written, cards);
    }

    /**
     * The days, with what can be changed on their page: the days ticked there are all the days there are, and a rule
     * about another day goes with it. How many sessions were asked for stays only when the page is sent as it was found.
     */
    public PlanAnswers on(List<DayOfWeek> chosen, List<SportType> trained, String written, List<UUID> mine) {
        boolean asFound = Set.copyOf(chosen).equals(trainable()) && Set.copyOf(trained).equals(Set.copyOf(sports))
                && Objects.equals(written, sportName);
        return new PlanAnswers(userId, reason, race, raceName, months, raceOn, eventId, chosen, trained, written, mine,
                gymWords, wishes.within(chosen), asFound ? change.withoutOn() : change.withoutDays());
    }

    /** What the athlete asked under the proposal, after what they had asked before: the last word wins. */
    public PlanAnswers then(String words, PlanWishes rules, PlanChange asked) {
        String gym = !asked.gym() ? gymWords : gymWords == null ? words : gymWords + "\n" + words;
        int most = 2 * TextLimits.GYM_PREFERENCES;
        String kept = gym == null || gym.length() <= most ? gym : gym.substring(gym.length() - most);
        PlanAnswers both = with(kept, wishes.then(rules, asked.on()), change.then(asked, rules.off()));
        return both.with(kept, both.wishes, both.change.favouring(asked, both.trainable().size()));
    }

    private PlanAnswers with(String words, PlanWishes rules, PlanChange asked) {
        return new PlanAnswers(userId, reason, race, raceName, months, raceOn, eventId, days, sports, sportName, cards, words,
                rules, asked);
    }

    /** The days this plan can use: the ones ticked, with the ones added under the proposal and without the ones taken back. */
    public Set<DayOfWeek> trainable() {
        Set<DayOfWeek> all = EnumSet.noneOf(DayOfWeek.class);
        all.addAll(days);
        all.addAll(change.on());
        all.removeAll(wishes.off());
        return all;
    }

    /** Whether the race page has its answer. */
    public boolean raceKnown() {
        return eventId != null || race != null && (months != null || raceOn != null)
                && (race != PlanRace.OTHER || raceName != null && !raceName.isBlank());
    }
}
