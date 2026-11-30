package app.myono.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.DailyCheckInForm;
import app.myono.dto.DailyCheckInTrendView;
import app.myono.dto.DailyCheckInView;
import app.myono.model.DailyCheckIn;
import app.myono.model.SorenessArea;
import app.myono.repository.DailyCheckInRepository;

/** Application service for the athlete's subjective daily check-up. */
@Service
public class DailyCheckInService {

    private static final Logger log = LoggerFactory.getLogger(DailyCheckInService.class);
    /**
     * Quanto vale un check-up: 48 ore. Dal 30/11 non più per i DOMS, che hanno la loro tabella e scendono di un punto al
     * giorno ({@code DomsRepository}, {@code PainAdaptation.Sore}).
     */
    static final Duration RECENT_WINDOW = Duration.ofHours(48);

    private final DailyCheckInRepository checkIns;
    private final AthleteClock athleteClock;
    private final Clock wallClock;
    private final SelfReportNotes selfReports;
    /** Il sonno rilevato dall'orologio o da Salute, per la qualita' del sonno nel grafico (22/11), o null nelle prove. */
    private HealthSleepService sleepNights;
    /** Chi sente un check-up salvato (09/11: la risposta del coach dopo l'apertura, {@link DayBookends}), o null. */
    private org.springframework.context.ApplicationEventPublisher events;

    @Autowired
    public DailyCheckInService(DailyCheckInRepository checkIns, AthleteClock athleteClock,
            SelfReportNotes selfReports, org.springframework.context.ApplicationEventPublisher events,
            HealthSleepService sleepNights) {
        this(checkIns, athleteClock, Clock.systemUTC(), selfReports);
        this.events = events;
        this.sleepNights = sleepNights;
    }

    public DailyCheckInService(DailyCheckInRepository checkIns, AthleteClock athleteClock,
            SelfReportNotes selfReports, org.springframework.context.ApplicationEventPublisher events) {
        this(checkIns, athleteClock, selfReports, events, null);
    }

    public DailyCheckInService(DailyCheckInRepository checkIns, AthleteClock athleteClock,
            SelfReportNotes selfReports) {
        this(checkIns, athleteClock, Clock.systemUTC(), selfReports);
    }

    /** Package-private clock injection keeps the exact 48-hour boundary deterministic in tests. */
    DailyCheckInService(
            DailyCheckInRepository checkIns,
            AthleteClock athleteClock,
            Clock wallClock) {
        this(checkIns, athleteClock, wallClock, null);
    }

    DailyCheckInService(
            DailyCheckInRepository checkIns,
            AthleteClock athleteClock,
            Clock wallClock,
            SelfReportNotes selfReports) {
        this.checkIns = checkIns;
        this.athleteClock = athleteClock;
        this.wallClock = wallClock;
        this.selfReports = selfReports;
    }

    @Transactional(readOnly = true)
    public Optional<DailyCheckInView> today(UUID userId) {
        return checkIns.findByKeyUserIdAndKeyCheckInDate(
                        userId,
                        athleteClock.wakingDay(userId))
                .map(this::viewOf);
    }

    /**
     * Returns a bounded, tenant-scoped history for the dedicated chart.
     *
     * <p>The requested range is allow-listed again here even though the controller already
     * normalises it. Dates and identity are derived by the server, never accepted from the browser.
     */
    @Transactional(readOnly = true)
    public DailyCheckInTrendView history(UUID userId, int requestedDays) {
        int days = allowedRange(requestedDays);
        LocalDate end = athleteClock.wakingDay(userId);
        // Sei giorni prima del periodo, per la media dei 7 giorni del primo giorno disegnato (22/11).
        LocalDate from = end.minusDays(days + DailyCheckInTrendView.MEAN_DAYS - 2L);
        List<DailyCheckInView> rows = checkIns.findHistory(userId, from, end).stream().map(this::viewOf).toList();
        List<app.myono.dto.HealthSleepView> nights = sleepNights == null ? List.of()
                : sleepNights.nightsBetween(userId, from, end);
        return DailyCheckInTrendView.of(days, end, rows, nights);
    }

    /**
     * The check-ins of the last 7, 30 or 90 days, one per day: what the page draws, and what the
     * coach reads when a question is about how the weeks have gone (contesto del coach, passo 3).
     */
    @Transactional(readOnly = true)
    public List<DailyCheckInView> days(UUID userId, int requestedDays) {
        var endDate = athleteClock.wakingDay(userId);
        var startDate = endDate.minusDays(allowedRange(requestedDays) - 1L);
        return checkIns.findHistory(userId, startDate, endDate).stream()
                .map(this::viewOf)
                .toList();
    }

