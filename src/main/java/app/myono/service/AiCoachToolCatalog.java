package app.myono.service;

import java.util.List;
import java.util.Map;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

/**
 * Explicit AI capability catalogue exposed to the conversational model.
 *
 * <p>This boundary is intentionally separate from {@link CoachTools}. The application may have
 * ordinary Java methods for editing or resolving athlete notes, but that does not make those
 * methods model capabilities. Only methods declared here are registered on the tool-enabled
 * {@code ChatClient}.
 *
 * <p>Every write is a proposal the athlete confirms ({@code CoachPendingActions}), applied with the service the page
 * uses. A note can be proposed closed or rewritten (04/11), an injury healed, a pain removed: never deleted - the
 * model never receives a delete capability, for notes, plans, cards, races or activities (S-100, DA-FARE §54). The
 * second round ({@link CoachGestures}, 04/11) moves a date, reopens or changes a session, pauses or closes a plan,
 * records a workout and changes the exercises of a card - removing one exercise is an edit of the card, which stays.
 * The server owns identity, the evidence in the current message and every validation.
 */
@Service
public class AiCoachToolCatalog {

    private final CoachTools tools;
    private final CoachOperations operations;
    private final CoachLongView longView;
    private final CoachGestures gestures;

    public AiCoachToolCatalog(CoachTools tools, CoachOperations operations, CoachLongView longView,
            CoachGestures gestures) {
        this.tools = tools;
        this.operations = operations;
        this.longView = longView;
        this.gestures = gestures;
    }

    @Tool(description = "Today's workouts for the athlete, with every figure the workout page "
            + "charts where the device recorded it - heart rate, pace, cadence and stride, power, "
            + "climb - and their laps when the watch marked more than one. Returns an empty list "
            + "if they have not trained today.")
    public Map<String, Object> getTodayWorkout(ToolContext context) {
        requireAthlete(context);
        return tools.getTodayWorkout(context);
    }

    @Tool(description = "The athlete's most recent workouts, newest first. Use to answer questions "
            + "about recent training, including running form: each workout carries every figure "
            + "the workout page charts where the device recorded it - average and maximum heart "
            + "rate, pace, cadenceStepsPerMinute (both feet) and strideLengthMetres for the sports "
            + "on foot, avgCadenceRpm on a bike, average and maximum power, elevationGainMetres - "
            + "lapCount when the watch marked laps (read them with getWorkoutLaps), and runningForm - "
            + "ground contact time, vertical oscillation and vertical ratio - when the watch measured "
            + "them. For older workouts use getWorkoutsBetween; to read ONE workout from the inside "
            + "use getWorkoutAnalysis.")
    public Map<String, Object> getRecentWorkouts(
            @ToolParam(description = "How many workouts to return, 1 to 10") int limit,
            ToolContext context) {
        requireAthlete(context);
        return tools.getRecentWorkouts(limit, context);
    }

    @Tool(description = "The laps of the athlete's workouts on one day, in their own time zone: the "
            + "time, distance and pace of each lap as the watch marked it, and the fastest and the "
            + "slowest full lap, already computed. Use for questions about how a past session went "
            + "lap by lap - intervals, pacing, a fade at the end. Today's workouts already carry "
            + "their laps in getTodayWorkout; getRecentWorkouts says how many laps each one has.")
    public Map<String, Object> getWorkoutLaps(
            @ToolParam(description = "The day, as yyyy-MM-dd") String date,
            ToolContext context) {
        requireAthlete(context);
        return tools.getWorkoutLaps(date, context);
    }

    @Tool(description = "ONE day's workouts read from the inside, for any question about how a workout "
            + "went or when the athlete sends its screenshots or file: every figure of the workout, its laps, "
            + "the time in each heart-rate zone, the running form averages (ground contact, vertical "
            + "oscillation and ratio), and the workout cut into equal stretches of time with the pace, heart "
            + "rate, cadence and form of each, the first half against the second and the aerobic decoupling. "
            + "And gymSessions: the gym workouts logged in this app that day, every exercise with the sets done as "
            + "kg×reps and the rest, up to six months back - use it for 'com'è andata la palestra di martedì?' or "
            + "a strength test's loads. Everything is computed: read it all before answering, and quote it.")
    public Map<String, Object> getWorkoutAnalysis(
            @ToolParam(description = "The day, as yyyy-MM-dd") String date,
            ToolContext context) {
        requireAthlete(context);
        return tools.getWorkoutAnalysis(date, context);
    }

    @Tool(description = "Any period of the athlete's training: periodTotals, the totals and averages of "
            + "EVERY workout in it by discipline (sessions, km, moving time, pace, average and maximum "
            + "heart rate, cadence, average and maximum power, climb), counted by the server; and the "
            + "workouts themselves, at most 15, with every figure the workout page charts: the NEWEST of the "
            + "period first, or with oldestFirst true the oldest - only for a question about how they began. "
            + "Use it whenever the athlete names a period: 'negli ultimi 3 mesi' (lastMonths=3), 'da "
            + "marzo a maggio' or 'un anno fa' (from and to as dates), 'a ottobre' - and quote "
            + "periodTotals, never an average you computed from the listed workouts. And when they say "
            + "yes to looking further back than SIX MONTHS: from empty (their first workout on record) "
            + "to the day SIX MONTHS starts - their first runs, 'com'era la mia cadenza quando ho "
            + "iniziato?', are read this way, with oldestFirst true, once they have said yes. 'more' true "
            + "means the list is "
            + "cut: the totals still count everything.")
    public Map<String, Object> getWorkoutsBetween(
            @ToolParam(description = "First day, yyyy-MM-dd; empty for the first workout on record",
                    required = false) String from,
            @ToolParam(description = "Last day, yyyy-MM-dd; empty for today", required = false) String to,
            @ToolParam(description = "RUNNING, TRAIL, WALKING, HIKING, CYCLING, SWIMMING or STRENGTH; "
                    + "empty for every sport", required = false) String sport,
            @ToolParam(description = "The last N months up to today, 1 to 36, for 'negli ultimi N mesi'; "
                    + "when given, from and to are ignored", required = false) Integer lastMonths,
            @ToolParam(description = "true to list the period's FIRST workouts, for 'quando ho iniziato', "
                    + "'com'ero all'inizio'; empty or false for the newest", required = false) Boolean oldestFirst,
            ToolContext context) {
        requireAthlete(context);
        return tools.getWorkoutsBetween(from, to, sport, lastMonths, oldestFirst, context);
    }

