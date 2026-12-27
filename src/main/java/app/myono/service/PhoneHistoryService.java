package app.myono.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import app.myono.dto.AthleteNow;
import app.myono.dto.HomeLines;
import app.myono.dto.PhoneHistoryView;
import app.myono.dto.PhoneHistoryView.Point;
import app.myono.dto.PhoneHistoryView.Unit;
import app.myono.model.PhoneFigure;
import app.myono.repository.PhoneHistoryRepository;

/**
 * L'andamento di calorie, passi, sonno, battito a riposo e HRV dal telefono: le medie e la curva della loro pagina (23/10).
 *
 * <p>Da dove a dove: dalla prima lettura che si tiene ({@link HealthStepsService#KEPT_FOR}, dodici mesi) a ieri per
 * passi e calorie - la giornata di oggi non è finita, e un giorno a metà abbasserebbe ogni media alle dieci del mattino
 * - e a stanotte per il sonno, che è una notte finita. Il giorno di passi e calorie è quello della home, che comincia
 * alle 04:00 ({@link AthleteClock#dayOfEatingAt}).
 */
@Service
public class PhoneHistoryService {

    /** Oltre ventisei settimane un punto è un mese: cinquantadue pallini a 360 punti sono una riga, non una curva. */
    static final int WEEKS_ON_A_PHONE = 26;

    private final PhoneHistoryRepository repository;
    private final app.myono.repository.HealthHeartRepository heart;
    private final app.myono.repository.HealthSleepRepository sleep;
    private final boolean enabled;

    public PhoneHistoryService(PhoneHistoryRepository repository, app.myono.repository.HealthHeartRepository heart,
            app.myono.repository.HealthSleepRepository sleep, @Value("${app.health.enabled:false}") boolean enabled) {
        this.repository = repository;
        this.heart = heart;
        this.sleep = sleep;
        this.enabled = enabled;
    }

    /**
     * The heart rate of the last twenty-four hours and the stages of the last night (15/12): the home's Heart and Sleep
     * tiles and their pages. Two small reads, nothing when the reading from the phone is off.
     */
    public app.myono.dto.PhoneShapes shapes(UUID userId, AthleteNow now) {
        if (!enabled) {
            return app.myono.dto.PhoneShapes.none();
        }
        var heartDays = heart.bandsFrom(userId, now.today().minusDays(1))
                .map(days -> app.myono.dto.PhoneShapes.Heart.of(days.yesterday(), days.today(), now.time(),
                        days.resting(), days.provider()))
                .orElse(null);
        var night = sleep.latestStages(userId)
                .filter(stages -> !stages.day().isBefore(now.today().minusDays(1)))
                .map(stages -> app.myono.dto.PhoneShapes.Sleep.of(stages.day(), stages.stages()))
                .orElse(null);
        return new app.myono.dto.PhoneShapes(heartDays, night);
    }

    /**
     * L'andamento di un numero nel periodo scelto, o la pagina vuota quando non c'è niente (o la lettura dal telefono è
     * spenta). Le medie sono sempre le stesse tre; cambia la curva:
     * <ul>
     *   <li>{@code S}: gli ultimi sette giorni, uno per punto;</li>
     *   <li>{@code M}: le ultime quattro settimane, da lunedì, la media di ciascuna (quella in corso compresa);</li>
     *   <li>{@code All}: tutto quello che si tiene, a settimane, o a mesi oltre {@link #WEEKS_ON_A_PHONE}.</li>
     * </ul>
     */
    public PhoneHistoryView of(UUID userId, PhoneFigure figure, AthleteNow now, PhoneHistoryView.Range range) {
        if (!enabled) {
            return PhoneHistoryView.empty(figure, range);
        }
        LocalDate until = until(figure, now);
        LocalDate since = until.minus(HealthStepsService.KEPT_FOR);
        LocalDate last = until.minusDays(1);
        return repository.averages(userId, figure, since, until, until.minusDays(7), until.minusDays(30))
                .map(averages -> switch (range) {
                    case WEEK -> {
                        LocalDate from = until.minusDays(7);
                        yield new PhoneHistoryView(figure, averages,
                                repository.points(userId, figure, from, until, Unit.DAY), range, Unit.DAY, from, last);
                    }
                    case MONTH -> {
                        LocalDate thisWeek = last.with(DayOfWeek.MONDAY);
                        LocalDate from = thisWeek.minusWeeks(3);
                        yield new PhoneHistoryView(figure, averages,
                                repository.points(userId, figure, from, until, Unit.WEEK), range, Unit.WEEK, from,
                                thisWeek);
                    }
                    case ALL -> {
                        Unit unit = averages.first().isBefore(until.minusWeeks(WEEKS_ON_A_PHONE)) ? Unit.MONTH
                                : Unit.WEEK;
                        List<Point> points = repository.points(userId, figure, since, until, unit);
                        yield new PhoneHistoryView(figure, averages, points, range, unit, points.get(0).from(),
                                points.get(points.size() - 1).from());
                    }
                })
                .orElseGet(() -> PhoneHistoryView.empty(figure, range));
    }

    /** The home's small lines: the last seven days of calories, steps, sleep and HRV, in one query. */
    public HomeLines homeLines(UUID userId, AthleteNow now) {
        if (!enabled) {
            return HomeLines.none();
        }
        LocalDate since = now.today().minusDays(HomeLines.DAYS - 1L);
        return HomeLines.of(repository.lastWeek(userId, since, now.today().plusDays(1)), since);
    }

    /** The average resting heart rate of each month of a year which has a reading, oldest first (27/12, «Il tuo 2026»). */
    public List<Point> restingByMonth(UUID userId, int year) {
        if (!enabled) {
            return List.of();
        }
        return repository.points(userId, PhoneFigure.RESTING, LocalDate.of(year, 1, 1), LocalDate.of(year + 1, 1, 1),
                Unit.MONTH);
    }

    /** The latest day the phone sent for a heart figure, today's included: the value at the top of its page. */
    public Optional<Point> lastDay(UUID userId, PhoneFigure figure, AthleteNow now) {
        if (!enabled) {
            return Optional.empty();
        }
        LocalDate until = until(figure, now);
        return repository.lastDay(userId, figure, until.minus(HealthStepsService.KEPT_FOR), until);
    }

    /**
     * Il giorno dopo l'ultimo che conta: oggi per passi e calorie (escluso), domani per il sonno e il cuore (stanotte e
     * oggi incluse: una notte finita, e la media del giorno che il telefono ha già calcolato).
     */
    static LocalDate until(PhoneFigure figure, AthleteNow now) {
        return figure.countsToday() ? now.today().plusDays(1) : AthleteClock.dayOfEatingAt(now.moment());
    }
}