    private static int allowedRange(int requestedDays) {
        return requestedDays == 7 || requestedDays == 90 ? requestedDays : 30;
    }

    /** L'ultimo check-up, come lo legge il repository: per {@link OnePageReads}, che lo legge una volta per pagina. */
    Optional<app.myono.model.DailyCheckIn> latest(UUID userId) {
        return checkIns.findLatestByUserId(userId);
    }

    /** Returns the latest record only while its server update time is strictly under 48 hours old. */
    @Transactional(readOnly = true)
    public Optional<DailyCheckInView> recent(UUID userId) {
        Instant cutoff = Instant.now(wallClock).minus(RECENT_WINDOW);
        return checkIns.findLatestByUserId(userId)
                .filter(row -> row.getUpdatedAt() != null && row.getUpdatedAt().isAfter(cutoff))
                .map(this::viewOf);
    }

    /**
     * The facts this athlete's check-ups support, for the nightly observation.
     *
     * <p>The check-up is the only place the application hears about sleep, stress, motivation and
     * where it hurts, and until this method existed nothing read it but the dashboard. The counting
     * and every threshold live in {@link CheckInEvidence}; this only decides which days to read.
     *
     * @param days how far back to look, in the athlete's own days
     */
    @Transactional(readOnly = true)
    public List<HabitFact> evidence(UUID userId, int days) {
        return CheckInEvidence.of(lastDays(userId, days));
    }

    /**
     * The check-ins of the last {@code days}, as rows, for the night that reads them beside the
     * workouts ({@code TrainingAfterEffects}): what hurts the morning after is only a fact next to
     * what was done the day before.
     */
    @Transactional(readOnly = true)
    public List<DailyCheckIn> lastDays(UUID userId, int days) {
        java.time.LocalDate today = athleteClock.today(userId);
        return checkIns.findHistory(userId, today.minusDays(days - 1L), today);
    }

    /**
     * I DOMS come voce loro (30/11, V267, DA-FARE §115 E): il check-up li sostituisce tutti. Con un setter: le prove che
     * costruiscono il servizio a mano restano com'erano, e senza non si scrivono.
     */
    private org.springframework.beans.factory.ObjectProvider<app.myono.repository.DomsRepository> doms;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDoms(org.springframework.beans.factory.ObjectProvider<app.myono.repository.DomsRepository> doms) {
        this.doms = doms;
    }

    private app.myono.repository.DomsRepository domsRepository() {
        return doms == null ? null : doms.getIfAvailable();
    }

    /** I DOMS dell'atleta come sono stati detti, dal check-up e dalla chat; vuoti senza il repository. */
    @Transactional(readOnly = true)
    public java.util.List<app.myono.repository.DomsRepository.Doms> doms(UUID userId) {
        app.myono.repository.DomsRepository repository = domsRepository();
        return repository == null ? java.util.List.of() : repository.openFor(userId);
    }