    @Tool(description = "Compare the last N days of training with the N days before that: every "
            + "workout of each period, one row per discipline, and the running pace compared on its "
            + "own. Use for questions like 'am I improving?'. N must be between 7 and 90.")
    public Map<String, Object> comparePeriods(
            @ToolParam(description = "Length of each period in days, 7 to 90") int days,
            ToolContext context) {
        requireAthlete(context);
        return tools.comparePeriods(days, context);
    }

    @Tool(description = "How hard this week has been for the athlete, as a percentage of their "
            + "usual week. 100% is the load they are adapted to; above 150% is a sharp increase, "
            + "below 80% is detraining. Always speak in percentages, sessions or kilometres - "
            + "never in load points.")
    public Map<String, Object> getTrainingLoad(ToolContext context) {
        requireAthlete(context);
        return tools.getTrainingLoad(context);
    }

    @Tool(description = "Weekly training volume over the recent weeks, to show a trend.")
    public Map<String, Object> getWeeklyVolumes(ToolContext context) {
        requireAthlete(context);
        return tools.getWeeklyVolumes(context);
    }

    @Tool(description = "Search what is known about this athlete: injuries, preferences, past observations, "
            + "what they wrote in check-ups and session notes, summaries of past conversations. Call it BEFORE "
            + "saying you do not have something they may have told you: your context lists only the newest "
            + "thirty notes.")
    public Map<String, Object> searchTrainingMemory(
            @ToolParam(description = "What to look for, in plain language") String query,
            ToolContext context) {
        requireAthlete(context);
        return tools.searchTrainingMemory(query, context);
    }

    @Tool(description = "Context for planning the coming week: how hard this week has been as a "
            + "percentage of the athlete's usual week, how many sessions they have done, and their "
            + "goals. Speak in percentages, sessions and kilometres - never in load points.")
    public Map<String, Object> getWeeklyPlanContext(ToolContext context) {
        requireAthlete(context);
        return tools.getWeeklyPlanContext(context);
    }

    @Tool(description = "The athlete's recent gym workouts logged in this app from the schedule "
            + "builder — strength training, not running or cycling. Each entry shows the schedule "
            + "followed, how much of it was completed, which exercises were actually trained "
            + "differently from the plan, and anything the athlete wrote down during or after the "
            + "workout. Use this alongside their goals when they ask about their gym training or want "
            + "their recommended training adjusted; returns an empty list if they have not logged one.")
    public Map<String, Object> getGymTrainingContext(ToolContext context) {
        requireAthlete(context);
        return tools.getGymTrainingContext(context);
    }

    @Tool(description = "The athlete's nutrition context on demand: today's meals and targets, "
            + "totals for the previous seven days, and the current written diet plan. Use only "
            + "when nutrition is relevant; today's compact totals are already in the base context.")
    public Map<String, Object> getNutritionContext(ToolContext context) {
        requireAthlete(context);
        return operations.getNutritionContext(context);
    }

    @Tool(description = "What the athlete has actually scheduled: open sessions through the end "
            + "of next week and recently missed sessions. Use before proposing dates or claiming "
            + "that a day is free.")
    public Map<String, Object> getPlannedTraining(ToolContext context) {
        requireAthlete(context);
        return operations.getPlannedTraining(context);
    }

    @Tool(description = "ONE of the athlete's schedules (gym or blocks), whoever wrote it - the coach, the athlete by "
            + "hand, or a photo - read in full by the server: every exercise with its sets, reps, loads and rests, the "
            + "note in the schedule, what each exercise has done in the last sessions (top set, volume, rests, trend "
            + "rising/steady/stalled/falling, all computed by the server), the notes the athlete wrote under each "
            + "exercise while training and at the end of the session, and which body regions it loads and how heavy. "
            + "Use it whenever a planned session has a planId and you need what is in it; never say you have no "
            + "information about a schedule without calling this first.")
    public Map<String, Object> getSchedule(
            @ToolParam(description = "The planId of the schedule, as getPlannedTraining or the context gave it")
            String planId, ToolContext context) {
        requireAthlete(context);
        return operations.getSchedule(planId, context);
    }

    @Tool(description = "Propose changing the load of ONE exercise of ONE schedule, for the athlete to confirm; never "
            + "changed by this call. Use it when the server's trend for that exercise (getSchedule, or TODAY AND "
            + "TOMORROW) says stalled, falling or rising and a change is warranted. Every set changes in proportion, "
            + "so a pyramid stays a pyramid. At most 15% away from today's top load. After proposing, show the "
            + "returned summary and ask them to confirm.")
    public Map<String, Object> proposeLoadChange(
            @ToolParam(description = "The planId of the schedule") String planId,
            @ToolParam(description = "The exercise exactly as it is named in the schedule") String exerciseName,
            @ToolParam(description = "The new top load in kg, e.g. '72.5'") String kg,
            ToolContext context) {
        requireAthlete(context);
        return operations.proposeLoadChange(planId, exerciseName, kg, context);
    }

    @Tool(description = "The athlete's existing gym cards, at most the ten most recently changed, "
            + "with exercises, sets and athlete-authored loads. Use before proposing another card "
            + "or discussing changes to an existing one.")
    public Map<String, Object> getGymPlans(ToolContext context) {
        requireAthlete(context);
        return operations.getGymPlans(context);
    }

    // The long view (contesto del coach, passo 3, 25/09): what the prompt does not carry and no other
    // tool reads. Each answers for the athlete in the context only, with a ceiling; see CoachLongView.

