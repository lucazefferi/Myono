package app.koraei.service;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.DailyCheckInForm;
import app.koraei.dto.DailyCheckInView;
import app.koraei.model.DailyCheckIn;
import app.koraei.model.SorenessArea;
import app.koraei.repository.DailyCheckInRepository;

/**
 * Records and reads the athlete's five subjective daily signals.
 *
 * <p>The date is never accepted from HTTP. It comes from {@link AthleteClock#wakingDay(UUID)}, so a
 * late night belongs to the day the athlete is still living and a caller cannot overwrite another
 * date. The authenticated id is supplied by the controller and remains part of every repository
 * operation.
 */
@Service
public class DailyCheckInService {

    private static final Logger log = LoggerFactory.getLogger(DailyCheckInService.class);
    private static final int MIN_LEVEL = 1;
    private static final int MAX_LEVEL = 5;

    private final DailyCheckInRepository checkIns;
    private final AthleteClock clock;

    public DailyCheckInService(DailyCheckInRepository checkIns, AthleteClock clock) {
        this.checkIns = checkIns;
        this.clock = clock;
    }

    /** The check-in for the athlete's current waking day, if they have completed it. */
    @Transactional(readOnly = true)
    public Optional<DailyCheckInView> today(UUID userId) {
        LocalDate day = clock.wakingDay(userId);
        return checkIns.findByKeyUserIdAndKeyCheckInDate(userId, day).map(this::viewOf);
    }

    /**
     * Creates or replaces today's answers atomically.
     *
     * <p>Bean Validation protects the controller boundary; these checks are repeated here so an
     * internal caller cannot persist an impossible level. Areas are a typed enum set, never free
     * text. If DOMS is absent (level 1), stale area choices are discarded.
     */
    @Transactional
    public void saveToday(UUID userId, DailyCheckInForm form) {
        if (userId == null || form == null || !form.isComplete()) {
            throw new IllegalArgumentException("All daily check-in metrics are required");
        }

        int sleep = level(form.getSleepQuality());
        int fatigue = level(form.getFatigueLevel());
        int soreness = level(form.getSorenessLevel());
        int stress = level(form.getStressLevel());
        int motivation = level(form.getMotivationLevel());

        Set<SorenessArea> submitted = form.getSorenessAreas();
        EnumSet<SorenessArea> areas = submitted == null || submitted.isEmpty()
                ? EnumSet.noneOf(SorenessArea.class)
                : EnumSet.copyOf(submitted);
        if (soreness == 1) {
            areas.clear();
        }

        int changed = checkIns.upsert(userId, clock.wakingDay(userId), sleep, fatigue, soreness,
                stress, motivation, SorenessArea.maskOf(areas));
        if (changed != 1) {
            throw new IllegalStateException("Daily check-in upsert affected " + changed + " rows");
        }

        // Deliberately do not log the five health signals or body areas.
        log.info("Daily check-in saved for user {}", userId);
    }

    private static int level(Integer value) {
        if (value == null || value < MIN_LEVEL || value > MAX_LEVEL) {
            throw new IllegalArgumentException("Daily check-in levels must be between 1 and 5");
        }
        return value;
    }

    private DailyCheckInView viewOf(DailyCheckIn checkIn) {
        return new DailyCheckInView(
                checkIn.getCheckInDate(),
                checkIn.getSleepQuality(),
                checkIn.getFatigueLevel(),
                checkIn.getSorenessLevel(),
                checkIn.getStressLevel(),
                checkIn.getMotivationLevel(),
                SorenessArea.fromMask(checkIn.getSorenessAreasMask()),
                checkIn.getUpdatedAt());
    }
}
