package app.myono.service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Period;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteProfile;
import app.myono.dto.GymBrief;
import app.myono.dto.GymBuilderPage;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.SportType;

/**
 * Le schede di palestra chieste a Myono: quello che la pagina mostra prima della proposta, la proposta, e la creazione.
 *
 * <p><b>Perché esiste.</b> Luca, 04/10: <i>«Myono prima di creare la scheda deve raccogliere più dati, che saranno utili
 * per creare la/le schede; [...] deve tener conto di stile di vita e orari e ovviamente del profilo dello user»</i>.
 *
 * <p><b>Raccoglie e passa.</b> Dal 28/11 le schede le progetta il coach ({@link GymDesigner}), da ogni ingresso - la
 * creazione guidata, la chat, le palestre di un piano, la configurazione iniziale - e passano tutte di qui: questa classe
 * legge la settimana in cui cadono (le altre sedute e i riposi, {@link #week}) e la forma delle schede che l'atleta ha
 * già, e le scrive quando lui conferma. Fino ad allora sceglieva anche i giorni e raccoglieva i «bisogni» per le tabelle
 * di Java ({@code GymSkeleton}), che non ci sono più: i giorni li sceglie il coach guardando la settimana.
 */
@Service
public class GymBuilder {

    private final GymDesigner designer;
    private final TrainingPlanService plans;
    private final PlannedSessionService planned;
    private final DaysOff daysOff;
    private final UserService users;
    private final HistoryAndRecordsService history;
    private final AthleteClock clock;
    /** Che forma hanno le schede dell'atleta accanto a quelle da scrivere per un piano (03/11). */
    private final SessionLoads loads;

    public GymBuilder(GymDesigner designer, TrainingPlanService plans, PlannedSessionService planned,
            DaysOff daysOff, UserService users, HistoryAndRecordsService history, AthleteClock clock,
            SessionLoads loads) {
        this.loads = loads;
        this.clock = clock;
        this.designer = designer;
        this.plans = plans;
        this.planned = planned;
        this.daysOff = daysOff;
        this.users = users;
        this.history = history;
    }

