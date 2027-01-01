package app.myono.service;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteEventView;
import app.myono.dto.DisciplineMix;
import app.myono.dto.GymBrief;
import app.myono.dto.GymDays;
import app.myono.dto.PlanAnswers;
import app.myono.dto.PlanChange;
import app.myono.dto.PlanShape;
import app.myono.dto.PlanWishes;
import app.myono.dto.RaceAnswer;
import app.myono.dto.RaceBrief;
import app.myono.dto.TextLimits;
import app.myono.dto.ProposedWeek;
import app.myono.dto.SportCardBrief;
import app.myono.model.Experience;
import app.myono.model.GymPlace;
import app.myono.model.PlanReason;
import app.myono.model.RaceDistance;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The plan that two answers ask for (28/12). The form of before asked the athlete the sessions of each sport, the kilometres,
 * the pace, the split, the length and the place; here they come from what Myono already knows, or from the rules of the
 * guides, and the athlete corrects the week they see instead of the questions they did not understand.
 */
public final class PlanFromAnswers {

    /** The weeks of a plan with no race at its end: a block of the guides, and the length the proposal says. */
    public static final int WEEKS = 12;

    /** The sessions of a sport the app does not have, in a week: running and the gym prepare it on the other days. */
    private static final int OF_THEIR_SPORT = 2;

    /** What one starting out does in the gym, and everybody else, in minutes. */
    private static final int STARTING_MINUTES = 45;

    private PlanFromAnswers() {
    }

    /**
     * The request, ready for {@link PlanBookService#create}.
     *
     * @param mine  the sports of the profile
     * @param date  the date of the calendar in the answers, or null
     * @param place where the athlete trains, or null when they have not said
     * @param runKm the kilometres a week of their last runs, or null
     */
    public static PlanBookService.Request requestOf(PlanAnswers answers, List<AthleteDiscipline> mine, AthleteEventView date,
            GymPlace place, BigDecimal runKm, LocalDate today, PlanBookService.Choice choice) {
        PlanReason reason = answers.reason();
        boolean race = reason == PlanReason.RACE;
        RaceGoal goal = goalOf(answers, date);
        Trained trained = trainedFor(answers, mine, date);
        PlanNoteReader.Read words = takenBy(answers, trained, goal);
        PlanWishes wishes = words.wishes();
        PlanChange change = words.change();
        Set<DayOfWeek> days = daysOf(answers, wishes);
        // Alone in its plan, a sport asked once a week is the one workout there is: a plan of a sport has two at least.
        if (Integer.valueOf(1).equals(change.total()) || trained.sports().size() == 1
                && Integer.valueOf(1).equals(change.times().get(trained.sports().get(0)))) {
            days = theOneDay(days, wishes);
        }
        int most = Math.min(days.size(), sessionsOf(answers, change, trained, goal, mine));
        Set<DayOfWeek> off = EnumSet.allOf(DayOfWeek.class);
        off.removeAll(days);
        List<DisciplineMix.Part> share = trained.alone() || goal != null ? List.of()
                : shareOf(answers, trained, words, days, most, runOf(answers, date) != null, sport -> yearsOf(sport, mine));
        boolean mixed = share.size() > 1;
        int perWeek = trained.alone()
                ? Math.min(change.times().getOrDefault(SportType.OTHER, OF_THEIR_SPORT), most)
                : goal != null ? most
                : share.stream().mapToInt(DisciplineMix.Part::times).sum();
        // A race of the calendar that is there no more keeps its id: the creation refuses it, with its own sentence.
        boolean newRace = race && answers.eventId() == null;
        Integer weeks = race ? null : change.weeks() == null ? Integer.valueOf(WEEKS) : change.weeks();
        return new PlanBookService.Request(Set.of(reason.purpose()), null,
                goal != null || trained.alone() || share.get(0).sport() == SportType.OTHER ? null : share.get(0).sport(),
                trained.alone() || share.stream().anyMatch(part -> part.sport() == SportType.OTHER) ? trained.written() : null, weeks, null,
                answers.eventId(), newRace ? raceNameOf(answers) : null, newRace ? raceDayOf(answers, today) : null, goal,
                (short) perWeek, change.km() != null ? BigDecimal.valueOf(change.km())
                        : answers.shape().km() != null && runs(trained) ? BigDecimal.valueOf(answers.shape().km()) : goal == null ? null : kmOf(mine, runKm),
                goal == null ? null : paceOf(mine), wishes.nextWeek(), off, choice,
                mixed ? new DisciplineMix(share) : DisciplineMix.NONE, gymOf(answers, change, mine, share, place, gymDaysOf(answers, trained, days)), wishes,
                false, false).towards(race ? RaceBrief.of(answers.race()) : RaceBrief.NONE);
    }