    @Tool(description = "The athlete's personal records by area (run distances, gym lifts, Hyrox, "
            + "swim) and their last ten past races and tests with the result they wrote and, in "
            + "workoutRecordedForIt, the workout their watch recorded for the race, with every figure "
            + "the charts show. Use for questions about progress, form compared with a past race, or "
            + "what a target time should be. With exerciseName, only the gym record of that exercise, "
            + "matched by the server in Italian and English: match 'exact' is the one asked; 'similar' "
            + "is NOT the one asked - say sayFirst before anything else and never present it as the one "
            + "asked; 'none' lists gymRecordNames: if one of them means the same exercise in other "
            + "words, call again with that name, otherwise say there is no record for it.")
    public Map<String, Object> getRecordsAndRaces(
            @ToolParam(description = "One gym exercise as the athlete calls it, e.g. 'panca piana' or "
                    + "'bench press'; null for every record and the past races", required = false)
            String exerciseName,
            ToolContext context) {
        requireAthlete(context);
        return longView.getRecordsAndRaces(exerciseName, context);
    }

    @Tool(description = "The athlete's daily check-ups over the last 7, 30 or 90 days: sleep, "
            + "fatigue, soreness and where, stress, motivation, and their own words. Only the "
            + "latest is in the base context; use this for how the weeks have gone.")
    public Map<String, Object> getCheckInHistory(
            @ToolParam(description = "7, 30 or 90") int days,
            ToolContext context) {
        requireAthlete(context);
        return longView.getCheckInHistory(days, context);
    }

    @Tool(description = "The athlete's injuries, newest first, including the healed ones with the "
            + "day they healed. Only the open ones are in the base context; use this when a past "
            + "injury could matter or keeps coming back.")
    public Map<String, Object> getInjuryHistory(ToolContext context) {
        requireAthlete(context);
        return longView.getInjuryHistory(context);
    }

    // The window comes from the constants, so the sentence cannot drift from what is read: until
    // 04/10 it said "the last six months" and the tool read 120 days, at most the latest 40.
    @Tool(description = "The athlete's weigh-ins, one by one, oldest first: "
            + "the last " + WeightLogService.DAYS_ON_CHART + " days, at most the "
            + WeightLogService.MOST_POINTS + " most recent. The base context has only the trend over "
            + "six months; use this when the question is about how their weight has moved.")
    public Map<String, Object> getWeightHistory(ToolContext context) {
        requireAthlete(context);
        return longView.getWeightHistory(context);
    }

    @Tool(description = "The athlete's open preparation block towards a race: the goal, the race "
            + "date, every week with its phase and deload, the current week, and what the athlete "
            + "said about past weeks. Use for questions about their programme or where they are in it.")
    public Map<String, Object> getPreparationBlock(ToolContext context) {
        requireAthlete(context);
        return longView.getPreparationBlock(context);
    }

    @Tool(description = "Prepare, but DO NOT execute, changes to goals, target weight or weekly "
            + "discipline targets. The server validates and stores the complete future snapshot, "
            + "then returns an exact summary that MUST be shown to the athlete with a request for "
            + "explicit confirmation. Null fields mean keep the current value. Use only after the "
            + "athlete states concrete desired future values; a question about whether or what can "
            + "be changed is informational and MUST NOT call this tool.")
    public Map<String, Object> proposeGoalChanges(
            @ToolParam(description = "Complete desired goal ids, or null to keep current goals",
                    required = false)
            List<String> goalIds,
            @ToolParam(description = "Target kg as a decimal, KEEP/null to preserve, or CLEAR to "
                    + "remove it", required = false)
            String targetWeightKg,
            @ToolParam(description = "Only discipline rows to change. Each row has sport, optional "
                    + "weeklyKm, optional weeklySessions, and selected=false to remove it",
                    required = false)
            List<CoachOperations.DisciplineTarget> disciplineChanges,
            ToolContext context) {
        requireAthlete(context);
        return operations.proposeGoalChanges(
                goalIds, targetWeightKg, disciplineChanges, context);
    }

    @Tool(description = "Generate exact new gym cards as a draft, with exercises, reps and rests "
            + "but never starting weights. Nothing is saved to the athlete's cards yet. Return the "
            + "server summary, show it clearly, and ask for explicit confirmation. Use only for a "
            + "concrete request to create cards, never for a question about available capabilities. "
            + "The cards are designed by a separate coach that knows the athlete's profile but NOT this "
            + "conversation: everything the athlete asked about the cards must go in 'request'.")
    public Map<String, Object> proposeGymPlans(
            @ToolParam(description = "Number of gym sessions a week, 1 to 7") int days,
            @ToolParam(description = "Minutes per session if the athlete said them: 30, 45, 60, 75 or 90",
                    required = false) Integer minutes,
            @ToolParam(description = "Where they train, if the athlete said it: full_gym, basic_gym, "
                    + "home_dumbbells or bodyweight", required = false) String place,
            @ToolParam(description = "Everything the athlete asked about these cards, in their own words and "
                    + "language: goal, split, muscles to add or leave out, exercises wanted or refused, equipment. "
                    + "At most 300 characters. Never invent anything they did not say.", required = false)
            String request,
            ToolContext context) {
        requireAthlete(context);
        return operations.proposeGymPlans(days, minutes, place, request, context);
    }

