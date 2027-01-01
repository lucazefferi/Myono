package app.myono.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.PlanCard;
import app.myono.dto.PlanWeekView;
import app.myono.dto.ProposedWeek;
import jakarta.persistence.EntityManager;

/**
 * <b>La proposta del piano</b>: un piano mostrato prima di essere scritto (06/11, Davide: <i>«in questa fase lui ha già creato e
 * inserito il piano, no, nella schermata prima crea il piano diventa "visiona proposta del piano" e in questa diventa
 * effettivamente "conferma e metti a calendario"»</i>).
 *
 * <p><b>La stessa strada della creazione, e poi indietro.</b> Il piano si scrive con {@link PlanBookService#create}, le sue
 * settimane si leggono con {@link PlanCalendar#week} come le mostra la pagina del piano, e la transazione si annulla: niente
 * resta nel calendario, nella Home o nel prompt, e la proposta è la stessa disposizione che la conferma scriverà - un conto
 * di Java, uguale ogni volta - invece di una seconda copia delle regole che un giorno direbbe un'altra settimana. Nessuna
 * chiamata al modello parte da qui: le schede e la rilettura del coach le chiede la pagina dell'attesa (PendingPlans), e «Cambia
 * qualcosa» lo legge la sua pagina una volta sola.
 *
 * <p>Gli ascolti che una creazione accende non escono dalla transazione: la lettura degli esercizi parte solo dopo un commit
 * ({@code ExerciseReader}), e qui il commit non c'è. What Java knows of a new exercise is written with it, so the week is
 * arranged on the true loads, and the yes writes the cards of the proposal in one transaction ({@link #writeCards}).
 */
@Service
public class PlanProposals {

    /** How many weeks are shown at most: a plan as long as a year is read from its own page, after the yes. */
    static final int MOST_WEEKS = 26;

    /**
     * What the proposal shows.
     *
     * @param outcome what the creation answered: a refusal or a question go back to the pages of the plan
     * @param plan    the plan as its page would show it, or null when it is not born
     * @param week    the week it repeats (28/12, {@link ProposedWeek})
     * @param weeks   its weeks with sessions, at most {@link #MOST_WEEKS}, the first thing of the page (01/01)
     * @param beside  the sessions on days with other workouts (30/11): whether they go there, whether they can, and how many
     * @param runMethod the method its runs follow (21/12, {@link RunMethod}); null without running
     */
    public record Proposal(PlanBookService.Outcome outcome, PlanCard plan, ProposedWeek week, List<app.myono.dto.PlanWeek> weeks,
            Beside beside, RunMethod runMethod) {
        /** The lists received, copied (DECISIONI 2026-11-13 (17)). */
        public Proposal {
            week = week == null ? ProposedWeek.NONE : week;
            weeks = weeks == null ? List.of() : List.copyOf(weeks);
            beside = beside == null ? Beside.NONE : beside;
        }

        /** «Mettile lo stesso» to offer: the plan skips busy days, and could put its sessions there. */
        public boolean offersBeside() {
            return beside.possible() && !beside.on() && dropped() > 0;
        }

        /** «Saltale» to offer: some sessions are on free days, and skipping the others leaves a plan. */
        public boolean offersSkip() {
            return beside.possible() && beside.sessions() < written();
        }

        /** Le sedute che il piano ha scritto. */
        public int written() {
            return outcome == null ? 0 : outcome.written();
        }

        /** Le sedute che il piano non ha potuto scrivere perché il loro giorno è già di un altro piano. */
        public int dropped() {
            return outcome == null ? 0 : outcome.dropped();
        }

        public boolean created() {
            return outcome.created();
        }

        /** The hard runs its weeks have, whatever their turn. */
        public java.util.Set<app.myono.dto.PlanWishes.HardRun> hardRuns() {
            return outcome.weeks().stream().flatMap(one -> one.sessions().stream())
                    .map(one -> PlanWriter.hardRunOf(one.session().workout())).filter(java.util.Objects::nonNull)
                    .collect(java.util.stream.Collectors.toSet());
        }
    }

