package app.hybrx.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.HistoryRow;
import app.hybrx.repository.ActivityQueryRepository;
import app.hybrx.repository.TrainingHistoryRepository;

/**
 * The athlete's training history: everything they did, in the order they did it.
 *
 * <p>The history page used to be a view of {@code workout_sessions} alone — the gym schedules run
 * inside the app — and every imported run, ride and swim was on a separate page that the menu did
 * not link to. An athlete who had run five times that week opened "Storico allenamenti", saw three
 * gym sessions, and concluded the runs had never been recorded.
 *
 * <p>They were recorded, and they were on the dashboard, and they were in the weekly volume chart.
 * They were only missing from the one page named after them.
 */
@Service
public class TrainingHistoryService {

    /**
     * Rows a page. Both kinds together, so the page is a page of workouts, not of tables.
     *
     * <p><b>Lo stesso numero degli altri tre storici</b>, e preso dalla loro costante invece che
     * riscritto: le quattro schermate stanno nello stesso gruppo del cassetto e si sfogliano con lo
     * stesso pager, e un pager che conta dieci di qua e trenta di là è un pager da imparare due
     * volte. Erano trenta perché questa pagina è stata paginata anni prima delle altre.
     */
    public static final int PAGE_SIZE = HistoryAndRecordsService.A_PAGE;

    private final TrainingHistoryRepository history;
    private final ActivityQueryRepository activities;

    public TrainingHistoryService(
            TrainingHistoryRepository history, ActivityQueryRepository activities) {
        this.history = history;
        this.activities = activities;
    }

    /**
     * Da quanto tempo questa applicazione vede allenarsi questo atleta, in giorni, o -1.
     *
     * <p>Osservata e non dichiarata, ed e' una distinzione che il prompt ripete: chi importa tre anni
     * di Strava ne ha tre, chi comincia oggi ne ha zero anche se corre dal liceo.
     */
    @Transactional(readOnly = true)
    public long observedTrainingDays(UUID userId, java.time.ZoneId zone, LocalDate today) {
        java.time.Instant first = activities.firstTrainingDay(userId);
        return first == null ? -1
                : java.time.temporal.ChronoUnit.DAYS.between(first.atZone(zone).toLocalDate(), today);
    }

    /** La progressione su ogni distanza classica: prima volta, migliore, ultima. */
    @Transactional(readOnly = true)
    public List<app.hybrx.dto.DistanceProgress> distanceProgress(UUID userId) {
        return activities.distanceProgress(userId);
    }

    /**
     * One page of history, with the athlete's records marked on it.
     *
     * <p>Two queries rather than one, and deliberately: a record is not a property of a workout but of
     * its place among every other workout, so it cannot be decided by the statement that reads one
     * page of rows. The second query returns at most four rows for the whole account.
     *
     * <p>Marked here rather than in the template, which has no way to know and should not learn: the
     * page renders what the row says it is.
     */
    @Transactional(readOnly = true)
    public List<HistoryRow> page(UUID userId, int page) {
        int wanted = Math.max(page, 0);
        List<HistoryRow> rows = history.findPage(userId, PAGE_SIZE, wanted * PAGE_SIZE);
        Map<UUID, String> records = activities.personalBests(userId);
        if (records.isEmpty()) {
            return rows;
        }
        return rows.stream()
                .map(row -> {
                    String best = records.get(row.id());
                    return best == null ? row : row.withPersonalBest(best);
                })
                .toList();
    }

    /** How many workouts there are in total, so the pager knows whether there is another page. */
    @Transactional(readOnly = true)
    public long count(UUID userId) {
        return history.count(userId);
    }

    /**
     * I record dell'atleta: il miglior tempo su ogni distanza canonica.
     *
     * <p>Qui e non nel controller, che non puo' toccare un repository — lo tiene
     * {@code LayeredArchitectureTest}, e la regola non e' formale: un controller che parla al
     * database e' un pezzo di logica che nessun'altra schermata puo' riusare, e il giorno che
     * serve anche al coach si copia.
     */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.List<app.hybrx.dto.PersonalRecord> records(java.util.UUID userId) {
        return activities.records(userId);
    }
}
