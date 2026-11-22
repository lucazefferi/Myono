package app.myono.service;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import app.myono.dto.AthleteEventView;
import app.myono.dto.CycleWeek;
import app.myono.dto.RecordRow;
import app.myono.dto.ResultView;
import app.myono.model.AthleteInjury;
import app.myono.model.MacroCycle;
import app.myono.repository.ProgrammeFeedbackRepository;

/**
 * La storia lunga dell'atleta, per il coach, quando la domanda la chiede.
 *
 * <p>Contesto del coach, passo 3, deciso il 25/09 (<i>«il coach deve poter vedere tutto dello user»</i>).
 * Il prompt porta un ritratto di adesso, piccolo e con dei tetti; il resto il coach lo va a prendere
 * con uno strumento. Cinque cose non le poteva prendere da nessuna parte: i record e le gare passate
 * con il loro tempo, i check-up delle settimane (vedeva solo l'ultimo), gli infortuni chiusi, le
 * pesate una per una (vedeva la tendenza), e il blocco di preparazione con quello che l'atleta ne ha
 * detto. «Sono più in forma di quando ho corso la mezza a marzo?» non aveva una risposta con i numeri.
 *
 * <p>Ogni metodo legge con i servizi che già servono le pagine - la stessa risposta che vede
 * l'atleta - e chiede solo l'atleta del contesto. Ogni risposta ha un tetto: uno strumento si paga
 * solo quando il modello lo chiama, ma allora si paga tutto quello che restituisce. Il testo scritto
 * dall'atleta (le note, il feedback) arriva al modello senza il nome dei farmaci, come ogni risposta
 * di uno strumento ({@link BoundedToolRounds}).
 */
@Service
public class CoachLongView {

    /** Record per area: le distanze canoniche della corsa sono una decina, gli esercizi di più. */
    static final int MOST_RECORDS_PER_AREA = 20;

    /** Gare passate: le ultime dieci bastano a una domanda sulla forma, e il totale dice se ce ne sono altre. */
    static final int MOST_RACES = 10;

    /**
     * I nomi degli esercizi dell'atleta dati al modello quando la scala non trova niente: abbastanza per una scheda
     * piena e qualche record scritto a mano, non tutta la storia.
     */
    static final int MOST_NAMES = 40;

    /** Quanto di una nota dell'atleta: il senso, non il testo intero, come per gli infortuni aperti. */
    static final int MOST_NOTE_CHARS = OpenInjuries.NOTE_CHARS;

    private final HistoryAndRecordsService history;
    private final AthleteEventService events;
    private final AthleteResultService results;
    private final RaceRuns raceRuns;
    /**
     * Per nome e non per riferimento: il servizio dei check-up scrive le note che l'atleta vi lascia
     * con il modello ({@code SelfReportNotes}), il modello ha bisogno degli strumenti, e gli strumenti
     * di questa classe - un cerchio, e l'applicazione non parte ({@code TheBeansHaveNoCycleTest}).
     */
    private final ObjectProvider<DailyCheckInService> checkIns;
    private final WeightLogService weights;
    private final MacroCycleService cycles;
    private final ProgrammeFeedbackRepository feedback;
    private final AthleteClock clock;
    private final TrainingPlanService plans;
    /** Per nome, come i check-up: il servizio delle sedute porta il coach della palestra, che porta il modello. */
    private final ObjectProvider<WorkoutSessionService> workouts;
    /** Esatto, simile o niente: un esercizio chiesto per nome, nelle due lingue (§4.5 del piano del catalogo). */
    private final ExerciseLookup lookup;

    public CoachLongView(HistoryAndRecordsService history, AthleteEventService events,
            AthleteResultService results, ObjectProvider<DailyCheckInService> checkIns, WeightLogService weights,
            MacroCycleService cycles, ProgrammeFeedbackRepository feedback, AthleteClock clock,
            TrainingPlanService plans, ObjectProvider<WorkoutSessionService> workouts, RaceRuns raceRuns,
            ExerciseLookup lookup) {
        this.raceRuns = raceRuns;
        this.lookup = lookup;
        this.history = history;
        this.events = events;
        this.results = results;
        this.checkIns = checkIns;
        this.weights = weights;
        this.cycles = cycles;
        this.feedback = feedback;
        this.clock = clock;
        this.plans = plans;
        this.workouts = workouts;
    }

    /** Quante esecuzioni si scrivono: le ultime due, come il piano chiede (lotto C3). */
    static final int LAST_SESSIONS = 2;