    /** Whether this plan has a run of its own. */
    public static boolean runs(Trained trained) {
        return trained.sports().stream().anyMatch(SportType::isRun);
    }

    /**
     * What of the athlete's words this plan can take; {@code left} says that something stayed out. One rule for the plan and
     * for the ticks of the proposal, which said «2 volte a settimana» over a week that had not changed. What it takes and the
     * week then has no room for is said beside its tick ({@link app.myono.dto.PlanNoteSaid}):
     *
     * <ul>
     * <li>a race block counts its own sessions, phase by phase: it takes the days, how many in all and the kilometres;
     * <li>a sport the app does not have, its days, its times and its weeks: the run and the gym beside it are the plan's;
     * <li>a race ends on its day, so no plan towards one takes how many weeks; and the gym's words need the gym;
     * <li>a day with never any of its sports is a day off.
     * </ul>
     */
    public static PlanNoteReader.Read takenBy(PlanNoteReader.Read said, Trained trained, RaceGoal goal, boolean race) {
        PlanNoteReader.Read read = onTheRunItHas(said, trained);
        boolean written = trained.alone();
        boolean block = goal != null;
        boolean gym = !block && !written && trained.sports().contains(SportType.STRENGTH);
        boolean runs = !written && runs(trained);
        PlanWishes rules = read.wishes();
        Map<DayOfWeek, SportType> wanted = new EnumMap<>(DayOfWeek.class);
        rules.sports().forEach((day, sport) -> {
            if (trained.sports().contains(sport)) {
                wanted.put(day, sport);
            }
        });
        Map<DayOfWeek, Set<SportType>> never = new EnumMap<>(DayOfWeek.class);
        rules.never().forEach((day, no) -> never.put(day, no.stream().filter(trained.sports()::contains).collect(Collectors.toSet())));
        PlanWishes wishes = written ? new PlanWishes(rules.off(), Map.of(), Set.of(), false, rules.nextWeek())
                : new PlanWishes(rules.off(), wanted, rules.easy(), rules.apart() && !block, rules.nextWeek(), never,
                        block || !runs ? List.of() : rules.runs());
        PlanChange asked = read.change();
        Map<SportType, Integer> times = new EnumMap<>(SportType.class);
        times.putAll(asked.times());
        times.keySet().removeIf(sport -> block || !(written ? sport == SportType.OTHER : trained.sports().contains(sport)));
        PlanChange change = new PlanChange(asked.on(), written ? null : asked.total(), times, gym ? asked.minutes() : null,
                race ? null : asked.weeks(), gym ? asked.place() : null, gym && asked.gym(), runs ? asked.km() : null,
                gym ? asked.gymDays() : GymDays.NONE);
        boolean left = read.left() || !wishes.equals(rules) || !change.equals(asked);
        return new PlanNoteReader.Read(withDaysOff(wishes, trained.sports()), change, left, read.errorKey());
    }

    private static PlanWishes withDaysOff(PlanWishes rules, List<SportType> sports) {
        Set<DayOfWeek> none = EnumSet.noneOf(DayOfWeek.class);
        rules.never().forEach((day, no) -> {
            if (!sports.isEmpty() && no.containsAll(sports)) {
                none.add(day);
            }
        });
        if (none.isEmpty()) {
            return rules;
        }
        PlanWishes others = rules.within(EnumSet.complementOf(EnumSet.copyOf(none)));
        none.addAll(rules.off());
        return new PlanWishes(none, others.sports(), others.easy(), others.apart(), others.nextWeek(), others.never(), others.runs());
    }

    /**
     * The words of these answers that their plan takes: another race, or other sports, can have left some behind. Where a rule
     * would leave no day at all, the days ticked on their page win.
     */
    public static PlanNoteReader.Read takenBy(PlanAnswers answers, Trained trained, RaceGoal goal) {
        PlanWishes rules = answers.wishes();
        boolean race = answers.reason() == PlanReason.RACE;
        PlanNoteReader.Read read = takenBy(new PlanNoteReader.Read(rules, answers.change(), false, null), trained, goal, race);
        return !daysOf(answers, read.wishes()).isEmpty() ? read
                : takenBy(new PlanNoteReader.Read(new PlanWishes(rules.off(), rules.sports(), rules.easy(), rules.apart(),
                        rules.nextWeek(), Map.of(), rules.runs()), answers.change(), false, null), trained, goal, race);
    }