    /**
     * Le sedute nei giorni con altri allenamenti (30/11, Luca: «più che un vietare metterei un alert»), come le dicono la
     * proposta e, dopo il sì, la pagina del piano.
     *
     * @param on           il piano le mette accanto («Mettile lo stesso», {@code macro_cycles.beside_others})
     * @param possible     si può scegliere: ogni piano del generatore, i blocchi verso una gara compresi (30/11), ma non
     *                     una gara che confluisce nel blocco aperto, che non sceglie per lui
     * @param sessions     quante sedute del piano cadono in un giorno che ha già un allenamento d'altri
     * @param hardTogether i giorni con due sedute dure insieme, come «lun 30 nov»: ci sono con il sì dell'atleta, e la
     *                     proposta li elenca perché lo sappia («le chiede all'atleta», Luca, 30/11)
     * @param hardSkipped  i giorni in cui una dura del piano non è entrata perché lì c'era già una dura d'altri
     */
    public record Beside(boolean on, boolean possible, int sessions, List<String> hardTogether, List<String> hardSkipped)
            implements java.io.Serializable {

        public static final Beside NONE = new Beside(false, false, 0);

        public Beside(boolean on, boolean possible, int sessions) {
            this(on, possible, sessions, List.of(), List.of());
        }

        public Beside {
            hardTogether = hardTogether == null ? List.of() : List.copyOf(hardTogether);
            hardSkipped = hardSkipped == null ? List.of() : List.copyOf(hardSkipped);
        }

        /** Dal piano scritto ({@link PlanCalendar.Alongside}), con i giorni detti come li legge l'atleta. */
        public static Beside of(boolean on, boolean possible, PlanCalendar.Alongside alongside, Locale locale) {
            PlanCalendar.Alongside written = alongside == null ? PlanCalendar.Alongside.NONE : alongside;
            return new Beside(on, possible, written.sessions(), days(written.hardTogether(), locale),
                    days(written.hardSkipped(), locale));
        }

        /** Le sedute rimaste fuori per un'altra ragione che una dura accanto a una dura: un test o una gara d'altri. */
        public int otherDropped(int dropped) {
            return Math.max(0, dropped - hardSkipped.size());
        }
    }

    /** I giorni come li legge l'atleta, «lun 30 nov», nell'ordine del calendario. */
    public static List<String> days(List<java.time.LocalDate> days, Locale locale) {
        java.time.format.DateTimeFormatter format = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", locale);
        return days.stream().sorted().map(format::format).toList();
    }

    private final PlanBookService book;
    private final PlanCalendar calendar;
    private final TransactionTemplate transactions;
    private final EntityManager entities;
    private final app.myono.repository.PlannedSessionRepository sessions;
    private PlannedSessionCards cards;
    private TrainingPlanService plans;
    private ScheduleTemplates templates;
    private GymBuilder gym;

    public PlanProposals(PlanBookService book, PlanCalendar calendar, PlatformTransactionManager transactionManager,
            EntityManager entities, app.myono.repository.PlannedSessionRepository sessions) {
        this.sessions = sessions;
        this.book = book;
        this.calendar = calendar;
        this.transactions = new TransactionTemplate(transactionManager);
        this.entities = entities;
    }

    /** Who reads a planned session's text into blocks; absent in the tests that build this class by hand. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void readCardsWith(PlannedSessionCards cards, TrainingPlanService plans, ScheduleTemplates templates) {
        this.cards = cards;
        this.plans = plans;
        this.templates = templates;
    }

    /** Who saves Myono's gym cards (23/12); absent in the tests that build this by hand. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void saveGymCardsWith(GymBuilder gym) {
        this.gym = gym;
    }

    /** Whether the plan wrote a deload in this week of the calendar: a Monday in common with one of its deload weeks. */
    private static boolean isLighter(PlanWeekView week, List<MixedWeeks.Week> written) {
        java.util.Set<java.time.LocalDate> days = week.rows().stream().map(PlanWeekView.Row::on).filter(java.util.Objects::nonNull)
                .map(on -> on.with(java.time.DayOfWeek.MONDAY)).collect(java.util.stream.Collectors.toSet());
        return written.stream().filter(MixedWeeks.Week::deload).flatMap(one -> one.sessions().stream())
                .anyMatch(one -> days.contains(one.session().day().with(java.time.DayOfWeek.MONDAY)));
    }

