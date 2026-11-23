package app.myono.service;

import app.myono.dto.HealthReadWindow;
import app.myono.dto.HealthSleepUpload;
import app.myono.dto.HealthSleepView;
import app.myono.dto.SleepAverage;
import app.myono.repository.HealthConsentRepository;
import app.myono.repository.HealthSleepRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Le notti importate dal telefono.
 *
 * <p>Non entrano nella prontezza e non entrano nel carico, esattamente come i passi. È una decisione, non una
 * dimenticanza — *"poi si deciderà se includere passi e sonno nella prontezza"* — e finché resta aperta il numero
 * misurato non deve mescolarsi con il sonno che l'atleta dichiara nel check-in giornaliero: sono due risposte alla
 * stessa domanda, e un punteggio che le sommasse non saprebbe più dire quale delle due sta riportando. Al coach
 * arrivano, con il consenso al testo che lo dice: le ultime notti nel blocco di Salute
 * ({@code HealthSleepRepository.forTheCoach}, S-130) e dal 22/10 la media di quattro settimane come abitudine
 * ({@link #forTheHabits}, {@link PhoneEvidence}).
 */
@Service
public class HealthSleepService {
    private final HealthSleepRepository repository;
    private final HealthConsentRepository consents;
    private final boolean enabled;

    public HealthSleepService(HealthSleepRepository repository, HealthConsentRepository consents,
            @Value("${app.health.enabled:false}") boolean enabled) {
        this.repository = repository;
        this.consents = consents;
        this.enabled = enabled;
    }

    /**
     * Le notti arrivate per la prima volta (23/11): chi le aspettava - il buongiorno scritto senza la notte appena passata,
     * {@code DayBookends} - riprende i suoi consigli. Pubblicato dentro alla transazione del salvataggio, ascoltato dopo il
     * commit. Un setter e non il costruttore, come {@code DayBookends.setPlanFeatures}: le prove che costruiscono la classe a
     * mano restano com'erano, e senza Spring non si pubblica niente.
     */
    private org.springframework.context.ApplicationEventPublisher events = event -> { };

    @org.springframework.beans.factory.annotation.Autowired
    public void setEvents(org.springframework.context.ApplicationEventPublisher events) {
        this.events = events;
    }

    /** Le notti scritte da una lettura che prima non c'erano, con almeno un minuto di sonno. */
    public record NightsArrived(UUID userId, java.util.Set<LocalDate> dates) {
        public NightsArrived {
            dates = dates == null ? java.util.Set.of() : java.util.Set.copyOf(dates);
        }
    }

    @Transactional
    public void save(UUID userId, HealthSleepUpload upload, String zone, Instant observedAt,
            List<HealthReadWindow> plan) {
        Map<LocalDate, HealthReadWindow> windows = plan.stream().collect(
                Collectors.toMap(HealthReadWindow::date, Function.identity()));
        var seen = new HashSet<LocalDate>();
        // Notti ripetute o fuori dal piano emesso: rifiutate tutte insieme, come per i passi.
        for (var night : upload.nights()) {
            if (!windows.containsKey(night.date()) || !seen.add(night.date())) {
                throw new IllegalArgumentException("Invalid health read window");
            }
        }
        // Spento dalla pagina «I tuoi consensi» (23/10): non si scrive, come per i passi.
        if (consents.isOff(userId, app.myono.model.PhoneRead.SLEEP)) {
            return;
        }
        // Il consenso fa da cancello, come per i passi (D6): senza, niente di letto si scrive.
        if (!consents.readUnderConsent(userId, HealthConsentRepository.SLEEP, observedAt)) {
            throw new NoHealthConsent();
        }
        // Quali notti sono nuove, prima di scriverle: una lettura sola sull'intervallo della lettura.
        java.util.Set<LocalDate> before = new HashSet<>();
        if (!upload.nights().isEmpty()) {
            LocalDate first = seen.stream().min(LocalDate::compareTo).orElseThrow();
            LocalDate last = seen.stream().max(LocalDate::compareTo).orElseThrow();
            repository.nightsBetween(userId, first, last).forEach(night -> before.add(night.date()));
        }
        repository.save(userId, upload.provider(), zone, observedAt, upload.nights());
        java.util.Set<LocalDate> arrived = new HashSet<>();
        for (var night : upload.nights()) {
            if (night.minutes() > 0 && !before.contains(night.date())) {
                arrived.add(night.date());
            }
        }
        if (!arrived.isEmpty()) {
            events.publishEvent(new NightsArrived(userId, arrived));
        }
    }

    @Transactional(readOnly = true)
    public List<HealthSleepView> recent(UUID userId) { return repository.recent(userId); }

    /**
     * Le notti di un intervallo, una per giorno: il sonno rilevato nel grafico del check-up (22/11). Vuote a pilota
     * spento, come {@link #latest}: chi ha sincronizzato prima della chiusura ha ancora le sue righe, e il grafico
     * continuava a dire «Rilevato dall'orologio» (revisione del 22/11).
     */
    @Transactional(readOnly = true)
    public List<HealthSleepView> nightsBetween(UUID userId, LocalDate from, LocalDate to) {
        return enabled ? repository.nightsBetween(userId, from, to) : List.of();
    }

    /**
     * The average night over the twelve months kept, for the Connections page: Davide, 25/09
     * (S-188), «si mostra la media del sonno sui 12 mesi». Empty with the pilot off, like
     * {@link #latest}.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<SleepAverage> yearAverage(UUID userId) {
        return enabled ? repository.averageSince(userId, HealthStepsService.oldestKept())
                : java.util.Optional.empty();
    }

    /**
     * La notte media delle quattro settimane finite ieri, per le abitudini della notte ({@link PhoneEvidence}): solo con
     * il consenso per il coach, e vuota con il pilota spento.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<SleepAverage> forTheHabits(UUID userId, LocalDate today) {
        return enabled ? repository.averageForTheCoach(userId, today.minusDays(PhoneEvidence.WINDOW_DAYS), today)
                : java.util.Optional.empty();
    }

    /**
     * La notte che finisce oggi (il giorno del risveglio), per la condizione ({@link Condition}): solo con il consenso per
     * il coach, come le abitudini, perché il numero dell'anello arriva nel prompt. Vuota a pilota spento o senza la notte.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<Integer> nightForTheCondition(UUID userId, LocalDate today) {
        return enabled ? repository.averageForTheCoach(userId, today, today.plusDays(1)).map(SleepAverage::minutes)
                : java.util.Optional.empty();
    }

    /**
     * Drops the nights older than {@link HealthStepsService#KEPT_FOR}, the same twelve months as the
     * steps, in slices and whether or not the pilot is on. Five minutes after the steps, so the two
     * never share a moment of the night.
     */
    @org.springframework.scheduling.annotation.Scheduled(
            cron = "${app.health.sleep-purge-cron:0 25 3 * * *}", zone = "Europe/Rome")
    public void purgeOld() {
        LocalDate oldest = HealthStepsService.oldestKept();
        int gone = app.myono.util.SlicedPurge.run(limit -> repository.deleteBefore(oldest, limit)).removed();
        if (gone > 0) {
            org.slf4j.LoggerFactory.getLogger(HealthSleepService.class)
                    .info("Purged {} nights of sleep older than {}", gone, oldest);
        }
    }

    /**
     * Le stesse letture per il coach, vuote a pilota spento e finché l'atleta non ha detto sì al
     * testo che dice che vanno al coach (S-130: quello di prima diceva il contrario).
     *
     * <p>La bandiera si legge qui e non da chi chiama, come in {@code latest()}: un atleta che ha
     * sincronizzato prima che il pilota venisse chiuso ha ancora le sue righe, e un coach che ne
     * parlasse citerebbe numeri che l'atleta sullo schermo non vede piu'. Il consenso lo guarda la
     * query ({@code forTheCoach}).
     */
    public List<HealthSleepView> forThePrompt(UUID userId) {
        return enabled ? repository.forTheCoach(userId) : List.of();
    }

    /** L'ultima notte importata, per la casella sulla home. Vuota a pilota spento. */
    @Transactional(readOnly = true)
    public java.util.Optional<HealthSleepView> latest(UUID userId) {
        return enabled ? repository.latest(userId) : java.util.Optional.empty();
    }

    /**
     * Tutte le notti dell'atleta. La chiama {@link PhoneImports#eraseAll}, che ritira il consenso per
     * primo e tiene le tre cancellazioni in una transazione.
     */
    @Transactional
    public void delete(UUID userId) {
        repository.deleteForUser(userId);
    }
}
