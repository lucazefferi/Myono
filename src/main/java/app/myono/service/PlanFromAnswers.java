package app.myono.service;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteEventView;
import app.myono.dto.DisciplineMix;
import app.myono.dto.GymBrief;
import app.myono.dto.PlanAnswers;
import app.myono.dto.SportCardBrief;
import app.myono.model.Experience;
import app.myono.model.GymPlace;
import app.myono.model.PlanRace;
import app.myono.model.PlanReason;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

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
     */
    public static PlanBookService.Request requestOf(PlanAnswers answers, List<AthleteDiscipline> mine, AthleteEventView date,
            GymPlace place, LocalDate today, PlanBookService.Choice choice) {
        PlanReason reason = answers.reason();
        boolean race = reason == PlanReason.RACE;
        RaceGoal goal = goalOf(answers, date);
        Set<DayOfWeek> days = answers.trainable();
        int most = answers.change().total() == null ? days.size() : Math.min(days.size(), answers.change().total());
        Set<DayOfWeek> off = EnumSet.allOf(DayOfWeek.class);
        off.removeAll(days);
        Trained trained = trainedFor(answers, mine, date);
        List<DisciplineMix.Part> share = trained.written() != null || goal != null ? List.of()
                : WeekShare.of(trained.sports(), most, leanOf(answers), sport -> yearsOf(sport, mine), answers.change().times());
        boolean mixed = share.size() > 1;
        int perWeek = trained.written() != null
                ? Math.min(answers.change().times().getOrDefault(SportType.OTHER, OF_THEIR_SPORT), most)
                : goal != null ? WeekShare.most(List.of(SportType.RUNNING), most, sport -> yearsOf(sport, mine))
                : share.stream().mapToInt(DisciplineMix.Part::times).sum();
        boolean newRace = race && date == null;
        Integer weeks = race ? null : answers.change().weeks() == null ? Integer.valueOf(WEEKS) : answers.change().weeks();
        return new PlanBookService.Request(Set.of(reason.purpose()), null,
                goal != null || trained.written() != null ? null : share.get(0).sport(), trained.written(), weeks, null,
                answers.eventId(), newRace ? raceNameOf(answers) : null, newRace ? raceDayOf(answers, today) : null, goal,
                (short) perWeek, goal == null ? null : kmOf(mine), goal == null ? null : paceOf(mine),
                answers.wishes().nextWeek(), off, choice, mixed ? new DisciplineMix(share) : DisciplineMix.NONE,
                gymOf(answers, mine, share, place),
                // A race block writes its hard runs phase by phase: the turn asked for is not kept there (20/12).
                goal == null ? answers.wishes() : answers.wishes().withoutRuns(), false, false);
    }

    /** The runs a race block is written for when nobody says how many: its week, for {@link PlanWriter#kmIfUnsaid}. */
    private static final int RUNS_TOWARDS_A_RACE = 3;

    /**
     * What a race block starts from, which it does not read from the profile by itself: the kilometres of the athlete's week,
     * or the ones of their years of practice.
     */
    private static BigDecimal kmOf(List<AthleteDiscipline> mine) {
        return mine.stream().filter(row -> row.sport() == SportType.RUNNING && row.weeklyKm() != null && row.weeklyKm().signum() > 0)
                .map(AthleteDiscipline::weeklyKm).findFirst()
                .orElseGet(() -> PlanWriter.kmIfUnsaid(yearsOf(SportType.RUNNING, mine), RUNS_TOWARDS_A_RACE));
    }

    private static Short paceOf(List<AthleteDiscipline> mine) {
        return (short) ScheduleTemplates.paceFor(mine);
    }

    /** The day of a race the calendar does not have: the one said, or the Sunday the months lead to. */
    public static LocalDate raceDayOf(PlanAnswers answers, LocalDate today) {
        return answers.raceOn() != null ? answers.raceOn() : answers.months() == null ? null
                : today.plusMonths(answers.months()).with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
    }

    /**
     * The sports a plan trains: the ones written by hand, or ours.
     *
     * @param written the name of a sport the app does not have, or null
     */
    public record Trained(List<SportType> sports, String written) {

        public Trained {
            sports = List.copyOf(sports);
        }
    }

    /**
     * What this plan trains: the sports changed here, or the profile's; the race's own sport where it has one. A name that is
     * one of our sports is that sport («trail running»), and trail runs in a plan with other sports, which has the runs of the
     * road. An obstacle race has a plan of its own, that already runs and lifts.
     */
    public static Trained trainedFor(PlanAnswers answers, List<AthleteDiscipline> mine, AthleteEventView date) {
        RaceGoal goal = goalOf(answers, date);
        if (goal != null) {
            return new Trained(sportsOf(goal), null);
        }
        SportType own = date != null ? date.sport()
                : answers.race() == PlanRace.OTHER ? SportCardBrief.ours(answers.raceName()).map(SportCardBrief.Ours::sport).orElse(null)
                : null;
        if (own != null && SportType.declarable().contains(own) && own != SportType.RUNNING) {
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
            if (ours == null && written != null && !written.isBlank()) {
                // Its plan already runs and lifts on the other days: the other sports ticked beside it are in there.
                return new Trained(List.of(), written);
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
        // A 5 or a 10 km is run, whatever the profile says; so is a race written by hand that is a running race.
        if (answers.race() != null && answers.race().distance() != null || own == SportType.RUNNING) {
            LinkedHashSet<SportType> running = new LinkedHashSet<>(List.of(SportType.RUNNING));
            if (sports.contains(SportType.STRENGTH)) {
                running.add(SportType.STRENGTH);
            }
            return new Trained(List.copyOf(running), null);
        }
        if (sports.size() > 1) {
            if (sports.contains(SportType.OCR)) {
                return new Trained(List.of(SportType.OCR), null);
            }
            if (sports.remove(SportType.TRAIL)) {
                sports.add(SportType.RUNNING);
            }
        }
        return new Trained(sports.isEmpty() ? List.of(SportType.STRENGTH) : List.copyOf(sports), null);
    }

    /** What the block of a race trains: it runs and lifts, and Hyrox has its stations. */
    public static List<SportType> sportsOf(RaceGoal goal) {
        return goal == RaceGoal.HYROX ? List.of(SportType.RUNNING, SportType.STRENGTH, SportType.HYROX)
                : List.of(SportType.RUNNING, SportType.STRENGTH);
    }

    /** Whole words of a race's name: an ultramarathon or a half ironman is not one of these two. */
    private static final Pattern HALF = Pattern.compile("\\b(mezza|mezzamaratona|half[ -]marathon)\\b");
    private static final Pattern MARATHON = Pattern.compile("\\b(maratona|marathon)\\b");

    /** The race with a block of its own these answers lead to, or null: that block has its own sports and its own weeks. */
    public static RaceGoal goalOf(PlanAnswers answers, AthleteEventView date) {
        return answers.reason() != PlanReason.RACE ? null : date != null ? goalOf(date.title(), date.sport())
                : answers.race() == null ? null
                : answers.race() == PlanRace.OTHER ? goalOf(answers.raceName(), null) : answers.race().goal();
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
        return HALF.matcher(name).find() ? RaceGoal.HALF_MARATHON : MARATHON.matcher(name).find() ? RaceGoal.MARATHON : null;
    }

    private static String raceNameOf(PlanAnswers answers) {
        return answers.race() == PlanRace.OTHER ? answers.raceName() : answers.race().distance();
    }

    private static WeekShare.Lean leanOf(PlanAnswers answers) {
        return answers.reason() == PlanReason.STRONGER ? WeekShare.Lean.GYM
                : answers.race() != null && answers.race().distance() != null ? WeekShare.Lean.RUN : WeekShare.Lean.EVEN;
    }

    /**
     * How long the athlete has practised a sport: what they said of it. A sport chosen here for the first time has the level
     * of the least practised of theirs, never a higher one.
     */
    static Experience yearsOf(SportType sport, List<AthleteDiscipline> mine) {
        return mine.stream().filter(row -> row.sport() == sport).map(PlanFromAnswers::bandOf).filter(Objects::nonNull).findFirst()
                .orElseGet(() -> mine.stream().map(PlanFromAnswers::bandOf).filter(Objects::nonNull)
                        .min(Comparator.naturalOrder()).orElse(null));
    }

    private static Experience bandOf(AthleteDiscipline row) {
        return row.level() == null ? null : row.level().band();
    }

    /** The athlete's cards, and what Myono's ones are asked: the reason, the level's minutes, the profile's place, the words. */
    private static PlanBookService.Gym gymOf(PlanAnswers answers, List<AthleteDiscipline> mine, List<DisciplineMix.Part> share,
            GymPlace place) {
        int times = share.stream().filter(part -> part.sport() == SportType.STRENGTH).mapToInt(DisciplineMix.Part::times).sum();
        Experience years = yearsOf(SportType.STRENGTH, mine);
        int minutes = answers.change().minutes() != null ? answers.change().minutes()
                : years != null && years.isNew() ? STARTING_MINUTES : GymBrief.DEFAULT_MINUTES;
        GymBrief asked = new GymBrief(Math.max(1, times), false, null, minutes, answers.reason().gymFocus(),
                answers.change().place() != null ? answers.change().place() : place,
                answers.gymWords(), true);
        return new PlanBookService.Gym(times > 0 ? answers.cards() : List.of(), null, asked);
    }
}