    /**
     * The same, without what is asked of the gym sessions when they are the athlete's own cards: Myono writes none, and «sedute
     * da 45 minuti» was ticked over cards of an hour.
     *
     * @param plan the plan of these words
     */
    public static PlanNoteReader.Read withoutTheGym(PlanNoteReader.Read read, PlanBookService.Request plan) {
        PlanChange change = read.change().withoutTheGym();
        return change.equals(read.change()) || PlanBookService.myonoCardsOf(plan, plan.gym().days().theirs()) > 0 ? read
                : new PlanNoteReader.Read(read.wishes(), change, true, read.errorKey());
    }

    /** The days a plan can use: the athlete's, without the ones its sports are all out of. */
    public static Set<DayOfWeek> daysOf(PlanAnswers answers, PlanWishes taken) {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        days.addAll(answers.trainable());
        days.removeAll(taken.off());
        return days;
    }

    /** One workout a week, with more days to choose from: the day they named, then the end of the week, where there is time. */
    private static Set<DayOfWeek> theOneDay(Set<DayOfWeek> days, PlanWishes wishes) {
        return days.stream().max(Comparator.comparing((DayOfWeek day) -> wishes.sports().containsKey(day))
                .thenComparing(Comparator.naturalOrder())).map(Set::of).orElse(Set.of());
    }

    /**
     * The sessions of each sport. The athlete's own cards need their gym sessions: three cards alternate on two of them, and
     * with one the creation refused the plan on a page that cannot change it.
     */
    private static List<DisciplineMix.Part> shareOf(PlanAnswers answers, Trained trained, PlanNoteReader.Read words,
            Set<DayOfWeek> days, int most, boolean towardsARun, Function<SportType, Experience> years) {
        PlanChange change = words.change();
        Map<SportType, Integer> placed = new EnumMap<>(SportType.class);
        GymDays decided = gymDaysOf(answers, trained, days);
        Set<DayOfWeek> gym = decided.days();
        words.wishes().sports().forEach((day, sport) -> {
            if (days.contains(day) && !gym.contains(day)) {
                placed.merge(sport, 1, Integer::sum);
            }
        });
        if (!gym.isEmpty()) {
            placed.merge(SportType.STRENGTH, gym.size(), Integer::sum);
        }
        List<DisciplineMix.Part> share = divided(answers, trained, most, towardsARun, years, change.times(), placed);
        int perSession = PlanBookService.MOST_CARDS_PER_GYM_DAY;
        // Two cards without a day take turns on one session.
        int needed = gym.size() + (decided.theirs().size() - decided.cards().size() + perSession - 1) / perSession;
        if (change.times().containsKey(SportType.STRENGTH) || needed <= gymTimes(share) || gymTimes(share) == 0) {
            return share;
        }
        Map<SportType, Integer> asked = new EnumMap<>(SportType.class);
        asked.putAll(change.times());
        asked.put(SportType.STRENGTH, needed);
        return divided(answers, trained, most, towardsARun, years, asked, placed);
    }

    /** What the gym has on the days of this plan, where the athlete decided it; nothing for a plan without the gym. */
    private static GymDays gymDaysOf(PlanAnswers answers, Trained trained, Set<DayOfWeek> days) {
        return trained.sports().contains(SportType.STRENGTH) ? answers.gymDays().within(days) : GymDays.NONE;
    }

    private static int gymTimes(List<DisciplineMix.Part> share) {
        return share.stream().filter(part -> part.sport() == SportType.STRENGTH).mapToInt(DisciplineMix.Part::times).sum();
    }

    /**
     * The words the plan took, with the numbers of the week it shows: five runs in three days are three, and the proposal said
     * «5 volte a settimana» over them. A sport that has no session left has no number to say.
     */
    public static PlanChange asWritten(PlanChange asked, ProposedWeek week) {
        Map<SportType, Integer> each = new EnumMap<>(SportType.class);
        asked.times().keySet().stream().filter(sport -> week.times(sport) > 0).forEach(sport -> each.put(sport, week.times(sport)));
        return asked.withSessions(asked.total() == null || week.sessions().isEmpty() ? null
                : Integer.valueOf(week.sessions().size()), each);
    }