    @Transactional
    public void saveToday(UUID userId, DailyCheckInForm form) {
        if (userId == null || form == null || !form.isComplete()) {
            throw new IllegalArgumentException("All daily check-up metrics are required");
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
        if (soreness <= 1) {
            areas.clear();
        }

        String feedback = cleanFeedback(form.getFeedback());
        java.time.LocalDate day = athleteClock.wakingDay(userId);
        int changed = checkIns.upsert(
                userId,
                day,
                sleep,
                fatigue,
                soreness,
                stress,
                motivation,
                SorenessArea.maskOf(areas));
        if (changed != 1) {
            throw new IllegalStateException("Daily check-up upsert affected " + changed + " rows");
        }
        // Il check-up dice com'è adesso per tutte le zone: i DOMS di prima, anche quelli detti in chat, li sostituisce (30/11).
        app.myono.repository.DomsRepository repository = domsRepository();
        if (repository != null) {
            repository.replaceAll(userId, areas, soreness, day);
        }
        // The words after the numbers, under the lock the upsert took: 1 when they changed, 0 when they
        // are the ones already saved - the same words saved again, or a second tap on the same form.
        // Dal 03/11 le parole non sono piu' un campo del modulo ma quelle di «Come stai oggi?» tenute finche' il
        // check-up non c'e' (CheckUpTalkController): senza parole quelle di oggi restano dove sono. Prima un modulo
        // senza «Tue considerazioni» le avrebbe cancellate (la regola del campo che non arriva, src/main/java/CLAUDE.md).
        boolean newWords = feedback != null && checkIns.writeFeedback(userId, day, feedback) == 1;
        log.info("Daily check-up saved for user {}", userId);

        // The free-text box, read for anything worth keeping. Reported as "il check-up deve
        // generare note": an athlete typing "da due settimane il ginocchio destro fa male sotto
        // carico" in here had told the coach the most important thing anyone had said to it all
        // month, and the sentence reached that evening's prompt and then nothing at all - the next
        // morning the coach did not know it, and no code anywhere could have made it know.
        //
        // After the row is written, never instead of it. The five ratings are the check-up and they
        // are already safe at this point; reading the words is a second, best-effort thing that
        // happens on another thread and cannot fail the save. Null only in the tests that build
        // this service with a fixed clock and no interest in notes.
        //
        // Only words that changed (taglio 7, D9 b, 26/09): correcting the sleep from 3 to 4 re-read and
        // paid for the same sentence, and a double tap paid for it twice. A reading that was skipped -
        // no free slot, the day's cap of notes - is not tried again by saving the same words: new words
        // are, and so is the next thing the athlete writes anywhere else.
        if (selfReports != null && feedback != null && newWords) {
            selfReports.readAndRemember(userId, feedback, "check-up");
        }
        // Il check-up c'è (09/11): chi lo aspetta - la risposta del coach dopo l'apertura della giornata - parte dopo il commit.
        if (events != null) {
            events.publishEvent(new DailyCheckInSaved(userId));
        }
    }

    /** Un check-up salvato: l'atleta e basta, chi ascolta legge il resto da sé (09/11, {@link DayBookends}). */
    public record DailyCheckInSaved(UUID userId) { }

    /** Il giorno del check-up dell'atleta: quello in cui si è svegliato ({@link AthleteClock#wakingDay}). */
    public java.time.LocalDate day(UUID userId) {
        return athleteClock.wakingDay(userId);
    }

    /**
     * Le parole di «Come stai oggi?» (03/11) aggiunte a quelle del check-up di oggi, quando il check-up c'è: le legge
     * il coach come leggeva «Tue considerazioni», e si leggono per le note, solo le nuove, nella corsia di sempre. Senza
     * il check-up di oggi non scrive niente e risponde falso: le tiene chi chiama finché non si salva
     * ({@code CheckUpTalkController}), perché una riga del check-up senza i cinque numeri non esiste.
     *
     * @param words le parole, già tagliate al tetto della casella
     * @return vero se le ha scritte
     */
    @Transactional
    public boolean addWords(UUID userId, String words) {
        String said = words == null ? "" : words.strip();
        java.time.LocalDate day = athleteClock.wakingDay(userId);
        var row = checkIns.findByKeyUserIdAndKeyCheckInDate(userId, day);
        if (row.isEmpty()) {
            return false;
        }
        if (said.isEmpty()) {
            return true;
        }
        if (checkIns.writeFeedback(userId, day, joined(row.get().getFeedback(), said)) == 1 && selfReports != null) {
            selfReports.readAndRemember(userId, said, "check-up");
        }
        return true;
    }

    /**
     * Le parole di prima e quelle nuove, una riga per volta, nel tetto della colonna: oltre, se ne vanno le più vecchie
     * (le ultime sono quelle che valgono oggi), e una riga sola troppo lunga si tiene dalla fine.
     */
    public static String joined(String before, String words) {
        String all = before == null || before.isBlank() ? words : before.strip() + "\n" + words;
        while (all.length() > DailyCheckIn.MAX_FEEDBACK_LENGTH && all.indexOf('\n') >= 0) {
            all = all.substring(all.indexOf('\n') + 1);
        }
        return all.length() > DailyCheckIn.MAX_FEEDBACK_LENGTH
                ? all.substring(all.length() - DailyCheckIn.MAX_FEEDBACK_LENGTH) : all;
    }

    private static int level(Integer value) {
        if (value == null || value < 1 || value > 5) {
            throw new IllegalArgumentException("Daily check-up levels must be between 1 and 5");
        }
        return value;
    }

    private static String cleanFeedback(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = value.strip();
        if (cleaned.length() > DailyCheckIn.MAX_FEEDBACK_LENGTH) {
            throw new IllegalArgumentException("Daily check-up feedback is too long");
        }
        return cleaned.isEmpty() ? null : cleaned;
    }

    private DailyCheckInView viewOf(DailyCheckIn row) {
        return new DailyCheckInView(
                row.getCheckInDate(),
                row.getSleepQuality(),
                row.getFatigueLevel(),
                row.getSorenessLevel(),
                row.getStressLevel(),
                row.getMotivationLevel(),
                SorenessArea.fromMask(row.getSorenessAreasMask()),
                row.getFeedback(),
                row.getUpdatedAt());
    }
}
