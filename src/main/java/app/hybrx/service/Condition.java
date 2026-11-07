package app.hybrx.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.ConditionToday;
import app.hybrx.dto.ConditionToday.Reason;
import app.hybrx.dto.ConditionToday.Source;
import app.hybrx.dto.DailyCheckInView;
import app.hybrx.repository.HealthStepsRepository.StepsAverage;

/**
 * La condizione completa: quello che il carico non vede, letto dalle classi che lo sanno e tolto dall'anello.
 *
 * <p>Luca, 29/10: <i>«Condizione deve sempre considerare anche sonno, check-up, trend passi e macro assunti»</i>. Il
 * carico ({@code DashboardSummary.readiness}) resta la base; qui si decide quanto gli tolgono la notte, il check-up, i
 * passi, e dal 07/11 i dolori e gli infortuni aperti al posto dei pasti di ieri (Luca: <i>«le calorie lasciamole
 * fuori»</i>), con i punti in {@link Reason}. Un dato che manca non toglie niente: si dice mancante.
 *
 * <p>Il sonno e i passi sono quelli che l'atleta ha detto di mandare al coach (le letture {@code ...ForTheCoach}): il
 * numero dell'anello arriva nel prompt, e un numero fatto con il sonno non deve portarcelo dove il consenso non c'è.
 */
@Component
public class Condition {

    /** Sotto queste ore di sonno, i tre scalini. */
    private static final int UNDER_7 = 7 * 60;
    private static final int UNDER_6 = 6 * 60;
    private static final int UNDER_5 = 5 * 60;

    /** I passi: tre giorni contro i ventotto, oltre il 150% e sopra i 15.000 al giorno. */
    private static final int STEPS_RECENT_DAYS = 3;
    private static final int STEPS_USUAL_DAYS = 28;
    private static final double STEPS_SPIKE_SHARE = 1.5;
    private static final int STEPS_SPIKE_FLOOR = 15_000;
    /** Una media di un giorno su tre, o di una settimana su quattro, non è un andamento: non si legge. */
    private static final int STEPS_RECENT_ENOUGH = 2;
    private static final int STEPS_USUAL_ENOUGH = 7;

    /** Da qui un dolore toglie di più: la fascia forte di {@code PainAdaptation.Band} (6-10); la media parte dal 3. */
    static final int PAIN_STRONG_FROM = 6;
    static final int PAIN_MODERATE_FROM = 3;

    private final HealthSleepService sleep;
    private final HealthStepsService steps;
    private final DailyCheckInService checkIns;
    private final app.hybrx.repository.PainReportRepository pains;
    private final app.hybrx.repository.AthleteInjuryRepository injuries;
    private final AthleteClock clock;

    public Condition(HealthSleepService sleep, HealthStepsService steps, DailyCheckInService checkIns,
            app.hybrx.repository.PainReportRepository pains, app.hybrx.repository.AthleteInjuryRepository injuries,
            AthleteClock clock) {
        this.sleep = sleep;
        this.steps = steps;
        this.checkIns = checkIns;
        this.pains = pains;
        this.injuries = injuries;
        this.clock = clock;
    }

    /**
     * La condizione di oggi per l'anello. Poche letture, una per fonte (i passi due): la chiama il riepilogo della home,
     * che sta in cache, e non chi lo legge.
     */
    @Transactional(readOnly = true)
    public ConditionToday today(UUID userId) {
        LocalDate today = clock.today(userId);
        int worstPain = pains.openFor(userId).stream()
                .mapToInt(app.hybrx.repository.PainReportRepository.PainReport::intensity).max().orElse(0);
        return of(sleep.nightForTheCondition(userId, today).orElse(null),
                checkIns.recent(userId).orElse(null),
                steps.averageForTheCondition(userId, today, STEPS_RECENT_DAYS).orElse(null),
                steps.averageForTheCondition(userId, today, STEPS_USUAL_DAYS).orElse(null),
                worstPain, injuries.countByUserIdAndResolvedOnIsNull(userId) > 0);
    }