    /** The sports of the plan with no session in its week: the days are too few for them, and the proposal says so. */
    public static List<SportType> leftOut(Trained trained, PlanBookService.Request plan) {
        return plan.goal() != null || trained.alone() ? List.of()
                : trained.sports().stream().filter(sport -> timesOf(sport, plan) == 0).toList();
    }

    private static int timesOf(SportType sport, PlanBookService.Request plan) {
        if (plan.mix().isMixed()) {
            return plan.mix().parts().stream().filter(part -> part.sport() == sport).mapToInt(DisciplineMix.Part::times).sum();
        }
        return sport == (plan.sportName() != null ? SportType.OTHER : plan.discipline()) ? plan.daysPerWeek() : 0;
    }

    /** The runs a race block is written for when nobody says how many: its week, for {@link PlanWriter#kmIfUnsaid}. */
    private static final int RUNS_TOWARDS_A_RACE = 3;

    /**
     * What a race block starts from, which it does not read from the profile by itself: the kilometres of the athlete's week,
     * or the ones of their years of practice - and of their last runs when they are more, which a phone connected yesterday
     * can only tell in part. The proposal says the number, and the words change it.
     */
    public static BigDecimal kmOf(List<AthleteDiscipline> mine, BigDecimal ran) {
        return mine.stream().filter(row -> row.sport() == SportType.RUNNING && row.weeklyKm() != null && row.weeklyKm().signum() > 0)
                .map(AthleteDiscipline::weeklyKm).findFirst()
                .orElseGet(() -> {
                    BigDecimal unsaid = PlanWriter.kmIfUnsaid(yearsOf(SportType.RUNNING, mine), RUNS_TOWARDS_A_RACE);
                    return ran == null ? unsaid : unsaid.max(ran);
                });
    }

    private static Short paceOf(List<AthleteDiscipline> mine) {
        return (short) ScheduleTemplates.paceFor(mine);
    }

    /** The day of a race the calendar does not have: the one said, or the Sunday the months lead to. */
    public static LocalDate raceDayOf(PlanAnswers answers, LocalDate today) {
        RaceAnswer race = answers.race();
        return race.on() != null ? race.on() : race.months() == null ? null : sundayIn(race.months(), today);
    }

    /** The day a race «fra 3 mesi» is written on. */
    public static LocalDate sundayIn(int months, LocalDate today) {
        return today.plusMonths(months).with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
    }

    /**
     * The sports a plan trains.
     *
     * @param sports  ours, with {@link SportType#OTHER} for the one written by hand beside them; empty when it is alone
     * @param written the name of a sport the app does not have, or null
     */
    public record Trained(List<SportType> sports, String written) {

        public Trained {
            sports = List.copyOf(sports);
        }

        /** A plan of the written sport only: Myono puts a run and the gym beside it. */
        public boolean alone() {
            return written != null && sports.isEmpty();
        }
    }