    @Tool(description = "Propose ONE concrete change to a single planned session of THIS WEEK OR "
            + "NEXT WEEK (Monday to Sunday), for the athlete to confirm - never applied by this call. "
            + "Use it for 'annulla la seduta di pesi di oggi', 'sposta la corsa a giovedì', "
            + "'aggiungi una corsa sabato', and on a Sunday evening for tomorrow's sessions too. Call "
            + "getPlannedTraining first to read the sessions and their ids. action is CANCEL (skip a "
            + "session, reversible), MOVE (to another day of THE SAME Monday-to-Sunday week as the "
            + "session) or ADD (a new session). sessionId is required for CANCEL and MOVE; isoDate "
            + "(YYYY-MM-DD, from today to the Sunday of next week) for MOVE and ADD; sport (RUNNING, TRAIL, WALKING, STRENGTH, HIKING, SWIMMING, HYROX, OCR or CROSSFIT) for ADD; km only for a "
            + "distance sport on ADD, else null. This never changes their recurring weekly targets - "
            + "for those use proposeGoalChanges. Several changes asked in one message ('sposta la palestra a domani e "
            + "annulla la corsa di domani') are one call each, in the same turn; to MOVE a session onto a day whose "
            + "session they asked to cancel, CANCEL that one first. When THEY asked for this exact change, pass askedWith:"
            + " the server then applies it when your turn ends and shows it with an Undo button. When it is your idea,"
            + " or several changes together, leave askedWith out: the change waits until they confirm, and the"
            + " application applies it - there is nothing for you to call.")
    public Map<String, Object> proposePlannedSessionChange(
            @ToolParam(description = "CANCEL, MOVE or ADD") String action,
            @ToolParam(description = "Session id from getPlannedTraining, for CANCEL and MOVE", required = false)
            String sessionId,
            @ToolParam(description = "Target day YYYY-MM-DD, from today to the Sunday of next week, for MOVE and ADD", required = false)
            String isoDate,
            @ToolParam(description = "RUNNING, TRAIL, WALKING, STRENGTH, HIKING, SWIMMING, HYROX, OCR or CROSSFIT, for ADD", required = false)
            String sport,
            @ToolParam(description = "Distance in km for a distance sport on ADD, else null", required = false)
            String km,
            @ToolParam(description = "Only when the athlete asked for this change themselves: the few words of THIS"
                    + " message in which they ask for it, copied exactly ('sposta la corsa a giovedì'). Leave it out when"
                    + " you suggest it, or when they only answer a question of yours", required = false)
            String askedWith,
            ToolContext context) {
        requireAthlete(context);
        return operations.proposePlannedSessionChange(action, sessionId, isoDate, sport, km, askedWith, context);
    }

    @Tool(description = "Rearrange THE REST OF THIS WEEK, or THE WHOLE OF NEXT WEEK, in one "
            + "proposal, for the athlete to confirm - never applied by this call. Use it when they "
            + "cannot train on a day ('oggi non riesco', 'giovedi' lavoro fino a tardi'), when they "
            + "do not want one discipline on a day ('domenica niente palestra': disciplineOffDays), when they "
            + "ask to move a session onto a day that already has one they keep (if they ask to cancel that one too, use "
            + "proposePlannedSessionChange instead: CANCEL it, then MOVE), or when they ask you to "
            + "reshuffle the week. Pass only what happened: the days they cannot train, the days without a "
            + "discipline, and - if "
            + "they asked for a session on a precise day - that session's id from getPlannedTraining "
            + "and the day. The days you pass say which week: all of them in this week, or all of "
            + "them in next week (Monday to Sunday), never both in one call. "
            + "The server computes the whole week: it keeps running and gym on separate days when "
            + "that is their rule, never puts two hard days in a row, shortens or drops the cheapest "
            + "sessions first and protects intervals and the long run. Do NOT compute a schedule "
            + "yourself and do not chain single moves instead. Show the returned summary and ask "
            + "them to confirm; it is written only when they confirm in their next message, by the "
            + "application. If the status is not_possible, say that their week has no room for it with "
            + "the choices they made in 'Organizza' and ask which they would rather change - never how "
            + "the week is computed. If it is plan_does_not_fit, a key session of their plan "
            + "finds no day: send them to 'Riorganizza la settimana' on the home, where they choose "
            + "the solution. If it is pin_not_possible, the session they asked for cannot go on that day: do what it "
            + "says and propose nothing. If it is asks_first, ask the question it gives and propose nothing; call it "
            + "again with their answer in alikeInARow. The week is computed exactly as that page computes it.")
    public Map<String, Object> proposeWeekRearrangement(
            @ToolParam(description = "Days they cannot train, YYYY-MM-DD, all in this week or all in next week; empty if none",
                    required = false)
            List<String> unavailableDates,
            @ToolParam(description = "Id of the session they asked to put on a precise day, or null",
                    required = false)
            String pinnedSessionId,
            @ToolParam(description = "The day for that session, YYYY-MM-DD, or null", required = false)
            String pinnedDate,
            @ToolParam(description = "Only after an asks_first reply, with their answer: true if two sessions of the same"
                    + " kind may go on consecutive days this time, false if not; null otherwise", required = false)
            Boolean alikeInARow,
            @ToolParam(description = "Days they do not want one discipline but can train otherwise, each"
                    + " YYYY-MM-DD:sport ('Sunday no gym' is 2026-11-15:strength), in the same week as the other days;"
                    + " empty if none", required = false)
            List<String> disciplineOffDays,
            ToolContext context) {
        requireAthlete(context);
        return operations.proposeWeekRearrangement(unavailableDates, pinnedSessionId, pinnedDate, alikeInARow,
                disciplineOffDays, context);
    }

    @Tool(description = "Propose putting the week back as it was before the last rearrangement "
            + "confirmed in THIS conversation, for the athlete to confirm. Use it only when they ask "
            + "to undo it ('rimetti com'era', 'annulla la riorganizzazione').")
    public Map<String, Object> proposeUndoRearrangement(ToolContext context) {
        requireAthlete(context);
        return operations.proposeUndoRearrangement(context);
    }

