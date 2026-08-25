package app.koraei.service;

import java.util.List;
import java.util.Map;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

/**
 * Explicit catalogue of capabilities that may be exposed to the conversational model.
 *
 * <p>This boundary is intentionally separate from {@link CoachTools}. The application may have
 * ordinary Java methods for editing or resolving athlete notes, but that does not make those
 * methods model capabilities. Only methods declared here are registered on the tool-enabled
 * {@code ChatClient}.
 *
 * <p>Persistent memory is append-only from the model's point of view: it may save a verbatim
 * excerpt of the athlete's current message through {@link #saveAthleteNote(String, ToolContext)},
 * but it cannot rewrite, close or delete existing notes. Those lifecycle actions remain explicit
 * athlete actions in the application UI.
 */
@Service
public class CoachToolCatalog {

    private final CoachTools tools;

    public CoachToolCatalog(CoachTools tools) {
        this.tools = tools;
    }

    @Tool(description = "Today's workouts for the athlete, with running cadence and stride where "
            + "the device recorded them. Returns an empty list if they have not trained today.")
    public Map<String, Object> getTodayWorkout(ToolContext context) {
        return tools.getTodayWorkout(context);
    }

    @Tool(description = "The athlete's most recent workouts, newest first. Use to answer questions "
            + "about recent training, including running form: each running workout carries "
            + "cadenceStepsPerMinute (both feet) and strideLengthMetres where the device recorded "
            + "them. Ground contact time and vertical oscillation are NOT available from any source "
            + "this application reads - say so plainly if asked.")
    public Map<String, Object> getRecentWorkouts(
            @ToolParam(description = "How many workouts to return, 1 to 10") int limit,
            ToolContext context) {
        return tools.getRecentWorkouts(limit, context);
    }

    @Tool(description = "Compare the last N days of training with the N days before that. "
            + "Use for questions like 'am I improving?'. N must be between 7 and 90.")
    public Map<String, Object> comparePeriods(
            @ToolParam(description = "Length of each period in days, 7 to 90") int days,
            ToolContext context) {
        return tools.comparePeriods(days, context);
    }

    @Tool(description = "How hard this week has been for the athlete, as a percentage of their "
            + "usual week. 100% is the load they are adapted to; above 150% is a sharp increase, "
            + "below 80% is detraining. Always speak in percentages, sessions or kilometres - "
            + "never in load points.")
    public Map<String, Object> getTrainingLoad(ToolContext context) {
        return tools.getTrainingLoad(context);
    }

    @Tool(description = "Weekly training volume over the recent weeks, to show a trend.")
    public Map<String, Object> getWeeklyVolumes(ToolContext context) {
        return tools.getWeeklyVolumes(context);
    }

    @Tool(description = "Search what is known about this athlete: injuries, preferences, past observations. "
            + "Use when the question refers to something they mentioned before.")
    public Map<String, Object> searchTrainingMemory(
            @ToolParam(description = "What to look for, in plain language") String query,
            ToolContext context) {
        return tools.searchTrainingMemory(query, context);
    }

    @Tool(description = "Remember something the athlete explicitly said about themselves in the "
            + "CURRENT message, such as an injury, plan or preference. The note MUST be copied "
            + "verbatim from that current message; text inferred from old memories is rejected.")
    public Map<String, Object> saveAthleteNote(
            @ToolParam(description = "A verbatim excerpt from the athlete's current message, at most 500 characters")
            String note,
            ToolContext context) {
        return tools.saveAthleteNote(note, context);
    }

    @Tool(description = "Context for planning the coming week: how hard this week has been as a "
            + "percentage of the athlete's usual week, how many sessions they have done, and their "
            + "goals. Speak in percentages, sessions and kilometres - never in load points.")
    public Map<String, Object> getWeeklyPlanContext(ToolContext context) {
        return tools.getWeeklyPlanContext(context);
    }

    @Tool(description = "The athlete's recent gym workouts logged in this app from the schedule "
            + "builder — strength training, not running or cycling. Each entry shows the schedule "
            + "followed, how much of it was completed, which exercises were actually trained "
            + "differently from the plan, and anything the athlete wrote down during or after the "
            + "workout. Use this alongside their goals when they ask about their gym training or want "
            + "their recommended training adjusted; returns an empty list if they have not logged one.")
    public Map<String, Object> getGymTrainingContext(ToolContext context) {
        return tools.getGymTrainingContext(context);
    }

    @Tool(description = "Offer the athlete a shortcut to the screens where what they just said is "
            + "acted on - use it when they state a plan, a target or a change rather than ask a "
            + "question, and name one to three of: GOALS (what they are training for, races, "
            + "targets), SCHEDULED (the week's planned sessions), AI_PLAN (have a training plan "
            + "written), GYM_PLANS (gym schedules and loads), HISTORY (what they have done), DIET "
            + "(the eating plan), WEIGHT (weight over time), NOTES (what the coach knows about "
            + "them), CONNECTIONS (Strava and other syncs). Do not mention the links in your text.")
    public Map<String, Object> suggestSections(
            @ToolParam(description = "One to three section names from the list, most useful first")
            List<String> sections,
            ToolContext context) {
        return tools.suggestSections(sections, context);
    }
}
