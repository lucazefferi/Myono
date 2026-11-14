package app.myono.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.HistoryRow;
import app.myono.dto.Pages;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.TrainingHistoryRepository;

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
     * di storico ne ha tre, chi comincia oggi ne ha zero anche se corre dal liceo.
     */
    @Transactional(readOnly = true)
    public long observedTrainingDays(UUID userId, java.time.ZoneId zone, LocalDate today) {
        java.time.Instant first = activities.firstTrainingDay(userId);
        return first == null ? -1
                : java.time.temporal.ChronoUnit.DAYS.between(first.atZone(zone).toLocalDate(), today);
    }

    /** La progressione su ogni distanza classica: prima volta, migliore, ultima. */
    @Transactional(readOnly = true)
    public List<app.myono.dto.DistanceProgress> distanceProgress(UUID userId, java.time.ZoneId zone) {
        return activities.distanceProgress(userId, zone);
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
    public List<HistoryRow> page(UUID userId, int page, app.myono.model.SportType sport) {
        int wanted = Pages.within(page);
        return withRecords(userId, sport == null
                ? history.findPage(userId, PAGE_SIZE, wanted * PAGE_SIZE)
                : history.findPage(userId, sport.name(), PAGE_SIZE, wanted * PAGE_SIZE));
    }

    /**
     * Quanti allenamenti per disciplina, le righe che le pagine elencano: le pastiglie dello storico e i loro numeri
     * (24/10). Un nome che non e' una disciplina - non ce ne sono, ma la colonna e' testo - conta in «Altro».
     */
    @Transactional(readOnly = true)
    public Map<app.myono.model.SportType, Long> countBySport(UUID userId) {
        Map<app.myono.model.SportType, Long> counts = new java.util.EnumMap<>(app.myono.model.SportType.class);
        history.countBySport(userId).forEach((name, n) -> counts.merge(sportOf(name), n, Long::sum));
        return counts;
    }

    private static app.myono.model.SportType sportOf(String name) {
        for (app.myono.model.SportType sport : app.myono.model.SportType.values()) {
            if (sport.name().equals(name)) {
                return sport;
            }
        }
        return app.myono.model.SportType.OTHER;
    }

    /**
     * Every workout from a day on, in the athlete's zone, newest first, with a ceiling.
     *
     * <p>For the prompt blocks that describe a window of days. They used to call {@link #page} and
     * filter the ten rows by date, which made "the last 14 days" mean "the last ten workouts, if they
     * fit": for an athlete training six times a week the four-week pattern the week proposal is built
     * on came out of ten days (03/10). The window is the date predicate; {@code limit} is a guard
     * against a runaway import, and the caller says so where it picks the number.
     *
     * @param from  the first day to include, whole, in {@code zone}
     * @param limit a ceiling on the rows, not the window
     */
    @Transactional(readOnly = true)
    public List<HistoryRow> since(UUID userId, LocalDate from, java.time.ZoneId zone, int limit) {
        return withRecords(userId, history.findSince(userId, from.atStartOfDay(zone).toInstant(), limit));
    }

    /** The rows with the athlete's records marked on them: see {@link #page}. */
    private List<HistoryRow> withRecords(UUID userId, List<HistoryRow> rows) {
        Map<UUID, String> records = activities.personalBests(userId);
        if (records.isEmpty()) {
            return rows;
        }
        return rows.stream()
                .map(row -> {
                    String best = row.workoutId() == null ? null : records.get(row.workoutId());
                    return best == null ? row : row.withPersonalBest(best);
                })
                .toList();
    }

    /** How many workouts there are in total, so the pager knows whether there is another page. */
    @Transactional(readOnly = true)
    public long count(UUID userId) {
        return history.count(userId);
    }

}