    @Tool(description = "Propose marking ONE dated event on the athlete's calendar - a race, a "
            + "timed test, coming back after a break, an operation - for the athlete to confirm; "
            + "never saved by this call. Use it whenever the athlete mentions something with a day "
            + "attached that is not an ordinary training session: 'domenica ho la mezza di Verona', "
            + "'il 12 ottobre mi opero al menisco', 'torno a correre lunedì'. Work out the calendar "
            + "date yourself from what they said and today's date, and pass it as isoDate "
            + "(YYYY-MM-DD, today or later). kind is RACE, TEST, RETURN, SURGERY or OTHER. title is "
            + "what THEY call it, in their own words. note is anything they added about it, or "
            + "null. sport is required for a RACE: the discipline THEY said or that its name says "
            + "('la mezza', 'la maratona' are RUNNING), one of RUNNING, TRAIL, STRENGTH, WALKING, HIKING, "
            + "SWIMMING, HYROX, OCR, CROSSFIT; if it is unclear, ask them which sport instead of guessing. "
            + "Do not invent a date you were not told: if the day is unclear, ask them for it "
            + "instead of calling this. After proposing, show the returned summary and ask them to "
            + "confirm; it is written only when they confirm in their next message, by the "
            + "application.")
    public Map<String, Object> proposeAthleteEvent(
            @ToolParam(description = "The day, YYYY-MM-DD, today or later") String isoDate,
            @ToolParam(description = "RACE, TEST, RETURN, SURGERY or OTHER") String kind,
            @ToolParam(description = "What the athlete calls it, in their own words") String title,
            @ToolParam(description = "Anything they added about it, or null", required = false)
            String note,
            @ToolParam(description = "For a RACE (required) or a TEST: RUNNING, TRAIL, STRENGTH, WALKING, HIKING, "
                    + "SWIMMING, HYROX, OCR or CROSSFIT, as the athlete said it; null otherwise", required = false)
            String sport,
            ToolContext context) {
        requireAthlete(context);
        return operations.proposeAthleteEvent(isoDate, kind, title, note, sport, context);
    }

    @Tool(description = "The history of ONE gym exercise, by name: the last two sessions it was "
            + "logged in (day, kg, reps), the heaviest load of the last sessions, and the change "
            + "between the last two, all computed by the server. Use it when the athlete asks how an "
            + "exercise is going or what to lift next; never guess a load from memory. The name is "
            + "matched by the server in Italian and English: match 'exact' is the one asked; 'similar' "
            + "is NOT the one asked - say sayFirst before anything else and never present it as the one "
            + "asked; 'none' lists athleteExercises: if one of them means the same exercise in other "
            + "words, call again with that name, otherwise say it is not on any schedule.")
    public Map<String, Object> getExerciseHistory(
            @ToolParam(description = "The exercise as the athlete calls it, e.g. 'panca piana'") String exerciseName,
            ToolContext context) {
        requireAthlete(context);
        return longView.getExerciseHistory(exerciseName, context);
    }

    @Tool(description = "Propose closing ONE of the athlete's own notes (from WHAT THE ATHLETE HAS "
            + "TOLD THE COACH), for the athlete to confirm; never closed by this call. Use it when "
            + "they say in the CURRENT message that what the note says no longer holds - a pain that "
            + "passed, a constraint that is gone. Never for a habit the server learned from the "
            + "record: those are rewritten every night from the data. The note must be about what they "
            + "just said: the server refuses a note about another part of the body, and one they say is "
            + "only improving. After proposing, show the returned summary and ask them to confirm.")
    public Map<String, Object> proposeNoteClosed(
            @ToolParam(description = "The id of the note, exactly as searchTrainingMemory or the "
                    + "notes block gave it") String noteId,
            @ToolParam(description = "What the athlete said about it, in their words, or null",
                    required = false) String because,
            ToolContext context) {
        requireAthlete(context);
        return operations.proposeNoteClosed(noteId, because, context);
    }

    // 04/11 (DA-FARE §54): quello che l'atleta fa a mano nell'app, proposto dal coach e scritto solo al sì, con il servizio
    // della pagina. Descrizioni corte: ogni strumento viaggia in ogni chiamata (docs/prodotto/LIMITI.md).

    @Tool(description = "Propose rewriting ONE of the athlete's notes, for them to confirm: when they say in the CURRENT "
            + "message that part of it has passed and the rest still holds. newText is the whole note as it becomes, "
            + "in their words, with nothing added. because: their words from this message, copied exactly.")
    public Map<String, Object> proposeNoteRewrite(
            @ToolParam(description = "The id of the note") String noteId,
            @ToolParam(description = "The whole note as it becomes") String newText,
            @ToolParam(description = "Their words from this message") String because,
            ToolContext context) {
        requireAthlete(context);
        return operations.proposeNoteRewrite(noteId, newText, because, context);
    }

    @Tool(description = "The athlete says in the CURRENT message that they LIVE WITH one open injury and train normally with "
            + "it (a known hernia, an old shoulder: «ci convivo», «mi alleno lo stesso»): record it. From then on it lightens "
            + "nothing and needs no cautions; only heavy loads on that area stay out. An unknown injuryId returns the open "
            + "injuries with their ids.")
    public Map<String, Object> markLivesWithInjury(
            @ToolParam(description = "The injuryId") String injuryId,
            @ToolParam(description = "Their words from this message, copied exactly") String because,
            ToolContext context) {
        requireAthlete(context);
        return operations.markLivesWithInjury(injuryId, because, context);
    }

    @Tool(description = "Propose marking ONE open injury healed, for the athlete to confirm, only when THEY say in the "
            + "CURRENT message that it has healed or passed - never when it is only better. An unknown injuryId "
            + "returns the open injuries with their ids. because: their words from this message, copied exactly.")
    public Map<String, Object> proposeInjuryHealed(
            @ToolParam(description = "The injuryId") String injuryId,
            @ToolParam(description = "The day it healed, YYYY-MM-DD; null for today", required = false) String isoDay,
            @ToolParam(description = "Their words from this message") String because,
            ToolContext context) {
        requireAthlete(context);
        return operations.proposeInjuryHealed(injuryId, isoDay, because, context);
    }