    /**
     * The week the plan repeats: whole, with neither a test nor less work than the others, and of those the fullest, the first
     * at a tie - in the others some sessions gave way to workouts already on the calendar. The fullest of all when there is
     * none (a plan of two weeks, a race close by).
     *
     * @param starts the first day of the plan: a week cut by it is not whole
     */
    static PlanWeekView typicalWeek(List<PlanWeekView> weeks, java.time.LocalDate starts, java.util.Set<java.time.LocalDate> tests) {
        List<PlanWeekView> written = weeks.stream().filter(week -> !week.isEmpty()).toList();
        java.util.Comparator<PlanWeekView> fullest = java.util.Comparator.comparingInt((PlanWeekView week) -> week.rows().size())
                .thenComparing(week -> -week.number());
        return written.stream().filter(week -> !week.lighter())
                .filter(week -> week.rows().stream().map(PlanWeekView.Row::on).noneMatch(tests::contains))
                .filter(week -> starts == null || !mondayOf(week).isBefore(starts))
                .max(fullest).or(() -> written.stream().max(fullest)).orElse(null);
    }

    private static java.time.LocalDate mondayOf(PlanWeekView week) {
        return week.rows().get(0).on().with(java.time.DayOfWeek.MONDAY);
    }

    /**
     * The weeks, day by day, each session with what a tap opens: the exercises of its gym card, the blocks of a run - those the
     * first «Inizia» of that session will write ({@link PlannedSessionCards}) -, or its words. Read inside the transaction
     * that is rolled back: a card the plan writes for a session exists only there.
     *
     * @param drafted Myono's gym cards and the ids they were saved with, in the same order
     */
    private List<app.myono.dto.PlanWeek> weeksOf(UUID userId, List<PlanWeekView> shown, List<app.myono.model.PlannedSession> rows,
            app.myono.dto.GymDraft drafted, List<UUID> saved, java.util.Set<java.time.LocalDate> tests, Integer minutes, Locale locale) {
        Map<UUID, app.myono.dto.GymCard> written = new java.util.HashMap<>();
        for (int i = 0; drafted != null && !drafted.failed() && i < Math.min(saved.size(), drafted.cards().size()); i++) {
            written.put(saved.get(i), drafted.cards().get(i));
        }
        Map<UUID, app.myono.model.PlannedSession> byId = rows.stream().collect(java.util.stream.Collectors.toMap(
                app.myono.model.PlannedSession::getId, java.util.function.Function.identity(), (one, same) -> one));
        // The same few cards come back every week: each is read once.
        Map<UUID, Optional<app.myono.dto.TrainingPlanView>> read = new java.util.HashMap<>();
        java.util.function.Function<UUID, Optional<app.myono.dto.TrainingPlanView>> cardOf = id -> id == null || plans == null
                ? Optional.empty() : read.computeIfAbsent(id, one -> plans.find(userId, one));
        return shown.stream().map(week -> new app.myono.dto.PlanWeek(week.number(), week.total(), week.lighter(), minutesOf(week, byId, minutes),
                weekOf(week, byId, written, cardOf, tests, minutes, locale))).toList();
    }