    /**
     * What this plan trains: the sports chosen for it, or the profile's until they are; the race's own sport where it has one. A
     * name that is one of our sports is that sport («trail running»). An obstacle race has a plan of its own, that already runs
     * and lifts. Who trains to get stronger lifts, also when the profile only runs: «Diventare più forte» wrote three runs a
     * week. A choice made here is kept as it is.
     */
    public static Trained trainedFor(PlanAnswers answers, List<AthleteDiscipline> mine, AthleteEventView date) {
        RaceGoal goal = goalOf(answers, date);
        if (goal != null) {
            return new Trained(sportsOf(goal), null);
        }
        if (answers.reason() == PlanReason.RACE && answers.race().sport() == SportType.OTHER) {
            // A race of a sport the app does not have: its plan is that sport's, with the run and the gym beside it.
            return new Trained(List.of(), answers.race().sportName());
        }
        SportType run = runOf(answers, date);
        SportType own = ownSport(answers, date);
        if (run == null && own != null && SportType.declarable().contains(own) && own != SportType.RUNNING
                && (answers.reason() == PlanReason.RACE || answers.sports().isEmpty())) {
            return new Trained(List.of(own), null);
        }
        List<SportType> chosen = answers.sports().isEmpty()
                ? mine.stream().map(AthleteDiscipline::sport).toList() : answers.sports();
        if (chosen.contains(SportType.OTHER)) {
            String written = answers.sports().isEmpty()
                    ? mine.stream().map(AthleteDiscipline::ownName).filter(Objects::nonNull).findFirst().orElse(null)
                    : answers.sportName();
            SportType ours = SportCardBrief.ours(written).map(SportCardBrief.Ours::sport)
                    .filter(SportType.declarable()::contains).orElse(null);
            // Not for a race that is run: a 10 km was prepared with football, and without a run.
            if (run == null && ours == null && written != null && !written.isBlank()) {
                // Beside others it has its part of the week like them (01/01); until then they were dropped for it.
                LinkedHashSet<SportType> week = new LinkedHashSet<>(chosen);
                week.removeIf(one -> one != SportType.OTHER && !SportType.declarable().contains(one));
                if (answers.reason() == PlanReason.STRONGER && answers.sports().isEmpty() && week.size() > 1
                        && Collections.disjoint(week, LIFTS)) {
                    week.add(SportType.STRENGTH);
                }
                // An obstacle race has a plan of its own, that shares no week.
                return new Trained(week.size() == 1 || week.contains(SportType.OCR) ? List.of() : List.copyOf(week), written);
            }
            LinkedHashSet<SportType> known = new LinkedHashSet<>(chosen);
            known.remove(SportType.OTHER);
            if (ours != null) {
                known.add(ours);
            }
            chosen = List.copyOf(known);
        }
        LinkedHashSet<SportType> sports = new LinkedHashSet<>(chosen);
        sports.retainAll(SportType.declarable());
        // A 5 or a 10 km is run, whatever was chosen; so is a race written by hand that is a running race, and a trail.
        if (run != null) {
            sports.add(run);
            return new Trained(Stream.concat(Stream.of(run), TOWARDS_A_RUN.stream().filter(one -> one != run && sports.contains(one))).toList(), null);
        }
        if (answers.reason() == PlanReason.STRONGER && answers.sports().isEmpty() && !sports.isEmpty()
                && Collections.disjoint(sports, LIFTS)) {
            sports.add(SportType.STRENGTH);
        }
        if (sports.contains(SportType.OCR)) {
            return new Trained(List.of(SportType.OCR), null);
        }
        return new Trained(sports.isEmpty() ? List.of(SportType.STRENGTH) : List.copyOf(sports), null);
    }

    /** The sports whose plans lift weights on their own. */
    private static final Set<SportType> LIFTS = EnumSet.of(SportType.STRENGTH, SportType.HYROX, SportType.CROSSFIT, SportType.OCR);

    /**
     * «Domenica corsa» in a plan of trail and the gym is its trail, and the trail in one that only has the road is its run: the
     * athlete said when they run, and it was left out.
     */
    private static PlanNoteReader.Read onTheRunItHas(PlanNoteReader.Read said, Trained trained) {
        SportType run = trained.sports().stream().filter(SportType::isRun).findFirst().orElse(null);
        if (run == null || trained.sports().stream().filter(SportType::isRun).count() > 1) {
            return said;
        }
        UnaryOperator<SportType> here = sport -> sport != null && sport.isRun() ? run : sport;
        PlanWishes rules = said.wishes();
        Map<DayOfWeek, SportType> days = new EnumMap<>(DayOfWeek.class);
        rules.sports().forEach((day, sport) -> days.put(day, here.apply(sport)));
        Map<DayOfWeek, Set<SportType>> never = new EnumMap<>(DayOfWeek.class);
        rules.never().forEach((day, no) -> never.put(day, no.stream().map(here).collect(Collectors.toSet())));
        PlanChange asked = said.change();
        Map<SportType, Integer> times = new EnumMap<>(SportType.class);
        asked.times().forEach((sport, n) -> times.merge(here.apply(sport), n, Math::max));
        return new PlanNoteReader.Read(new PlanWishes(rules.off(), days, rules.easy(), rules.apart(), rules.nextWeek(), never,
                rules.runs()), new PlanChange(asked.on(), asked.total(), times, asked.minutes(), asked.weeks(), asked.place(),
                asked.gym(), asked.km(), asked.gymDays()), said.left(), said.errorKey());
    }

    /** What goes beside a race that is run. */
    private static final List<SportType> TOWARDS_A_RUN = List.of(SportType.RUNNING, SportType.TRAIL, SportType.STRENGTH);

