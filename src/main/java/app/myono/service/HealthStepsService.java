package app.myono.service;

import app.myono.dto.HealthReadWindow;
import app.myono.dto.HealthStepsUpload;
import app.myono.dto.HealthStepsView;
import app.myono.model.PhoneRead;
import app.myono.repository.HealthConsentRepository;
import app.myono.repository.HealthStepsRepository;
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
        // Spenti dalla pagina «I tuoi consensi» (23/10): i passi non si scrivono, e le calorie da sole tolte dai giorni. Una
        // pagina aperta da prima dello spegnimento li manda ancora; senza errore, perché non ha sbagliato niente. Le calorie
        // tolte lasciano quelle di prima (il COALESCE del repository): «quello che è arrivato resta». E dal 25/10 le calorie
        // hanno un consenso loro (V175): senza, si tolgono come spente - i passi non hanno sbagliato niente.
        var off = consents.switchedOff(userId).keySet();
        if (off.contains(PhoneRead.STEPS)) {
            return;
        }
        boolean energyOff = off.contains(PhoneRead.ENERGY)
                || !consents.grantedAt(userId).containsKey(HealthConsentRepository.ENERGY);
        List<HealthStepsUpload.Day> days = energyOff
                ? upload.days().stream().map(day -> new HealthStepsUpload.Day(day.date(), day.steps())).toList()
                : upload.days();
        // The consent is the gate, and the first thing written: no consent to the text of today, nothing
        // read (D6). The row's lock is what makes a withdrawal arriving now wait, and take these days too.
        if (!consents.readUnderConsent(userId, HealthConsentRepository.STEPS, observedAt)) {
            throw new NoHealthConsent();
        }
        repository.save(userId, upload.provider(), zone, observedAt, days);
    }

    @Transactional(readOnly = true)
    public List<HealthStepsView> recent(UUID userId) { return repository.recent(userId); }

    /**
     * How long steps and sleep are kept: twelve months, and what is older goes by itself. Davide,
     * 25/09 (S-188). Before, the pages read the last fourteen rows and every other row stayed
     * forever with nobody reading it - 365 a year per athlete, and sleep is health data.
     */
    public static final java.time.Period KEPT_FOR = java.time.Period.ofMonths(12);

    /** The oldest day kept, in the zone the nightly jobs run in: a day either way changes nothing. */
    static LocalDate oldestKept() {
        return LocalDate.now(java.time.ZoneId.of("Europe/Rome")).minus(KEPT_FOR);
    }

    /**
     * Drops the days of steps older than {@link #KEPT_FOR}, in slices, whether or not the pilot is
     * on: an athlete who synced before it was closed still has rows. Here because this class owns
     * the table, like {@code HealthRateLimiter} its windows.
     */
    @org.springframework.scheduling.annotation.Scheduled(
            cron = "${app.health.readings-purge-cron:0 20 3 * * *}", zone = "Europe/Rome")
    public void purgeOld() {
        LocalDate oldest = oldestKept();
        int gone = app.myono.util.SlicedPurge.run(limit -> repository.deleteBefore(oldest, limit)).removed();
        if (gone > 0) {
            org.slf4j.LoggerFactory.getLogger(HealthStepsService.class)
                    .info("Purged {} days of steps older than {}", gone, oldest);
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
    public List<HealthStepsView> forThePrompt(UUID userId) {
        return enabled ? repository.forTheCoach(userId) : List.of();
    }

    /**
     * I passi della casella della home: quelli del giorno alimentare, che comincia alle 04:00 (Luca, 21/10: «alle 04:00 ora
     * locale dobbiamo azzerare il contatore»). Prima era l'ultimo giorno letto, e alle 09:47 la home diceva ancora i 7212
     * del giorno prima. Di quel giorno ancora niente - una lettura non c'è stata, o è presto - è zero, di quel giorno; mai
     * letto niente, la casella non c'è. Fra mezzanotte e le 04:00 il giorno è ancora ieri, come per i pasti. Spenti dalla
     * pagina «I tuoi consensi», solo il giorno se è arrivato, senza lo zero.
     *
     * @param day il giorno alimentare dell'atleta ({@code AthleteClock.dayOfEatingAt})
     */
    @Transactional(readOnly = true)
    public java.util.Optional<HealthStepsView> forTheHome(UUID userId, LocalDate day) {
        if (!enabled) {
            return java.util.Optional.empty();
        }
        // Spenti (23/10): il giorno com'è arrivato, se è arrivato, e mai lo zero - nessuno li legge più, e «0 passi» oggi
        // sarebbe una misura che non c'è stata.
        if (consents.isOff(userId, PhoneRead.STEPS)) {
            return repository.ofDay(userId, day);
        }
        return repository.latest(userId).map(last -> repository.ofDay(userId, day)
                .orElse(new HealthStepsView(last.provider(), day, last.timeZone(), 0)));
    }

    /**
     * I passi medi delle quattro settimane finite ieri, per le abitudini della notte ({@link PhoneEvidence}): solo con il
     * consenso per il coach, e vuoti con il pilota spento. Oggi non entra: alle tre di notte è un giorno appena iniziato.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<HealthStepsRepository.StepsAverage> forTheHabits(UUID userId, LocalDate today) {
        return enabled ? repository.averageForTheCoach(userId, today.minusDays(PhoneEvidence.WINDOW_DAYS), today)
                : java.util.Optional.empty();
    }

    /** The steps of each day of a stretch, empty with the pilot off: {@link FatigueEstimate}, which stays on the page. */
    @Transactional(readOnly = true)
    public java.util.Map<LocalDate, Integer> between(UUID userId, LocalDate from, LocalDate to) {
        return enabled ? repository.between(userId, from, to) : java.util.Map.of();
    }

    /**
     * I passi medi dei {@code days} giorni finiti ieri, per l'andamento della condizione ({@link Condition}): con il
     * consenso per il coach, come le abitudini. Oggi non entra: è un giorno a metà.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<HealthStepsRepository.StepsAverage> averageForTheCondition(UUID userId, LocalDate today,
            int days) {
        return enabled ? repository.averageForTheCoach(userId, today.minusDays(days), today)
                : java.util.Optional.empty();
    }

    /**
     * The day's calories as the phone summed them (V168), or empty with the pilot off or no reading of that day. A day whose
     * reading brought the resting calories and no active ones, from a phone that does send them, is zero active: Health has no
     * active sample yet on a rest day, and its sum is absent rather than zero (14/12, «0 kcal, in arrivo dal telefono»).
     */
    @Transactional(readOnly = true)
    public java.util.Optional<HealthStepsRepository.DayEnergy> energyOf(UUID userId, LocalDate day) {
        if (!enabled) {
            return java.util.Optional.empty();
        }
        var read = repository.energyOf(userId, day);
        if (read.isPresent() || !repository.sendsEnergySince(userId, day.minusDays(7))) {
            return read;
        }
        return repository.basalOf(userId, day).map(basal -> new HealthStepsRepository.DayEnergy(0, basal));
    }

    /**
     * Se il telefono dell'atleta manda le calorie: una lettura con le calorie negli ultimi sette giorni. Serve a dire «non ancora
     * arrivate» invece di niente quando oggi non ci sono, e a non dirlo a chi ha un'app che non le legge, né a chi le ha spente
     * (o ha spento i passi) dalla pagina «I tuoi consensi».
     */
    @Transactional(readOnly = true)
    public boolean sendsEnergy(UUID userId, LocalDate today) {
        // Spente, o spenti i passi con cui viaggiano (23/10): non arrivano più, e «non ancora arrivate» prometterebbe il
        // contrario.
        if (!enabled) {
            return false;
        }
        var off = consents.switchedOff(userId).keySet();
        return !off.contains(PhoneRead.ENERGY) && !off.contains(PhoneRead.STEPS)
                && repository.sendsEnergySince(userId, today.minusDays(7));
    }

    /**
     * Every day of steps of this athlete. Called by {@link PhoneImports#eraseAll}, which withdraws the
     * consent first and holds the three deletions in one transaction.
     */
    @Transactional
    public void delete(UUID userId) {
        repository.deleteForUser(userId);
    }
}