    /**
     * About how long a week trains: what each session says, and six minutes for a kilometre where it says only those. A gym
     * counts the same whichever it is, the test too, and less in a deload week, whose loads are lighter: a plan without runs
     * had its deloads higher than the other weeks.
     */
    static int minutesOf(PlanWeekView week, Map<UUID, app.myono.model.PlannedSession> byId, Integer gym) {
        int inTheGym = gym == null ? USUAL_MINUTES : gym;
        int lifting = week.lighter() ? inTheGym * 3 / 5 : inTheGym;
        return week.rows().stream().map(row -> byId.get(row.id())).mapToInt(one -> one == null ? USUAL_MINUTES
                : one.getSport() == app.myono.model.SportType.STRENGTH ? lifting
                : one.getDurationMin() != null ? one.getDurationMin()
                : one.getDistanceKm() != null ? one.getDistanceKm().intValue() * 6 : USUAL_MINUTES).sum();
    }

    /** A session that says neither how long nor how far. */
    private static final int USUAL_MINUTES = 45;

    private ProposedWeek weekOf(PlanWeekView shown, Map<UUID, app.myono.model.PlannedSession> byId,
            Map<UUID, app.myono.dto.GymCard> written, java.util.function.Function<UUID, Optional<app.myono.dto.TrainingPlanView>> cardOf,
            java.util.Set<java.time.LocalDate> tests, Integer minutes, Locale locale) {
        java.time.LocalDate monday = mondayOf(shown);
        List<ProposedWeek.Day> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            java.time.LocalDate day = monday.plusDays(i);
            days.add(new ProposedWeek.Day(day, shown.rows().stream().filter(row -> day.equals(row.on()))
                    .map(row -> sessionOf(row, byId.get(row.id()), written, cardOf.apply(row.card()), tests, minutes, locale)).toList()));
        }
        return new ProposedWeek(days);
    }

    private ProposedWeek.Session sessionOf(PlanWeekView.Row row, app.myono.model.PlannedSession planned,
            Map<UUID, app.myono.dto.GymCard> written, Optional<app.myono.dto.TrainingPlanView> card,
            java.util.Set<java.time.LocalDate> tests, Integer minutes, Locale locale) {
        app.myono.model.SportType sport = planned == null ? null : planned.getSport();
        boolean hard = planned != null && Boolean.TRUE.equals(planned.getHard());
        // A card of Myono's on the day of a test is beside it, not the test.
        String tint = tests.contains(row.on()) && !written.containsKey(row.card()) ? ProposedWeek.Session.TEST
                : app.myono.dto.SessionTint.of(sport == null ? null : sport.name().toLowerCase(Locale.ROOT), planned == null ? null : planned.getSessionKind());
        if (sport == app.myono.model.SportType.STRENGTH) {
            app.myono.dto.GymCard exercises = written.getOrDefault(row.card(),
                    card.filter(one -> !one.usesBlocks()).map(app.myono.dto.GymCard::of).orElse(null));
            return new ProposedWeek.Session(sport, row.icon(), null, exercises == null ? null : exercises.name(), row.amount(),
                    written.containsKey(row.card()) ? minutes : null, exercises, List.of(), row.how(), hard, tint);
        }
        return new ProposedWeek.Session(sport, row.icon(), row.name(), null, row.amount(), null, null,
                planned == null ? List.of() : blocksOf(planned, card, locale), row.how(), hard, tint);
    }

    /** The blocks of a session: those of the card the plan gave it (Hyrox and CrossFit), or of its own words. */
    private List<app.myono.dto.PlanBlocksForm.BlockRow> blocksOf(app.myono.model.PlannedSession planned,
            Optional<app.myono.dto.TrainingPlanView> card, Locale locale) {
        if (card.isPresent()) {
            return app.myono.dto.PlanBlocksForm.rowsOf(card.get().blocks(),
                    catalogId -> templates == null ? null : templates.exerciseName(catalogId, locale));
        }
        return cards == null ? List.of() : cards.read(planned.getNote())
                .map(read -> cards.rows(read, planned.getSport(), locale)).orElse(List.of());
    }

    /**
     * Solo la risposta della creazione, provata e annullata: «Che risultato vuoi?», «Cambia» e «Mettile lo stesso» vogliono sapere
     * se il piano nasce, chiede o è rifiutato, e non leggono le settimane (revisione del 29/11: con tutti i mesi erano fino a 28
     * letture buttate a ogni invio). La proposta intera la legge la sua pagina ({@link #propose}).
     */
    public PlanBookService.Outcome outcomeOf(UUID userId, PlanBookService.Request request) {
        return transactions.execute(status -> {
            status.setRollbackOnly();
            return book.create(userId, request);
        });
    }

    /**
     * A request and what the creation answered it.
     *
     * @param request the one asked, or the same with its sessions beside the other workouts
     */
    public record Tried(PlanBookService.Request request, PlanBookService.Outcome outcome) {
    }

    /**
     * {@link #outcomeOf}, for a plan the athlete is about to see: when every session falls on a day with another workout, they go
     * beside those workouts instead of being skipped (29/12). Skipped, the proposal was a week with nothing in it: «Non posso
     * mettere nessuna delle 8 sedute» over an empty page.
     */
    public Tried tried(UUID userId, PlanBookService.Request request) {
        PlanBookService.Outcome outcome = outcomeOf(userId, request);
        if (!outcome.created() || request.besideOthers() || outcome.dropped() == 0 || outcome.written() + outcome.counted() > 0) {
            return new Tried(request, outcome);
        }
        PlanBookService.Request beside = request.beside(app.myono.model.BesideChoice.ON);
        PlanBookService.Outcome placed = outcomeOf(userId, beside);
        return placed.created() && placed.written() > 0 ? new Tried(beside, placed) : new Tried(request, outcome);
    }

    /**
     * A plan for the coach that reads it before the athlete ({@link PlanReviewer}, 28/12).
     *
     * @param weeks its weeks, with Myono's gym cards on their days; empty for a race block
     * @param saved the ids those cards have in the weeks, in the order of the draft
     */
    public record ToReview(List<MixedWeeks.Week> weeks, List<UUID> saved) {
        /** The lists received, copied (DECISIONI 2026-11-13 (17)). */
        public ToReview {
            weeks = List.copyOf(weeks);
            saved = List.copyOf(saved);
        }
    }

    /** The drafted cards saved, and what the plan wrote with them; empty when there was nothing to save. */
    private record Attached(List<UUID> saved, Optional<PlanCalendar.Written> written) {
    }

    /** One gesture for the proposal, the coach that reads it and the yes: the drafted cards saved and put on the plan's gym days. */
    private Attached attach(UUID userId, UUID planId, PlanBookService.Request request, app.myono.dto.GymDraft drafted) {
        List<UUID> saved = gym == null || drafted == null ? List.of() : gym.saveForAPlan(userId, drafted);
        // Le righe sono ancora nella sessione di Hibernate: le letture fatte con JDBC non le vedrebbero.
        entities.flush();
        return new Attached(saved, saved.isEmpty() ? Optional.empty()
                : book.attachMyonoCards(userId, planId, saved, PlanBookService.daysOfMyonosCards(request)));
    }

    /**
     * The yes to the cards the proposal showed, in one transaction (28/12): what an exercise loads is read after a commit, and a
     * reading that came between the save and the calendar moved a card away from the day the athlete had seen.
     *
     * @return what the plan wrote, or empty when no card was saved and its gym days stay the planner's
     */
    public Optional<PlanCalendar.Written> writeCards(UUID userId, UUID planId, PlanBookService.Request request,
            app.myono.dto.GymDraft drafted) {
        return transactions.execute(status -> attach(userId, planId, request, drafted).written());
    }

    /** The plan of this request as the yes would write it, in a transaction that is rolled back; null when it is not created. */
    ToReview toReview(UUID userId, PlanBookService.Request request, app.myono.dto.GymDraft drafted) {
        return transactions.execute(status -> {
            status.setRollbackOnly();
            PlanBookService.Outcome planned = book.create(userId, request);
            if (!planned.created()) {
                return null;
            }
            Attached attached = attach(userId, planned.planId(), request, drafted);
            return new ToReview(attached.written().map(planned::with).orElse(planned).weeks(), attached.saved());
        });
    }

    /**
     * The plan of this request, written and read in a transaction that is rolled back. With Myono's gym cards ({@code drafted},
     * null while they are being written) saved and put on the plan as the yes does (23/12), so that the week says the cards
     * and not the planner's own words for a gym day.
     */
    public Proposal propose(UUID userId, PlanBookService.Request request, app.myono.dto.GymDraft drafted, Locale locale) {
        return transactions.execute(status -> {
            status.setRollbackOnly();
            PlanBookService.Outcome planned = book.create(userId, request);
            if (!planned.created()) {
                return new Proposal(planned, null, null, null, null, null);
            }
            Attached attached = attach(userId, planned.planId(), request, drafted);
            PlanBookService.Outcome outcome = attached.written().map(planned::with).orElse(planned);
            entities.flush();
            List<PlanWeekView> weeks = new ArrayList<>();
            Optional<PlanWeekView> first = calendar.week(userId, outcome.planId(), 1, locale);
            first.ifPresent(weeks::add);
            int total = first.map(PlanWeekView::total).orElse(0);
            for (int n = 2; n <= Math.min(total, MOST_WEEKS); n++) {
                calendar.week(userId, outcome.planId(), n, locale).ifPresent(weeks::add);
            }
            weeks.replaceAll(week -> week.lighter(isLighter(week, outcome.weeks())));
            List<app.myono.model.PlannedSession> rows = sessions.findByUserIdAndMacroCycleIdAndPlannedOnGreaterThanEqual(
                    userId, outcome.planId(), java.time.LocalDate.of(2000, 1, 1));
            var cycle = entities.find(app.myono.model.MacroCycle.class, outcome.planId());
            java.util.Set<java.time.LocalDate> tests = testsOf(outcome.weeks());
            PlanWeekView typical = typicalWeek(weeks, cycle == null ? null : cycle.getStartedOn(), tests);
            app.myono.dto.GymBrief asked = request.gym() == null ? null : request.gym().asked();
            List<app.myono.dto.PlanWeek> shown = weeksOf(userId, weeks.stream().filter(week -> !week.isEmpty()).toList(), rows, drafted,
                    attached.saved(), tests, asked == null ? null : asked.minutes(), locale);
            // Le sedute del piano nei giorni con altri allenamenti (30/11): le ha contate chi le ha scritte (PlanCalendar). Una gara
            // che confluisce nel blocco aperto non sceglie per lui (revisione del 30/11: il bottone tornava uguale a ogni tocco):
            // la proposta dice com'è, e la scelta del blocco si cambia dall'interruttore della sua pagina.
            boolean merged = request.choice() == PlanBookService.Choice.MERGE;
            Beside beside = cycle == null ? Beside.NONE
                    : Beside.of(cycle.isBesideOthers(), !cycle.isOfSchedules() && !merged, outcome.alongside(), locale);
            return new Proposal(outcome, book.card(userId, outcome.planId(), locale).orElse(null),
                    shown.stream().filter(one -> typical != null && one.number() == typical.number()).findFirst()
                            .map(app.myono.dto.PlanWeek::week).orElse(ProposedWeek.NONE),
                    shown, beside, calendar.runMethodOf(userId, outcome.planId()));
        });
    }

    /** The days the plan measures something: a week with one of them is not the week it repeats. */
    private static java.util.Set<java.time.LocalDate> testsOf(List<MixedWeeks.Week> written) {
        return written.stream().flatMap(week -> week.sessions().stream()).map(MixedWeeks.Placed::session)
                .filter(one -> PlanTests.Test.is(one.workout())).map(PlanWriter.Session::day).collect(java.util.stream.Collectors.toSet());
    }
}