    /**
     * How the race of these answers is run, road or trail, when it has no block of its own: a 5 or a 10 km, a trail. Null for
     * every other plan. Its plan always trains it, whatever is ticked.
     */
    public static SportType runOf(PlanAnswers answers, AthleteEventView date) {
        if (answers.reason() != PlanReason.RACE || goalOf(answers, date) != null) {
            return null;
        }
        SportType own = ownSport(answers, date);
        return own == SportType.RUNNING || own == SportType.TRAIL ? own : null;
    }

    /**
     * The sports «Quali sport fai?» offers for this plan: all of ours; the runs and the gym towards a race that is run; none
     * where the race has its own - they could be ticked, with the athlete's cards, and nothing of it reached the plan.
     */
    public static List<SportType> choicesFor(PlanAnswers answers, AthleteEventView date) {
        if (goalOf(answers, date) != null) {
            return List.of();
        }
        if (runOf(answers, date) != null) {
            return TOWARDS_A_RUN;
        }
        SportType own = ownSport(answers, date);
        return answers.reason() == PlanReason.RACE && own != null
                && (own == SportType.OTHER || SportType.declarable().contains(own)) ? List.of()
                : SportType.declarable();
    }

    /** The sport of the race itself, as it was said for this plan, or the one of the date. */
    private static SportType ownSport(PlanAnswers answers, AthleteEventView date) {
        return answers.race().sport() != null ? answers.race().sport() : date == null ? null : date.sport();
    }

    /**
     * A race of the calendar as «Che gara è?» opens on it (29/12): the sport and the length of its date, and where that has
     * none what its name says, «Mezza di Verona». The athlete sees it chosen, and says the rest.
     */
    public static RaceAnswer raceOf(AthleteEventView date) {
        RaceGoal named = goalOf(date.title(), date.sport());
        SportType sport = date.sport() != null ? date.sport() : named == RaceGoal.HYROX ? SportType.HYROX
                : named != null ? SportType.RUNNING : null;
        BigDecimal km = date.course().km();
        RaceDistance far = sport != SportType.RUNNING ? null : km != null ? RaceDistance.of(km)
                : named == RaceGoal.HALF_MARATHON ? RaceDistance.HALF : named == RaceGoal.MARATHON ? RaceDistance.MARATHON : null;
        return RaceAnswer.NONE.is(sport, sport == SportType.OTHER ? TextLimits.clip(date.title(), TextLimits.TRAINING_PLAN_SPORT) : null, far,
                far == null || far == RaceDistance.OTHER ? km : null, date.course().climb(), date.note());
    }

    /** What the block of a race trains: it runs and lifts, and Hyrox has its stations. */
    public static List<SportType> sportsOf(RaceGoal goal) {
        return goal == RaceGoal.HYROX ? List.of(SportType.RUNNING, SportType.STRENGTH, SportType.HYROX)
                : List.of(SportType.RUNNING, SportType.STRENGTH);
    }

    /** Whole words of a race's name: an ultramarathon or a half ironman is not one of these two. */
    private static final Pattern HALF = Pattern.compile(
            "\\b(mezza|mezzamaratona|maratonina|half[ -]marathon|21[.,]097|21 ?km?)\\b");
    private static final Pattern MARATHON = Pattern.compile("\\b(maratona|marathon|42[.,]195|42 ?km?)\\b");
    /** «Rome Half»: only where the sport says that it is run, or a half ironman would be one. */
    private static final Pattern HALF_RUN = Pattern.compile("\\bhalf\\b(?! ?-?ironman)");

    /** The race with a block of its own these answers lead to, or null: that block has its own sports and its own weeks. */
    public static RaceGoal goalOf(PlanAnswers answers, AthleteEventView date) {
        return answers.reason() != PlanReason.RACE ? null : answers.race().sport() != null ? answers.race().goal()
                : date != null ? goalOf(date.title(), date.sport()) : null;
    }

    /** The race the generator counts back from, by its sport or by its name; null for any other. */
    static RaceGoal goalOf(String title, SportType sport) {
        String name = title == null ? "" : title.toLowerCase(Locale.ROOT);
        if (sport == SportType.HYROX || name.contains("hyrox")) {
            return RaceGoal.HYROX;
        }
        if (sport != null && sport != SportType.RUNNING) {
            return null;
        }
        return HALF.matcher(name).find() || sport == SportType.RUNNING && HALF_RUN.matcher(name).find() ? RaceGoal.HALF_MARATHON
                : MARATHON.matcher(name).find() ? RaceGoal.MARATHON : null;
    }

