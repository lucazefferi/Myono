package app.myono.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import app.myono.dto.AthleteNow;
import app.myono.dto.PhoneHistoryView;
import app.myono.dto.PhoneHistoryView.Point;
import app.myono.dto.PhoneHistoryView.Unit;
import app.myono.model.PhoneFigure;
import app.myono.repository.PhoneHistoryRepository;

/**
 * L'andamento di calorie, passi e sonno dal telefono: le medie e la curva della loro pagina (23/10).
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
    private final boolean enabled;

    public PhoneHistoryService(PhoneHistoryRepository repository,
            @Value("${app.health.enabled:false}") boolean enabled) {
        this.repository = repository;
        this.enabled = enabled;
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

    /** Il giorno dopo l'ultimo che conta: oggi per passi e calorie (escluso), domani per il sonno (stanotte inclusa). */
    static LocalDate until(PhoneFigure figure, AthleteNow now) {
        return figure == PhoneFigure.SLEEP ? now.today().plusDays(1) : AthleteClock.dayOfEatingAt(now.moment());
    }
}
