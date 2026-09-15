package app.hybrx.service;

import app.hybrx.dto.HealthReadWindow;
import app.hybrx.dto.HealthStepsUpload;
import app.hybrx.dto.HealthStepsView;
import app.hybrx.repository.HealthStepsRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Imported observations are kept separate from subjective check-ins and training readiness. */
@Service
public class HealthStepsService {
    private final HealthStepsRepository repository;

    public HealthStepsService(HealthStepsRepository repository) { this.repository = repository; }

    @Transactional
    public void save(UUID userId, HealthStepsUpload upload, String zone, Instant observedAt,
            List<HealthReadWindow> plan) {
        Map<LocalDate, HealthReadWindow> windows = plan.stream().collect(
                Collectors.toMap(HealthReadWindow::date, Function.identity()));
        var seen = new HashSet<LocalDate>();
        // Repeated dates and dates outside the issued read plan are rejected as a whole.
        for (var day : upload.days()) {
            if (!windows.containsKey(day.date()) || !seen.add(day.date())) {
                throw new IllegalArgumentException("Invalid health read window");
            }
        }
        repository.save(userId, upload.provider(), zone, observedAt, upload.days(), windows);
    }

    @Transactional(readOnly = true)
    public List<HealthStepsView> recent(UUID userId) { return repository.recent(userId); }

    @Transactional
    public void delete(UUID userId) { repository.deleteForUser(userId); }
}
