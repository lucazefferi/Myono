package app.myono.service;

import app.myono.dto.AthleteNow;
import app.myono.model.SportType;
import app.myono.repository.WeekProgressRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * How much the athlete has been running, for a plan towards a race that nobody told the kilometres of (28/12): without them
 * who runs 45 km a week was given the week of who starts, and a marathon with a longest run of 13 km.
 */
@Service
public class RecentRuns {

    /** The weeks looked back on: enough that one of rest does not say the whole. */
    static final int WEEKS = 4;

    private final WeekProgressRepository weeks;

    public RecentRuns(WeekProgressRepository weeks) {
        this.weeks = weeks;
    }

    /** The kilometres of an average week of the last four, or null for who has not run. */
    @Transactional(readOnly = true)
    public BigDecimal weeklyKm(UUID userId, AthleteNow now) {
        var from = now.today().minusWeeks(WEEKS).atStartOfDay(now.zone()).toInstant();
        var ran = weeks.since(userId, from, now.zone()).get(SportType.RUNNING);
        BigDecimal km = ran == null ? BigDecimal.ZERO
                : BigDecimal.valueOf(ran.distanceMeters() / 1000 / WEEKS).setScale(0, RoundingMode.HALF_UP);
        return km.signum() > 0 ? km : null;
    }
}
