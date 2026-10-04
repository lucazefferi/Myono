package app.hybrx.service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Period;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.GymBrief;
import app.hybrx.dto.GymBuilderPage;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;

/**
 * Il builder delle schede: quello che la pagina mostra prima della proposta, e il brief trasformato in
 * schede e in sedute in calendario.
 *
 * <p><b>Perché esiste.</b> Luca, 04/10: <i>«Hybrx prima di creare la scheda deve raccogliere più dati, che
 * saranno utili per creare la/le schede; il builder deve permettere di creare o una singola scheda o più
 * schede in base ai giorni selezionati; il builder deve tener conto di stile di vita e orari e ovviamente
 * del profilo dello user»</i>, e sul mock: <i>«calendario sì, regole come oggi»</i>. Fino ad allora «Me la
 * scrive Hybrx» faceva le tre domande e proponeva una scheda sola, mentre {@link GymPlanWriter} sapeva già
 * scriverne fino a sei con la loro divisione e il loro scopo.
 *
 * <p><b>Le regole sono quelle di prima.</b> Questa classe raccoglie e passa dati - i giorni per nome, la
 * durata, l'esperienza, il luogo, le parole dell'atleta, le sedute attorno - e le regole su serie,
 * ripetizioni, recuperi e carichi restano quelle del prompt di {@link GymPlanWriter}, che non cambia.
 */
@Service
public class GymBuilder {

    /** Quante settimane di calendario scrive «Mettile anche in calendario», dalla settimana dopo. */
    public static final int CALENDAR_WEEKS = 4;

    private final GymPlanWriter writer;
    private final TrainingPlanService plans;
    private final PlannedSessionService planned;
    private final LifestyleHours hours;
    private final UserService users;
    private final HistoryAndRecordsService history;
    private final AthleteClock clock;

    public GymBuilder(GymPlanWriter writer, TrainingPlanService plans, PlannedSessionService planned,
            LifestyleHours hours, UserService users, HistoryAndRecordsService history, AthleteClock clock) {
        this.clock = clock;
        this.writer = writer;
        this.plans = plans;
        this.planned = planned;
        this.hours = hours;
        this.users = users;
        this.history = history;
    }

    /**
     * Le schede create, o perché no.
     *
     * @param cards    quante schede
     * @param sessions quante sedute messe in calendario
     * @param errorKey null quando è andata
     */
    public record Created(int cards, int sessions, String errorKey) {

        static Created problem(String errorKey) {
            return new Created(0, 0, errorKey);
        }

        public boolean failed() {
            return errorKey != null;
        }
    }

    // ---------- la pagina ----------

    /** I giorni della settimana dopo, gli avvisi, e cosa sa già Hybrx, oggi per l'atleta. */
    public GymBuilderPage page(UUID userId, Locale locale) {
        return page(userId, clock.today(userId), locale);
    }

    GymBuilderPage page(UUID userId, LocalDate today, Locale locale) {
        TrainingWeek next = TrainingWeek.containing(today).next();
        List<PlannedSessionView> week = openBetween(userId, next.monday(), next.sunday());
        List<String> windows = hours.trainingWindows(userId, next.monday());

        List<GymBuilderPage.Day> days = new ArrayList<>();
        List<GymBuilderPage.Warning> warnings = new ArrayList<>();
        for (int index = 0; index < 7; index++) {
            LocalDate date = next.monday().plusDays(index);
            DayOfWeek day = date.getDayOfWeek();
            SportType other = week.stream()
                    .filter(session -> session.plannedOn().equals(date) && session.sport() != SportType.STRENGTH)
                    .map(PlannedSessionView::sport).findFirst().orElse(null);
            boolean gym = week.stream()
                    .anyMatch(session -> session.plannedOn().equals(date) && session.sport() == SportType.STRENGTH);
            days.add(new GymBuilderPage.Day(day.name(), day.getDisplayName(TextStyle.SHORT, locale),
                    day.getDisplayName(TextStyle.FULL, locale), date, windows.get(index), other, gym));
            SessionKind hard = hardOn(week, date.plusDays(1));
            if (hard != null) {
                warnings.add(new GymBuilderPage.Warning(day.name(), day.getDisplayName(TextStyle.FULL, locale),
                        day.plus(1).getDisplayName(TextStyle.FULL, locale), hard));
            }
        }
        return new GymBuilderPage(days, warnings, facts(userId, today, windows));
    }

    /** La seduta dura di quel giorno - ripetute, lungo, gara, corsa compromessa -, o null. */
    private static SessionKind hardOn(List<PlannedSessionView> week, LocalDate date) {
        for (PlannedSessionView session : week) {
            if (!session.plannedOn().equals(date)) {
                continue;
            }
            SessionKind kind = WeekRearranger.kindOf(session.kind(), session.sport(), session.note(),
                    session.distanceKm(), longestOtherRun(week, session));
            WeekRearranger.Weight weight = WeekRearranger.weightOf(kind, session.sport());
            if (weight == WeekRearranger.Weight.HARD || weight == WeekRearranger.Weight.RACE) {
                return kind;
            }
        }
        return null;
    }

    private static BigDecimal longestOtherRun(List<PlannedSessionView> week, PlannedSessionView session) {
        return week.stream()
                .filter(other -> other != session && other.sport() == SportType.RUNNING && other.distanceKm() != null)
                .map(PlannedSessionView::distanceKm)
                .max(BigDecimal::compareTo).orElse(null);
    }