    @Tool(description = "Propose removing ONE pain they told the chat, for the athlete to confirm, only when THEY say in "
            + "the CURRENT message that it has passed; the sessions eased for it come back. because: their words from "
            + "this message, copied exactly.")
    public Map<String, Object> proposePainGone(
            @ToolParam(description = "The area, as in reportPain") String area,
            @ToolParam(description = "LEFT, RIGHT, BOTH, or null", required = false) String side,
            @ToolParam(description = "Their words from this message") String because,
            ToolContext context) {
        requireAthlete(context);
        return operations.proposePainGone(area, side, because, context);
    }

    @Tool(description = "They mention in the CURRENT message a pain or injury that is ALREADY OPEN (the PAIN and INJURIES "
            + "blocks) without a number and without saying it passed: call this once. The server asks how it is now "
            + "with three buttons under your reply; do not ask it yourself, and answer everything else in full. Not when "
            + "they gave a number (reportPain with changed=true), not for a new pain (reportPain).")
    public Map<String, Object> askHowItIsNow(
            @ToolParam(description = "For a pain: the area, as in reportPain; null for an injury", required = false)
            String area,
            @ToolParam(description = "LEFT, RIGHT, BOTH, or null", required = false) String side,
            @ToolParam(description = "For an injury: its injuryId; null for a pain", required = false) String injuryId,
            ToolContext context) {
        requireAthlete(context);
        return operations.askHowItIsNow(area, side, injuryId, context);
    }

    @Tool(description = "Propose the result of a race they ran, or a correction to it, for the athlete to confirm. "
            + "eventId from getRecordsAndRaces; an unknown one returns their last races with ids. What you leave null "
            + "stays as it was.")
    public Map<String, Object> proposeRaceResult(
            @ToolParam(description = "The eventId of the race") String eventId,
            @ToolParam(description = "Their time, h:mm:ss") String time,
            @ToolParam(description = "Km, or null", required = false) String distanceKm,
            @ToolParam(description = "Average heart rate, or null", required = false) Integer averageHeartRate,
            ToolContext context) {
        requireAthlete(context);
        return operations.proposeRaceResult(eventId, time, distanceKm, averageHeartRate, context);
    }

    @Tool(description = "Propose today's weigh-in, for the athlete to confirm, when they write in the CURRENT message "
            + "what they weigh today.")
    public Map<String, Object> proposeWeighIn(
            @ToolParam(description = "Kilograms as they wrote them, e.g. '72.5'") String kg,
            ToolContext context) {
        requireAthlete(context);
        return operations.proposeWeighIn(kg, context);
    }

    // Il secondo giro (04/11, DA-FARE §54): date, sedute, piani, allenamenti scritti, esercizi di una scheda. Le stesse
    // regole: una proposta, il servizio della pagina al sì; si toglie solo una data (04/11), come da «Elimina».

    @Tool(description = "Propose moving, renaming or removing ONE marked date (race, test...), for the athlete to "
            + "confirm. Null keeps a field. An unknown eventId returns the dates with ids. A test moved onto the day "
            + "of a session of its discipline takes that session's place by itself: no CANCEL and no ADD beside it.")
    public Map<String, Object> proposeEventChange(
            @ToolParam(description = "The eventId") String eventId,
            @ToolParam(description = "New day YYYY-MM-DD, or null", required = false) String isoDate,
            @ToolParam(description = "New name, or null", required = false) String title,
            @ToolParam(description = "true to remove it", required = false) Boolean remove,
            ToolContext context) {
        requireAthlete(context);
        return gestures.proposeEventChange(eventId, isoDate, title, remove, context);
    }

    @Tool(description = "Propose replacing one or more upcoming tests with the normal session of their discipline, in ONE "
            + "proposal and one confirmation. An unknown eventId returns the tests with ids.")
    public Map<String, Object> proposeTestReplacement(
            @ToolParam(description = "The eventIds of the tests") List<String> eventIds,
            ToolContext context) {
        requireAthlete(context);
        return gestures.proposeTestReplacement(eventIds, context);
    }

    @Tool(description = "Propose REOPEN of a session they skipped, or UPDATE of an open one (km, minutes, time; a day "
            + "only after next week), for the athlete to confirm. Null keeps a field. An unknown sessionId returns ids.")
    public Map<String, Object> proposeSessionChange(
            @ToolParam(description = "The sessionId") String sessionId,
            @ToolParam(description = "REOPEN or UPDATE") String action,
            @ToolParam(description = "New day YYYY-MM-DD, or null", required = false) String isoDate,
            @ToolParam(description = "New time HH:mm, or null", required = false) String time,
            @ToolParam(description = "New km, or null", required = false) String distanceKm,
            @ToolParam(description = "New minutes, or null", required = false) Integer durationMin,
            ToolContext context) {
        requireAthlete(context);
        return gestures.proposeSessionChange(sessionId, action, isoDate, time, distanceKm, durationMin, context);
    }

    @Tool(description = "Propose PAUSE, RESUME or CLOSE of ONE open training plan, for the athlete to confirm, only "
            + "when they ask. An unknown planId returns the open plans with ids.")
    public Map<String, Object> proposePlanChange(
            @ToolParam(description = "The planId") String planId,
            @ToolParam(description = "PAUSE, RESUME or CLOSE") String action,
            ToolContext context) {
        requireAthlete(context);
        return gestures.proposePlanChange(planId, action, context);
    }

    @Tool(description = "Propose recording a workout they did today or up to "
            + ManualActivityService.DAYS_BACK + " days ago and describe in the CURRENT message with its "
            + "time in figures, without a photo, for the athlete to confirm. Never guess a figure. An older day or a day "
            + "ahead is refused with a sentence: say it as it is.")
    public Map<String, Object> proposeManualWorkout(
            @ToolParam(description = "RUNNING, TRAIL, WALKING, HIKING, CYCLING, SWIMMING, STRENGTH, HYROX, OCR, "
                    + "CROSSFIT or OTHER") String sport,
            @ToolParam(description = "The day they did it, YYYY-MM-DD; null is today", required = false) String isoDay,
            @ToolParam(description = "Km as they wrote it, for a distance sport", required = false) String km,
            @ToolParam(description = "Total time in seconds") Integer durationSeconds,
            @ToolParam(description = "What they did, for OTHER", required = false) String description,
            ToolContext context) {
        requireAthlete(context);
        return gestures.proposeManualWorkout(sport, isoDay, km, durationSeconds, description, context);
    }

