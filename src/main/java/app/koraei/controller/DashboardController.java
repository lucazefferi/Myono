package app.koraei.controller;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import app.koraei.security.CurrentUser;
import app.koraei.security.CurrentUserProvider;
import app.koraei.dto.ActivitySummary;
import app.koraei.dto.AthleteProfile;
import app.koraei.dto.AthleteDiscipline;
import app.koraei.dto.DashboardSummary;
import app.koraei.dto.MemoryEntry;
import app.koraei.model.AthleteGoal;
import app.koraei.model.SportType;
import app.koraei.service.ChatHistoryService;
import app.koraei.service.DashboardService;
import app.koraei.service.HeartRateZoneCalculator;
import app.koraei.service.MemoryService;
import app.koraei.service.NutritionService;
import app.koraei.service.NutritionTargets;
import app.koraei.service.UserService;
import app.koraei.service.TrainingPlanService;
import app.koraei.service.WorkoutSessionService;
import app.koraei.service.strava.StravaProperties;

/**
 * The landing page after sign-in (RF-09).
 *
 * <p>Everything shown here comes from one cached call, which is what keeps the page inside the
 * 300 ms budget even as an athlete's history grows (spec NFR-P1).
 */
@Controller
public class DashboardController {

    private final DashboardService dashboard;
    private final ChatHistoryService chatHistory;
    private final MemoryService memory;
    private final HeartRateZoneCalculator zones;
    private final NutritionService nutrition;
    private final NutritionTargets nutritionTargets;
    private final UserService users;
    private final TrainingPlanService plans;
    private final WorkoutSessionService workouts;
    private final StravaProperties stravaProperties;
    private final CurrentUserProvider currentUserProvider;
    private final CurrentAthlete athlete;

    /** As long as a question the chat would accept, so a link cannot smuggle in more. */
    private static final int MAX_PREFILLED_QUESTION = 2000;

    public DashboardController(
            DashboardService dashboard,
            ChatHistoryService chatHistory,
            MemoryService memory,
            HeartRateZoneCalculator zones,
            NutritionService nutrition,
            NutritionTargets nutritionTargets,
            UserService users,
            TrainingPlanService plans,
            WorkoutSessionService workouts,
            StravaProperties stravaProperties,
            CurrentUserProvider currentUserProvider,
            CurrentAthlete athlete) {
        this.dashboard = dashboard;
        this.chatHistory = chatHistory;
        this.memory = memory;
        this.zones = zones;
        this.nutrition = nutrition;
        this.nutritionTargets = nutritionTargets;
        this.users = users;
        this.plans = plans;
        this.workouts = workouts;
        this.stravaProperties = stravaProperties;
        this.currentUserProvider = currentUserProvider;
        this.athlete = athlete;
    }