    /**
     * La storia di un esercizio di palestra, per nome: le ultime due esecuzioni e il carico piu' pesante
     * delle ultime sedute, con la differenza fatta da Java.
     *
     * <p>Uno strumento e non un blocco fisso: «come va la panca?» lo paga chi lo chiede, e il blocco
     * della chat non cresce per tutti (03/10, lotto C3). L'esercizio si cerca fra le schede
     * dell'atleta con la scala di {@link ExerciseLookup} (04/10): esatto in tutte e due le lingue - «bench
     * press» trova la «Panca piana» - poi simile, con la frase da dire prima, poi l'elenco dei nomi per il
     * modello. Con piu' schede che lo portano vince la piu' recente.
     */
    public Map<String, Object> getExerciseHistory(String exerciseName, ToolContext context) {
        UUID userId = CoachTools.userIdFrom(context);
        if (exerciseName == null || exerciseName.isBlank()) {
            return Map.of("status", "rejected", "reason", "exercise_name_required");
        }
        List<app.myono.dto.TrainingPlanView> cards = plans.gym(userId);
        List<String> theirs = cards.stream().flatMap(card -> card.exercises().stream())
                .map(app.myono.dto.PlanExerciseView::name).toList();
        ExerciseLookup.Found found = lookup.find(userId, exerciseName, theirs);
        if (found.match() == ExerciseLookup.Match.NONE) {
            Map<String, Object> none = new LinkedHashMap<>();
            none.put("status", "not_on_any_schedule");
            none.put("match", "none");
            none.put("exercise", exerciseName.strip());
            none.put("athleteExercises", ExerciseLookup.namesFor(theirs, MOST_NAMES));
            return none;
        }
        String target = found.names().get(0);
        for (app.myono.dto.TrainingPlanView card : cards) {
            for (app.myono.dto.PlanExerciseView exercise : card.exercises()) {
                if (!target.equals(exercise.name())) {
                    continue;
                }
                var trend = workouts.getObject().loadTrendOfPlanExercise(userId, card.id(), exercise.id());
                List<app.myono.dto.LoadTrendView.Session> sessions = trend
                        .map(app.myono.dto.LoadTrendView::sessions).orElse(List.of());
                Map<String, Object> answer = new LinkedHashMap<>();
                putMatch(answer, found);
                answer.put("exercise", exercise.name());
                answer.put("schedule", card.name());
                if (sessions.isEmpty()) {
                    answer.put("status", "never_logged_with_a_load");
                    return answer;
                }
                java.math.BigDecimal heaviest = sessions.stream().map(app.myono.dto.LoadTrendView.Session::kg)
                        .filter(kg -> kg != null).max(java.math.BigDecimal::compareTo).orElse(null);
                List<Map<String, Object>> last = new ArrayList<>();
                for (int i = sessions.size() - 1; i >= 0 && last.size() < LAST_SESSIONS; i--) {
                    var session = sessions.get(i);
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("day", session.when().toLocalDate().toString());
                    row.put("kg", session.kg() == null ? null : session.kg().stripTrailingZeros().toPlainString());
                    row.put("reps", session.reps());
                    last.add(row);
                }
                answer.put("lastSessions", last);
                answer.put("heaviestKgInTheLastSessions",
                        heaviest == null ? null : heaviest.stripTrailingZeros().toPlainString());
                if (last.size() == 2 && sessions.get(sessions.size() - 1).kg() != null
                        && sessions.get(sessions.size() - 2).kg() != null) {
                    answer.put("changeKgBetweenTheLastTwo", sessions.get(sessions.size() - 1).kg()
                            .subtract(sessions.get(sessions.size() - 2).kg()).stripTrailingZeros().toPlainString());
                }
                return answer;
            }
        }
        return Map.of("status", "not_on_any_schedule", "exercise", exerciseName.strip());
    }

    /** Come ha trovato, la frase da dire prima per un simile, e gli altri simili. */
    private static void putMatch(Map<String, Object> answer, ExerciseLookup.Found found) {
        answer.put("match", found.match().name().toLowerCase(java.util.Locale.ROOT));
        if (found.sayFirst() != null) {
            answer.put("sayFirst", found.sayFirst());
        }
        if (found.match() == ExerciseLookup.Match.SIMILAR && found.names().size() > 1) {
            answer.put("otherSimilar", found.names().subList(1, found.names().size()));
        }
    }