    /**
     * Le schede create, o perché no.
     *
     * @param ids      le schede, nell'ordine dei giorni: il calendario le dà al piano dell'atleta (03/11,
     *                 {@code PlanBookService.takeTheGymDays}), o a «Nuovo piano»
     * @param errorKey null quando è andata
     */
    public record Created(List<UUID> ids, String errorKey) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Created {
            ids = ids == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(ids));
        }

        static Created problem(String errorKey) {
            return new Created(List.of(), errorKey);
        }

        /** Quante schede. */
        public int cards() {
            return ids.size();
        }

        public boolean failed() {
            return errorKey != null;
        }
    }

    // ---------- la pagina ----------

    /** Quante volte a settimana proporre, e cosa sa già Myono, oggi per l'atleta. */
    public GymBuilderPage page(UUID userId, Locale locale) {
        return page(userId, clock.today(userId), locale);
    }

    GymBuilderPage page(UUID userId, LocalDate today, Locale locale) {
        TrainingWeek next = TrainingWeek.containing(today).next();
        long gymDays = openBetween(userId, next.monday(), next.sunday()).stream()
                .filter(session -> session.sport() == SportType.STRENGTH)
                .map(PlannedSessionView::plannedOn).distinct().count();
        int times = gymDays > 0 ? (int) Math.min(GymBrief.MOST_DAYS, gymDays) : suggestedTimes(userId);
        return new GymBuilderPage(times, facts(userId, today));
    }

    /** Se c'è un coach a cui chiedere le schede: senza un modello il comando non si disegna. */
    public boolean isAvailable() {
        return designer.isAvailable();
    }

    /**
     * Quante volte a settimana proporre a chi non ha palestre in calendario: le sedute di forza che ha dichiarato, la
     * stessa cifra da cui si scrivono i piani, o {@link GymBrief#DEFAULT_TIMES}.
     */
    public int suggestedTimes(UUID userId) {
        for (AthleteDiscipline discipline : users.getDisciplines(userId)) {
            if (discipline.sport() == SportType.STRENGTH && discipline.weeklySessions() != null) {
                return Math.max(1, Math.min(GymBrief.MOST_DAYS, discipline.weeklySessions()));
            }
        }
        return GymBrief.DEFAULT_TIMES;
    }

    /** La seduta dura di quel giorno - ripetute, lungo, gara, corsa compromessa -, o null. */
    private static SessionKind hardOn(List<PlannedSessionView> week, LocalDate date) {
        for (PlannedSessionView session : week) {
            if (!session.plannedOn().equals(date)) {
                continue;
            }
            SessionKind kind = kindOf(week, session);
            WeekRearranger.Weight weight = WeekRearranger.weightOf(kind, session.sport());
            if (weight == WeekRearranger.Weight.HARD || weight == WeekRearranger.Weight.RACE) {
                return kind;
            }
        }
        return null;
    }

    private static SessionKind kindOf(List<PlannedSessionView> week, PlannedSessionView session) {
        return WeekRearranger.kindOf(session.kind(), session.sport(), session.note(), session.distanceKm(),
                longestOtherRun(week, session));
    }

    /**
     * La corsa più lunga fra le altre della settimana della seduta, che è quello che {@link WeekRearranger#kindOf}
     * chiede: con le corse della settimana prima il lungo della domenica diventava una corsa facile (scan del ramo,
     * 05/10).
     */
    private static BigDecimal longestOtherRun(List<PlannedSessionView> week, PlannedSessionView session) {
        TrainingWeek itsWeek = TrainingWeek.containing(session.plannedOn());
        return week.stream()
                .filter(other -> other != session && other.sport() == SportType.RUNNING && other.distanceKm() != null
                        && TrainingWeek.containing(other.plannedOn()).equals(itsWeek))
                .map(PlannedSessionView::distanceKm)
                .max(BigDecimal::compareTo).orElse(null);
    }

    private GymBuilderPage.Facts facts(UUID userId, LocalDate today) {
        AthleteProfile profile = users.getProfile(userId);
        Integer age = profile.birthDate() == null ? null
                : Period.between(profile.birthDate(), today).getYears();
        List<SportType> others = users.getDisciplines(userId).stream()
                .map(AthleteDiscipline::sport)
                .filter(sport -> sport != SportType.STRENGTH)
                .distinct().toList();
        return new GymBuilderPage.Facts(age, profile.weightKg(),
                users.getGoals(userId).size(), others, history.openInjuries(userId).size(),
                plans.gym(userId).size());
    }

    // ---------- la proposta ----------

    /** Chiede al coach le schede del brief ({@link GymDesigner}), senza scriverle. */
    public GymDraft propose(UUID userId, GymBrief brief) {
        return propose(userId, brief, List.of());
    }

    /**
     * La proposta rifatta con quello che l'atleta ha scritto sotto (04/12, {@link GymDesigner#revise}), sulla stessa
     * settimana. Il brief deve portare già quelle parole ({@link GymBrief#withMoreWords}).
     */
    public GymDraft revise(UUID userId, GymBrief brief, List<app.myono.dto.GymCard> before, String change) {
        return designer.revise(userId, brief, before, change, week(userId, clock.today(userId)));
    }

    /** Le stesse, accanto alle schede dell'atleta di queste forme: il coach le completa. */
    private GymDraft propose(UUID userId, GymBrief brief, List<SessionLoads.Shape> alongside) {
        List<String> shapes = alongside.stream().map(shape -> shape.name().toLowerCase(Locale.ROOT)).toList();
        return designer.design(userId, brief, week(userId, clock.today(userId)), shapes);
    }

    /**
     * La settimana dopo, una riga per giorno, per il coach che sceglie i giorni delle schede: le altre sedute in
     * calendario, quale è dura, e i giorni di riposo dell'atleta - «Friday: running, quality, 8 km (HARD)», «Sunday: REST
     * DAY», «Tuesday: free». Le palestre già in calendario non contano: sono quelle che le schede riempiono.
     */
    List<String> week(UUID userId, LocalDate today) {
        TrainingWeek next = TrainingWeek.containing(today).next();
        List<PlannedSessionView> sessions = openBetween(userId, next.monday().minusDays(1), next.sunday().plusDays(1));
        Set<DayOfWeek> rest = daysOff.restDays(userId, next.monday());
        List<String> lines = new ArrayList<>();
        for (int index = 0; index < 7; index++) {
            LocalDate date = next.monday().plusDays(index);
            List<String> said = new ArrayList<>();
            for (PlannedSessionView session : sessions) {
                if (session.plannedOn().equals(date) && session.sport() != SportType.STRENGTH) {
                    said.add(describe(sessions, session));
                }
            }
            if (rest.contains(date.getDayOfWeek())) {
                said.add("REST DAY");
            }
            lines.add(date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ": "
                    + (said.isEmpty() ? "free" : String.join("; ", said)));
        }
        return lines;
    }

    /** Una seduta in una riga: la disciplina, il tipo, i chilometri, e se è dura. */
    private static String describe(List<PlannedSessionView> week, PlannedSessionView session) {
        StringBuilder line = new StringBuilder(session.sport().name().toLowerCase(Locale.ROOT));
        SessionKind kind = kindOf(week, session);
        if (kind != null) {
            line.append(", ").append(kind.name().toLowerCase(Locale.ROOT).replace('_', ' '));
        }
        if (session.distanceKm() != null) {
            line.append(", ").append(session.distanceKm().stripTrailingZeros().toPlainString()).append(" km");
        }
        if (hardOn(week, session.plannedOn()) != null) {
            line.append(" (HARD)");
        }
        return line.toString();
    }

    // ---------- le schede che mancano a un piano ----------

    /**
     * Le schede di palestra che mancano a un piano scritto da Myono (02/11, `docs/lavoro/DA-FARE.md` §65 passo 4: «Nuove,
     * me le scrive Myono», o meno schede spuntate che palestre a settimana): una per palestra, dalla stessa strada di
     * ogni scheda ({@link GymDesigner}), con i giorni lasciati al piano. Scritte nella libreria come schede vere, tutte o
     * nessuna: diventano dell'atleta.
     *
     * <p><b>Accanto alle schede dell'atleta le completano</b> (03/11, Luca: <i>«deve guardare che tipo di schede hai già
     * (hai Gambe → scrive una parte alta)»</i>): la forma di quelle spuntate la dice {@link SessionLoads#ofCards}, e il
     * coach la riceve con la richiesta.
     *
     * <p>Fuori da ogni transazione: la chiamata al modello non tiene aperta una connessione al database.
     *
     * @param alongside le schede dell'atleta spuntate per il piano, nell'ordine; vuoto con «Nuove»
     * @return gli id delle schede scritte, nell'ordine; vuoto quando non si è potuto
     */
    public List<UUID> writeForAPlan(UUID userId, int count, List<UUID> alongside) {
        return writeForAPlan(userId, count, alongside, null);
    }

    /**
     * Lo stesso, con quello che l'atleta ha chiesto nel modulo di «Nuovo piano» (30/11): l'obiettivo, la durata, la
     * divisione, l'esperienza, dove e gli esercizi, come nel builder. Null, decide Myono.
     */
    public List<UUID> writeForAPlan(UUID userId, int count, List<UUID> alongside, GymBrief asked) {
        if (userId == null || count <= 0) {
            return List.of();
        }
        return saveForAPlan(userId, draftForAPlan(userId, count, alongside, asked));
    }

    /**
     * The cards a plan is missing, proposed and not saved (16/12): the proposal of the plan shows them, and the yes saves them
     * with {@link #saveForAPlan}.
     */
    public GymDraft draftForAPlan(UUID userId, int count, List<UUID> alongside, GymBrief asked) {
        if (userId == null || count <= 0) {
            return GymDraft.problem("plan.write.error.notUsable");
        }
        List<SessionLoads.Shape> shapes = alongside == null || alongside.isEmpty() ? List.of()
                : shapesOf(userId, alongside);
        return propose(userId, asked == null ? GymBrief.forAPlan(count) : asked.forThePlan(count), shapes);
    }

    /** The proposed cards saved as the athlete's, all or none; empty when there are none or they could not be saved. */
    public List<UUID> saveForAPlan(UUID userId, GymDraft draft) {
        if (draft == null || draft.failed() || draft.cards().isEmpty()) {
            return List.of();
        }
        Created created = createAll(userId, draft.cards());
        return created.failed() ? List.of() : created.ids();
    }

    /** La forma di ogni scheda dell'atleta, nell'ordine; una scheda che non c'è, o senza forma letta, resta fuori. */
    private List<SessionLoads.Shape> shapesOf(UUID userId, List<UUID> cards) {
        Map<UUID, SessionLoads.Card> read = loads.ofCards(userId, cards);
        return cards.stream().map(read::get).filter(java.util.Objects::nonNull).map(SessionLoads.Card::shape)
                .filter(java.util.Objects::nonNull).toList();
    }

    // ---------- la creazione ----------

    /**
     * Crea tutte le schede proposte.
     *
     * <p>Tutte o nessuna, come la conferma della chat ({@link TrainingPlanService#createBuilderPlans}); con
     * il loro «Perché questa scheda» e le note di esecuzione, che la pagina ha appena mostrato. Il calendario non è più
     * qui (03/11): le schede vanno nel piano dell'atleta, una strada sola, e lo fa chi chiama
     * ({@code PlanBookService.takeTheGymDays}). Fino ad allora questa classe creava un piano di schede.
     */
    public Created createAll(UUID userId, List<GymCard> days) {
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
        return new Created(written.get().ids(), null);
    }

    private List<PlannedSessionView> openBetween(UUID userId, LocalDate from, LocalDate to) {
        return planned.plannedBetween(userId, from, to).stream()
                .filter(session -> session.status() == PlannedStatus.PLANNED)
                .toList();
    }
}
