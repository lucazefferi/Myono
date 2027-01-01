package app.myono.service;

import app.myono.dto.AthleteNow;
import app.myono.dto.DisciplineMix;
import app.myono.dto.GymBrief;
import app.myono.dto.GymDays;
import app.myono.dto.PlanAnswers;
import app.myono.dto.PlanShape;
import app.myono.dto.PlanSplit;
import app.myono.dto.PlanWishes;
import app.myono.dto.SetDescription;
import app.myono.model.CycleStatus;
import app.myono.model.GymFocus;
import app.myono.model.MacroCycle;
import app.myono.model.MacroCycleCard;
import app.myono.model.PlanKind;
import app.myono.model.PlanPurpose;
import app.myono.model.PlanReason;
import app.myono.model.RunDistance;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanExercise;
import app.myono.repository.FinishedPlanRepository;
import app.myono.repository.MacroCycleCardRepository;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.TrainingPlanRepository;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A plan whose weeks are over (01/01, Davide: «Ogni 12 settimane le schede vanno rifatte anche in base ai progressi
 * dell'utente»): what it changed, and the answers of the plan that follows, so that nothing is asked twice. Nothing here starts a
 * plan: the athlete asks for the new cards, sees them, and says yes.
 */
@Service
public class FinishedPlans {

    /** How many exercises the page shows: with the run, one screen of the phone. */
    static final int LIFTS = 3;

    private final MacroCycleRepository plans;
    private final MacroCycleCardRepository cards;
    private final TrainingPlanRepository schedules;
    private final FinishedPlanRepository finished;
    private final RecentRuns runs;

    public FinishedPlans(MacroCycleRepository plans, MacroCycleCardRepository cards, TrainingPlanRepository schedules,
            FinishedPlanRepository finished, RecentRuns runs) {
        this.plans = plans;
        this.cards = cards;
        this.schedules = schedules;
        this.finished = finished;
        this.runs = runs;
    }

    /**
     * @param weeks    how many weeks it was
     * @param progress what went up, the gym first; empty when nothing says so
     * @param gym      whether it had the gym: then there are cards to make again
     */
    public record Finished(UUID id, int weeks, int due, int done, List<Progress> progress, boolean gym) {
        public Finished {
            progress = List.copyOf(progress);
        }
    }

    /**
     * One thing that got better, already written.
     *
     * @param distance the end of the key {@code records.*} of a run, or null for an exercise, which has its {@code name}
     */
    public record Progress(String name, String distance, String from, String to, String change) {
    }

    /** The finished plan of this athlete, or empty: another's, one still going, one towards a race. */
    @Transactional(readOnly = true)
    public Optional<Finished> of(UUID userId, UUID planId, AthleteNow now, Locale locale) {
        return over(userId, planId, now).map(plan -> {
            FinishedPlanRepository.Sessions sessions = finished.sessions(userId, planId);
            List<Progress> better = new ArrayList<>();
            finished.lifts(userId, plan.getStartedOn(), plan.getRaceOn(), now.zone(), LIFTS).forEach(one -> better.add(new Progress(
                    one.name(), null, kg(one.from(), locale), kg(one.to(), locale), "+" + kg(one.to().subtract(one.from()), locale))));
            finished.runs(userId, plan.getStartedOn().minusDays(PlanTests.STILL_FRESH_DAYS), plan.getRaceOn()).forEach(one -> {
                RunDistance distance = RunDistance.ofMetres(one.metres());
                if (distance != null) {
                    better.add(new Progress(null, distance.id(), Durations.asWritten(one.from()), Durations.asWritten(one.to()),
                            "\u2212" + Durations.asWritten(one.from() - one.to())));
                }
            });
            return new Finished(planId, weeksOf(plan), sessions.due(), sessions.done(), List.copyOf(better),
                    sportsOf(plan).contains(SportType.STRENGTH));
        });
    }

    /**
     * The answers of the plan that follows: the same reason, sports, days and gym, the kilometres run in these weeks, and the
     * exercises of the cards that end, which the new ones change.
     */
    @Transactional(readOnly = true)
    public Optional<PlanAnswers> answersAfter(UUID userId, UUID planId, AthleteNow now) {
        return over(userId, planId, now).map(plan -> {
            GymBrief gym = plan.gymAsked();
            List<SportType> sports = sportsOf(plan);
            BigDecimal km = sports.stream().anyMatch(SportType::isRun) ? runs.weeklyKm(userId, now) : null;
            Set<DayOfWeek> days = EnumSet.allOf(DayOfWeek.class);
            days.removeAll(ProgrammeService.readDays(plan.getUnavailableDays()));
            PlanShape shape = new PlanShape(sports.get(0), plan.getDaysPerWeek() == null ? null : plan.getDaysPerWeek().intValue(),
                    gym == null ? null : gym.muscles(), gym == null ? null : gym.minutes(), gym == null ? null : gym.split(),
                    km == null ? null : km.intValue(), gym == null ? null : gym.place(), exercisesOf(userId, planId));
            PlanWishes asked = plan.wishes();
            PlanWishes wishes = new PlanWishes(Set.of(), asked.sports(), asked.easy(), asked.apart(), false, asked.never(), asked.runs());
            return new PlanAnswers(userId, reasonOf(gym), null, null, List.copyOf(days), sports, plan.getSportName(), null,
                    PlanSplit.MYONO, null, null, null, wishes, null, shape);
        });
    }

    private Optional<MacroCycle> over(UUID userId, UUID planId, AthleteNow now) {
        return plans.findByIdAndUserId(planId, userId).filter(plan -> plan.getKind() == PlanKind.GENERATED && !plan.isRaceBlock()
                && !plan.isOpenEnded() && plan.getPurposes().equals(Set.of(PlanPurpose.IMPROVE_SPORT))
                && (plan.getStatus() == CycleStatus.ACTIVE || plan.getStatus() == CycleStatus.FINISHED)
                && plan.getRaceOn().isBefore(now.today()) && !sportsOf(plan).isEmpty());
    }

    private static int weeksOf(MacroCycle plan) {
        return (int) Math.ceil((ChronoUnit.DAYS.between(plan.getStartedOn(), plan.getRaceOn()) + 1) / 7.0);
    }

    /** The sports of the plan, the main one first. */
    private static List<SportType> sportsOf(MacroCycle plan) {
        DisciplineMix mix = plan.disciplineMix();
        if (mix.isMixed()) {
            return mix.parts().stream().map(DisciplineMix.Part::sport).toList();
        }
        return plan.getDiscipline() != null ? List.of(plan.getDiscipline())
                : plan.getSportName() != null ? List.of(SportType.OTHER) : List.of();
    }

    /** The reason the gym was asked with; a plan from before it was kept is for staying fit. */
    private static PlanReason reasonOf(GymBrief gym) {
        return gym == null ? PlanReason.FIT : gym.focus() == GymFocus.STRENGTH ? PlanReason.STRONGER
                : gym.focus() == GymFocus.FAT_LOSS ? PlanReason.LEANER : PlanReason.FIT;
    }

    private List<String> exercisesOf(UUID userId, UUID planId) {
        List<UUID> ids = cards.ofPlan(userId, planId).stream().map(MacroCycleCard::getPlanId).distinct().toList();
        return ids.isEmpty() ? List.of() : schedules.findByUserIdAndIdIn(userId, ids).stream()
                .flatMap(card -> card.getExercises().stream()).map(TrainingPlanExercise::getCatalogId).filter(Objects::nonNull)
                .distinct().toList();
    }

    private static String kg(BigDecimal value, Locale locale) {
        return SetDescription.kg(value, locale) + " kg";
    }
}