    /**
     * Renders the whole application.
     *
     * <p>Each embedded section is the same fragment its standalone route uses, so this method's
     * job is simply to supply what those fragments expect. The dashboard figures come from one
     * cached call; the chat thread and job list are cheap reads.
     */
    @GetMapping({"/", "/dashboard"})
    public String dashboard(
            @RequestParam(name = "ask", required = false) String ask, Model model) {
        CurrentUser user = currentUserProvider.get();

        // A question carried in from another page - the Tracker's "ask the coach about this
        // workout" - lands in the input already typed, for the athlete to send or edit. Not sent
        // automatically: arriving on a page that has already spent a billed call on your behalf,
        // for a question you have not read, is not something a link should be able to do.
        // Rendered with th:value, so it is escaped like any other request parameter, and cut to
        // the same length the chat itself accepts.
        model.addAttribute("ask", ask == null ? null
                : ask.strip().substring(0, Math.min(ask.strip().length(), MAX_PREFILLED_QUESTION)));
        UUID conversation = chatHistory.mostRecentConversationId(user.id()).orElse(null);

        model.addAttribute("displayName", user.displayName());
        DashboardSummary summary = dashboard.summaryFor(user.id());
        model.addAttribute("summary", summary);

        // Last-session card. The zone is derived from the athlete's own maximum rather than stored,
        // so correcting the maximum on the profile corrects every zone figure at once; without a
        // maximum there is no zone and the card shows the bpm alone.
        ActivitySummary last = summary.recentActivities().isEmpty()
                ? null : summary.recentActivities().get(0);
        model.addAttribute("lastSession", last);
        model.addAttribute("lastSessionZone", last == null ? null : zoneFor(last));
        // The memory list, read once. The page shows all of it lower down and needs the newest
        // insight for the card above, and those used to be two queries over the same rows.
        List<MemoryEntry> memories = memory.listAll(user.id());
        // The observation the nightly job already wrote: read, never generated, so looking at the
        // dashboard never costs a billed call.
        model.addAttribute("lastSessionInsight",
                memory.latestInsightIn(memories).map(MemoryEntry::content).orElse(null));

        // The fourth tile in the load grid: what today actually cost, as base + training rather
        // than one opaque number. The grid had three tiles and a hole where this one belongs, and an
        // athlete cannot act on "2480 kcal" without knowing which part of it they earned.
        //
        // Resting metabolism, not the energy target, so the training is not counted twice: the
        // target already has an activity factor folded into it. Today's training comes from the
        // activities themselves - the watch's own figure, never an estimate of ours - so a day with
        // no imported workout shows the base alone, which is the truth.
        Integer baseKcal = athlete.profile().map(nutritionTargets::restingKcal).orElse(null);
        int trainedKcal = summary.recentActivities().stream()
                .filter(activity -> activity.calories() != null
                        && activity.startTime() != null
                        && activity.startTime().atZone(ZoneOffset.UTC).toLocalDate()
                                .equals(LocalDate.now(ZoneOffset.UTC)))
                .mapToInt(ActivitySummary::calories)
                .sum();
        model.addAttribute("baseKcal", baseKcal);
        model.addAttribute("trainedKcal", trainedKcal);

        // Coach section.
        model.addAttribute("conversationId", conversation);
        model.addAttribute("messages",
                conversation == null ? List.of() : chatHistory.messagesOf(conversation, user.id()));
        model.addAttribute("chatDays",
                conversation == null ? List.of() : chatHistory.daysOf(conversation, user.id()));

        // Gym routine. Shown only to athletes who said they train it: that is what the
        // disciplines on the profile decide, and a card about weights is noise to a swimmer.
        // Someone who already has a routine keeps seeing it even if they later untick the
        // discipline — hiding the thing they made would look like it had been deleted.
        List<AthleteDiscipline> disciplines = users.getDisciplines(user.id());
        var recentPlans = plans.recent(user.id());
        boolean trainsInGym = disciplines.stream()
                .anyMatch(d -> d.sport() == SportType.STRENGTH || d.sport() == SportType.TRAINING);

        // The goals page decides which areas of the dashboard are switched on. Ticking "bodybuilding"
        // is how an athlete says the gym card is for them, and leaving the weight group empty is how
        // they say the nutrition monitor is not.
        //
        // Two rules keep that from being annoying. An athlete who has set no goals at all sees
        // everything - they have not chosen yet, and an empty dashboard is a worse first impression
        // than a busy one. And nothing already in use is ever hidden: a schedule they built or a meal
        // they logged today keeps its card whatever the checkboxes say, because hiding something
        // somebody made looks exactly like deleting it.
        Set<AthleteGoal.Category> chosen = users.getGoals(user.id()).stream()
                .map(AthleteGoal::category)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(AthleteGoal.Category.class)));
        boolean nothingChosenYet = chosen.isEmpty();

        model.addAttribute("plans", recentPlans);
        model.addAttribute("planCount", plans.count(user.id()));
        // How many workouts have actually been logged, so the card can offer the history -
        // the only route to the notes an athlete writes mid-workout and the coach's analysis.
        long workoutCount = workouts.count(user.id());
        model.addAttribute("workoutCount", workoutCount);
        model.addAttribute("showPlan", nothingChosenYet || chosen.contains(AthleteGoal.Category.GYM)
                || trainsInGym || !recentPlans.isEmpty() || workoutCount > 0);

        // Nutrition monitor. Targets come from the profile rather than a stored setting, so the
        // card works the day it ships and cannot disagree with a weight the athlete just corrected.
        var today = nutrition.today(user.id());
        model.addAttribute("nutrition", today);
        model.addAttribute("nutritionEstimateAvailable", nutrition.isEstimateAvailable());
        // On when a weight goal is ticked, or when the athlete is already using it - a meal logged
        // today or ceilings they set themselves both say the card is theirs.
        model.addAttribute("showNutrition", nothingChosenYet
                || chosen.contains(AthleteGoal.Category.WEIGHT)
                || !today.entries().isEmpty() || today.targets().custom());
        // What the card's edit form needs: the athlete's own ceilings to fill the boxes, and the
        // untouched estimate to show as each placeholder - so they can see what they are replacing.
        model.addAttribute("nutritionEstimate", nutrition.estimatedTargets(user.id()));
        model.addAttribute("macroTargets", users.getMacroTargets(user.id()));

        // Strava card. It was reachable only from /import, and nothing in the interface
        // links to /import - the hamburger points at /dashboard#import - so the only way to
        // find the one button that connects an account was to type the URL by hand.
        model.addAttribute("stravaEnabled", stravaProperties.enabled());
        model.addAttribute("stravaConnection", athlete.stravaConnection());
        // The dashboard embeds the memory fragment, so it has to supply what that
        // fragment reads. Kept here rather than in the fragment because a fragment
        // that fetches its own data is a fragment you cannot reuse.
        model.addAttribute("memories", memories);

        return "dashboard/index";
    }

    /**
     * Which zone the session's average heart rate sat in, or null when it cannot be said.
     *
     * <p>Needs the athlete's maximum, which is either stored or estimated from their date of birth.
     * With neither, there is no honest answer and the card shows the bpm without a zone rather than
     * a zone computed from a guess.
     */
    private Integer zoneFor(ActivitySummary session) {
        Integer maxHr = athlete.profile().map(AthleteProfile::effectiveMaxHr).orElse(null);
        return maxHr == null ? null : session.zoneOf(zones.zoneBounds(maxHr));
    }
}