    private GymBuilderPage.Facts facts(UUID userId, LocalDate today, List<String> windows) {
        AthleteProfile profile = users.getProfile(userId);
        Integer age = profile == null || profile.birthDate() == null ? null
                : Period.between(profile.birthDate(), today).getYears();
        List<SportType> others = users.getDisciplines(userId).stream()
                .map(AthleteDiscipline::sport)
                .filter(sport -> sport != SportType.STRENGTH)
                .distinct().toList();
        boolean filled = windows.stream().anyMatch(window -> window != null);
        return new GymBuilderPage.Facts(age, profile == null ? null : profile.weightKg(),
                users.getGoals(userId).size(), filled, others, history.openInjuries(userId).size(),
                plans.all(userId).size());
    }

    // ---------- la proposta ----------

    /** Chiede le schede del brief: una interazione, nessuna scrittura. */
    public GymPlanWriter.Draft propose(UUID userId, GymBrief brief) {
        return writer.draft(userId, brief, around(userId, clock.today(userId), brief));
    }

    /**
     * Le altre sedute della settimana dopo nei giorni scelti e in quelli accanto, una riga per seduta, per
     * il modello: «Friday 2026-10-09: running, quality, 8 km». Il giorno dopo una palestra è quello che conta
     * (le gambe), ma anche il giorno prima.
     */
    List<String> around(UUID userId, LocalDate today, GymBrief brief) {
        TrainingWeek next = TrainingWeek.containing(today).next();
        List<PlannedSessionView> week = openBetween(userId, next.monday().minusDays(1), next.sunday().plusDays(1));
        List<String> lines = new ArrayList<>();
        for (PlannedSessionView session : week) {
            if (session.sport() == SportType.STRENGTH) {
                continue;
            }
            DayOfWeek day = session.plannedOn().getDayOfWeek();
            boolean near = brief.days().stream().anyMatch(chosen -> chosen == day || chosen.plus(1) == day
                    || chosen.minus(1) == day);
            if (!near) {
                continue;
            }
            SessionKind kind = WeekRearranger.kindOf(session.kind(), session.sport(), session.note(),
                    session.distanceKm(), longestOtherRun(week, session));
            StringBuilder line = new StringBuilder(day.getDisplayName(TextStyle.FULL, Locale.ENGLISH))
                    .append(' ').append(session.plannedOn()).append(": ")
                    .append(session.sport().name().toLowerCase(Locale.ROOT));
            if (kind != null) {
                line.append(", ").append(kind.name().toLowerCase(Locale.ROOT).replace('_', ' '));
            }
            if (session.distanceKm() != null) {
                line.append(", ").append(session.distanceKm().stripTrailingZeros().toPlainString()).append(" km");
            }
            lines.add(line.toString());
        }
        return lines;
    }

    // ---------- la creazione ----------

    /**
     * Crea tutte le schede proposte, e se l'atleta l'ha chiesto le mette in calendario.
     *
     * <p>Tutte o nessuna, come la conferma della chat ({@link TrainingPlanService#createBuilderPlans}); con
     * il loro «Perché questa scheda» e le note di esecuzione, che la pagina ha appena mostrato.
     */
    public Created createAll(UUID userId, List<GymPlanWriter.Day> days, GymBrief brief, boolean calendar) {
        if (days == null || days.isEmpty()) {
            return Created.problem("plan.write.error.notUsable");
        }
        List<TrainingPlanService.CoachPlanDraft> drafts = days.stream()
                .map(day -> new TrainingPlanService.CoachPlanDraft(day.name(), day.summary(), day.exercises()))
                .toList();
        var written = plans.createBuilderPlans(userId, drafts);
        if (written.isEmpty()) {
            return Created.problem("plan.brief.error.notCreated");
        }
        int sessions = calendar ? putOnTheCalendar(userId, written.get().ids(), brief) : 0;
        return new Created(written.get().plans(), sessions, null);
    }

    /**
     * Mette in calendario le schede già create: una per giorno nell'ordine dei giorni, o la stessa in tutti
     * i giorni quando è una sola. Dalla settimana dopo, per {@link #CALENDAR_WEEKS} settimane. Niente
     * quando le schede non sono quante chieste ({@link GymBrief#fitsTheDays}): quale giorno manca non si sa.
     *
     * @return quante sedute ha scritto
     */
    public int putOnTheCalendar(UUID userId, List<UUID> cards, GymBrief brief) {
        if (cards == null || !brief.fitsTheDays(cards.size())) {
            return 0;
        }
        Map<DayOfWeek, UUID> byDay = new LinkedHashMap<>();
        for (int index = 0; index < brief.days().size(); index++) {
            byDay.put(brief.days().get(index), cards.get(brief.oneCard() ? 0 : index));
        }
        return planned.planGymCards(userId, byDay, brief.minutes(),
                TrainingWeek.containing(clock.today(userId)).next().monday(), CALENDAR_WEEKS);
    }

    private List<PlannedSessionView> openBetween(UUID userId, LocalDate from, LocalDate to) {
        return planned.plannedBetween(userId, from, to).stream()
                .filter(session -> session.status() == PlannedStatus.PLANNED)
                .toList();
    }
}