    @Tool(description = "Propose ADD, REPLACE (for good) or REMOVE of ONE exercise of ONE schedule, for the athlete to "
            + "confirm. An unknown exercise returns the schedule's exercises.")
    public Map<String, Object> proposeCardExercise(
            @ToolParam(description = "The planId of the schedule") String planId,
            @ToolParam(description = "ADD, REPLACE or REMOVE") String action,
            @ToolParam(description = "The exercise as named in the schedule, for REPLACE and REMOVE", required = false)
            String exerciseName,
            @ToolParam(description = "The new exercise, for ADD and REPLACE", required = false) String newName,
            @ToolParam(description = "Sets, 1 to 6, for ADD", required = false) Integer sets,
            @ToolParam(description = "Reps of each set, e.g. '10' or '8-10', for ADD", required = false) String reps,
            ToolContext context) {
        requireAthlete(context);
        return gestures.proposeCardExercise(planId, action, exerciseName, newName, sets, reps, context);
    }

    @Tool(description = "The CURRENT message has a screenshot or photo of the athlete's OWN workout (a watch, Garmin, "
            + "Garmin, a treadmill display): pass the figures EXACTLY as the screen shows them, and only those you can "
            + "read clearly - never guess one, never compute one. With several screens of one workout (overview, laps, "
            + "charts) collect every figure from ALL of them into this one call: start time, max heart rate, calories, "
            + "power and laps are often on different screens, and a figure left out is lost. A screen with CHARTS (heart "
            + "rate, pace, power, cadence, elevation, vertical oscillation, vertical ratio, ground contact time) is read "
            + "too: pass each chart as a curve. The server decides whether "
            + "they go on a workout the athlete wrote by hand that day or become a new one, and asks the athlete under "
            + "your reply: write your technical reading of the numbers, never say it is saved and never ask for the "
            + "confirmation yourself - the server's question follows. Not for somebody else's workout, a plan or a "
            + "leaderboard.")
    public Map<String, Object> proposeWorkoutFromPhoto(
            @ToolParam(description = "The sport: RUNNING, TRAIL, WALKING, HIKING, CYCLING, SWIMMING, STRENGTH, HYROX, OCR, "
                    + "CROSSFIT") String sport,
            @ToolParam(description = "The day on the screen, YYYY-MM-DD (\"6 ott @ 18:41\" is the 6th of October of this "
                    + "year); null only when no screen shows it (today)", required = false) String isoDate,
            @ToolParam(description = "The START TIME on the screen, HH:mm: usually next to the date at the top, "
                    + "\"6 ott @ 18:41\" is 18:41. ALWAYS pass it when any screen shows it: it is what lets the watch's "
                    + "own copy of this workout find it later. Null only when no screen shows it", required = false)
            String startTime,
            @ToolParam(description = "Total distance in km, as shown", required = false) Double km,
            @ToolParam(description = "Total time in seconds, as shown (38:12 is 2292)") Integer durationSeconds,
            @ToolParam(description = "Average heart rate, bpm", required = false) Integer avgHeartRate,
            @ToolParam(description = "Maximum heart rate, bpm", required = false) Integer maxHeartRate,
            @ToolParam(description = "Average cadence as shown (steps per minute for a run)", required = false)
            Integer cadence,
            @ToolParam(description = "Elevation gain, metres", required = false) Integer elevationGainM,
            @ToolParam(description = "Calories, as shown", required = false) Integer calories,
            @ToolParam(description = "Average power, watts, as shown", required = false) Integer avgPowerWatts,
            @ToolParam(description = "Maximum power, watts, as shown", required = false) Integer maxPowerWatts,
            @ToolParam(description = "The laps or splits table, in order, when the screen has one: each with distanceM "
                    + "(metres, null if not shown) and seconds. Pass EVERY lap, the recoveries too: a standing rest "
                    + "lap has distanceM 0 or null", required = false)
            List<WorkoutFromPhoto.Lap> laps,
            @ToolParam(description = "Average vertical oscillation in centimetres, as shown (8.4)", required = false)
            Double verticalOscillationCm,
            @ToolParam(description = "Average vertical ratio in percent, as shown (7.8)", required = false)
            Double verticalRatioPercent,
            @ToolParam(description = "Average ground contact time in milliseconds, as shown (245)", required = false)
            Integer groundContactMs,
            @ToolParam(description = "Every chart on the screens, one curve each: metric is one of HEART_RATE (bpm), "
                    + "PACE (seconds per km: 5:07 is 307), SPEED (km/h), POWER (W), CADENCE (as the chart shows it), "
                    + "ALTITUDE (m), VERTICAL_OSCILLATION (cm), VERTICAL_RATIO (%), GROUND_CONTACT (ms); values are "
                    + "the line read from left to right at equal steps across the whole chart, 30 to 60 of them "
                    + "(at most 120), each read against the chart's own axis - follow the peaks and the dips, "
                    + "null where the line has a gap. Only charts you can see", required = false)
            List<WorkoutFromPhoto.Curve> charts,
            ToolContext context) {
        requireAthlete(context);
        return operations.proposeWorkoutFromPhoto(sport, isoDate, startTime, km, durationSeconds, avgHeartRate,
                maxHeartRate, cadence, elevationGainM, calories, avgPowerWatts, maxPowerWatts, laps,
                verticalOscillationCm, verticalRatioPercent, groundContactMs, charts, context);
    }

    @Tool(description = "The athlete says their muscles are sore after training - DOMS, «indolenziti», «ho le gambe "
            + "distrutte dall'allenamento di ieri» - in the CURRENT message: call this, not reportPain, with where and the "
            + "number from 1 to 5 they said. Without a number, call it without one: it tells you to ask.")
    public Map<String, Object> reportDoms(
            @ToolParam(description = "One of NECK, SHOULDERS, BACK, CHEST, ARMS, CORE, GLUTES, LEGS, CALVES") String area,
            @ToolParam(description = "How sore from 1 to 5, as THEY said it; null when they did not say a number",
                    required = false) Integer level,
            ToolContext context) {
        requireAthlete(context);
        return operations.reportDoms(area, level, context);
    }

