package app.hybrx.service;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.PhoneHistoryView;
import app.hybrx.model.PhoneFigure;
import app.hybrx.repository.PhoneHistoryRepository;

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

    /** L'andamento di un numero, o la pagina vuota quando non c'è niente (o la lettura dal telefono è spenta). */
    public PhoneHistoryView of(UUID userId, PhoneFigure figure, AthleteNow now) {
        if (!enabled) {
            return PhoneHistoryView.empty(figure);
        }
        LocalDate until = until(figure, now);
        LocalDate since = until.minus(HealthStepsService.KEPT_FOR);
        return repository.averages(userId, figure, since, until, until.minusDays(7), until.minusDays(30))
                .map(averages -> {
                    boolean byMonth = averages.first().isBefore(until.minusWeeks(WEEKS_ON_A_PHONE));
                    return new PhoneHistoryView(figure, averages,
                            repository.points(userId, figure, since, until, byMonth), byMonth);
                })
                .orElseGet(() -> PhoneHistoryView.empty(figure));
    }

    /** Il giorno dopo l'ultimo che conta: oggi per passi e calorie (escluso), domani per il sonno (stanotte inclusa). */
    static LocalDate until(PhoneFigure figure, AthleteNow now) {
        return figure == PhoneFigure.SLEEP ? now.today().plusDays(1) : AthleteClock.dayOfEatingAt(now.moment());
    }
}
