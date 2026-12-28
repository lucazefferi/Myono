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
 * chiamata al modello: le schede che Myono scrive per le palestre che mancano arrivano alla conferma, e il riquadro di testo
 * libero lo legge il modulo una volta sola.
 *
 * <p>Gli ascolti che una creazione accende non escono dalla transazione: la lettura degli esercizi parte solo dopo un commit
 * ({@code ExerciseReader}), e qui il commit non c'è. What Java knows of a new exercise is written with it, so the week is
 * arranged on the true loads, and the yes writes the cards of the proposal in one transaction ({@link #writeCards}).
 */
@Service
public class PlanProposals {

    /** Quante settimane si mostrano al più: un piano lungo un anno si legge dalla sua pagina, dopo la conferma. */
    static final int MOST_WEEKS = 26;

    /**
     * Quanti mesi al più si disegnano: un piano senza gara dura al più 52 settimane, cioè 13 o 14 mesi di calendario, ma uno
     * verso una gara arriva a {@code PlanBookService.MOST_DAYS_AHEAD} (due anni). Ogni mese sono due letture (il mese e le sue
     * date segnate), quindi oltre questo numero i mesi non si disegnano e la pagina dice quanti sono e dove si vedono
     * ({@link Proposal#laterMonths}, revisione del 29/11).
     */
    static final int MOST_MONTHS = 14;

    /**
     * Quello che la proposta mostra.
     *
     * @param outcome il risultato della creazione: un rifiuto o una domanda tornano al modulo come prima
     * @param plan    il piano come lo mostrerebbe la sua pagina (titolo, date), o null se non è nato
     * @param weeks   le sue settimane, dalla prima, al più {@link #MOST_WEEKS}
     * @param gymsInARow le coppie di giorni di fila con due palestre («mer 11 e gio 12 nov»), che la proposta segnala
     *                (06/11, Davide: «Anche palestre di fila deve essere segnalato»)
     * @param months  i mesi del piano come il calendario di «Attività programmate», con le date segnate (07/11, Luca: «la
     *                prima schermata del piano [...] deve mostrarmi il calendario mensile»), al più {@link #MOST_MONTHS}, in un
     *                carosello dal 12/12 ({@link #drawnMonths}); vuoto se il piano non è nato
     * @param laterMonths i mesi del piano oltre {@link #MOST_MONTHS}, che la pagina non disegna e nomina: zero quasi sempre
     * @param beside  le sedute nei giorni con altri allenamenti (30/11): se il piano le mette accanto, se può, e quante sono
     * @param ownDays i giorni in cui scrive questo piano: nel calendario le sue sedute sono accese, quelle che c'erano già
     *                spente (29/11, Luca: «non c'è il rischio che confondi quelle sedute che già ci sono con le sedute che
     *                avrebbe dovuto inserire il piano?»)
     * @param runMethod the method its runs follow (21/12, {@link RunMethod}), said in «Cosa ho capito»; null without running
     * @param gymCards its gym cards (23/12, {@link GymOnPlan}), the first thing the page shows: Myono's, and since 28/12 the
     *                 athlete's own
     */
    public record Proposal(PlanBookService.Outcome outcome, PlanCard plan, List<PlanWeekView> weeks,
            List<String> gymsInARow, List<PlannedSessionService.MonthGrid> months, int laterMonths,
            java.util.Set<java.time.LocalDate> ownDays, Beside beside, List<RunCard> runCards, RunMethod runMethod,
            List<GymOnPlan> gymCards) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Proposal {
            gymCards = gymCards == null ? List.of() : List.copyOf(gymCards);
            runCards = runCards == null ? List.of() : List.copyOf(runCards);
            ownDays = ownDays == null ? java.util.Set.of() : java.util.Set.copyOf(ownDays);
            beside = beside == null ? Beside.NONE : beside;
            gymsInARow = gymsInARow == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(gymsInARow));
            months = months == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(months));
            weeks = weeks == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(weeks));
        }

        /** Whether some of its gym cards are Myono's, the ones «Rifai solo le schede palestra» writes again. */
        public boolean hasMyonoCards() {
            return gymCards.stream().anyMatch(GymOnPlan::ours);
        }

        /** Without the running method (before 21/12). */
        public Proposal(PlanBookService.Outcome outcome, PlanCard plan, List<PlanWeekView> weeks, List<String> gymsInARow,
                List<PlannedSessionService.MonthGrid> months, int laterMonths, java.util.Set<java.time.LocalDate> ownDays,
                Beside beside, List<RunCard> runCards) {
            this(outcome, plan, weeks, gymsInARow, months, laterMonths, ownDays, beside, runCards, null, List.of());
        }

        public Proposal(PlanBookService.Outcome outcome, PlanCard plan, List<PlanWeekView> weeks) {
            this(outcome, plan, weeks, List.of(), List.of(), 0, java.util.Set.of(), Beside.NONE, List.of());
        }

        public Proposal(PlanBookService.Outcome outcome, PlanCard plan, List<PlanWeekView> weeks, List<String> gymsInARow,
                List<PlannedSessionService.MonthGrid> months, int laterMonths, java.util.Set<java.time.LocalDate> ownDays,
                Beside beside) {
            this(outcome, plan, weeks, gymsInARow, months, laterMonths, ownDays, beside, List.of());
        }

        public Proposal(PlanBookService.Outcome outcome, PlanCard plan, List<PlanWeekView> weeks, List<String> gymsInARow,
                List<PlannedSessionService.MonthGrid> months, int laterMonths, java.util.Set<java.time.LocalDate> ownDays) {
            this(outcome, plan, weeks, gymsInARow, months, laterMonths, ownDays, Beside.NONE, List.of());
        }

        /** «Mettile lo stesso» da offrire: il piano salta dei giorni occupati, e potrebbe metterle accanto. */
        public boolean offersBeside() {
            return beside.possible() && !beside.on() && dropped() > 0;
        }

        /** The months the page draws, one slide of the carousel each (12/12): never null. */
        public List<PlannedSessionService.MonthGrid> drawnMonths() {
            return months == null ? List.of() : months;
        }

        /** The weeks with sessions, one slide of the weeks' carousel each (12/12). */
        public List<PlanWeekView> weekSlides() {
            return weeks == null ? List.of() : weeks.stream().filter(week -> !week.isEmpty()).toList();
        }

        /** Se una casella del calendario ha sedute che c'erano già, e non di questo piano: si disegnano spente. */
        public boolean othersOn(PlannedSessionService.MonthCell cell) {
            return cell.sessions() > 0 && !ownDays.contains(cell.day());
        }

        /** Se nei mesi mostrati c'è almeno una casella con sedute d'altro: solo allora serve la legenda. */
        public boolean hasOthers() {
            return months != null && months.stream().flatMap(month -> month.cells().stream()).anyMatch(this::othersOn);
        }

        /** The plan's own sessions on a day, for the bubble a tap on the month opens (12/12). */
        public List<PlanWeekView.Row> rowsOn(java.time.LocalDate day) {
            if (weeks == null || day == null || !ownDays.contains(day)) {
                return List.of();
            }
            return weeks.stream().flatMap(week -> week.rows().stream()).filter(row -> day.equals(row.on())).toList();
        }

        /**
         * What the icons of the months mean (12/12, Luca: «Leggenda sopra con le icone che appaiono»): one line per discipline
         * and sign drawn on the plan's own days, in the order they first appear. One word each since 23/12.
         */
        public List<Key> legend() {
            if (months == null) {
                return List.of();
            }
            java.util.LinkedHashMap<String, Key> keys = new java.util.LinkedHashMap<>();
            months.stream().flatMap(month -> month.cells().stream()).filter(cell -> ownDays.contains(cell.day()))
                    .forEach(cell -> cell.glyphs().forEach(glyph -> keys.computeIfAbsent(glyph.sport() + "|" + glyph.sign(),
                            any -> new Key(glyph.sport(), glyph.sign(), glyph.isLetter() ? writtenName(rowsOn(cell.day())) : null))));
            return List.copyOf(keys.values());
        }

        private static String writtenName(List<PlanWeekView.Row> rows) {
            return rows.stream().map(PlanWeekView.Row::sportName).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        }

        /** A day as the bubble says it, «sabato 19 dicembre»: a date, so no zone to mind. */
        public String longDay(java.time.LocalDate day, java.util.Locale locale) {
            return java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", locale == null ? java.util.Locale.ROOT : locale)
                    .format(day);
        }

        /** The sign of a day in the months, «test» or «race», for its row in the list below: null on a plain day. */
        public String signOn(java.time.LocalDate day) {
            if (months == null || day == null) {
                return null;
            }
            return months.stream().flatMap(month -> month.cells().stream()).filter(cell -> day.equals(cell.day()))
                    .map(PlannedSessionService.MonthCell::sign).filter(sign -> "test".equals(sign) || "race".equals(sign))
                    .findFirst().orElse(null);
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
    }

    /**
     * A line of the proposal's legend: the glyph as the month draws it, its sign, and what it is.
     *
     * @param glyph the discipline as {@code MonthCell.Glyph} names it, «running» or «letter-C»
     * @param sign  «test», «race», «event», or null for a session
     * @param name  the written sport's name for a letter, or null: the page says the discipline or the sign
     */
    public record Key(String glyph, String sign, String name) {

        public boolean isLetter() {
            return glyph != null && glyph.startsWith("letter-");
        }

        /** The icon to draw: the letter, or the discipline's shape. */
        public String icon() {
            return isLetter() ? glyph : app.myono.model.SportType.iconFor(glyph);
        }

        /** The discipline the colour rules read: a letter is «other». */
        public String sport() {
            return isLetter() ? "other" : glyph;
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
    private final PlannedSessionService planned;
    private final AthleteEventService events;
    private PlannedSessionCards cards;
    private TrainingPlanService plans;
    private ScheduleTemplates templates;
    private GymBuilder gym;
    private MuscleWork muscles;

    public PlanProposals(PlanBookService book, PlanCalendar calendar, PlatformTransactionManager transactionManager,
            EntityManager entities, app.myono.repository.PlannedSessionRepository sessions, PlannedSessionService planned,
            AthleteEventService events) {
        this.sessions = sessions;
        this.planned = planned;
        this.events = events;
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

    /** Who saves Myono's gym cards and draws the muscles they work (23/12); absent in the tests that build this by hand. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void showGymCardsWith(GymBuilder gym, MuscleWork muscles) {
        this.gym = gym;
        this.muscles = muscles;
    }

    /** «Lunedì» in the athlete's language. */
    private static String nameOf(java.time.LocalDate day, Locale locale) {
        String name = day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, locale);
        return name.isEmpty() ? name : name.substring(0, 1).toUpperCase(locale) + name.substring(1);
    }

    /**
     * A gym card of the plan (23/12, Luca on the proposal: «le cose principali sono le schede che ora sono in basso»): one
     * Myono wrote, saved at the yes as it is seen, or one the athlete chose among theirs (28/12, Davide: «Scelte io le schede
     * palestra e non me le mostra»).
     *
     * @param on      a day of the weekday the plan runs it on ({@link #usualDayOf(List)}), or null when it is not on the calendar
     * @param muscles the muscles it works done whole, the silhouettes of «Scegli la scheda»; null when nothing can be drawn
     * @param ours    whether Myono wrote it for this plan: only those can be written again from the page
     */
    public record GymOnPlan(app.myono.dto.GymCard card, java.time.LocalDate on, app.myono.dto.MuscleMap muscles, boolean ours) {

        public String dayName(Locale locale) {
            return on == null ? null : nameOf(on, locale);
        }
    }

    /**
     * The cards of the plan's gyms with their weekday and their muscles: the drafted ones, saved in the transaction that is
     * rolled back, and the athlete's own.
     */
    private List<GymOnPlan> gymCards(UUID userId, app.myono.dto.GymDraft drafted, List<UUID> saved, List<UUID> own,
            List<app.myono.model.PlannedSession> rows) {
        List<app.myono.dto.GymCard> written = drafted == null || drafted.failed() ? List.of() : drafted.cards();
        List<UUID> all = new ArrayList<>(own);
        all.addAll(written.size() == saved.size() ? saved : List.of());
        List<app.myono.dto.TrainingPlanView> cards = all.isEmpty() || plans == null ? List.of() : plans.withIds(userId, all);
        Map<UUID, app.myono.dto.MuscleMap> drawn = cards.isEmpty() || muscles == null ? Map.of()
                : muscles.ofPlans(userId, cards);
        List<GymOnPlan> shown = new ArrayList<>();
        cards.stream().filter(card -> own.contains(card.id())).forEach(card -> shown.add(new GymOnPlan(
                app.myono.dto.GymCard.of(card), usualDayOf(card.id(), rows), drawn.get(card.id()), false)));
        for (int i = 0; i < written.size(); i++) {
            UUID id = i < saved.size() ? saved.get(i) : null;
            shown.add(new GymOnPlan(written.get(i), usualDayOf(id, rows), id == null ? null : drawn.get(id), true));
        }
        shown.sort(java.util.Comparator.comparing(GymOnPlan::on, java.util.Comparator.nullsLast(
                java.util.Comparator.comparing(java.time.LocalDate::getDayOfWeek))));
        return List.copyOf(shown);
    }

    /** Whether the plan wrote a deload in this week of the calendar: a Monday in common with one of its deload weeks. */
    private static boolean isLighter(PlanWeekView week, List<MixedWeeks.Week> written) {
        java.util.Set<java.time.LocalDate> days = week.rows().stream().map(PlanWeekView.Row::on).filter(java.util.Objects::nonNull)
                .map(on -> on.with(java.time.DayOfWeek.MONDAY)).collect(java.util.stream.Collectors.toSet());
        return written.stream().filter(MixedWeeks.Week::deload).flatMap(one -> one.sessions().stream())
                .anyMatch(one -> days.contains(one.session().day().with(java.time.DayOfWeek.MONDAY)));
    }

    private static java.time.LocalDate usualDayOf(UUID card, List<app.myono.model.PlannedSession> rows) {
        return usualDayOf(rows.stream().filter(row -> card != null && card.equals(row.getPlanId()))
                .map(app.myono.model.PlannedSession::getPlannedOn).filter(java.util.Objects::nonNull).toList());
    }

    /**
     * The first of a card's days that falls on its usual weekday, null without days. Not simply the first day (28/12): in week
     * one the strength test takes the place of a card and the others move, so two cards of the same plan said «Thursday».
     */
    static java.time.LocalDate usualDayOf(List<java.time.LocalDate> days) {
        java.util.Map<java.time.DayOfWeek, Long> often = days.stream().collect(java.util.stream.Collectors.groupingBy(
                java.time.LocalDate::getDayOfWeek, java.util.stream.Collectors.counting()));
        return days.stream().min(java.util.Comparator.comparing((java.time.LocalDate day) -> -often.get(day.getDayOfWeek()))
                .thenComparing(java.util.Comparator.naturalOrder())).orElse(null);
    }

    /**
     * A card the plan will run, one per kind of session (16/12, Luca: «Le schede devono essere mostrate così! Anche quelle di
     * altri sport come la corsa e Hyrox»): the blocks the first «Inizia» of that session would write
     * ({@link PlannedSessionCards}), or those of the card the plan gave it (Hyrox and CrossFit from the catalogue), shown
     * before the yes with the rows of a saved card.
     *
     * @param sport  the session's sport, which decides how a block reads
     * @param on     the first day the plan runs it
     * @param week   its week of the plan, from 1
     * @param title  the session's name
     * @param blocks its blocks, as a saved card shows them
     */
    public record RunCard(app.myono.model.SportType sport, java.time.LocalDate on, int week, String title,
            List<app.myono.dto.PlanBlocksForm.BlockRow> blocks) {
        /** The list received, copied (DECISIONI 2026-11-13 (17)). */
        public RunCard {
            blocks = blocks == null ? List.of() : List.copyOf(blocks);
        }

        public String dayName(Locale locale) {
            return nameOf(on, locale);
        }

        public String sportKey() {
            return "sport." + sport.name().toLowerCase(Locale.ROOT);
        }

        /** The discipline's icon, as the months draw it. */
        public String icon() {
            return app.myono.model.SportType.iconFor(sport.name().toLowerCase(Locale.ROOT));
        }
    }

    /** The most cards the proposal shows: a kind of session each, and a plan has few. */
    static final int MOST_RUN_CARDS = 8;

    /**
     * One card per kind of session the plan runs as blocks, in the order they first come; the gym has its own (Myono's,
     * {@link PlanCardDrafts}). Read inside the transaction that is rolled back: a card the plan writes for a session exists only
     * there.
     */
    List<RunCard> runCards(UUID userId, List<app.myono.model.PlannedSession> rows, java.time.LocalDate starts, Locale locale) {
        if (cards == null || rows == null) {
            return List.of();
        }
        List<RunCard> found = new ArrayList<>();
        java.util.Set<Object> seen = new java.util.HashSet<>();
        List<app.myono.model.PlannedSession> inOrder = rows.stream()
                .filter(row -> row.getPlannedOn() != null && row.getSport() != null
                        && row.getSport() != app.myono.model.SportType.STRENGTH)
                .sorted(java.util.Comparator.comparing(app.myono.model.PlannedSession::getPlannedOn))
                .toList();
        for (app.myono.model.PlannedSession row : inOrder) {
            if (found.size() >= MOST_RUN_CARDS) {
                break;
            }
            List<app.myono.dto.PlanBlocksForm.BlockRow> blocks = List.of();
            String title = PlannedSessionCards.titleOf(row.getNote());
            if (row.getPlanId() != null && plans != null) {
                if (!seen.add(row.getPlanId())) {
                    continue;
                }
                var card = plans.find(userId, row.getPlanId());
                if (card.isPresent()) {
                    title = card.get().name();
                    blocks = app.myono.dto.PlanBlocksForm.rowsOf(card.get().blocks(),
                            catalogId -> templates == null ? null : templates.exerciseName(catalogId, locale));
                }
            } else {
                var read = cards.read(row.getNote());
                if (read.isEmpty() || !seen.add(read.get().workout())) {
                    continue;
                }
                blocks = cards.rows(read.get(), row.getSport(), locale);
            }
            if (blocks.isEmpty()) {
                continue;
            }
            int week = starts == null ? 1
                    : (int) java.time.temporal.ChronoUnit.WEEKS.between(
                            starts.with(java.time.DayOfWeek.MONDAY), row.getPlannedOn().with(java.time.DayOfWeek.MONDAY)) + 1;
            found.add(new RunCard(row.getSport(), row.getPlannedOn(), Math.max(1, week), title, blocks));
        }
        return List.copyOf(found);
    }

    /**
     * Le coppie di giorni di fila con una palestra ciascuno (06/11): «mer 11 e gio 12 nov». Con il no dell'atleta il piano le
     * evita dove può (2026-11-06 (14)); quelle che restano la proposta le dice, e confermando l'atleta le approva.
     */
    static List<String> gymsInARow(List<app.myono.model.PlannedSession> rows, Locale locale) {
        java.util.TreeSet<java.time.LocalDate> gyms = rows.stream()
                .filter(row -> row.getSport() == app.myono.model.SportType.STRENGTH && row.getPlannedOn() != null)
                .map(app.myono.model.PlannedSession::getPlannedOn)
                .collect(java.util.stream.Collectors.toCollection(java.util.TreeSet::new));
        java.time.format.DateTimeFormatter day = java.time.format.DateTimeFormatter.ofPattern("EEE d", locale);
        java.time.format.DateTimeFormatter dayMonth = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", locale);
        List<String> pairs = new ArrayList<>();
        for (java.time.LocalDate one : gyms) {
            if (gyms.contains(one.plusDays(1))) {
                java.time.LocalDate next = one.plusDays(1);
                pairs.add((one.getMonth() == next.getMonth() ? day.format(one) : dayMonth.format(one)) + " – "
                        + dayMonth.format(next));
            }
        }
        return List.copyOf(pairs);
    }

    /**
     * L'ultimo giorno che la proposta mostra: la fine del piano, o l'ultima seduta se cade dopo. La fine di ogni piano è
     * {@code raceOn} - la gara, la data scelta, o la domenica dell'ultima settimana chiesta ({@code PlanBookService.create}).
     * Fino al 29/11 i mesi arrivavano all'ultima seduta scritta: otto settimane con i giorni già occupati mostravano un mese.
     */
    static java.time.LocalDate lastDay(java.time.LocalDate ends, List<java.time.LocalDate> days) {
        java.time.LocalDate lastSession = days.isEmpty() ? null : days.get(days.size() - 1);
        return lastSession != null && lastSession.isAfter(ends) ? lastSession : ends;
    }

    /**
     * Solo la risposta della creazione, provata e annullata: il nuovo modulo e «No, cambio qualcosa» vogliono sapere se il piano
     * nasce, chiede o è rifiutato, e non leggono le settimane né i mesi (revisione del 29/11: con tutti i mesi erano fino a 28
     * letture buttate a ogni invio). La proposta intera la legge la sua pagina ({@link #propose}).
     */
    public PlanBookService.Outcome outcomeOf(UUID userId, PlanBookService.Request request) {
        return transactions.execute(status -> {
            status.setRollbackOnly();
            return book.create(userId, request);
        });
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
    private Attached attach(UUID userId, UUID planId, app.myono.dto.GymDraft drafted) {
        List<UUID> saved = gym == null || drafted == null ? List.of() : gym.saveForAPlan(userId, drafted);
        // Le righe sono ancora nella sessione di Hibernate: le letture fatte con JDBC non le vedrebbero.
        entities.flush();
        return new Attached(saved, saved.isEmpty() ? Optional.empty() : book.attachMyonoCards(userId, planId, saved));
    }

    /**
     * The yes to the cards the proposal showed, in one transaction (28/12): what an exercise loads is read after a commit, and a
     * reading that came between the save and the calendar moved a card away from the day the athlete had seen.
     *
     * @return what the plan wrote, or empty when no card was saved and its gym days stay the planner's
     */
    public Optional<PlanCalendar.Written> writeCards(UUID userId, UUID planId, app.myono.dto.GymDraft drafted) {
        return transactions.execute(status -> attach(userId, planId, drafted).written());
    }

    /** The plan of this request as the yes would write it, in a transaction that is rolled back; null when it is not created. */
    ToReview toReview(UUID userId, PlanBookService.Request request, app.myono.dto.GymDraft drafted) {
        return transactions.execute(status -> {
            status.setRollbackOnly();
            PlanBookService.Outcome planned = book.create(userId, request);
            if (!planned.created()) {
                return null;
            }
            Attached attached = attach(userId, planned.planId(), drafted);
            return new ToReview(attached.written().map(planned::with).orElse(planned).weeks(), attached.saved());
        });
    }

    /**
     * Il piano di questa richiesta, scritto e letto in una transazione che si annulla. With Myono's gym cards ({@code drafted},
     * null while they are being written) saved and put on the plan as the yes does (23/12), so that the months and the weeks
     * say the cards and not the planner's own words for a gym day.
     */
    public Proposal propose(UUID userId, PlanBookService.Request request, app.myono.dto.GymDraft drafted, Locale locale) {
        return transactions.execute(status -> {
            status.setRollbackOnly();
            PlanBookService.Outcome planned = book.create(userId, request);
            if (!planned.created()) {
                return new Proposal(planned, null, List.of());
            }
            Attached attached = attach(userId, planned.planId(), drafted);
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
            // I mesi del piano, letti anche loro prima di annullare: il calendario di «Attività programmate» con le sedute
            // della proposta, quelle che c'erano già e le date segnate - i test del piano compresi (07/11).
            List<PlannedSessionService.MonthGrid> months = new ArrayList<>();
            int later = 0;
            // Dall'inizio del piano, non dalla sua prima seduta: un mese che comincia già pieno di sedute d'altro (un altro
            // piano, scritte a mano) è quello che l'atleta deve vedere per dire sì, anche se il piano lì non scrive niente.
            var days = rows.stream().map(app.myono.model.PlannedSession::getPlannedOn)
                    .filter(java.util.Objects::nonNull).sorted().toList();
            var cycle = entities.find(app.myono.model.MacroCycle.class, outcome.planId());
            java.time.LocalDate starts = cycle != null && cycle.getStartedOn() != null ? cycle.getStartedOn()
                    : days.isEmpty() ? null : days.get(0);
            if (starts != null) {
                // Fino alla fine delle settimane chieste, non solo all'ultima seduta scritta (29/11, Luca: otto settimane e
                // la proposta mostrava solo novembre, perché i giorni dopo erano già di un altro piano e lì non scriveva).
                java.time.LocalDate ends = lastDay(cycle != null && cycle.getRaceOn() != null ? cycle.getRaceOn() : starts, days);
                later = laterThanTheMost(starts, ends);
                for (java.time.YearMonth month : monthsOf(starts, ends)) {
                    var grid = this.planned.month(userId, month);
                    months.add(grid.withEvents(events.between(userId, grid.cells().get(0).day(),
                            grid.cells().get(grid.cells().size() - 1).day())));
                }
            }
            // Le sedute del piano nei giorni con altri allenamenti (30/11): le ha contate chi le ha scritte (PlanCalendar). Una gara
            // che confluisce nel blocco aperto non sceglie per lui (revisione del 30/11: il bottone tornava uguale a ogni tocco):
            // la proposta dice com'è, e la scelta del blocco si cambia dall'interruttore della sua pagina.
            boolean merged = request.choice() == PlanBookService.Choice.MERGE;
            Beside beside = cycle == null ? Beside.NONE
                    : Beside.of(cycle.isBesideOthers(), !cycle.isOfSchedules() && !merged, outcome.alongside(), locale);
            return new Proposal(outcome, book.card(userId, outcome.planId(), locale).orElse(null), List.copyOf(weeks),
                    gymsInARow(rows, locale), List.copyOf(months), later, java.util.Set.copyOf(days), beside,
                    runCards(userId, rows, starts, locale), calendar.runMethodOf(userId, outcome.planId()),
                    gymCards(userId, drafted, attached.saved(), request.gym() == null ? List.of() : request.gym().cards(), rows));
        });
    }

    /**
     * I mesi di calendario dal primo giorno all'ultimo, tutti, al più {@link #MOST_MONTHS}: la proposta li mostra tutti, i
     * primi aperti e gli altri ripiegati (29/11).
     */
    static List<java.time.YearMonth> monthsOf(java.time.LocalDate from, java.time.LocalDate to) {
        List<java.time.YearMonth> months = new ArrayList<>();
        for (java.time.YearMonth month = java.time.YearMonth.from(from);
                !month.isAfter(java.time.YearMonth.from(to)) && months.size() < MOST_MONTHS; month = month.plusMonths(1)) {
            months.add(month);
        }
        return months;
    }

    /** Quanti mesi di calendario del piano restano oltre {@link #MOST_MONTHS}: zero per ogni piano senza gara. */
    static int laterThanTheMost(java.time.LocalDate from, java.time.LocalDate to) {
        long all = java.time.temporal.ChronoUnit.MONTHS.between(java.time.YearMonth.from(from), java.time.YearMonth.from(to)) + 1;
        return (int) Math.max(0, all - MOST_MONTHS);
    }
}
