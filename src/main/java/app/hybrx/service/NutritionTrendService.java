package app.hybrx.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.NutritionTrendView;
import app.hybrx.dto.PhoneHistoryView.Range;
import app.hybrx.dto.PhoneHistoryView.Unit;
import app.hybrx.repository.NutritionHistoryRepository;

/**
 * Lo storico dell'alimentazione per periodo, per il foglio di «Dettagli alimentazione» (Luca, 30/10): le finestre di S, M e
 * All come le sceglie {@link PhoneHistoryService} per il telefono, contate dal database ({@link NutritionHistoryRepository}).
 * Una classe sua perché è la stessa responsabilità di quella del telefono su un'altra tabella, e il servizio dei pasti ha
 * già la giornata e la carta.
 */
@Service
public class NutritionTrendService {

    private final NutritionHistoryRepository history;

    public NutritionTrendService(NutritionHistoryRepository history) {
        this.history = history;
    }

    /**
     * @param today il giorno del mangiare di adesso ({@link AthleteClock#dayOfEatingAt}): resta fuori, è in corso
     */
    @Transactional(readOnly = true)
    public NutritionTrendView of(UUID userId, LocalDate today, NutritionTrendView.Figure figure, Range range) {
        LocalDate last = today.minusDays(1);
        return switch (range) {
            case WEEK -> {
                LocalDate from = today.minusDays(7);
                yield new NutritionTrendView(figure, range, Unit.DAY, from, last,
                        history.points(userId, from, today, Unit.DAY));
            }
            case MONTH -> {
                LocalDate thisWeek = last.with(DayOfWeek.MONDAY);
                LocalDate from = thisWeek.minusWeeks(3);
                yield new NutritionTrendView(figure, range, Unit.WEEK, from, thisWeek,
                        history.points(userId, from, today, Unit.WEEK));
            }
            case ALL -> history.firstDay(userId, today).map(first -> {
                Unit unit = first.isBefore(today.minusWeeks(PhoneHistoryService.WEEKS_ON_A_PHONE)) ? Unit.MONTH : Unit.WEEK;
                List<NutritionTrendView.Point> points = history.points(userId, first, today, unit);
                return points.isEmpty() ? NutritionTrendView.empty(figure, range, today)
                        : new NutritionTrendView(figure, range, unit, points.get(0).from(),
                                points.get(points.size() - 1).from(), points);
            }).orElseGet(() -> NutritionTrendView.empty(figure, range, today));
        };
    }
}