    /**
     * I record per area, come li mostra la pagina, e le ultime gare concluse con il loro risultato e, dal 04/10,
     * con la corsa che l'orologio ha registrato per la gara ({@link RaceRuns}, la stessa regola della home):
     * <i>«il coach non usa il collegamento gara–corsa: sistema»</i>. Una query in più, per tutte le gare.
     *
     * <p>Con il nome di un esercizio (04/10) solo il suo record della palestra, trovato con la scala esatto, simile
     * o niente ({@link #gymRecordOf}).
     */
    public Map<String, Object> getRecordsAndRaces(String exerciseName, ToolContext context) {
        UUID userId = CoachTools.userIdFrom(context);
        java.time.ZoneId zone = clock.zoneOf(userId);
        Map<app.myono.model.RecordArea, List<RecordRow>> all = history.records(userId, zone);
        if (exerciseName != null && !exerciseName.isBlank()) {
            return gymRecordOf(userId, exerciseName, all.getOrDefault(app.myono.model.RecordArea.GYM, List.of()));
        }

        Map<String, Object> records = new LinkedHashMap<>();
        all.forEach((area, rows) -> records.put(area.id(),
                rows.stream().limit(MOST_RECORDS_PER_AREA).map(CoachLongView::record).toList()));

        List<AthleteEventView> races = events.pastRaces(userId, 0, MOST_RACES);
        Map<UUID, ResultView> resultOf = results.byEvent(userId,
                races.stream().map(AthleteEventView::id).toList());
        Map<UUID, app.myono.dto.RaceRun> runOf = raceRuns.forRaces(userId, races);
        List<Map<String, Object>> pastRaces = races.stream()
                .map(race -> race(race, resultOf.get(race.id()),
                        runOf.containsKey(race.id()) ? runOf.get(race.id()).linked() : null, zone))
                .toList();

        return Map.of("records", records, "pastRaces", pastRaces,
                "pastRacesInTotal", events.pastRaceCount(userId));
    }

    /**
     * Il record di un esercizio della palestra, chiesto per nome (04/10): la scala di {@link ExerciseLookup} sui nomi
     * dei record, calcolati e scritti a mano. «Il record di panca piana» e «my bench press record» trovano la stessa
     * riga; senza le gare, che una domanda su un esercizio non chiede.
     */
    private Map<String, Object> gymRecordOf(UUID userId, String exerciseName, List<RecordRow> gym) {
        List<String> theirs = gym.stream().map(RecordRow::name).toList();
        ExerciseLookup.Found found = lookup.find(userId, exerciseName, theirs);
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("exercise", exerciseName.strip());
        putMatch(answer, found);
        if (found.match() == ExerciseLookup.Match.NONE) {
            answer.put("gymRecordNames", ExerciseLookup.namesFor(theirs, MOST_NAMES));
            return answer;
        }
        answer.put("gymRecords", found.names().stream()
                .flatMap(name -> gym.stream().filter(row -> name.equals(row.name())).limit(1))
                .map(CoachLongView::record)
                .toList());
        return answer;
    }