    /**
     * I motivi di oggi dai fatti, senza leggere niente: le regole della §3.0 una per riga.
     *
     * @param sleepMinutes la notte appena passata, dal telefono, o null
     * @param checkUp      l'ultimo check-up entro 48 ore, o null
     * @param lastThree    i passi medi dei tre giorni finiti ieri, o null
     * @param usual        i passi medi dei ventotto giorni finiti ieri, o null
     * @param worstPain    l'ultimo numero del dolore aperto più forte, 0 senza dolori
     * @param injured      se c'è un infortunio aperto
     */
    static ConditionToday of(Integer sleepMinutes, DailyCheckInView checkUp, StepsAverage lastThree,
            StepsAverage usual, int worstPain, boolean injured) {
        List<Reason> reasons = new ArrayList<>();
        Set<Source> missing = EnumSet.noneOf(Source.class);

        // Il sonno del telefono vince sulla qualità detta: è una misura, e contarle tutte e due sarebbe la stessa notte due
        // volte.
        Optional<Reason> night = sleepMinutes != null && sleepMinutes > 0 ? sleepOf(sleepMinutes)
                : checkUp != null ? qualityOf(checkUp.sleepQuality()) : null;
        if (night == null) {
            missing.add(Source.SLEEP);
        } else {
            night.ifPresent(reasons::add);
        }

        if (checkUp == null) {
            missing.add(Source.CHECK_UP);
        } else {
            if (checkUp.fatigueLevel() >= 5) {
                reasons.add(Reason.FATIGUE_5);
            } else if (checkUp.fatigueLevel() == 4) {
                reasons.add(Reason.FATIGUE_4);
            }
            if (checkUp.sorenessLevel() >= 4) {
                reasons.add(Reason.SORENESS);
            }
        }

        if (lastThree == null || usual == null || lastThree.days() < STEPS_RECENT_ENOUGH
                || usual.days() < STEPS_USUAL_ENOUGH) {
            missing.add(Source.STEPS);
        } else if (lastThree.steps() > STEPS_SPIKE_FLOOR && lastThree.steps() > usual.steps() * STEPS_SPIKE_SHARE) {
            reasons.add(Reason.STEPS_SPIKE);
        }

        // Il dolore più forte, uno solo: due dolori non sono due motivi, come una notte non è tre righe. E l'infortunio.
        if (worstPain >= PAIN_STRONG_FROM) {
            reasons.add(Reason.PAIN_STRONG);
        } else if (worstPain >= PAIN_MODERATE_FROM) {
            reasons.add(Reason.PAIN_MODERATE);
        }
        if (injured) {
            reasons.add(Reason.INJURY);
        }
        return new ConditionToday(reasons, missing, checkUp == null ? null : checkUp.updatedAt());
    }

    /**
     * La riga del prompt: cosa la condizione ha tolto oggi oltre al carico, e cosa non sapeva. Una sola, per ogni coach che
     * legge l'anello ({@code AthletePortrait}, il commento della home): l'anello e la frase del coach dicono la stessa
     * cifra, e il coach non deve spiegare con «troppe sedute» dieci punti tolti da una notte corta.
     */
    static String forThePrompt(ConditionToday today) {
        StringBuilder line = new StringBuilder("  Then the server takes off ").append(today.points())
                .append(" (at most ").append(ConditionToday.MOST).append(") for what training cannot see");
        if (today.reasons().isEmpty()) {
            line.append(": nothing today");
        } else {
            line.append(": ").append(String.join(", ", today.reasons().stream().map(Condition::said).toList()));
        }
        if (!today.missing().isEmpty()) {
            line.append("; not known today, so it takes nothing off: ").append(String.join(", ",
                    today.missingInOrder().stream().map(source -> source.name().toLowerCase(java.util.Locale.ROOT)
                            .replace('_', '-')).toList()));
        }
        return line.append(". This is already inside the readiness score: do not subtract it again, and do not"
                + " build a score of your own.\n").toString();
    }

    private static String said(Reason reason) {
        return switch (reason) {
            case SLEEP_UNDER_7 -> "slept under 7 hours last night (-5)";
            case SLEEP_UNDER_6 -> "slept under 6 hours last night (-10)";
            case SLEEP_UNDER_5 -> "slept under 5 hours last night (-15)";
            case SLEEP_QUALITY_2 -> "check-up sleep quality 2/5 (-5)";
            case SLEEP_QUALITY_1 -> "check-up sleep quality 1/5 (-10)";
            case FATIGUE_4 -> "check-up fatigue 4/5 (-5)";
            case FATIGUE_5 -> "check-up fatigue 5/5 (-10)";
            case SORENESS -> "check-up soreness 4 or 5/5 (-5)";
            case STEPS_SPIKE -> "three days of steps over 150% of usual and over 15,000 a day (-5)";
            case PAIN_MODERATE -> "an open pain, moderate (-5)";
            case PAIN_STRONG -> "an open pain, strong (-10)";
            case INJURY -> "an open injury (-10)";
        };
    }

    private static Optional<Reason> sleepOf(int minutes) {
        if (minutes < UNDER_5) {
            return Optional.of(Reason.SLEEP_UNDER_5);
        }
        if (minutes < UNDER_6) {
            return Optional.of(Reason.SLEEP_UNDER_6);
        }
        return minutes < UNDER_7 ? Optional.of(Reason.SLEEP_UNDER_7) : Optional.empty();
    }

    private static Optional<Reason> qualityOf(int quality) {
        if (quality <= 1) {
            return Optional.of(Reason.SLEEP_QUALITY_1);
        }
        return quality == 2 ? Optional.of(Reason.SLEEP_QUALITY_2) : Optional.empty();
    }
}
