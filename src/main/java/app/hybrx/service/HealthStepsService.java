package app.hybrx.service;

import app.hybrx.dto.HealthReadWindow;
import app.hybrx.dto.HealthStepsUpload;
import app.hybrx.dto.HealthStepsView;
import app.hybrx.repository.HealthConsentRepository;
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
    private final HealthConsentRepository consents;
    private final boolean enabled;

    public HealthStepsService(HealthStepsRepository repository, HealthConsentRepository consents,
            @org.springframework.beans.factory.annotation.Value("${app.health.enabled:false}")
            boolean enabled) {
        this.repository = repository;
        this.consents = consents;
        this.enabled = enabled;
    }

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
        // The moment they agreed, written in the same transaction as the data read under it: a
        // consent nobody can produce afterwards is a consent that was never demonstrated.
        consents.record(userId, HealthConsentRepository.STEPS, observedAt);
        repository.save(userId, upload.provider(), zone, observedAt, upload.days(), windows);
    }

    @Transactional(readOnly = true)
    public List<HealthStepsView> recent(UUID userId) { return repository.recent(userId); }

    /**
     * Le stesse letture per il coach, vuote a pilota spento e finché l'atleta non ha detto sì al
     * testo che dice che vanno al coach (S-130: quello di prima diceva il contrario).
     *
     * <p>La bandiera si legge qui e non da chi chiama, come in {@code latest()}: un atleta che ha
     * sincronizzato prima che il pilota venisse chiuso ha ancora le sue righe, e un coach che ne
     * parlasse citerebbe numeri che l'atleta sullo schermo non vede piu'. Il consenso lo guarda la
     * query ({@code forTheCoach}).
     */
    public List<HealthStepsView> forThePrompt(UUID userId) {
        return enabled ? repository.forTheCoach(userId) : List.of();
    }

    /**
     * The last day of steps this athlete imported, for the home page.
     *
     * <p>The flag is read here rather than by each caller: the home and the importer's refresh both
     * draw the same tile, and a switch consulted in two places is a switch that ends up meaning two
     * things. Empty when the pilot is off, which makes the tile disappear rather than appear empty.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<HealthStepsView> latest(UUID userId) {
        return enabled ? repository.latest(userId) : java.util.Optional.empty();
    }

    /** Erasing the imports withdraws the consent with them: one button, both meanings. */
    @Transactional
    public void delete(UUID userId) {
        repository.deleteForUser(userId);
        consents.revoke(userId, HealthConsentRepository.STEPS);
    }
}