    /** I check-up degli ultimi 7, 30 o 90 giorni, uno per giorno, dal più vecchio. */
    public Map<String, Object> getCheckInHistory(int days, ToolContext context) {
        UUID userId = CoachTools.userIdFrom(context);
        List<Map<String, Object>> rows = checkIns.getObject().days(userId, days).stream()
                .map(day -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("date", day.day().toString());
                    row.put("sleep", day.sleepQuality());
                    row.put("fatigue", day.fatigueLevel());
                    row.put("soreness", day.sorenessLevel());
                    row.put("stress", day.stressLevel());
                    row.put("motivation", day.motivationLevel());
                    if (!day.sorenessAreas().isEmpty()) {
                        row.put("soreAreas", day.sorenessAreas().stream().map(Enum::name).toList());
                    }
                    putNote(row, "feedback", day.feedback());
                    return row;
                })
                .toList();
        return Map.of("scale", "1 to 5; for fatigue, soreness and stress 5 is the worst", "days", rows);
    }

    /** Gli infortuni dal più recente, anche quelli chiusi, e quanti sono in tutto. */
    public Map<String, Object> getInjuryHistory(ToolContext context) {
        UUID userId = CoachTools.userIdFrom(context);
        List<Map<String, Object>> injuries = history.injuries(userId, 0).stream()
                .map(CoachLongView::injury)
                .toList();
        return Map.of("injuries", injuries, "inTotal", history.injuryCount(userId));
    }

    /**
     * Le pesate che legge il coach, dalla più vecchia (fino al 22/11 le stesse del grafico della pagina): gli ultimi
     * {@value WeightLogService#DAYS_ON_CHART} giorni, al massimo le {@value WeightLogService#MOST_POINTS}
     * più recenti ({@link WeightLogService#readingsOnChart}).
     */
    public Map<String, Object> getWeightHistory(ToolContext context) {
        UUID userId = CoachTools.userIdFrom(context);
        List<Map<String, Object>> readings = weights.readingsOnChart(userId).stream()
                .map(entry -> Map.<String, Object>of("date", entry.getWeighedOn().toString(),
                        "kg", entry.getWeightKg()))
                .toList();
        return Map.of("readings", readings);
    }

    /**
     * Il blocco di preparazione aperto: verso quale gara, le settimane con la loro fase, quella di
     * oggi, e quello che l'atleta ha detto delle settimane passate.
     */
    public Map<String, Object> getPreparationBlock(ToolContext context) {
        UUID userId = CoachTools.userIdFrom(context);
        MacroCycle cycle = cycles.current(userId).orElse(null);
        if (cycle == null) {
            return Map.of("active", false);
        }
        LocalDate today = clock.today(userId);
        List<CycleWeek> weeks = cycles.blockFor(userId);

        Map<String, Object> block = new LinkedHashMap<>();
        block.put("active", true);
        block.put("goal", cycle.getGoal().name());
        block.put("startedOn", cycle.getStartedOn().toString());
        block.put("raceOn", cycle.getRaceOn().toString());
        weeks.stream()
                .filter(week -> !today.isBefore(week.monday()) && !today.isAfter(week.sunday()))
                .findFirst()
                .ifPresent(week -> block.put("currentWeek", week.number()));
        block.put("weeks", weeks.stream()
                .map(week -> Map.<String, Object>of("week", week.number(), "phase", week.phase().name(),
                        "deload", week.deload(), "monday", week.monday().toString()))
                .toList());
        block.put("athleteFeedback", feedback.findForTheCoach(userId, cycle.getId()).stream()
                .map(said -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("week", (int) said.getWeekNumber());
                    row.put("asked", said.getAdjustment().name());
                    putNote(row, "note", said.getNote());
                    return row;
                })
                .toList());
        return block;
    }

    private static Map<String, Object> record(RecordRow row) {
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("name", row.name());
        record.put("value", row.value());
        if (row.when() != null) {
            record.put("date", row.when().toString());
        }
        record.put("source", row.source());
        return record;
    }

    /**
     * Una gara passata, con il suo risultato. L'id dal 04/11: è quello che {@code proposeRaceResult} chiede per segnare o
     * correggere il risultato di questa gara (DA-FARE §54); al modello serve per nominarla, all'atleta non si dice.
     */
    private static Map<String, Object> race(AthleteEventView race, ResultView result,
            app.myono.dto.ActivitySummary run, java.time.ZoneId zone) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("eventId", race.id().toString());
        row.put("date", race.eventOn().toString());
        row.put("kind", race.kind().name());
        row.put("title", race.title());
        if (race.sport() != null) {
            row.put("sport", race.sport().name());
        }
        if (result != null) {
            Map<String, Object> outcome = new LinkedHashMap<>();
            outcome.put("time", result.durationAsWritten());
            if (result.distanceKm() != null) {
                outcome.put("distanceKm", result.distanceKm());
            }
            if (result.averageHeartRate() != null) {
                outcome.put("averageHeartRate", result.averageHeartRate());
            }
            if (result.elevationMetres() != null) {
                outcome.put("climbMetres", result.elevationMetres());
            }
            putNote(outcome, "note", result.note());
            row.put("result", outcome);
        }
        // La corsa dell'orologio della gara, con ogni cifra dei grafici, nella forma di ogni altro allenamento.
        if (run != null) {
            row.put("workoutRecordedForIt", CoachTools.toToolShape(run, zone));
        }
        return row;
    }

    /**
     * Un infortunio, aperto o guarito. L'id di quelli aperti dal 04/11: è quello che {@code proposeInjuryHealed} chiede
     * per segnarlo guarito (DA-FARE §54); di uno guarito non serve.
     */
    private static Map<String, Object> injury(AthleteInjury injury) {
        Map<String, Object> row = new LinkedHashMap<>();
        if (injury.getResolvedOn() == null) {
            row.put("injuryId", injury.getId().toString());
        }
        row.put("name", injury.getName());
        row.put("startedOn", injury.getStartedOn().toString());
        row.put("resolvedOn", injury.getResolvedOn() == null ? "still open" : injury.getResolvedOn().toString());
        putNote(row, "note", injury.getNote());
        return row;
    }

    /** Una nota dell'atleta, accorciata, e niente chiave quando non l'ha scritta. */
    private static void putNote(Map<String, Object> row, String key, String note) {
        if (note != null && !note.isBlank()) {
            String clean = note.strip();
            row.put(key, clean.length() > MOST_NOTE_CHARS ? clean.substring(0, MOST_NOTE_CHARS) : clean);
        }
    }
}