    /** The name written; a sport the app does not have is said there, because its date has no other place for it. */
    private static String raceNameOf(PlanAnswers answers) {
        String name = answers.race().name();
        String sport = answers.race().sport() == SportType.OTHER ? answers.race().sportName() : null;
        return name == null || name.isBlank() ? sport
                : sport == null || name.toLowerCase(Locale.ROOT).contains(sport.toLowerCase(Locale.ROOT)) ? name
                : name.strip() + " · " + sport;
    }

    private static List<DisciplineMix.Part> divided(PlanAnswers answers, Trained trained, int most, boolean towardsARun,
            Function<SportType, Experience> years, Map<SportType, Integer> asked, Map<SportType, Integer> placed) {
        return towardsARun ? WeekShare.towardsARun(trained.sports(), most, years, asked, placed)
                : WeekShare.even(trained.sports(), mainOf(answers, trained), most, asked, placed);
    }

    /**
     * The main sport of a plan: the one the athlete said, while the plan trains it; until they say it the gym for «Diventare più
     * forte», or else the run, or the first.
     */
    public static SportType mainOf(PlanAnswers answers, Trained trained) {
        List<SportType> sports = trained.sports();
        SportType said = answers.shape().main();
        return said != null && sports.contains(said) ? said
                : answers.reason() == PlanReason.STRONGER && sports.contains(SportType.STRENGTH) ? SportType.STRENGTH
                : sports.stream().filter(SportType::isRun).findFirst().orElse(sports.isEmpty() ? null : sports.get(0));
    }

    /**
     * How many sessions a week: what the words ask, then the number of the page; a race has the ones of the athlete's level
     * ({@link WeekShare#suggested}), which its page does not ask.
     */
    private static int sessionsOf(PlanAnswers answers, PlanChange change, Trained trained, RaceGoal goal, List<AthleteDiscipline> mine) {
        if (change.total() != null) {
            return change.total();
        }
        if (answers.reason() != PlanReason.RACE && answers.shape().sessions() != null) {
            return answers.shape().sessions();
        }
        List<SportType> sports = goal != null ? List.of(SportType.RUNNING) : trained.sports();
        int suggested = WeekShare.suggested(sports, sport -> yearsOf(sport, mine));
        // «Quattro corse e due palestre» are six also where three were suggested.
        return Math.max(suggested, Math.min(WeekShare.MOST, change.times().values().stream().mapToInt(Integer::intValue).sum()));
    }

    /**
     * How long the athlete has practised a sport: what they said of it. A sport chosen here for the first time has the level
     * of the least practised of theirs, never a higher one.
     */
    public static Experience yearsOf(SportType sport, List<AthleteDiscipline> mine) {
        return mine.stream().filter(row -> row.sport() == sport).map(PlanFromAnswers::bandOf).filter(Objects::nonNull).findFirst()
                .orElseGet(() -> mine.stream().map(PlanFromAnswers::bandOf).filter(Objects::nonNull)
                        .min(Comparator.naturalOrder()).orElse(null));
    }

    private static Experience bandOf(AthleteDiscipline row) {
        return row.practised();
    }

    /** The athlete's cards, and what Myono's ones are asked: the reason, the level's minutes, the profile's place, the words. */
    private static PlanBookService.Gym gymOf(PlanAnswers answers, PlanChange change, List<AthleteDiscipline> mine,
            List<DisciplineMix.Part> share, GymPlace place, GymDays decided) {
        int times = gymTimes(share);
        Experience years = yearsOf(SportType.STRENGTH, mine);
        PlanShape shape = answers.shape();
        int minutes = change.minutes() != null ? change.minutes() : shape.minutes() != null ? shape.minutes()
                : years != null && years.isNew() ? STARTING_MINUTES : GymBrief.DEFAULT_MINUTES;
        GymBrief asked = new GymBrief(Math.max(1, times), false, shape.split(), minutes, answers.reason().gymFocus(),
                change.place() != null ? change.place() : shape.place() != null ? shape.place() : place,
                answers.gymWords(), true).focusedOn(shape.muscles()).after(shape.before());
        return times <= 0 ? new PlanBookService.Gym(null, asked, GymDays.NONE)
                : new PlanBookService.Gym(null, asked.withDays(decided.asked()), decided);
    }
}
