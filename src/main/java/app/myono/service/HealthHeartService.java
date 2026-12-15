package app.myono.service;

import app.myono.dto.HealthHeartUpload;
import app.myono.dto.HealthHeartView;
import app.myono.dto.HealthReadWindow;
import app.myono.model.PhoneRead;
import app.myono.repository.HealthConsentRepository;
import app.myono.repository.HealthHeartRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resting heart rate and HRV from the phone (09/12, phase E of SETTIMANA-ADATTIVA). Written under their own consent and
 * switch like the sleep; they reach the coach's health block and their history pages, not the condition: how they move
 * the condition is Davide's to decide, with numbers.
 */
@Service
public class HealthHeartService {
    /** How many days came with each value (15/12, Luca: «Perché hrv non c'è?»): counts only, nothing of the athlete. */
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(HealthHeartService.class);
    private final HealthHeartRepository repository;
    private final HealthConsentRepository consents;
    private final boolean enabled;

    public HealthHeartService(HealthHeartRepository repository, HealthConsentRepository consents,
            @Value("${app.health.enabled:false}") boolean enabled) {
        this.repository = repository;
        this.consents = consents;
        this.enabled = enabled;
    }

    /** Days outside the ticket's calendar days, or repeated, refuse the whole upload; a switched-off read writes nothing. */
    @Transactional
    public void save(UUID userId, HealthHeartUpload upload, String zone, Instant observedAt, List<HealthReadWindow> plan) {
        Set<LocalDate> allowed = new HashSet<>();
        for (var window : plan) {
            allowed.add(window.date());
        }
        var seen = new HashSet<LocalDate>();
        for (var day : upload.days()) {
            if (!allowed.contains(day.date()) || !seen.add(day.date())) {
                throw new IllegalArgumentException("Invalid health read window");
            }
        }
        if (consents.isOff(userId, PhoneRead.HEART)) {
            return;
        }
        if (!consents.readUnderConsent(userId, HealthConsentRepository.HEART, observedAt)) {
            throw new NoHealthConsent();
        }
        repository.save(userId, upload.provider(), zone, observedAt, upload.days());
        LOG.info("Phone heart days: {} sent, {} with resting heart rate, {} with HRV, {} with two-hour slots ({})",
                upload.days().size(),
                upload.days().stream().filter(day -> day.restingBpm() != null).count(),
                upload.days().stream().filter(day -> day.hrvMs() != null).count(),
                upload.days().stream().filter(HealthHeartUpload.Day::hasBands).count(), upload.provider());
    }

    /** The last days for the coach, empty with the pilot off; the consent is checked by the query. */
    public List<HealthHeartView> forThePrompt(UUID userId) {
        return enabled ? repository.forTheCoach(userId) : List.of();
    }

    /** Every day of the athlete: called by {@link PhoneImports#eraseAll}, after the consents are withdrawn. */
    @Transactional
    public void forget(UUID userId) {
        repository.deleteForUser(userId);
    }

    /** Drops the days older than twelve months, like steps and sleep, in slices; five minutes after the sleep. */
    @Scheduled(cron = "${app.health.heart-purge-cron:0 27 3 * * *}", zone = "Europe/Rome")
    public void purgeOld() {
        LocalDate oldest = HealthStepsService.oldestKept();
        int gone = app.myono.util.SlicedPurge.run(limit -> repository.deleteBefore(oldest, limit)).removed();
        if (gone > 0) {
            org.slf4j.LoggerFactory.getLogger(HealthHeartService.class)
                    .info("Purged {} days of resting heart rate and HRV older than {}", gone, oldest);
        }
    }
}
