package app.myono.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.CalorieBalanceTrend;
import app.myono.dto.NutritionTrendView;
import app.myono.dto.PhoneHistoryView.Range;
import app.myono.dto.PhoneHistoryView.Unit;
import app.myono.repository.NutritionDayBalances;
import app.myono.repository.NutritionHistoryRepository;

/**
 * Lo storico dell'alimentazione per periodo, per il foglio di «Dettagli alimentazione» (Luca, 30/10): le finestre di S, M e
 * All come le sceglie {@link PhoneHistoryService} per il telefono, contate dal database ({@link NutritionHistoryRepository}).
 * Una classe sua perché è la stessa responsabilità di quella del telefono su un'altra tabella, e il servizio dei pasti ha
 * già la giornata e la carta.
 */
@Service
public class NutritionTrendService {

    /** Quanti giorni tenuti al più perché «Tutto» del bilancio li disegni uno per uno: poi a settimane. */
    static final int BALANCE_DAYS_ONE_BY_ONE = 31;

    private final NutritionHistoryRepository history;
    private final NutritionDayBalances balances;

    public NutritionTrendService(NutritionHistoryRepository history, NutritionDayBalances balances) {
        this.history = history;
        this.balances = balances;
    }

    /**
     * @param today il giorno del mangiare di adesso ({@link AthleteClock#dayOfEatingAt}): resta fuori, è in corso
     */
    @Transactional(readOnly = true)
    public NutritionTrendView of(UUID userId, LocalDate today, Range range) {
        LocalDate last = today.minusDays(1);
        return switch (range) {
            case WEEK -> {
                LocalDate from = today.minusDays(7);
                yield new NutritionTrendView(range, Unit.DAY, from, last,
                        history.points(userId, from, today, Unit.DAY));
            }
            case MONTH -> {
                LocalDate thisWeek = last.with(DayOfWeek.MONDAY);
                LocalDate from = thisWeek.minusWeeks(3);
                yield new NutritionTrendView(range, Unit.WEEK, from, thisWeek,
                        history.points(userId, from, today, Unit.WEEK));
            }
            case ALL -> history.firstDay(userId, today).map(first -> {
                Unit unit = first.isBefore(today.minusWeeks(PhoneHistoryService.WEEKS_ON_A_PHONE)) ? Unit.MONTH : Unit.WEEK;
                List<NutritionTrendView.Point> points = history.points(userId, first, today, unit);
                return points.isEmpty() ? NutritionTrendView.empty(range, today)
                        : new NutritionTrendView(range, unit, points.get(0).from(),
                                points.get(points.size() - 1).from(), points);
            }).orElseGet(() -> NutritionTrendView.empty(range, today));
        };
    }

    /**
     * L'obiettivo e le attive di oggi, tenuti per il grafico qui sotto (V271): la carta del cibo li passa a ogni disegno, e la
     * scrittura parte dopo e fuori dalla richiesta ({@link NutritionDayBalances#recordLater}), che nella home è di sola lettura.
     */
    public void keepTheDay(UUID userId, LocalDate day, Integer targetKcal, int activeKcal) {
        balances.recordLater(userId, day, targetKcal, activeKcal);
    }

    /**
     * Il grafico «Deficit e surplus» (01/12): i giorni con dei pasti e con un bilancio tenuto (V271), oggi compreso, e per M e
     * Tutto le medie al giorno di ogni settimana o mese. Due letture su due finestre di date, unite qui per giorno.
     *
     * @param today  il giorno del mangiare di adesso ({@link AthleteClock#dayOfEatingAt})
     * @param inside il movimento che l'obiettivo contiene già, dal profilo di adesso ({@link app.myono.dto.CalorieBalance})
     */
    @Transactional(readOnly = true)
    public CalorieBalanceTrend balance(UUID userId, LocalDate today, Range range, int inside) {
        LocalDate from;
        LocalDate slotFrom;
        LocalDate slotTo;
        Unit unit;
        switch (range) {
            case WEEK -> {
                from = today.minusDays(6);
                slotFrom = from;
                slotTo = today;
                unit = Unit.DAY;
            }
            case MONTH -> {
                slotTo = today.with(DayOfWeek.MONDAY);
                slotFrom = slotTo.minusWeeks(3);
                from = slotFrom;
                unit = Unit.WEEK;
            }
            default -> {
                LocalDate first = balances.firstDay(userId);
                if (first == null || first.isAfter(today)) {
                    return CalorieBalanceTrend.empty(range, today);
                }
                from = first;
                if (!first.isBefore(today.minusDays(BALANCE_DAYS_ONE_BY_ONE - 1))) {
                    unit = Unit.DAY;
                } else if (first.isBefore(today.minusWeeks(PhoneHistoryService.WEEKS_ON_A_PHONE))) {
                    unit = Unit.MONTH;
                } else {
                    unit = Unit.WEEK;
                }
                slotFrom = null;
                slotTo = null;
            }
        }
        java.util.Map<LocalDate, Integer> eaten = new java.util.HashMap<>();
        for (NutritionTrendView.Point day : history.points(userId, from, today.plusDays(1), Unit.DAY)) {
            eaten.put(day.from(), day.kcalRounded());
        }
        java.util.TreeMap<LocalDate, int[]> periods = new java.util.TreeMap<>();
        List<NutritionDayBalances.Day> counted = balances.between(userId, from, today).stream()
                .filter(day -> eaten.getOrDefault(day.day(), 0) > 0 && day.targetKcal() != null).toList();
        // Inside a week or a month today would weigh as a whole day: it is left out, unless it is all there is.
        boolean withToday = unit == Unit.DAY || counted.size() == 1;
        for (NutritionDayBalances.Day day : counted) {
            if (!withToday && day.day().equals(today)) {
                continue;
            }
            int kcal = eaten.get(day.day());
            int allowed = new app.myono.dto.CalorieBalance(kcal, day.activeKcal(), inside).allowedKcal(day.targetKcal());
            LocalDate period = unit == Unit.DAY ? day.day()
                    : unit == Unit.WEEK ? day.day().with(DayOfWeek.MONDAY) : day.day().withDayOfMonth(1);
            int[] sum = periods.computeIfAbsent(period, ignored -> new int[4]);
            sum[0]++;
            sum[1] += kcal;
            sum[2] += allowed;
            sum[3] += kcal <= allowed ? 1 : 0;
        }
        List<CalorieBalanceTrend.Point> points = periods.entrySet().stream()
                .map(e -> new CalorieBalanceTrend.Point(e.getKey(), e.getValue()[0],
                        Math.round(e.getValue()[1] / (float) e.getValue()[0]),
                        Math.round(e.getValue()[2] / (float) e.getValue()[0]), e.getValue()[3]))
                .toList();
        if (range == Range.ALL) {
            if (points.isEmpty()) {
                return CalorieBalanceTrend.empty(range, today);
            }
            slotFrom = unit == Unit.DAY ? from : points.get(0).from();
            slotTo = unit == Unit.DAY ? today : points.get(points.size() - 1).from();
        }
        return new CalorieBalanceTrend(range, unit, slotFrom, slotTo, today, points);
    }
}