    @Tool(description = "The athlete says something hurts now, in the CURRENT message: call this with where. "
            + "The server asks them how much, from 1 to 10, with buttons under your reply - unless they already gave "
            + "it a number today - and adapts the next 7 days; write nothing about their sessions yourself, and still "
            + "answer everything else they asked, in full.")
    public Map<String, Object> reportPain(
            @ToolParam(description = "One of NECK, SHOULDER, CHEST, UPPER_BACK, LOWER_BACK, BICEPS, TRICEPS, "
                    + "ELBOW, WRIST, CORE, HIP, GLUTES, QUADS, HAMSTRINGS, KNEE, CALF, ANKLE_FOOT") String area,
            @ToolParam(description = "LEFT, RIGHT, BOTH, or null when they did not say", required = false)
            String side,
            @ToolParam(description = "true if they said it is swollen, hurts at rest, or came from a knock or a fall",
                    required = false) Boolean swellingOrPainAtRest,
            @ToolParam(description = "true only if they say in THIS message that the pain got worse, better or "
                    + "different since they last gave it a number; otherwise null", required = false) Boolean changed,
            ToolContext context) {
        requireAthlete(context);
        return operations.reportPain(area, side, swellingOrPainAtRest, changed, context);
    }

    @Tool(description = "Propose adding ONE injury to the athlete's injuries, for the athlete to "
            + "confirm; never saved by this call. Use it only when they ask to record an injury, or "
            + "name a diagnosed one (\"ho una tendinite\", \"mi sono rotto il polso\"); for a pain "
            + "they feel now use reportPain. name is what "
            + "THEY call it, or else by the place and the side (\"dolore dietro la coscia sinistra\") - "
            + "never by a possibility you raised (\"segnalalo come stiramento\" after you said it could be one), "
            + "unless they say a doctor told them what it is; isoStartedOn is the day it started (YYYY-MM-DD, today or earlier; today "
            + "if they did not say). They can have at most ten open injuries: if they already have "
            + "ten, this returns them, and you must ask which one has healed and call this again "
            + "with its injuryId as healInjuryId - that one is marked healed and the new one added "
            + "with a single confirmation. Never choose it yourself. After proposing, show the "
            + "returned summary and ask them to confirm.")
    public Map<String, Object> proposeInjury(
            @ToolParam(description = "What the athlete calls it, in their own words") String name,
            @ToolParam(description = "The day it started, YYYY-MM-DD, today or earlier") String isoStartedOn,
            @ToolParam(description = "Anything they added about it, or null", required = false)
            String note,
            @ToolParam(description = "The injuryId of an open injury the athlete said has healed, "
                    + "only when they already have ten open; otherwise null", required = false)
            String healInjuryId,
            ToolContext context) {
        requireAthlete(context);
        return operations.proposeInjury(name, isoStartedOn, note, healInjuryId, context);
    }

    @Tool(description = "Offer the athlete a shortcut to the screens where what they just said is "
            + "acted on - use it when they state a plan, a target or a change rather than ask a "
            + "question, and name one to three of: GOALS (what they are training for, races, "
            + "targets), SCHEDULED (the week's planned sessions), HOURS (Rearrange the week: the days they "
            + "train or rest this week and next, and the week sorted out on them), AI_PLAN (have a training plan "
            + "written), GYM_PLANS (gym schedules and loads), HISTORY (what they have done), DIET "
            + "(the eating plan), WEIGHT (weight over time), CHECK_IN (today's subjective sleep, "
            + "fatigue, DOMS, stress and motivation), NOTES (what the coach knows about them), "
            + "CONNECTIONS (the phone's health data and .FIT uploads), and the forms they fill in: MEAL_LOG (log a meal), "
            + "WEIGH_IN (today's weight), WORKOUT_LOG (a workout done without a device). When they ask you to open a "
            + "screen or a form, offer it here instead of saying you cannot. Do not mention the links in your text. "
            + "You cannot log a meal yourself: for a meal they ate, offer MEAL_LOG, where they send it, and never "
            + "say you added, logged or saved it.")
    public Map<String, Object> suggestSections(
            @ToolParam(description = "One to three section names from the list, most useful first")
            List<String> sections,
            ToolContext context) {
        requireAthlete(context);
        return tools.suggestSections(sections, context);
    }

    /**
     * Refuses a tool call that arrives without an athlete in the context.
     *
     * <p>Spring AI 1.1's tool-calling manager falls back to the global resolver, so a request that
     * declared no tools can still have one dispatched into it - CVE-2026-59318, reachable here
     * because {@code CoachClient.withoutTools()} reads untrusted material (a photograph of a
     * schedule, a meal, an athlete's own text) through the same model that knows this catalogue.
     * Security audit of September 2026, M-9, which could not be closed by upgrading: the OSS fix is
     * Spring AI 2.0.1 and that needs Boot 4. Since 18/10 the application is on both, and the rule stays: it is
     * the catalogue's, not a workaround for one version.
     *
     * <p>So the containment is here, at the only door: no athlete in the context, nothing to
     * execute. Every delegate already fails this way on its own - this makes it the catalogue's
     * rule rather than one per tool, and it covers the tools that read no athlete data
     * and would otherwise have run. {@code EveryToolFailsClosedWithoutAnAthleteTest} calls every
     * method here with an empty context and expects to be thrown out of each.
     */
    private static void requireAthlete(ToolContext context) {
        Object athlete = context == null ? null : context.getContext().get(CoachTools.USER_ID_KEY);
        if (!(athlete instanceof java.util.UUID)) {
            throw new IllegalStateException("Tool executed without an athlete in the context");
        }
    }
}
