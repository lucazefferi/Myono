package app.koraei.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.HistoryRow;
import app.koraei.repository.TrainingHistoryRepository;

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

    /** Rows a page. Both kinds together, so the page is a page of workouts, not of tables. */
    public static final int PAGE_SIZE = 30;

    private final TrainingHistoryRepository history;

    public TrainingHistoryService(TrainingHistoryRepository history) {
        this.history = history;
    }

    @Transactional(readOnly = true)
    public List<HistoryRow> page(UUID userId, int page) {
        int wanted = Math.max(page, 0);
        return history.findPage(userId, PAGE_SIZE, wanted * PAGE_SIZE);
    }

    /** How many workouts there are in total, so the pager knows whether there is another page. */
    @Transactional(readOnly = true)
    public long count(UUID userId) {
        return history.count(userId);
    }
}
