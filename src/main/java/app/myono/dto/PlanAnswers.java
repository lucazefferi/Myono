package app.myono.dto;

import app.myono.model.PlanReason;
import app.myono.model.SportType;
import java.io.Serializable;
import java.time.DayOfWeek;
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
 * @param reason    «Per cosa ti vuoi allenare?», or null before the first answer
 * @param race      the race, from «Che gara è?» and «Quando e dove?»; {@link RaceAnswer#NONE} for a plan without one
 * @param eventId   the date of the calendar the plan is for: a race already marked, or the return it was opened from
 * @param days      the days their words ask for, in the order of the week; empty is every day
 * @param sports    «Quali sport fai?», the sports of this plan; empty for the ones of the profile, as they were found there
 * @param sportName the name of a sport the app does not have, beside {@link SportType#OTHER} in {@code sports}
 * @param cards     the gym cards just made by the guided creation, that the plan starts from; empty for every other way in
 * @param split     who divides the week (Myono, their words, their cards), or null before the answer
 * @param said      how they want it divided, in their words, for the page that asks it
 * @param gymDays   what the gym has on the days they decided, from their cards or from their words
 * @param gymWords  what the athlete asked of the gym sessions under the proposal, in their words, or null
 * @param wishes    the rules of the week they asked there
 * @param change    what their words change of the answers above
 * @param shape     the main sport, the sessions and the gym cards, from their screens (01/01)
 */
public record PlanAnswers(UUID userId, PlanReason reason, RaceAnswer race, UUID eventId, List<DayOfWeek> days, List<SportType> sports,
        String sportName, List<UUID> cards, PlanSplit split, String said, GymDays gymDays, String gymWords,
        PlanWishes wishes, PlanChange change, PlanShape shape) implements Serializable {

    private static final long serialVersionUID = 1L;

    /** The choices of «Fra quanto?», in months. */
    public static final List<Integer> MONTHS = List.of(2, 3, 6);

    public PlanAnswers {
        race = race == null ? RaceAnswer.NONE : race;
        days = days == null ? List.of() : List.copyOf(new TreeSet<>(days));
        sports = sports == null ? List.of() : List.copyOf(new LinkedHashSet<>(sports));
        cards = cards == null ? List.of() : List.copyOf(new LinkedHashSet<>(cards));
        gymDays = gymDays == null ? GymDays.NONE : gymDays;
        wishes = wishes == null ? PlanWishes.NONE : wishes;
        change = change == null ? PlanChange.NONE : change;
        shape = shape == null ? PlanShape.NONE : shape;
    }

    /** Nothing answered yet. */
    public static PlanAnswers none(UUID userId) {
        return new PlanAnswers(userId, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    /**
     * The first answer: a plan that is not for a race has no race left from before. Another reason is another plan: what was
     * asked under the proposal of the one before does not follow, except the days, which are the athlete's.
     */
    public PlanAnswers because(PlanReason why) {
        boolean same = why == reason;
        return new PlanAnswers(userId, why, why == PlanReason.RACE && eventId == null ? race : null, null,
                same ? days : List.copyOf(trainable()), sports, sportName, cards,
                same ? split : null, same ? said : null, same ? gymDays : null, same ? gymWords : null, same ? wishes : null, same ? change : null, shape);
    }

    /** What is said of the race, of the calendar or not. */
    public PlanAnswers towards(RaceAnswer said) {
        return new PlanAnswers(userId, PlanReason.RACE, said, eventId, days, sports, sportName, cards, split, this.said,
                gymDays, gymWords, wishes, change, shape);
    }

    /**
     * A date of the calendar: the race the plan ends on, or the return it starts from. The words follow as in {@link #because}.
     *
     * @param known what the date says of its race, for the screen that asks it; null for a return
     */
    public PlanAnswers forTheDate(PlanReason why, UUID event, RaceAnswer known) {
        PlanAnswers one = because(why);
        return new PlanAnswers(userId, why, known, event, one.days, sports, sportName, cards, one.split, one.said, one.gymDays, one.gymWords,
                one.wishes, one.change, shape);
    }

    /** What its screens ask of the week ({@link PlanShape}). The sessions chosen there are the last word on how many. */
    public PlanAnswers shaped(PlanShape chosen) {
        boolean sameWeek = Objects.equals(chosen.sessions(), shape.sessions()) && chosen.main() == shape.main();
        return new PlanAnswers(userId, reason, race, eventId, days, sports, sportName, cards,
                !sameWeek && split == PlanSplit.WORDS ? null : split, said, gymDays, gymWords, wishes,
                sameWeek ? change : change.withoutTimes(), chosen);
    }

    /** The result they want, in their words: who writes the gym cards reads it also when it asks nothing of the week. */
    public PlanAnswers wanting(String result) {
        return new PlanAnswers(userId, reason, race, eventId, days, sports, sportName, cards, split, said, gymDays,
                gymWords == null ? result : gymWords, wishes, change, shape);
    }

    /** The sports of this plan. Others than before are another week: the days stay, how many sessions were asked for does not. */
    public PlanAnswers training(List<SportType> trained, String written) {
        return Set.copyOf(trained).equals(Set.copyOf(sports)) && Objects.equals(written, sportName) ? this
                : on(List.copyOf(trainable()), trained, written, cards);
    }

    /**
     * The days, with what can be changed on their page: the days ticked there are all the days there are, and a rule
     * about another day goes with it. How many sessions were asked for stays only when the page is sent as it was found, and the
     * words of «Te lo dico io» are read again: they can speak of a day that was not there.
     */
    public PlanAnswers on(List<DayOfWeek> chosen) {
        return on(chosen, sports, sportName, cards);
    }

    /** @param mine the cards the plan starts from ({@code cards}) */
    public PlanAnswers on(List<DayOfWeek> chosen, List<SportType> trained, String written, List<UUID> mine) {
        boolean asFound = Set.copyOf(chosen).equals(trainable()) && Set.copyOf(trained).equals(Set.copyOf(sports))
                && Objects.equals(written, sportName);
        return new PlanAnswers(userId, reason, race, eventId, chosen, trained, written, mine,
                asFound || split != PlanSplit.WORDS ? split : null, said,
                gymDays.within(Set.copyOf(chosen)), gymWords, wishes.within(chosen), asFound ? change.withoutOn() : change.withoutDays(), shape);
    }

    /** What the athlete asked under the proposal, after what they had asked before: the last word wins. */
    public PlanAnswers then(String words, PlanWishes rules, PlanChange asked) {
        return then(words, rules, asked, asked.gym());
    }

    /**
     * @param forTheCards whether who writes the gym cards reads these words: always when the plan is made (01/01), because whoever sorts
     *                    them first leaves something out
     */
    public PlanAnswers then(String words, PlanWishes rules, PlanChange asked, boolean forTheCards) {
        String gym = !forTheCards ? gymWords : gymWords == null ? words : gymWords + "\n" + words;
        int most = 2 * TextLimits.GYM_PREFERENCES;
        String kept = gym == null || gym.length() <= most ? gym : gym.substring(gym.length() - most);
        PlanAnswers both = with(kept, wishes.then(rules, asked.on()), change.then(asked, rules.off()));
        return both.with(kept, both.wishes, both.change.favouring(asked, both.trainable().size())).having(gymDays.then(asked.gymDays()));
    }

    private PlanAnswers with(String words, PlanWishes rules, PlanChange asked) {
        return new PlanAnswers(userId, reason, race, eventId, days, sports, sportName, cards, split, said, gymDays, words, rules, asked, shape);
    }

    /** This was already the answer, for these days and these sports: the words are not read, and paid, twice. */
    public boolean isDividedBy(PlanSplit who, String words) {
        return who == split && (who != PlanSplit.WORDS || Objects.equals(words, said));
    }

    private PlanAnswers having(GymDays decided) {
        return new PlanAnswers(userId, reason, race, eventId, days, sports, sportName, cards, split, said, decided, gymWords, wishes, change, shape);
    }

    /**
     * Who divides the week. The same answer again keeps what was asked after it, also with other cards on the days; another
     * one starts from the beginning, and what the words of before had changed goes with them.
     *
     * @param words   how they want it, for {@link PlanSplit#WORDS}
     * @param decided the cards of their days, for {@link PlanSplit#CARDS}
     */
    public PlanAnswers dividedBy(PlanSplit who, String words, GymDays decided) {
        if (isDividedBy(who, words) && (who != PlanSplit.CARDS || decided.equals(gymDays))) {
            return this;
        }
        if (who == split && who == PlanSplit.CARDS) {
            return new PlanAnswers(userId, reason, race, eventId, days, sports, sportName, List.of(), who, said, decided, gymWords, wishes, change, shape);
        }
        return new PlanAnswers(userId, reason, race, eventId, List.copyOf(trainable()), sports, sportName, List.of(), who,
                who == PlanSplit.WORDS ? words : said, decided, null, null, null, shape);
    }

    /** The days this plan can use: every day since 01/01, when nobody ticked some; with the ones added under the proposal and without the ones taken back. */
    public Set<DayOfWeek> trainable() {
        Set<DayOfWeek> all = EnumSet.noneOf(DayOfWeek.class);
        all.addAll(days.isEmpty() ? EnumSet.allOf(DayOfWeek.class) : days);
        all.addAll(change.on());
        all.removeAll(wishes.off());
        return all;
    }

    /** Whether the screens of the race have their answer: a race of the calendar has its day. */
    public boolean raceKnown() {
        return race.knowsWhat() && (eventId != null || race.knowsWhen());
    }
}
