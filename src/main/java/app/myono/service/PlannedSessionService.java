package app.myono.service;

import app.myono.dto.SessionTint;
import app.myono.dto.TextLimits;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.PlannedSessionForm;
import app.myono.dto.OpenSessions;
import app.myono.dto.PlannedSessionView;
import app.myono.dto.WeekAtAGlance;
import app.myono.dto.TrainingPlanView;
import app.myono.event.ActivityImportedEvent;
import app.myono.event.ActivityRemovedEvent;
import app.myono.event.ActivitySportChanged;
import app.myono.model.Activity;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SkipReason;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * What the athlete has written down for the days ahead.
 *
 * <p>The application could say what happened, and what a week still owed in total. It could not say
 * "Thursday, easy 8 km" — so every card that wanted to talk about the future inferred it from a
 * weekly subtraction, and the coach was explicitly forbidden from naming a day, because a sentence
 * about "your session at six" built out of arithmetic is the coach telling the athlete something
 * nobody told it. This service is where somebody actually tells it.
 *
 * <p><b>Nothing here costs a completion.</b> Writing down Thursday is not a question for a model, and
 * a form that billed the athlete for saving a row would be indefensible. The AI interaction counter
 * is untouched by everything in this class.
 *
 * <p><b>Nothing is ticked off by hand.</b> A workout that lands on a day a session was planned for,
 * in the same discipline, fulfils it — imported from a watch or the phone, or finished in the app. An athlete who
 * has to mark their own plan complete stops doing it within a week, and then the plan is a list of
 * things that never happened.
 */
@Service
public class PlannedSessionService {

    private static final Logger log = LoggerFactory.getLogger(PlannedSessionService.class);

    /**
     * How far ahead somebody can plan, and how far back a plan can be entered.
     *
     * <p>A year forward covers a marathon build and the race itself. Backwards is for the athlete
     * who writes up last week on Sunday evening, which is a real habit — but a session planned three
     * years ago is a typo in the year field, and accepting it puts a row in the list that nothing
     * will ever resolve.
     */
    private static final int MOST_DAYS_AHEAD = 366;
    private static final int MOST_DAYS_BEHIND = 31;

    /** La frase di un gesto su una seduta di più di tre giorni fa ({@link PlannedSession#isFinal}). */
    static final String FINAL = "planned.error.final";

    /** Bounds on the two figures, matching the CHECK constraints in the migration. */
    private static final BigDecimal SHORTEST_KM = new BigDecimal("0.1");
    private static final BigDecimal LONGEST_KM = new BigDecimal("500");
    private static final int SHORTEST_MINUTES = 5;
    private static final int LONGEST_MINUTES = 600;

    /** Longest note, matching the column. Long enough for "portati le scarpe da trail". */
    private static final int LONGEST_NOTE = TextLimits.PLANNED_NOTE;

    /**
     * How many open sessions one athlete may hold.
     *
     * <p>Not a business rule — a bound. Every page that reads this list reads all of it, and a
     * script filling the table would make the dashboard slow for the one account and the database
     * larger for everybody. A plan made of schedules stops at it too ({@code PlanCalendar.writeSchedules}).
     */
    static final int MOST_OPEN_SESSIONS = 200;

    /** The window the agenda page shows: last week, so nothing missed disappears, and a month ahead. */
    private static final int AGENDA_DAYS_BEHIND = 7;
    private static final int AGENDA_DAYS_AHEAD = 31;

    private final PlannedSessionRepository sessions;
    private final ActivityRepository activities;
    private final TrainingPlanService plans;
    private final AthleteClock clock;
    private final DashboardService dashboard;
    private final MemoryService memory;

    public PlannedSessionService(PlannedSessionRepository sessions, ActivityRepository activities,
            TrainingPlanService plans, AthleteClock clock, DashboardService dashboard,
            MemoryService memory) {
        this.sessions = sessions;
        this.activities = activities;
        this.plans = plans;
        this.clock = clock;
        this.dashboard = dashboard;
        this.memory = memory;
    }

    // ---------- reading ----------

    /**
     * The next three sessions to do from today, for «Prossime» under the calendar (19/12): the reading of the home's day card,
     * cut to three.
     */
    @Transactional(readOnly = true)
    public List<PlannedSessionView> nextThree(UUID userId) {
        return sessions.nextOpen(userId, clock.today(userId)).stream().limit(3)
                .map(session -> PlannedSessionView.of(session, null)).toList();
    }

    /**
     * La settimana come sette colonne, dal lunedi' alla domenica: quella di oggi, o un'altra
     * sfogliando.
     *
     * <p>L'agenda e' sempre stata una lista, che risponde a "cosa ho in programma" e non alla domanda
     * che un atleta le fa davvero — "quale giorno e' libero". Una lista di quattro sedute non dice
     * quali tre giorni sono vuoti; sette colonne lo dicono per costruzione.
     *
     * <p><b>Sette, e tutte e sette.</b> Questa griglia e' partita dal lunedi', poi da oggi — <i>"i
     * giorni passati eliminali da questa vista, non ha senso vedere cose scadute"</i> — e adesso
     * torna al lunedi': <i>"mostra sempre settimana intera con attivita' completate come in
     * homepage"</i>.
     *
     * <p>Non e' un'oscillazione, ed e' la terza volta che questa riga si muove, quindi vale la pena
     * dire cosa e' cambiato: <b>quello che c'e' dentro un giorno passato</b>. Quando i passati sono
     * stati tolti, una colonna di martedi' mostrava la seduta programmata — un cerchio che si poteva
     * toccare, trascinare, saltare, e che non serviva piu' a niente: <i>una riga che occupa spazio e
     * rifiuta ogni gesto</i>. Adesso un giorno passato non mostra piu' il programma: mostra
     * <b>cosa e' successo</b>, le stesse sagome della striscia della home, con la spunta su quello
     * che e' stato fatto e il segno su quello che non e' stato fatto. Non e' una riga scaduta, e' un
     * consuntivo — e con il consuntivo davanti si decide dove mettere quello che resta.
     *
     * <p><b>L'esito lo calcola {@code oneWeek}, la stessa funzione della striscia della home.</b> Non
     * e' economia: e' l'unico modo perche' i due disegni della stessa settimana non si contraddicano. Dal 05/12 qui
     * le arrivano le sedute senza i doppioni di un allenamento ({@link #oneDonePerWorkout}) e alla striscia tutte: i due
     * disegni coincidono lo stesso, perche' la striscia mostra uno sport una volta e un allenamento chiude un solo sport.
     * La regola per cui un allenamento registrato lo stesso giorno nella stessa disciplina chiude una
     * seduta vale a tempo di lettura, e riscriverla qui vorrebbe dire due regole che divergono al
     * primo ritocco — con l'agenda che barra di rosso una corsa che la home spunta.
     *
     * <p>Ne viene anche l'altra meta' della richiesta, gratis: gli allenamenti <b>non programmati</b>
     * compaiono, perche' {@code oneWeek} li conta. Era gia' stato riportato altrove con le stesse
     * parole — <i>"a calendario non risulta l'allenamento non programmato che ho fatto ieri"</i>.
     *
     * <p><b>Perché l'agenda si sfoglia.</b> Era inchiodata al lunedì di oggi: dodici settimane di
     * piano esistevano nel database, comparivano nel calendario del mese e nella striscia della
     * home, e l'unico posto dove le sedute si spostano e si eliminano ne mostrava sette giorni.
     * Chiesto così: <i>«permettendo di scorrere tra la settimana passata e le settimane seguenti,
     * tutte quelle del piano di allenamento»</i>.
     *
     * <p>Costa quello che costava: una lettura delle sedute di quei sette giorni e una delle
     * attività che ci sono cadute dentro. Sfogliare non allarga la finestra, la sposta.
     *
     * @param weekOffset quante settimane avanti (o indietro, negativo) rispetto a quella di oggi
     */
    @Transactional(readOnly = true)
    public List<AgendaDay> week(UUID userId, int weekOffset) {
        LocalDate today = clock.today(userId);
        TrainingWeek week = TrainingWeek.containing(today.plusWeeks(weekOffset));
        ZoneId zone = clock.zoneOf(userId);

        List<PlannedSession> booked = sessions.between(userId, week.monday(), week.sunday());
        // Una seduta per allenamento (05/12, oneDonePerWorkout); gli allenamenti senza seduta si cercano su tutte.
        List<PlannedSessionView> found = view(userId, oneDonePerWorkout(booked));

        /*
          Cosa e' successo in questa settimana, letto una volta e nello stesso modo della home.
          Serve solo ai giorni passati - davanti non c'e' ancora niente da raccontare - ma si calcola
          per tutta la settimana perche' oneWeek e' scritta cosi': la settimana e' l'unita', e un
          allenamento del martedi' puo' chiudere una seduta del martedi' qualunque giorno sia oggi.
        */
        /*
          Gli allenamenti di questa settimana che non chiudono nessuna seduta programmata: quelli
          scritti a mano dalla home, e quelli arrivati da un orologio senza che nulla li aspettasse.
          Letti una volta e usati due - per le sagome delle colonne e per le righe che si possono
          eliminare - perche' due letture della stessa settimana nella stessa pagina sono due
          risposte che un giorno non coincidono.
        */
        List<Activity> loose = looseWorkouts(userId, booked, week.monday(), week.sunday(), zone);
        WeekAtAGlance happened = oneWeek(week, today, zone, found, loose);

        List<AgendaDay> days = new ArrayList<>();
        for (LocalDate day = week.monday(); !day.isAfter(week.sunday()); day = day.plusDays(1)) {
            LocalDate dayOfRow = day;
            days.add(new AgendaDay(dayOfRow,
                    found.stream()
                            .filter(session -> session.plannedOn().equals(dayOfRow))
                            .toList(),
                    List.of(),
                    happened.days().stream()
                            .filter(column -> column.day().equals(dayOfRow))
                            .findFirst()
                            .map(WeekAtAGlance.Day::sports)
                            .orElse(List.of()),
                    loose.stream()
                            .filter(activity -> activity.getStartTime()
                                    .atZone(zone).toLocalDate().equals(dayOfRow))
                            .map(RecordedActivity::of)
                            .toList()));
        }
        return days;
    }

    /**
     * Fin dove ha senso sfogliare in avanti: l'ultima settimana su cui c'è scritto qualcosa.
     *
     * <p><i>«Se sono 12 settimane devo poter scorrere di dodici settimane.»</i> Il limite lo dicono
     * le sedute e non il blocco di preparazione, perché l'agenda mostra anche quello che il blocco
     * non ha scritto, e perché un blocco può anche non esserci.
     *
     * <p><b>Almeno una, sempre.</b> Chi non ha ancora programmato niente deve comunque poter
     * guardare la settimana prossima: è la settimana in cui programmerà. E un tetto sopra, perché
     * una pagina che si sfoglia all'infinito è una pagina in cui ci si perde — la stessa ragione
     * per cui il calendario del mese si ferma a un anno per parte.
     */
    @Transactional(readOnly = true)
    public int weeksAhead(UUID userId) {
        LocalDate today = clock.today(userId);
        long weeks = sessions.furthestPlanned(userId)
                .map(last -> java.time.temporal.ChronoUnit.WEEKS.between(
                        TrainingWeek.containing(today).monday(),
                        TrainingWeek.containing(last).monday()))
                .orElse(0L);
        return (int) Math.max(1, Math.min(FURTHEST_WEEK, weeks));
    }

    /** Un anno di settimane in avanti, e non di piu': vedi {@link #weeksAhead}. */
    private static final int FURTHEST_WEEK = 52;

    /**
     * Su quale settimana cade una seduta, contata da quella di adesso.
     *
     * <p><b>Perché serve.</b> Dalla home, «modifica, elimina o sposta attività» porta qui con l'id
     * della seduta — <i>«deve aprirmi la tua settimana con l'attività di corsa giovedì aperta e
     * modificabile»</i>. Da quando questa pagina si sfoglia, aprirla sulla settimana di oggi non
     * basta: la seduta può essere fra tre settimane, e il pannello che la contiene non sarebbe
     * nemmeno in pagina. Il collegamento porta l'id, l'id dice il giorno, il giorno dice la
     * settimana.
     *
     * <p>Vuoto per una seduta che non c'è o che non è sua: l'ownership sta dentro alla query, come
     * ovunque qui, e la pagina si apre semplicemente sulla settimana di oggi.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<Integer> weekOffsetOf(UUID userId, UUID sessionId) {
        if (sessionId == null) {
            return java.util.Optional.empty();
        }
        LocalDate today = clock.today(userId);
        return sessions.findByIdAndUserId(sessionId, userId)
                .map(PlannedSession::getPlannedOn)
                .map(on -> (int) java.time.temporal.ChronoUnit.WEEKS.between(
                        TrainingWeek.containing(today).monday(),
                        TrainingWeek.containing(on).monday()));
    }


    /**
     * This calendar week as seven columns, with what became of each session.
     *
     * <p>Asked for by Davide, and drawn by him: the same seven-column shape as the chart underneath
     * it, the weekday under each column and the planned discipline above it, with a tick on the
     * sessions done and a cross on the ones that were not. The card it replaces said the same thing
     * in a paragraph of what was missing, and a paragraph is not something you read at a glance.
     *
     * <p>Built from both halves of the week, because either alone lies. The planned sessions say what
     * was meant to happen and what became of it; the activities say what actually happened, including
     * the workouts nobody planned first — and a strip built only from the plan would print an empty
     * Monday for somebody who ran on it. Anything that closed a planned session is left out of the
     * second list so one workout is one mark.
     *
     * <p>Seven columns and only seven: this is the week the athlete is in. The agenda is where the
     * week ahead is planned, and this is a reading of the one being lived.
     *
     * <p>Free: two bounded reads and a subtraction. Nothing here spends a completion, which is why it
     * can sit at the top of the page and be right every time it is drawn.
     */
    @Transactional(readOnly = true)
    public WeekAtAGlance thisWeek(UUID userId) {
        return weeksAround(userId, 0, 0).get(0);
    }

    /**
     * Una finestra di settimane attorno a quella di adesso, in <b>una sola lettura</b>.
     *
     * <p><b>Chiesto scorrendo la striscia:</b> <i>"scorrendo a sinistra si deve poter vedere la
     * settimana seguente, scorrendo a destra devo poter retrocedere e vedere la settimana
     * passata"</i>. Le colonne sono diventate un carosello, e un carosello ha bisogno dei vicini
     * gia' pronti: quello che si vede scorrere col dito e' roba che e' gia' nella pagina.
     *
     * <p><b>Una lettura, non una per settimana.</b> Il modo ovvio - chiamare tre volte il metodo che
     * costruisce una settimana - triplicherebbe due interrogazioni in cima alla pagina piu' guardata
     * dell'applicazione, per disegnare due colonne che quasi nessuno scorrera'. Qui le sedute e gli
     * allenamenti dell'intero intervallo si leggono una volta e si dividono per settimana in memoria.
     *
     * <p>Il resto del calcolo non cambia di una riga: gli stati di un giorno si decidono rispetto a
     * <em>oggi</em>, non rispetto alla settimana che lo contiene, quindi una settimana passata esce
     * con le sue croci e una futura con tutto ancora da fare senza che nessuno glielo dica.
     *
     * @param from quante settimane indietro partire (negativo o zero)
     * @param to quante settimane avanti arrivare (positivo o zero)
     * @return una settimana per ogni scatto da {@code from} a {@code to}, in quest'ordine
     */
    @Transactional(readOnly = true)
    public List<WeekAtAGlance> weeksAround(UUID userId, int from, int to) {
        LocalDate today = clock.today(userId);
        ZoneId zone = clock.zoneOf(userId);
        TrainingWeek first = TrainingWeek.containing(today.plusWeeks(from));
        TrainingWeek last = TrainingWeek.containing(today.plusWeeks(to));

        List<PlannedSession> booked = sessions.between(userId, first.monday(), last.sunday());
        List<PlannedSessionView> whole = view(userId, booked);
        List<Activity> unplanned = looseWorkouts(userId, booked, first.monday(), last.sunday(), zone);

        List<WeekAtAGlance> weeks = new ArrayList<>();
        for (int offset = from; offset <= to; offset++) {
            TrainingWeek week = TrainingWeek.containing(today.plusWeeks(offset));
            weeks.add(oneWeek(week, today, zone,
                    whole.stream()
                            .filter(session -> !session.plannedOn().isBefore(week.monday())
                                    && !session.plannedOn().isAfter(week.sunday()))
                            .toList(),
                    unplanned.stream()
                            .filter(activity -> within(activity, week, zone))
                            .toList()));
        }
        return List.copyOf(weeks);
    }

    private static boolean within(Activity activity, TrainingWeek week, ZoneId zone) {
        LocalDate day = activity.getStartTime().atZone(zone).toLocalDate();
        return !day.isBefore(week.monday()) && !day.isAfter(week.sunday());
    }

    /** Gli allenamenti registrati che nessuna seduta ha gia' chiuso. */
    private List<Activity> looseWorkouts(UUID userId, List<PlannedSession> booked,
            LocalDate from, LocalDate to, ZoneId zone) {
        java.util.Set<UUID> closed = booked.stream()
                .map(PlannedSession::getDoneActivityId)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
        return activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(
                        userId,
                        from.atStartOfDay(zone).toInstant(),
                        to.plusDays(1).atStartOfDay(zone).toInstant())
                .stream()
                .filter(activity -> !closed.contains(activity.getId()))
                .toList();
    }

    /**
     * Le sette colonne di una settimana, dalle righe che la riguardano.
     *
     * <p>Non legge niente: riceve gia' filtrato quello che le serve. E' il corpo che stava dentro
     * {@code thisWeek}, staccato quando la striscia e' diventata un carosello — perche' il conto e'
     * lo stesso per tutte le settimane e a cambiare era solo da dove arrivano le righe.
     *
     * @param today l'oggi dell'atleta, che decide cos'e' passato: <b>non</b> il lunedi' di questa
     *     settimana, o una settimana futura uscirebbe piena di croci
     */
    private WeekAtAGlance oneWeek(TrainingWeek week, LocalDate today, ZoneId zone,
            List<PlannedSessionView> plan, List<Activity> unplanned) {

        List<WeekAtAGlance.Day> days = new ArrayList<>();
        // Workouts still looking for a session to belong to, so one workout closes one session.
        List<Activity> loose = new ArrayList<>(unplanned);

        for (LocalDate day = week.monday(); !day.isAfter(week.sunday()); day = day.plusDays(1)) {
            LocalDate dayOfColumn = day;

            // What the day was for, each discipline named once. A day with two gym sessions on it is
            // still a day of "pesi" - reported as "non capisco perché conta due volte pesi", and the
            // athlete was right that a column is no place to count.
            //
            // Il valore dice se quella disciplina e' saltata. Fatto vince sempre su saltato: chi ha
            // in programma due volte i pesi e ne fa una ha fatto i pesi, e una riga rossa su "pesi"
            // in un giorno in cui e' stato in palestra e' la stessa bugia al contrario.
            java.util.LinkedHashMap<String, Boolean> sports = new java.util.LinkedHashMap<>();
            // Quali discipline del giorno sono state DAVVERO fatte. "Non saltata" non basta: copre
            // anche quelle ancora da venire, e una spunta su una seduta di giovedi' sarebbe
            // l'applicazione che si prende un allenamento che non e' successo.
            java.util.LinkedHashSet<String> fatte = new java.util.LinkedHashSet<>();
            boolean trained = false;
            boolean plannedAndGone = false;
            boolean plannedAhead = false;
            List<String> skipNotes = new ArrayList<>();

            for (PlannedSessionView session : plan) {
                if (!session.plannedOn().equals(dayOfColumn)) {
                    continue;
                }
                // A workout on the same day in the same discipline fulfils the session - the
                // application's own rule for closing a plan, applied at read time as well, so the
                // strip cannot draw a cross on a day the athlete demonstrably trained.
                Activity matching = claim(loose, session, dayOfColumn, zone);

                if (session.isDone() || matching != null) {
                    trained = true;
                    sports.put(session.sportSuffix(), false);
                    fatte.add(session.sportSuffix());
                } else if (!session.isOpen() || dayOfColumn.isBefore(today)) {
                    // Skipped on purpose, or the day went by with nothing recorded. One mark either
                    // way: the session did not happen. Skipped counts on the day it was skipped,
                    // today included - an athlete who has dropped today's run has dropped it.
                    plannedAndGone = true;
                    // merge, non put: se la stessa disciplina risulta gia' fatta oggi, resta fatta.
                    sports.merge(session.sportSuffix(), true, (gia, adesso) -> gia && adesso);
                    if (session.skipNote() != null) {
                        skipNotes.add(session.skipNote());
                    }
                } else {
                    plannedAhead = true;
                    sports.putIfAbsent(session.sportSuffix(), false);
                }
            }

            for (Activity activity : List.copyOf(loose)) {
                if (activity.getStartTime().atZone(zone).toLocalDate().equals(dayOfColumn)) {
                    // Un allenamento registrato e' un fatto: sovrascrive anche una riga rossa messa
                    // poco fa da una seduta della stessa disciplina rimasta aperta.
                    String suffisso = SportType.normalize(activity.getSportType()).name()
                            .toLowerCase(Locale.ROOT);
                    sports.put(suffisso, false);
                    fatte.add(suffisso);
                    trained = true;
                    loose.remove(activity);
                }
            }

            // One state for the day, and training beats everything: a day with a workout on it is a
            // day that happened, whatever else was also written down for it.
            //
            // Poi una seduta ANCORA DA FARE vince su una saltata di proposito (S-086). Il 23/09 la chat
            // ha spostato le ripetute a giovedì e tolto la palestra di giovedì, e la home sbarrava
            // tutto giovedì - la corsa compresa - un giorno prima di arrivarci. Il giorno è da fare;
            // sbarrata resta solo la disciplina saltata, qui sotto nel suo segno.
            WeekAtAGlance.State state = trained ? WeekAtAGlance.State.DONE
                    : plannedAhead ? WeekAtAGlance.State.AHEAD
                    : plannedAndGone ? WeekAtAGlance.State.MISSED
                    : WeekAtAGlance.State.REST;
            // Sempre nello stesso ordine, qualunque sia quello in cui le sedute sono state scritte:
            // vedi SportType.readingOrder. L'ordinamento e' stabile, quindi le discipline fuori dalle
            // quattro dichiarabili restano fra loro come sono arrivate.
            days.add(new WeekAtAGlance.Day(dayOfColumn,
                    sports.entrySet().stream()
                            .map(riga -> new WeekAtAGlance.Sport(riga.getKey(), riga.getValue(),
                                    fatte.contains(riga.getKey())))
                            // Prima quelle fatte, poi quelle da fare, in fondo le saltate: la prima va
                            // nel cerchio, e il cerchio si riempie per il giorno (day-done). Un cerchio
                            // pieno su una disciplina saltata direbbe il contrario del suo segno, e su
                            // una ancora da fare la direbbe fatta: venerdì 02/10 la palestra in programma
                            // stava nel cerchio pieno accanto alla camminata fatta - «considera fatta
                            // anche palestra». Scelto da Luca: nel cerchio la fatta.
                            .sorted(java.util.Comparator
                                    .comparing(WeekAtAGlance.Sport::missed)
                                    .thenComparing(sport -> !sport.done())
                                    .thenComparingInt(sport -> SportType.readingOrder(sport.name())))
                            .toList(),
                    state, List.of(), List.copyOf(skipNotes)));
        }

        return new WeekAtAGlance(List.copyOf(days));
    }

    /**
     * The application's rule for when a workout closes a planned session, in one place.
     *
     * <p>A workout on the same day in the same discipline fulfils the session, whether or not anybody
     * ticked anything: nothing here is marked off by hand. Applied at read time as well as when a
     * workout lands, so a strip cannot draw a cross on a day the athlete demonstrably trained.
     *
     * <p>The workout is <em>consumed</em>: it is taken out of the list, so two sessions on one day
     * cannot both be closed by the same run. That is why this takes a mutable list and why it is one
     * method rather than a predicate — the removal and the decision are the same act, and separating
     * them is how a session gets counted twice.
     *
     * @param loose   workouts not yet claimed by any session; the match is removed from it
     * @return the workout that closes this session, or null when nothing does
     */
    private static Activity claim(
            List<Activity> loose, PlannedSessionView session, LocalDate day, ZoneId zone) {

        if (session.isDone()) {
            return null;
        }
        // The exact discipline first, then what else closes it (a strength workout closes a METCON,
        // SportType.closes, S-073): with a HIIT and a gym session on the METCON's day, the HIIT is
        // the one it takes, and the gym session stays free for a strength session on the same day.
        List<Activity> thatDay = loose.stream()
                .filter(a -> a.getStartTime().atZone(zone).toLocalDate().equals(day))
                .toList();
        Activity matching = thatDay.stream()
                .filter(a -> SportType.normalize(a.getSportType()) == session.sport())
                .findFirst()
                .or(() -> thatDay.stream()
                        .filter(a -> SportType.normalize(a.getSportType()).closes(session.sport()))
                        .findFirst())
                .orElse(null);
        if (matching != null) {
            loose.remove(matching);
        }
        return matching;
    }

    /** The sessions booked between two days, oldest first: the rows {@code SixMonths} counts per month. */
    public List<PlannedSession> between(UUID userId, LocalDate from, LocalDate to) {
        return sessions.between(userId, from, to);
    }

    /**
     * How well the athlete kept to their plan, per discipline, over whole past weeks.
     *
     * <p>Written for the habit insights, which used to be produced from a list of weekly distances and
     * nothing else — so the model invented behaviour it had no way of knowing, and told an athlete who
     * had run on the Sunday that he <i>"tende a saltare le sessioni di corsa"</i>. If the coach is
     * going to say somebody skips sessions, this is the count that has to say so first.
     *
     * <p><b>Whole weeks that are over, only.</b> The window ends last Sunday and never includes the
     * current week, which makes the second half of the same complaint impossible by construction: a
     * session planned for today cannot be counted as missed, because today is not in the window at
     * all. A habit is not a thing you can read off the day you are standing in anyway.
     *
     * <p>The same fulfilment rule as the week strip — see {@link #claim} — so the two cannot disagree
     * about whether a session happened.
     *
     * @param weeks how many completed weeks to read back over
     * @return one entry per discipline the athlete booked anything in; empty when nothing was planned
     */
    @Transactional(readOnly = true)
    public Map<SportType, Adherence> adherence(UUID userId, int weeks) {
        LocalDate today = clock.today(userId);
        ZoneId zone = clock.zoneOf(userId);
        LocalDate lastSunday = TrainingWeek.containing(today).monday().minusDays(1);
        LocalDate from = lastSunday.minusWeeks(weeks).plusDays(1);

        List<PlannedSession> booked = sessions.between(userId, from, lastSunday);
        if (booked.isEmpty()) {
            return Map.of();
        }
        List<PlannedSessionView> plan = view(userId, booked);

        java.util.Set<UUID> closed = booked.stream()
                .map(PlannedSession::getDoneActivityId)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
        List<Activity> loose = new ArrayList<>(
                activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(
                                userId,
                                from.atStartOfDay(zone).toInstant(),
                                lastSunday.plusDays(1).atStartOfDay(zone).toInstant())
                        .stream()
                        .filter(activity -> !closed.contains(activity.getId()))
                        .toList());

        Map<SportType, int[]> counts = new java.util.EnumMap<>(SportType.class);
        // Le spostate dalla riga, non dalla vista: e' la riga che sa se ha cambiato giorno (V171).
        Map<SportType, Integer> moved = new java.util.EnumMap<>(SportType.class);
        for (PlannedSession session : booked) {
            if (session.isMoved()) {
                moved.merge(session.getSport(), 1, Integer::sum);
            }
        }
        for (PlannedSessionView session : plan) {
            boolean done = session.isDone()
                    || claim(loose, session, session.plannedOn(), zone) != null;
            int[] tally = counts.computeIfAbsent(session.sport(), sport -> new int[2]);
            tally[0]++;
            if (!done) {
                // Every day in the window is in the past, so anything not done is a session that did
                // not happen - deliberately skipped or quietly let go, which as a habit is the same.
                tally[1]++;
            }
        }

        Map<SportType, Adherence> adherence = new java.util.EnumMap<>(SportType.class);
        counts.forEach((sport, tally) -> adherence.put(sport,
                new Adherence(tally[0], tally[1], moved.getOrDefault(sport, 0))));
        return Map.copyOf(adherence);
    }

    /**
     * One discipline's record against its own plan.
     *
     * @param planned sessions booked in the window
     * @param missed  how many of them did not happen
     * @param moved   how many of them the athlete moved to another day (V171), done or not
     */
    public record Adherence(int planned, int missed, int moved) {

        /** Lo stesso, senza sedute spostate. */
        public Adherence(int planned, int missed) {
            this(planned, missed, 0);
        }
    }

    /**
     * The sessions the week grid does not draw.
     *
     * <p>Reported by Davide about the agenda page: <i>"ripete le stesse cose e non si capisce a cosa
     * dovrebbe servire"</i>. The grid and the list below it were the same sessions rendered twice,
     * because the list was the original view and the grid was added beside it without anybody
     * deciding which of the two owned a session.
     *
     * <p>The grid owns the week — that is the question the page is opened with. This is the
     * remainder, and both halves of it are real: something planned further ahead than the grid
     * reaches, and something left before this Monday that was neither done nor deliberately skipped.
     * A session in the second group is the most useful line on the page and the one a grid of the
     * current week cannot show.
     *
     * <p>Sessions before this Monday that <em>were</em> resolved are left out. They are history, the
     * grid has moved past them, and a list of finished work is not a thing to act on.
     *
     * <p><b>La settimana in pagina, non quella di oggi.</b> La griglia si sfoglia, e il confine era
     * scritto sulla settimana di oggi: sfogliando alla settimana prossima le sue sedute stavano nella
     * griglia, con il loro cerchio, e anche qui sotto, con una seconda serie di comandi — il difetto
     * di Davide, a una freccia di distanza. Una settimana avanti è tutta da venire, quindi ogni sua
     * seduta ha il cerchio: esce dall'elenco. Una settimana indietro no: lì la griglia disegna il
     * consuntivo, senza cerchi, e una seduta rimasta indietro ha solo questo elenco per essere
     * chiusa. Deciso qui e non nel template, che avrebbe letto un secondo «oggi» (taglio 3, 26/09).
     *
     * <p><b>Il lunedì che la griglia ha disegnato, non un numero di settimane</b> (verifica del
     * server, 26/09): con l'offset, questo metodo e {@link #week} leggevano ognuno il proprio «oggi»,
     * e se la mezzanotte fra domenica e lunedì cadeva fra le due letture, sulla settimana prossima le
     * sedute di quella dopo non stavano né nella griglia né qui. Il confine lo decide la griglia.
     *
     * @param shownMonday il lunedì della settimana che la griglia mostra
     */
    @Transactional(readOnly = true)
    public List<PlannedSessionView> outsideTheWeek(UUID userId, LocalDate shownMonday) {
        LocalDate today = clock.today(userId);
        TrainingWeek week = TrainingWeek.containing(today);
        // Il confine di partenza e' la domenica di questa settimana: cio' che cade dopo lo si vede
        // segnato nel calendario del mese e lo si legge per esteso qui - il calendario dice quando,
        // questa lista dice cosa.
        LocalDate lastOnGrid = week.sunday();
        TrainingWeek shown = TrainingWeek.containing(shownMonday);

        // Its own read rather than a filter over agenda(). That window runs back seven days from
        // TODAY, which on a Sunday reaches only as far as this Monday - so the unresolved sessions
        // this list exists to surface could never appear in it. The window here is measured from the
        // week's own Monday, which is the boundary the grid uses.
        return view(userId, sessions.between(userId,
                        week.monday().minusDays(AGENDA_DAYS_BEHIND),
                        today.plusDays(AGENDA_DAYS_AHEAD)))
                .stream()
                .filter(session -> session.plannedOn().isAfter(lastOnGrid)
                        || (session.plannedOn().isBefore(week.monday())
                                && session.isOverdue(today)))
                .filter(session -> !shown.monday().isAfter(week.monday())
                        || session.plannedOn().isBefore(shown.monday())
                        || session.plannedOn().isAfter(shown.sunday()))
                .toList();
    }

    /** The last day {@link #outsideTheWeek} reaches, from the athlete's today: a rest day after it is not known to be one. */
    public static LocalDate outsideReachesTo(LocalDate today) {
        return today.plusDays(AGENDA_DAYS_AHEAD);
    }

    // ---------- il mese, come calendario ----------

    /**
     * Il mese a {@code offset} mesi da quello di oggi.
     *
     * @param offset 0 è il mese che si sta vivendo, -1 quello prima, +1 quello dopo
     */
    @Transactional(readOnly = true)
    public MonthGrid month(UUID userId, int offset) {
        return month(userId, java.time.YearMonth.from(clock.today(userId)).plusMonths(offset));
    }

    /**
     * Un mese preciso come calendario (07/11): la proposta di un piano mostra i suoi mesi, che non si contano da oggi. Senza
     * {@code readOnly}: la proposta lo chiama dentro alla sua transazione, che scrive il piano e poi si annulla, e le sedute
     * appena scritte si leggono da lì.
     */
    @Transactional
    public MonthGrid month(UUID userId, java.time.YearMonth month) {
        LocalDate today = clock.today(userId);
        LocalDate first = month.atDay(1).with(java.time.temporal.TemporalAdjusters
                .previousOrSame(java.time.DayOfWeek.MONDAY));
        LocalDate last = month.atEndOfMonth()
                .with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY));
        return new MonthGrid(month, cells(userId, first, last, month, today));
    }

    /**
     * La settimana che «Riorganizza la settimana» sta cambiando, con le sagome delle sedute di ogni giorno (07/11, Luca:
     * <i>«sopra ai giorni che posso selezionare [...] deve farmi vedere la settimana [...] dove ho gli allenamenti programmati e
     * quali [...] I giorni in cui non ci sono icone, ci metti l'iniziale del giorno»</i>). Le caselle del mese, sette: la
     * stessa lettura e lo stesso disegno.
     */
    @Transactional(readOnly = true)
    public List<MonthCell> week(UUID userId, LocalDate monday) {
        LocalDate today = clock.today(userId);
        return cells(userId, monday, monday.plusDays(6), null, today);
    }

    /** Le caselle da {@code first} a {@code last}; {@code month} null le vuole tutte «del mese». */
    private List<MonthCell> cells(UUID userId, LocalDate first, LocalDate last, java.time.YearMonth month, LocalDate today) {

        // One read for the whole grid, counted by day. The cells only ever show a count, so the
        // views are never built: this is the one place on the page that touches six weeks of rows,
        // and turning each of them into a view to then discard it would be work nobody sees.
        /*
          ---------- non un conto, ma QUALI discipline ----------

          "Nel calendario mensile non devono essere mostrati anonimi pallini con numeri dei quali,
          tra l'altro, non conosco nemmeno io il significato, bensi' l'icona dell'allenamento
          previsto, coi loro rispettivi colori."

          Aveva ragione due volte. La casella portava un "2" in un pallino, e un numero da solo non
          dice se quel giorno sono due corse o una corsa e la palestra - che e' l'unica cosa per cui
          si apre un calendario del mese. E lo diceva in un linguaggio che questa applicazione non
          usa da nessun'altra parte: ovunque una disciplina si riconosce dalla sua sagoma.

          Una per disciplina e non una per seduta: due corse lo stesso giorno restano una scarpa, e
          quante siano lo dice l'etichetta letta ad alta voce. In sette colonne su un telefono una
          casella e' larga trentacinque pixel, e tre sagome ci stanno solo perche' sono piccole.

          LinkedHashMap e LinkedHashSet: l'ordine e' quello in cui la giornata e' scritta, e due
          caselle con le stesse due discipline devono disegnarle nello stesso ordine.
        */
        List<PlannedSession> booked = sessions.between(userId, first, last);
        java.util.Map<LocalDate, java.util.Set<String>> byDay = new java.util.LinkedHashMap<>();
        // The colour of each discipline on a day, by the kind of its first session (SessionTint, 19/12).
        java.util.Map<LocalDate, java.util.Map<String, String>> tintsByDay = new java.util.HashMap<>();
        /*
          E QUALE APRIRE toccando la casella (08/12): una seduta gia' fatta apre l'allenamento che l'ha chiusa, dove ci sono i
          dati; una ancora da fare apre il suo pannello, ma solo dalla settimana scorsa in avanti, perche' l'agenda non si
          sfoglia piu' indietro (PlannedSessionController, «indietro si arriva a una sola») e il pannello di una seduta di un
          mese fa non sarebbe in pagina. Poi il primo allenamento fatto senza una seduta, qui sotto.
        */
        LocalDate lastWeek = TrainingWeek.containing(today).monday().minusWeeks(1);
        java.util.Map<LocalDate, UUID> firstSession = new java.util.HashMap<>();
        java.util.Map<LocalDate, UUID> firstActivity = new java.util.HashMap<>();
        for (PlannedSession session : booked) {
            if (session.getStatus() != PlannedStatus.SKIPPED) {
                byDay.computeIfAbsent(session.getPlannedOn(),
                                day -> new java.util.LinkedHashSet<>())
                        .add(MonthCell.glyphOf(session.getSport(), session.getSportName()));
                tintsByDay.computeIfAbsent(session.getPlannedOn(), day -> new java.util.HashMap<>())
                        .putIfAbsent(MonthCell.glyphOf(session.getSport(), session.getSportName()),
                                SessionTint.of(session.getSport().name().toLowerCase(java.util.Locale.ROOT),
                                        session.getSessionKind()));
                if (session.getDoneActivityId() != null) {
                    firstActivity.putIfAbsent(session.getPlannedOn(), session.getDoneActivityId());
                } else if (!session.getPlannedOn().isBefore(lastWeek)) {
                    firstSession.putIfAbsent(session.getPlannedOn(), session.getId());
                }
            }
        }

        /*
          E gli allenamenti che nessuna seduta ha chiuso: quelli fatti senza averli programmati.

          "Perche' a calendario non risulta memorizzato l'allenamento non programmato che ho fatto
          ieri e risulta dalle altre parti." Perche' questa mappa leggeva una tabella sola.

          LA SOTTRAZIONE E' QUELLA DELLA STRISCIA, e non e' una comodita': una seduta programmata che
          un allenamento ha chiuso e' UNA cosa sola, e sommare le due tabelle senza toglierla
          farebbe contare due il martedi' andato come doveva - cioe' il giorno piu' comune di tutti.
        */
        ZoneId zone = clock.zoneOf(userId);
        for (Activity activity : looseWorkouts(userId, booked, first, last, zone)) {
            LocalDate day = activity.getStartTime().atZone(zone).toLocalDate();
            byDay.computeIfAbsent(day, d -> new java.util.LinkedHashSet<>())
                    .add(SportType.normalize(activity.getSportType()).name()
                            .toLowerCase(java.util.Locale.ROOT));
            firstActivity.putIfAbsent(day, activity.getId());
        }

        List<MonthCell> cells = new ArrayList<>();
        for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            cells.add(new MonthCell(day,
                    month == null || java.time.YearMonth.from(day).equals(month),
                    day.equals(today),
                    day.isBefore(today),
                    List.copyOf(byDay.getOrDefault(day, java.util.Set.of())),
                    List.of(), firstSession.get(day), firstActivity.get(day),
                    tintsByDay.getOrDefault(day, java.util.Map.of())));
        }
        return cells;
    }

    /**
     * L'ultimo giorno su cui si può spostare una seduta: la domenica dell'ultima settimana che
     * l'agenda può far sfogliare ({@link #FURTHEST_WEEK}).
     *
     * <p><b>S-062.</b> Era la domenica dopo la fine del mese corrente, rimasta da quando l'agenda non
     * si sfogliava. Da quando si sfoglia fino a un anno avanti, trascinare una seduta nella terza
     * settimana e salvare rispondeva «solo nei sette giorni mostrati» su un giorno mostrato. Lo stesso
     * numero dell'agenda, così le due risposte non possono separarsi di nuovo. E lo stesso del campo
     * «l'ho fatta un altro giorno» della home, che lo usa come {@code max} (giro 6).
     */
    public static LocalDate lastMovableDay(LocalDate today) {
        return TrainingWeek.containing(today).sunday().plusWeeks(FURTHEST_WEEK);
    }

    /** The month as a calendar: the month it is, and its cells in whole weeks of seven. */
    public record MonthGrid(java.time.YearMonth month, List<MonthCell> cells) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public MonthGrid {
            cells = cells == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(cells));
        }

        /** The month's name, for the heading over the grid. */
        public String label(java.util.Locale locale) {
            return month.getMonth().getDisplayName(java.time.format.TextStyle.FULL, locale)
                    + " " + month.getYear();
        }

        /**
         * Lo stesso mese, con le date segnate appoggiate sulle caselle che le portano.
         *
         * <p><b>Chiesto cosi':</b> <i>"anche li' evidenzia dove ho fissato un evento"</i>. Un
         * calendario del mese che non mostra la gara e' un calendario a cui manca proprio la casella
         * per cui lo si apre: <i>"quali weekend sono liberi, dove sta la gara, fin dove arriva il
         * blocco"</i> e' scritto sopra, in cima a {@code month(...)}, da prima che le gare
         * esistessero come dato.
         *
         * <p>Composto qui e non dentro {@code month(...)} per la stessa ragione della striscia della
         * home: quel metodo legge le sedute, le date segnate sono un'altra tabella, e chi possiede
         * tutte e due e' il controller.
         *
         * @param marked le date dell'atleta: quelle fuori dalla griglia non trovano una casella e
         *     semplicemente non compaiono
         */
        public MonthGrid withEvents(List<app.myono.dto.AthleteEventView> marked) {
            if (marked == null || marked.isEmpty()) {
                return this;
            }
            return new MonthGrid(month, cells.stream().map(cell -> cell.withEvents(marked)).toList());
        }

        /**
         * The seven weekday initials over the columns, starting on Monday.
         *
         * <p>Built from the locale rather than written into the template, so the Italian reads
         * L M M G V S D and the English M T W T F S S without a second list to keep in step.
         */
        public List<String> weekdays(java.util.Locale locale) {
            List<String> names = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                names.add(java.time.DayOfWeek.MONDAY.plus(i)
                        .getDisplayName(java.time.format.TextStyle.NARROW, locale));
            }
            return names;
        }
    }

    /**
     * Una casella del mese.
     *
     * @param sports le discipline di quel giorno, una per disciplina e non una per seduta: due
     *     corse lo stesso giorno restano una scarpa. Portava un numero, e un numero da solo non
     *     dice se quel giorno sono due corse o una corsa e la palestra — che è l'unica cosa per cui
     *     si apre un calendario del mese.
     * @param sessionId la prima seduta del giorno ancora da fare, dalla settimana scorsa in avanti, che la casella apre
     *     toccandola, o {@code null}
     * @param activityId l'allenamento fatto quel giorno - quello che ha chiuso una seduta, o uno fatto senza - che la
     *     casella apre quando una seduta da aprire non c'e', o {@code null}
     */
    public record MonthCell(LocalDate day, boolean inMonth, boolean isToday, boolean isPast,
            List<String> sports, List<app.myono.dto.AthleteEventView> events, UUID sessionId, UUID activityId,
            java.util.Map<String, String> tints) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public MonthCell {
            tints = tints == null ? null : java.util.Collections.unmodifiableMap(new java.util.HashMap<>(tints));
            events = events == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(events));
            sports = sports == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sports));
        }

        /**
         * Una casella senza date segnate, che e' il caso normale.
         *
         * <p>Le attacca {@link MonthGrid#withEvents(List)} dopo: vedi la' perche' non le legge
         * {@code month(...)}.
         */
        public MonthCell(LocalDate day, boolean inMonth, boolean isToday, boolean isPast,
                List<String> sports) {
            this(day, inMonth, isToday, isPast, sports, List.of(), null, null);
        }

        /** Without the colours of its sessions: every cell drawn before 19/12, and the tests that draw one by hand. */
        public MonthCell(LocalDate day, boolean inMonth, boolean isToday, boolean isPast, List<String> sports,
                List<app.myono.dto.AthleteEventView> events, UUID sessionId, UUID activityId) {
            this(day, inMonth, isToday, isPast, sports, events, sessionId, activityId, java.util.Map.of());
        }

        /**
         * The colour a discipline is drawn in: the kind of its first session that day, a race's red or a test's yellow for a
         * marked date, else the discipline's own ({@link app.myono.dto.SessionTint}).
         */
        public String tintOf(Glyph glyph) {
            if ("race".equals(glyph.sign())) {
                return "race";
            }
            if ("test".equals(glyph.sign())) {
                return "test";
            }
            String tint = tints == null ? null : tints.get(glyph.sport());
            return tint != null ? tint : app.myono.dto.SessionTint.of(glyph.sport(), null);
        }

        /** Con le date segnate e senza un allenamento da aprire: le prove che disegnano una casella a mano. */
        public MonthCell(LocalDate day, boolean inMonth, boolean isToday, boolean isPast,
                List<String> sports, List<app.myono.dto.AthleteEventView> events) {
            this(day, inMonth, isToday, isPast, sports, events, null, null);
        }

        /** The same cell with the marked dates of its day among {@code marked}: the month and, since 11/12, «Riorganizza». */
        public MonthCell withEvents(List<app.myono.dto.AthleteEventView> marked) {
            return new MonthCell(day, inMonth, isToday, isPast, sports,
                    marked == null ? List.of() : marked.stream().filter(event -> event.eventOn().equals(day)).toList(),
                    sessionId, activityId, tints);
        }

        /**
         * Se toccare la casella apre un allenamento che c'e' gia' (08/12, Luca: «Se clicco un allenamento presente in
         * calendario deve aprirmi i dettagli di quell'allenamento non la proposta per inserirne uno nuovo, se tocco
         * spazio vuoto allora va bene proposta per inserirne uno nuovo»).
         */
        public boolean opensWorkout() {
            return sessionId != null || activityId != null;
        }

        /**
         * Quante sedute ci sono, per l'etichetta letta ad alta voce e per il grigio della casella
         * piena.
         *
         * <p>Resta un conto perché è quello che serve a chi la casella non la vede: le sagome sono
         * per l'occhio, e <i>"22 - 2"</i> è quello che un lettore di schermo può dire di un
         * quadratino largo trentacinque pixel.
         */
        public int sessions() {
            return sports.size();
        }


        /**
         * The marked dates drawn as a date (the star, the ring, the link to the date): races and events. Not a test with its
         * session that day, which is drawn as that session, in yellow (11/12, Luca: «Il test VALE come una seduta!»).
         */
        public List<app.myono.dto.AthleteEventView> marks() {
            return events.stream().filter(event -> !(event.kind() == app.myono.model.EventKind.TEST
                    && event.sportSuffix() != null && sports.contains(event.sportSuffix()))).toList();
        }

        /**
         * What the cell draws, three at most: the discipline of every session and of every marked date, one per discipline, each
         * with its sign - «test» (a T), «race» (a flag), «event» (a star), or none (11/12, Luca: «non va bene mai che sia solo la
         * stellina in un angolino della casella [...] l'icona della disciplina prende in più la T, la stellina o la bandiera»).
         * A date without a discipline takes the generic shape. A race wins over a test, a test over another event. Three
         * because a month cell is about thirty-five pixels wide on a phone; the full count stays in the label.
         */
        public List<Glyph> glyphs() {
            java.util.LinkedHashMap<String, String> signs = new java.util.LinkedHashMap<>();
            sports.forEach(sport -> signs.putIfAbsent(sport, null));
            for (app.myono.dto.AthleteEventView event : events) {
                String sport = event.sportSuffix() == null ? "other" : event.sportSuffix();
                String sign = event.kind() == app.myono.model.EventKind.TEST ? "test"
                        : event.kind() == app.myono.model.EventKind.RACE ? "race" : "event";
                String had = signs.get(sport);
                if (!signs.containsKey(sport) || rank(sign) > rank(had)) {
                    signs.put(sport, sign);
                }
            }
            return signs.entrySet().stream().limit(3).map(entry -> new Glyph(entry.getKey(), entry.getValue())).toList();
        }

        /** A discipline drawn in a cell, and its sign: «test», «race», «event», or null for a session. */
        public record Glyph(String sport, String sign) {
            /** The initial of a sport the athlete wrote, drawn in place of the generic shape: «letter-C». */
            public boolean isLetter() {
                return sport != null && sport.startsWith("letter-");
            }
        }

        /**
         * What a session puts in a cell: its discipline, or the initial of a sport the athlete wrote (12/12, Luca: «icona della
         * disciplina nel piano prende l'iniziale della disciplina»), «letter-C» for «Calcio», one per sport in a day.
         */
        public static String glyphOf(SportType sport, String writtenName) {
            String suffix = sport.name().toLowerCase(java.util.Locale.ROOT);
            String icon = SportType.iconFor(suffix, writtenName);
            return icon.startsWith("letter-") ? icon : suffix;
        }

        /** The one sign of the cell, in its top right corner: the strongest of its dates' (a race, a test, an event), or null. */
        public String sign() {
            return glyphs().stream().map(Glyph::sign).filter(java.util.Objects::nonNull).max(java.util.Comparator.comparingInt(MonthCell::rank))
                    .orElse(null);
        }

        /** How many disciplines the cell does not draw, past the three of {@link #glyphs}. */
        public int glyphsMore() {
            java.util.Set<String> all = new java.util.HashSet<>(sports);
            events.forEach(event -> all.add(event.sportSuffix() == null ? "other" : event.sportSuffix()));
            return Math.max(0, all.size() - 3);
        }

        private static int rank(String sign) {
            return sign == null ? 0 : switch (sign) {
                case "race" -> 3;
                case "test" -> 2;
                default -> 1;
            };
        }

        /** Se su questa casella c'e' una data segnata da disegnare come data ({@link #marks}). */
        public boolean hasEvent() {
            return !marks().isEmpty();
        }

        /**
         * L'id della data da aprire toccando la casella, o {@code null} se non ce n'e' nessuna.
         *
         * <p>La prima, quando ce ne fossero due lo stesso giorno. Una casella e' un collegamento
         * solo e deve portare da qualche parte; la seconda si raggiunge dall'elenco sulla home, che
         * le mostra tutte. Sceglierne una e' meglio che non essere cliccabili affatto.
         */
        public java.util.UUID eventId() {
            List<app.myono.dto.AthleteEventView> marks = marks();
            return marks.isEmpty() ? null : marks.get(0).id();
        }

        /**
         * I titoli delle date di questa casella, uniti, per l'etichetta letta ad alta voce.
         *
         * <p>La casella mostra un puntino: da solo non direbbe niente a chi non vede il colore, e
         * "17" letto senza "Mezza di Verona" e' il numero di un giorno qualunque.
         */
        public String eventTitles() {
            return marks().stream().map(app.myono.dto.AthleteEventView::title)
                    .collect(java.util.stream.Collectors.joining(", "));
        }

        /** The number in the cell. */
        public int number() {
            return day.getDayOfMonth();
        }

        /** Whether the day can be planned into: today or later, and nothing else. */
        public boolean isPlannable() {
            return !isPast;
        }

        /** The value the day link puts in the form's date field. */
        public String isoDay() {
            return day.toString();
        }
    }

    /**
     * Moves one session to another day, changing nothing else about it.
     *
     * <p>A separate operation from {@link #update}, which takes the whole form. Moving a session is
     * the one edit that happens by dragging, and dragging cannot supply a distance, a note and a
     * routine — it supplies a day. Going through the full update would mean the drag script
     * reconstructing every other field to send it back unchanged, and a field it got wrong would be
     * silently lost.
     *
     * <p>Bounded to the same window the agenda draws. A day outside it is not something the interface
     * can produce, so it is a request that did not come from the interface.
     *
     * <p>Questa è la strada del coach, che sposta per conto dell'atleta: il giorno nuovo non è delle sue mani. L'agenda
     * passa da {@link #moveAll} e «l'ho spostata» da {@link #explainSkip}, che segnano la seduta spostata a mano (V185).
     *
     * @return null when it moved, or a message key explaining why it did not
     */
    @Transactional
    public String moveTo(UUID userId, UUID sessionId, LocalDate day) {
        return move(userId, sessionId, day, false, false);
    }

    /**
     * @param fromTheWhyBox «l'ho spostata» dal riquadro «perché l'hai saltata?», che risponde anche su una seduta
     *     definitiva ({@link #explainSkip}); ogni altra strada rifiuta una seduta di più di tre giorni fa
     */
    private String move(UUID userId, UUID sessionId, LocalDate day, boolean byHand, boolean fromTheWhyBox) {
        if (day == null) {
            return "planned.error.noDay";
        }
        LocalDate today = clock.today(userId);
        LocalDate last = lastMovableDay(today);
        // Never backwards: the rows behind today are there to be read, not to be planned into.
        if (day.isBefore(today) || day.isAfter(last)) {
            return "planned.error.dayOutOfRange";
        }
        PlannedSession session = sessions.findByIdAndUserId(sessionId, userId).orElse(null);
        if (session == null) {
            return "planned.error.notFound";
        }
        // Gia' li'. Non e' un errore e non e' un movimento: succede a ogni salvataggio della settimana,
        // dove arrivano tutte le sedute e ne sono state spostate una o due. Uscire qui e' quello che
        // tiene il resto della settimana fuori dal log e fuori dall'invalidazione della cache.
        if (day.equals(session.getPlannedOn())) {
            return null;
        }
        // Una seduta fatta resta sul giorno in cui e' stata fatta: spostata, la carta del prossimo
        // allenamento contava il suo giorno nuovo come fatto, accanto a quello della corsa che
        // l'aveva chiusa (scan, giro 3, S-168). La pagina non la offre; qui la regola.
        if (session.getStatus() == app.myono.model.PlannedStatus.DONE) {
            return "planned.error.done";
        }
        if (!fromTheWhyBox && PlannedSession.isFinal(session.getPlannedOn(), today)) {
            return FINAL;
        }
        if (byHand) {
            session.moveByHand(day);
        } else {
            session.moveTo(day);
        }
        closeIfAlreadyDone(userId, day);
        // Il "prossimo allenamento" e la striscia dei sette giorni escono da una lettura in cache:
        // una seduta spostata cambia entrambi, quindi la cache va buttata come fanno skip e remove.
        // Mancava, e la mossa dal coach in chat non si vedeva sulla dashboard finche' non scadeva
        // da sola - la pagina agenda si ridisegna perche' ricarica il proprio frammento, la
        // dashboard no.
        trainingChanged(userId);
        log.info("Planned session moved for user {}", userId);
        return null;
    }

    /**
     * A whole rearrangement of the week, applied in one go.
     *
     * <p>Reported from production: <i>"ora spostando una sessione automaticamente ricarica la pagina,
     * non va bene"</i>. Every drag was its own post and its own page load, so rearranging four
     * sessions meant four round trips and four scroll positions lost. The agenda now holds the moves
     * on the page and sends them together when the athlete presses save — the same shape the proposed
     * week has always had.
     *
     * <p>Every session of the week arrives, not only the moved ones: the page cannot know which the
     * athlete touched and has no business tracking it. {@link #moveTo} leaves a session already on
     * its day alone, so the ones that did not move cost a read and nothing else.
     *
     * <p>One refusal does not stop the rest. A day out of range is one session's problem, and
     * abandoning the other three because of it would lose work the athlete watched happen.
     *
     * <p><b>At most {@link #MOST_MOVES_AT_ONCE} in one save</b>, and past that nothing moves. A week
     * holds a few sessions a day at most; the map comes from the request, and every entry costs two
     * queries inside one transaction, so without a ceiling the only bound was Tomcat's parameter
     * count (scan S-047). Refused whole rather than cut: saving the first fifty of what somebody sent
     * would be a week half rearranged, in an order nobody chose.
     *
     * <p>È l'agenda: le sedute spostate qui sono spostate a mano ({@code moved_by_hand}, V185).
     *
     * @param days the day each session should end on, keyed by session
     * @return how many actually moved, and the first refusal if there was one
     */
    @Transactional
    public Rearranged moveAll(UUID userId, Map<UUID, LocalDate> days) {
        if (days.size() > MOST_MOVES_AT_ONCE) {
            return new Rearranged(0, "planned.move.tooMany");
        }
        int moved = 0;
        String firstProblem = null;
        List<UUID> movedIds = new java.util.ArrayList<>();
        List<Moved> moves = new java.util.ArrayList<>();
        for (Map.Entry<UUID, LocalDate> wanted : days.entrySet()) {
            Optional<PlannedSession> found = sessions.findByIdAndUserId(wanted.getKey(), userId);
            LocalDate was = found.map(PlannedSession::getPlannedOn).orElse(null);
            SportType sport = found.map(PlannedSession::getSport).orElse(null);
            String errorKey = move(userId, wanted.getKey(), wanted.getValue(), true, false);
            if (errorKey != null) {
                firstProblem = firstProblem == null ? errorKey : firstProblem;
            } else if (!wanted.getValue().equals(was)) {
                moved++;
                movedIds.add(wanted.getKey());
                moves.add(new Moved(wanted.getKey(), sport, was, wanted.getValue()));
            }
        }
        // Il test segue la sua seduta solo se nel giorno di partenza non resta un'altra seduta della sua disciplina (06/11):
        // quella resta il test.
        List<Moved> carrying = moves.stream().filter(one -> one.sport() != null && one.from() != null
                && sessions.findByUserIdAndPlannedOnAndSportAndStatus(userId, one.from(), one.sport(), PlannedStatus.PLANNED)
                        .isEmpty()
                && sessions.findByUserIdAndPlannedOnAndSportAndStatus(userId, one.from(), one.sport(), PlannedStatus.DONE)
                        .isEmpty()).toList();
        return new Rearranged(moved, firstProblem, List.copyOf(movedIds), carrying);
    }

    /**
     * What a rearrangement came to.
     *
     * @param moved   how many sessions changed day
     * @param errorKey the first refusal, or null when everything asked for was allowed
     */
    public record Rearranged(int moved, String errorKey, List<UUID> movedIds, List<Moved> moves) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Rearranged {
            movedIds = movedIds == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(movedIds));
            moves = moves == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(moves));
        }

        /** Senza le sedute spostate: un rifiuto, o una prova scritta prima del 01/11. */
        public Rearranged(int moved, String errorKey) {
            this(moved, errorKey, List.of());
        }

        /** Senza da dove a dove: una prova scritta prima del 06/11. */
        public Rearranged(int moved, String errorKey, List<UUID> movedIds) {
            this(moved, errorKey, movedIds, List.of());
        }

        public boolean movedNothing() {
            return moved == 0;
        }
    }

    /**
     * Una seduta spostata dall'agenda, da dove a dove, che lascia il suo giorno senza altre sedute della sua disciplina: il test
     * della sua disciplina su quel giorno la segue (06/11, {@link AthleteEventService#testsFollow}).
     */
    public record Moved(UUID id, SportType sport, LocalDate from, LocalDate to) {
    }

    /**
     * La seduta che «Inizia» apre (06/11, Davide: «Le attività programmate devono avere bottone per avviare direttamente la
     * scheda relativa»), portata a oggi se era di un altro giorno: anticipata o recuperata, si fa oggi, e l'allenamento di
     * oggi la chiude. Lo spostamento è quello del calendario ({@link #moveAll}), con le sue regole, e dice da dove a dove,
     * perché il test segua la sua seduta. Vuoto se non è dell'atleta, non è da fare, è una gara o è passata da più di tre
     * giorni.
     */
    @Transactional
    public Optional<ToStart> bringToToday(UUID userId, UUID sessionId, LocalDate today) {
        Optional<PlannedSession> found = sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> session.getStatus() == PlannedStatus.PLANNED
                        && session.getSessionKind() != app.myono.model.SessionKind.RACE
                        && !PlannedSession.isFinal(session.getPlannedOn(), today));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        PlannedSession session = found.get();
        Rearranged moved = today.equals(session.getPlannedOn()) ? new Rearranged(0, null)
                : moveAll(userId, Map.of(sessionId, today));
        return Optional.of(new ToStart(sessionId, session.getPlanId(), session.getSport(), moved));
    }

    /** La seduta da iniziare: la sua scheda, se ne ha una, lo sport, e lo spostamento a oggi (niente, se era già oggi). */
    public record ToStart(UUID id, UUID planId, SportType sport, Rearranged moved) {
    }

    /** How many sessions one save of the week may move; far more than a week holds. S-047. */
    static final int MOST_MOVES_AT_ONCE = 50;

    /**
     * Un allenamento che c'è stato e che nessuna seduta programmata rivendica.
     *
     * <p><b>Il difetto che l'ha prodotta:</b> <i>«se in homepage inserisco un'attività manualmente,
     * nella schermata del calendario non risulta e non posso eliminarla»</i>. Era vero e la ragione
     * era che questa pagina conosceva solo le sedute <i>programmate</i>: un allenamento scritto a
     * mano è una riga di {@code activities}, quindi la colonna del giorno ne disegnava la sagoma —
     * e solo sui giorni passati — senza nome, senza identità e senza un comando. L'unico modo di
     * cancellarlo era lo storico.
     *
     * <p>Porta l'id perché è quello che la rende eliminabile: il resto è quanto basta a
     * riconoscerla fra due dello stesso giorno.
     */
    public record RecordedActivity(java.util.UUID id, String sport, Integer distanceM,
            Integer durationMin, boolean manual) {

        static RecordedActivity of(Activity activity) {
            Integer metres = activity.getDistanceMeters() == null ? null
                    : activity.getDistanceMeters().intValue();
            Integer minutes = activity.getWorkSeconds() == null ? null
                    : Math.round(activity.getWorkSeconds() / 60f);
            return new RecordedActivity(activity.getId(),
                    SportType.normalize(activity.getSportType()).name()
                            .toLowerCase(java.util.Locale.ROOT),
                    metres, minutes,
                    "manual".equalsIgnoreCase(activity.getSource()));
        }

        public boolean hasDistance() {
            return distanceM != null && distanceM > 0;
        }

        /** I chilometri con un decimale, nella virgola o nel punto della lingua che si sta leggendo. */
        public String distanceLabel(java.util.Locale locale) {
            return String.format(locale, "%.1f", distanceM / 1000.0);
        }

        public boolean hasDuration() {
            return durationMin != null && durationMin > 0;
        }
    }

    /**
     * One day of the agenda.
     *
     * @param sessions what is planned on it, which is empty for most days of most weeks and that is
     *                 the point of drawing them
     */
    public record AgendaDay(LocalDate day, List<PlannedSessionView> sessions,
            List<app.myono.dto.AthleteEventView> events,
            List<WeekAtAGlance.Sport> recorded,
            List<RecordedActivity> activities) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public AgendaDay {
            activities = activities == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(activities));
            events = events == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(events));
            recorded = recorded == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(recorded));
            sessions = sessions == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sessions));
        }

        /** Una colonna senza date segnate, che e' il caso normale. Le attacca {@link #withEvents}. */
        public AgendaDay(LocalDate day, List<PlannedSessionView> sessions) {
            this(day, sessions, List.of(), List.of(), List.of());
        }

        /** Se su questo giorno c'è un allenamento registrato da poter aprire o cancellare. */
        public boolean hasActivities() {
            return !activities.isEmpty();
        }

        /**
         * Le date segnate che cadono su questa colonna.
         *
         * <p><b>Segnalato cosi':</b> <i>"su home risulta la gara fissata, in attivita' programmate
         * no."</i> La striscia della home le aveva da sempre - <i>"rendi evidente dove ho fissato un
         * evento"</i> - e il calendario del mese anche; questa griglia, che e' la stessa settimana
         * disegnata allo stesso modo, no. La domenica della gara diceva <b>RIPOSO</b>.
         *
         * <p>Attaccate dopo e non lette qui, come per il calendario del mese: le date segnate si
         * leggono una volta sola per pagina e si distribuiscono. Tre letture della stessa tabella
         * nella stessa pagina sono tre risposte che un giorno non coincidono.
         */
        public AgendaDay withEvents(List<app.myono.dto.AthleteEventView> marked) {
            if (marked == null || marked.isEmpty()) {
                return this;
            }
            return new AgendaDay(day, sessions, marked.stream()
                    .filter(event -> event.eventOn().equals(day))
                    .toList(), recorded, activities);
        }

        /**
         * Se questa seduta è il test del giorno: un test della sua disciplina segnato lo stesso giorno (06/11, Davide: «nei giorni
         * di test deve vedersi solo icona del test che sostituisce quella allenamento»). Il cerchio la disegna come test, e
         * trascinandola il test la segue.
         */
        public boolean isTheTest(PlannedSessionView session) {
            if (session == null || session.sportSuffix() == null || events.stream()
                    .noneMatch(event -> event.kind() == app.myono.model.EventKind.TEST
                            && session.sportSuffix().equals(event.sportSuffix()))) {
                return false;
            }
            // Una sola: la prima della sua disciplina. Due corse in un giorno di test non sono due test.
            return sessions.stream().filter(one -> session.sportSuffix().equals(one.sportSuffix())).findFirst()
                    .map(first -> first == session).orElse(false);
        }

        /** Se questo test è la seduta di una sua disciplina del giorno: la sua sagoma non si ripete accanto (06/11). */
        public boolean coveredByTest(app.myono.dto.AthleteEventView event) {
            return event.kind() == app.myono.model.EventKind.TEST && event.sportSuffix() != null
                    && sessions.stream().anyMatch(session -> event.sportSuffix().equals(session.sportSuffix()));
        }

        /** Se su questa colonna c'e' una data segnata. */
        public boolean hasEvent() {
            return !events.isEmpty();
        }

        /**
         * Niente in programma, niente segnato <b>e</b> niente fatto.
         *
         * <p>La gara conta: una domenica con una gara sopra non e' riposo, ed e' esattamente quello
         * che la colonna diceva. Che poi non ci sia una seduta scritta e' vero e non c'entra - non e'
         * la seduta a mancare, e' la giornata a essere gia' occupata dalla cosa piu' importante del
         * mese.
         *
         * <p>E conta anche cio' che e' stato <b>fatto</b>: da quando i giorni passati mostrano il
         * consuntivo, un lunedi' in cui l'atleta e' andato in palestra senza averlo programmato ha la
         * sua sagoma nella colonna - e sopra, finche' questa riga guardava solo il programma, la
         * parola RIPOSO. Visto rendendo, ed e' la stessa bugia che la domenica della gara diceva
         * prima che le date segnate entrassero in questo conto.
         */
        public boolean isFree() {
            return sessions.isEmpty() && events.isEmpty() && recorded.isEmpty()
                    && activities.isEmpty();
        }

        public boolean isToday(LocalDate today) {
            return day.equals(today);
        }

        /**
         * Un giorno gia' passato.
         *
         * <p>Ne arrivano di nuovo: la griglia riparte dal lunedi'. E' la riga da cui dipendono tre
         * cose diverse — la colonna mostra il <b>consuntivo</b> invece del programma, non si puo'
         * lasciarci cadere una seduta (lo legge il trascinamento, da {@code data-past}) e non ha il
         * "+", perche' all'indietro non si programma.
         */
        public boolean isPast(LocalDate today) {
            return day.isBefore(today);
        }

        public String dayName(java.util.Locale locale) {
            return day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, locale);
        }

        public String dayLabel() {
            return day.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM", java.util.Locale.ROOT));
        }

        /**
         * Il nome corto del giorno, per la colonna.
         *
         * <p>In una colonna larga un settimo di telefono "mercoledi'" non ci sta, e lasciarlo andare
         * a capo spezza la riga dei sette nomi che si legge di colpo. Tre lettere ci stanno sempre.
         *
         * <p>Calcolato qui e non nel template: e' la stessa regola per cui la striscia della home ha
         * il nome corto nel proprio DTO. Una colonna che deve decidere da se' quante lettere tagliare
         * lo farebbe su una lingua sola.
         */
        public String dayShort(java.util.Locale locale) {
            return day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, locale);
        }

        /** Il numero del giorno nel mese: la cifra sotto il nome, come nella striscia della home. */
        public int dayNumber() {
            return day.getDayOfMonth();
        }
    }

    /**
     * Today's gym session, when there is one.
     *
     * <p>What decides whether the schedules appear on the home page at all. They used to be a card
     * every athlete who had ever ticked "bodybuilding" saw every day, and Davide asked for the
     * opposite: "rimuovi la voce schede palestra dalla home e falla apparire solo il giorno in cui e'
     * prevista una sessione di pesi. Per il resto rimarra' accessibile tramite menu rapido in basso."
     * The bottom bar's fourth icon is that menu, and it is on every screen, so nothing becomes
     * unreachable — it stops being a permanent fixture on the one page that should only carry today.
     *
     * <p>Strength and general training both count: an athlete who plans "allenamento" and turns up at
     * a rack is having a gym day, and a card that appeared for one word and not the other would look
     * broken rather than selective.
     *
     * <p>Every status, like {@link #plannedFor}. A session already done is still what today was, and
     * hiding the schedules the moment the workout is logged would take the card away exactly when the
     * athlete goes back to check what they lifted.
     */
    @Transactional(readOnly = true)
    public Optional<PlannedSessionView> gymToday(UUID userId) {
        return plannedFor(userId, clock.today(userId)).stream()
                .filter(session -> session.sport() == SportType.STRENGTH
                        || session.sport() == SportType.TRAINING)
                .findFirst();
    }

    /**
     * La prossima giornata programmata, <b>intera</b>.
     *
     * <p><b>Segnalato cerchiando il riquadro:</b> <i>"perché oggi ho programmato sia camminata che
     * palestra ma mi mostra solo camminata? Più attività programmate nella stessa giornata vanno
     * condensate in una singola pillola"</i>.
     *
     * <p>Restituiva {@code get(0)} di una lista di tre, quindi la seconda seduta della stessa giornata
     * non esisteva per il riquadro — e non era un dettaglio: <i>"oggi: camminata 2 km"</i> è una
     * frase completa, si legge come la risposta alla domanda, e l'atleta va in palestra un'ora dopo
     * senza che niente glielo abbia ricordato. <b>Una risposta parziale che sembra intera è peggio di
     * nessuna risposta.</b>
     *
     * <p>Una giornata e non le tre righe successive: <i>"condensate in una singola pillola"</i>, e la
     * pillola parla di un giorno — ha una data, un «oggi», un «fra tre giorni». Due giorni dentro
     * un riquadro che ne nomina uno sarebbero due sedute attribuite alla data sbagliata.
     *
     * <p>Contata da oggi e non da questo minuto: una seduta programmata per stamattina e' ancora la
     * prossima alle undici.
     *
     * @return le sedute aperte del primo giorno che ne ha, in ordine di ora, o una lista vuota
     */
    @Transactional(readOnly = true)
    public List<PlannedSessionView> next(UUID userId) {
        List<PlannedSession> open = sessions.nextOpen(userId, clock.today(userId));
        if (open.isEmpty()) {
            return List.of();
        }
        LocalDate first = open.get(0).getPlannedOn();
        return view(userId, open.stream()
                .filter(session -> session.getPlannedOn().equals(first))
                .toList());
    }

    /**
     * The open sessions from today to the end of next week, for the coach's context.
     *
     * <p>Not the whole agenda: advice is about now, and a race in November is something the goals
     * already say. Overdue sessions are deliberately excluded here — they are about the past, and
     * {@link #missed(UUID)} states them as what they are.
     *
     * <p>To the end of <em>next</em> week rather than seven days out, so that a plan accepted for the
     * week ahead is visible to the coach on the day it was accepted. Asked on a Saturday, this
     * application plans next week; a horizon of seven days would have hidden the second half of the
     * plan it had just written, and the coach would have proposed it again.
     *
     * <p><b>Divise, e non piu' da dividere.</b> Questo metodo restituiva una lista sola e il javadoc
     * diceva che a stabilire di quale settimana fosse ogni riga toccava a chi legge - nominando
     * {@code appendPlanCoverage}, che filtrava davvero. I lettori pero' erano quattro, e quello
     * sotto l'anello non filtrava: l'atleta si e' sentito dire che le sedute di lunedi' prossimo
     * erano <i>"da coprire entro oggi per completare la settimana"</i>.
     *
     * <p>Un'ambiguita' dichiarata in un commento resta un'ambiguita'. Adesso la divisione e' nel
     * tipo: vedi {@link OpenSessions}.
     */
    @Transactional(readOnly = true)
    public OpenSessions weekAhead(UUID userId) {
        LocalDate today = clock.today(userId);
        LocalDate sunday = TrainingWeek.containing(today).sunday();
        List<PlannedSessionView> open =
                view(userId, sessions.between(userId, today,
                                TrainingWeek.containing(today).next().sunday())).stream()
                        .filter(PlannedSessionView::isOpen)
                        .toList();
        return new OpenSessions(
                open.stream().filter(session -> !session.plannedOn().isAfter(sunday)).toList(),
                open.stream().filter(session -> session.plannedOn().isAfter(sunday)).toList());
    }

    /**
     * Sessions whose day has passed with nothing recorded and nothing skipped.
     *
     * <p>Its own read because it is its own fact. "Planned three, did none" is a different
     * conversation from "planned nothing", and the coach can only have it if somebody says so.
     */
    @Transactional(readOnly = true)
    public List<PlannedSessionView> missed(UUID userId) {
        LocalDate today = clock.today(userId);
        return view(userId, sessions.between(userId, today.minusDays(AGENDA_DAYS_BEHIND), today))
                .stream()
                .filter(session -> session.isOverdue(today))
                .toList();
    }

    /**
     * What was planned for today, whatever became of it.
     *
     * <p>The other half of the post-workout reading, and the reason it is a separate read from
     * {@link #weekAhead}: that one is about what is still to come, and this is about the day being
     * judged. Every status, deliberately — a session done, one skipped and one still open at eight in
     * the evening are three different things to say about the same day, and a filter here would let
     * the coach describe a day as unplanned when the athlete had planned three sessions and dropped
     * them.
     */
    @Transactional(readOnly = true)
    public List<PlannedSessionView> plannedFor(UUID userId, LocalDate day) {
        return view(userId, sessions.between(userId, day, day));
    }

    /**
     * Every planned session between two days, this athlete's own, as the views the pages use.
     *
     * <p>What the coach in chat reads before it proposes to move or cancel anything: it hands back
     * the rows with their ids so a change lands on a real session and never a guessed one. The same
     * per-athlete {@code between} query the agenda is built from, so a session that is not this
     * athlete's is simply not in the list.
     */
    @Transactional(readOnly = true)
    public List<PlannedSessionView> plannedBetween(UUID userId, LocalDate from, LocalDate to) {
        return view(userId, sessions.between(userId, from, to));
    }

    /**
     * Le sedute fra due giorni come le disegnano le pagine: quelle di {@link #plannedBetween}, con una seduta sola per
     * allenamento ({@link #oneDonePerWorkout}). Per la Home; il coach legge {@link #plannedBetween}, con tutte le righe.
     */
    @Transactional(readOnly = true)
    public List<PlannedSessionView> shownBetween(UUID userId, LocalDate from, LocalDate to) {
        return view(userId, oneDonePerWorkout(sessions.between(userId, from, to)));
    }

    /**
     * Le righe senza i doppioni di un allenamento: una seduta chiusa da un allenamento che ha già chiuso una seduta prima
     * di lei nell'elenco non si mostra.
     *
     * <p>Dal 05/12 una corsa chiude tutte le sedute di corsa del suo giorno ({@link #closeEvery}), e con due in programma -
     * la sua e una spostata lì dopo - l'agenda mostrava due corse fatte per una corsa sola (Luca, 05/12: <i>«me ne
     * risultano chiuse due»</i>). Scelto da Luca: le sedute restano chiuse tutte, e se ne vede una, la prima dell'elenco
     * (senza ora, in ordine di id: quale delle due non conta, Luca: <i>«nessuno sposta sedute a giorni prima»</i>). Solo per
     * le pagine: chi conta o cambia le sedute legge le righe tutte. Eliminata quella che si vede, compare l'altra, chiusa
     * anche lei: sono due righe.
     */
    static List<PlannedSession> oneDonePerWorkout(List<PlannedSession> rows) {
        Set<UUID> shown = new java.util.HashSet<>();
        List<PlannedSession> kept = new ArrayList<>(rows.size());
        for (PlannedSession row : rows) {
            UUID closedBy = closedBy(row);
            if (closedBy == null || shown.add(closedBy)) {
                kept.add(row);
            }
        }
        return kept;
    }

    /** L'allenamento che ha chiuso la seduta, o null se non è chiusa da un allenamento. */
    private static UUID closedBy(PlannedSession row) {
        return row.getStatus() == PlannedStatus.DONE ? row.getDoneActivityId() : null;
    }

    /** Una seduta «Altro» aperta quel giorno con il nome dell'allenamento, senza ripiego sulla prima. */
    private Optional<PlannedSession> openSessionNamed(UUID userId, LocalDate day, String title) {
        if (title == null) {
            return Optional.empty();
        }
        return sessions.findByUserIdAndPlannedOnAndSportAndStatus(userId, day, SportType.OTHER, PlannedStatus.PLANNED)
                .stream()
                .filter(one -> one.getSportName() != null && one.getSportName().equalsIgnoreCase(title.strip()))
                .findFirst();
    }

    /**
     * A digest of everything the coach is told about the days ahead.
     *
     * <p>What makes the advice refresh when a session is planned, moved or done. The rule the
     * fingerprints follow is that a box's fingerprint has to cover exactly the facts its prompt was
     * built from — so this covers every field the context block states, and nothing else: change the
     * day, the discipline, the distance or the status and the advice is rewritten; change nothing and
     * no completion is spent.
     *
     * <p>Also the answer to "why is the advice still talking about a session I already did": the
     * status is in here, so fulfilling one moves the digest.
     *
     * <p>Dal 13/11 con le sedute di oggi e di domani, dalla stessa lettura: i riquadri della Home ne fanno l'impronta della
     * scheda del giorno ({@link ScheduledSessions#fingerprint}) senza una seconda lettura del calendario a ogni visita.
     */
    @Transactional(readOnly = true)
    public Agenda agenda(UUID userId) {
        LocalDate today = clock.today(userId);
        StringBuilder digest = new StringBuilder();
        List<PlannedSession> todayAndTomorrow = new ArrayList<>();
        for (PlannedSession session : sessions.between(userId,
                today.minusDays(AGENDA_DAYS_BEHIND), today.plusDays(AGENDA_DAYS_AHEAD))) {
            if (!session.getPlannedOn().isBefore(today) && !session.getPlannedOn().isAfter(today.plusDays(1))) {
                todayAndTomorrow.add(session);
            }
            digest.append(session.getPlannedOn()).append('@').append(session.getPlannedAt())
                    .append(':').append(session.getSport())
                    .append(session.getSportName() == null ? "" : "=" + session.getSportName())
                    .append(':').append(session.getDistanceKm())
                    .append('/').append(session.getDurationMin())
                    .append(':').append(session.getStatus())
                    .append('|');
        }
        return new Agenda(digest.isEmpty() ? "none" : digest.toString(), List.copyOf(todayAndTomorrow));
    }

    /**
     * Il calendario intorno a oggi come lo legge la Home: l'impronta di tutte le sedute della finestra, e le sedute di oggi e
     * di domani per intero.
     */
    public record Agenda(String fingerprint, List<PlannedSession> todayAndTomorrow) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Agenda {
            todayAndTomorrow = todayAndTomorrow == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(todayAndTomorrow));
        }
    }

    // ---------- writing ----------

    /**
     * La seduta di «Altro sport» da avviare oggi, partendo da «Scegli la scheda» col nome scritto (08/11, il motocross): quella
     * di oggi ancora da fare con lo stesso nome, se c'e', o una nuova scritta come da «Nuova seduta». La corsa dal vivo prende
     * il nome da li' e la chiude ({@link #closedByALiveRun}): il corpo che manda il telefono resta quello di sempre.
     *
     * @return l'id della seduta, o la chiave della frase che dice cosa manca
     */
    @Transactional
    public OtherStart startOther(UUID userId, String name) {
        String kept = PlannedSession.cleanSportName(name);
        if (kept == null) {
            return new OtherStart(null, "planned.error.sportName");
        }
        LocalDate today = clock.today(userId);
        Optional<UUID> same = plannedFor(userId, today).stream()
                .filter(one -> one.isOpen() && !one.hasPlan() && kept.equalsIgnoreCase(one.ownName()))
                .map(PlannedSessionView::id).findFirst();
        if (same.isPresent()) {
            return new OtherStart(same.get(), null);
        }
        String refused = schedule(userId, new PlannedSessionForm(today.toString(), null, SportType.OTHER.id(), null, null,
                null, null, null, kept));
        if (refused != null) {
            return new OtherStart(null, refused);
        }
        return plannedFor(userId, today).stream()
                .filter(one -> one.isOpen() && kept.equalsIgnoreCase(one.ownName()))
                .map(PlannedSessionView::id).findFirst()
                .map(id -> new OtherStart(id, null)).orElseGet(() -> new OtherStart(null, "planned.error.sportName"));
    }

    /** Quello che {@link #startOther} risponde: la seduta, o la frase. */
    public record OtherStart(UUID sessionId, String errorKey) {
    }

    /**
     * Writes down a session.
     *
     * @return null when it was saved, or a message key naming what was wrong with it
     */
    @Transactional
    public String schedule(UUID userId, PlannedSessionForm form) {
        Parsed parsed = parse(userId, form, null);
        if (parsed.errorKey() != null) {
            return parsed.errorKey();
        }
        if (sessions.countByUserIdAndStatus(userId, PlannedStatus.PLANNED) >= MOST_OPEN_SESSIONS) {
            return "planned.error.tooMany";
        }
        PlannedSession session = new PlannedSession(userId);
        session.describe(parsed.sport(), parsed.day(), parsed.time(), parsed.distanceKm(),
                parsed.durationMin(), parsed.planId(), parsed.note(), parsed.stations());
        session.nameTheSport(parsed.sportName());
        sessions.save(session);
        readTheSportSoon(userId, session.getSportName());
        closeIfAlreadyDone(userId, parsed.day());
        trainingChanged(userId);
        return null;
    }

    /**
     * Moves or re-describes one.
     *
     * <p>An id that is not this athlete's changes nothing and reports nothing in particular: there is
     * no answer here worth guessing for.
     *
     * <p>Moved onto a day whose workout is already there, it closes like one written there (scan
     * S-079): the form moves a session exactly as dragging it does, and this was the one way of
     * moving it that the fix had missed.
     */
    @Transactional
    public String update(UUID userId, UUID sessionId, PlannedSessionForm form) {
        return update(userId, sessionId, form, true);
    }

    /**
     * Lo stesso, dicendo chi sceglie il giorno: il foglio dell'atleta ({@code byHand}), o il coach in chat. Un giorno nuovo
     * scelto dall'atleta è suo come uno trascinato ({@link PlannedSession#moveByHand}): una riscrittura del piano non lo
     * rifà (30/11, Luca: le sedute spostate a mano restano). Fino ad allora il foglio «Quando» spostava senza dirlo.
     */
    @Transactional
    public String update(UUID userId, UUID sessionId, PlannedSessionForm form, boolean byHand) {
        Optional<PlannedSession> found = sessions.findByIdAndUserId(sessionId, userId);
        if (found.isEmpty()) {
            return "planned.error.gone";
        }
        // La disciplina che la seduta ha gia' passa comunque. Le tre programmabili sono quelle che
        // si possono scegliere oggi; una pedalata scritta prima che quella lista esistesse - o
        // accettata da una settimana del coach, che segue le discipline dichiarate e non queste -
        // deve poter essere spostata di giorno senza che salvarla la trasformi in una corsa o la
        // faccia rifiutare.
        // Definitiva, o portata nel passato definitivo dal foglio «Quando» (04/11): prima del resto, come la data passata
        // di una gara (AthleteEventService.Change.PAST).
        LocalDate today = clock.today(userId);
        if (PlannedSession.isFinal(found.get().getPlannedOn(), today)) {
            return FINAL;
        }
        Parsed parsed = parse(userId, form, found.get().getSport());
        if (parsed.errorKey() != null) {
            return parsed.errorKey();
        }
        if (PlannedSession.isFinal(parsed.day(), today)) {
            return FINAL;
        }
        // Il nome di uno sport «Altro» resta quello che c'era quando il modulo non lo manda (il foglio «Quando» ha solo il
        // giorno e l'ora): un campo che il modulo non manda non si cancella (src/main/java/CLAUDE.md).
        String keptName = parsed.sportName() != null ? parsed.sportName() : found.get().getSportName();
        if (byHand) {
            found.get().moveByHand(parsed.day());
        } else {
            // Il giorno del coach: se la seduta era stata spostata a mano, non lo è più (moveTo spegne il segno).
            found.get().moveTo(parsed.day());
        }
        found.get().describe(parsed.sport(), parsed.day(), parsed.time(), parsed.distanceKm(),
                parsed.durationMin(), parsed.planId(), parsed.note(), parsed.stations());
        found.get().nameTheSport(keptName);
        readTheSportSoon(userId, found.get().getSportName());
        closeIfAlreadyDone(userId, parsed.day());
        trainingChanged(userId);
        return null;
    }

    /**
     * Writes a session the athlete has accepted from the coach: «aggiungi una corsa sabato», confirmed in
     * the chat ({@code CoachOperations}, ADD).
     *
     * <p>Separate from {@link #schedule} because the values do not come from a form: they have
     * already been parsed, bounded and checked by the service that stored the proposal. Sending them
     * back through the string parser would mean formatting numbers into text in order to parse them
     * again, and a decimal separator chosen for a human would decide whether a session was accepted.
     *
     * <p>Package-private on purpose: a confirmed proposal is the only caller, and a public method
     * that writes a plan without going through the form's validation is not something a controller
     * should be able to reach for. (Until 09/10 the coach's proposed week used it too, L7.)
     *
     * <p><b>Il tetto delle sedute aperte vale anche qui</b> (04/11, DA-FARE §54): {@link #schedule} lo controllava e questo
     * no, e dalla chat se ne aggiungevano oltre le {@value #MOST_OPEN_SESSIONS}, una per sì.
     *
     * <p><b>E una palestra prende la prossima scheda del piano</b> (08/11, {@link NextCard}): la usano il coach che aggiunge
     * una seduta e la sostituzione di un test segnato a mano ({@code PlanCalendar.replaceTests}).
     *
     * @return null quando è scritta, o {@code planned.error.tooMany} con il tetto già pieno
     */
    @Transactional
    String adopt(UUID userId, SportType sport, LocalDate day, LocalTime time,
            BigDecimal distanceKm, Short durationMin, String note) {
        return adoptNew(userId, sport, day, time, distanceKm, durationMin, note).refused();
    }

    /** Una seduta scritta da {@link #adoptNew}: il suo id, o il motivo per cui non c'è. */
    public record Adoption(String refused, UUID id) {
    }

    /**
     * La stessa di {@link #adopt}, con l'id della seduta scritta (08/12): l'«Annulla» del coach la toglie per id
     * ({@link #removeAdded}).
     */
    @Transactional
    Adoption adoptNew(UUID userId, SportType sport, LocalDate day, LocalTime time,
            BigDecimal distanceKm, Short durationMin, String note) {
        if (sessions.countByUserIdAndStatus(userId, PlannedStatus.PLANNED) >= MOST_OPEN_SESSIONS) {
            return new Adoption("planned.error.tooMany", null);
        }
        PlannedSession session = new PlannedSession(userId);
        // Una palestra prende la prossima scheda del piano (Luca, 08/11: «Palestra aggiunta prende prossima seduta ora»):
        // nasceva con «Scheda: Nessuna», anche con un piano fatto delle schede dell'atleta.
        UUID card = sport == SportType.STRENGTH && nextCard != null
                ? nextCard.forGymOn(userId, day).map(NextCard.Card::id).orElse(null) : null;
        session.describe(sport, day, time, distanceKm, durationMin, card, note);
        sessions.save(session);
        closeIfAlreadyDone(userId, day);
        trainingChanged(userId);
        return new Adoption(null, session.getId());
    }

    // ---------- l'«Annulla» del coach in chat (08/12) ----------

    /** Il motivo di un «Annulla» rifiutato: la seduta non è più come il gesto l'aveva lasciata, o non c'è più. */
    public static final String UNDO_CHANGED = "chat.undo.changed";
    /** Il motivo di un «Annulla» rifiutato: rimetterla vorrebbe dire scrivere su un giorno già passato. */
    public static final String UNDO_PAST = "chat.undo.past";

    /** La seduta com'è adesso, per rimetterla così dopo un gesto del coach; vuota per quella di un altro atleta. */
    @Transactional(readOnly = true)
    public java.util.Optional<PlannedSession.Before> before(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId).map(PlannedSession::before);
    }

    /**
     * Rimette una seduta com'era prima di un gesto del coach (08/12, «Annulla»), solo se è ancora come il gesto l'ha
     * lasciata: sul giorno {@code expectedDay} e nello stato {@code expectedStatus}. Toccata dopo - spostata a mano, chiusa
     * da un allenamento - non si tocca: si dice. E mai su un giorno passato né su una seduta definitiva, come ogni gesto.
     *
     * @return null quando è rimessa, o {@link #UNDO_CHANGED}, {@link #UNDO_PAST}, {@code planned.error.final}
     */
    @Transactional
    public String putBack(UUID userId, PlannedSession.Before before, LocalDate expectedDay,
            PlannedStatus expectedStatus) {
        PlannedSession session = before == null ? null : sessions.findByIdAndUserId(before.id(), userId).orElse(null);
        if (session == null || !session.getPlannedOn().equals(expectedDay) || session.getStatus() != expectedStatus) {
            return UNDO_CHANGED;
        }
        LocalDate today = clock.today(userId);
        if (PlannedSession.isFinal(session.getPlannedOn(), today) || PlannedSession.isFinal(before.day(), today)) {
            return FINAL;
        }
        // Rimessa aperta su un giorno passato sarebbe una seduta mancata che l'atleta non ha mai saltato: anche una di ieri tolta
        // dal coach resta tolta (revisione del 08/12).
        if (before.status() == PlannedStatus.PLANNED && before.day().isBefore(today)) {
            return UNDO_PAST;
        }
        session.putBack(before);
        if (session.getStatus() == PlannedStatus.PLANNED) {
            closeIfAlreadyDone(userId, session.getPlannedOn());
        }
        trainingChanged(userId);
        log.info("Planned session put back for user {}", userId);
        return null;
    }

    /**
     * Toglie la seduta che il coach aveva aggiunto (08/12, «Annulla»): solo se è ancora da fare e sul suo giorno. Non passa
     * dal Cestino: l'atleta non la elimina, annulla un'aggiunta appena fatta (`src/main/java/app/myono/service/CLAUDE.md`, «Un'eliminazione che chiede
     * l'atleta»).
     *
     * @return null quando è tolta, o {@link #UNDO_CHANGED}
     */
    @Transactional
    public String removeAdded(UUID userId, UUID sessionId, LocalDate expectedDay) {
        PlannedSession session = sessionId == null ? null : sessions.findByIdAndUserId(sessionId, userId).orElse(null);
        if (session == null || session.getStatus() != PlannedStatus.PLANNED
                || !session.getPlannedOn().equals(expectedDay)) {
            return UNDO_CHANGED;
        }
        sessions.delete(session);
        trainingChanged(userId);
        log.info("Planned session added by the coach taken back for user {}", userId);
        return null;
    }

    /**
     * Il nome di uno sport «Altro» appena scritto in una seduta si legge subito, in sottofondo (14/11): quando il coach
     * parla della seduta, cosa carica il motocross c'è già. Non aspetta la lettura, e senza {@link NamedSports} (le prove
     * che costruiscono il servizio a mano) non fa niente: il nome si leggerà al primo conto che lo cerca.
     */
    private void readTheSportSoon(UUID userId, String sportName) {
        if (namedSports != null && sportName != null) {
            namedSports.readSoon(userId, sportName);
        }
    }

    /** Chi sa cosa carica uno sport «Altro» per nome ({@link #readTheSportSoon}); iniettato come {@link #nextCard}. */
    private NamedSports namedSports;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setNamedSports(NamedSports namedSports) {
        this.namedSports = namedSports;
    }

    /** Chi sceglie la scheda di una palestra nata fuori dal piano ({@link #adopt}); senza, nasce senza scheda. */
    private NextCard nextCard;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setNextCard(NextCard nextCard) {
        this.nextCard = nextCard;
    }

    /**
     * Quante sedute di una scheda, ancora da fare, sono in calendario senza un piano: la carta «Schede in calendario senza
     * piano» di «Piani di allenamento» (31/10), che c'è solo quando ce ne sono.
     */
    @Transactional(readOnly = true)
    public int looseCards(UUID userId) {
        return sessions.looseCards(userId, clock.today(userId)).size();
    }

    /**
     * «Togli dal calendario» sulla stessa carta: le sedute di una scheda ancora da fare e senza un piano se ne vanno, da
     * oggi. Quelle fatte, saltate o passate restano, come quando si chiude un piano.
     *
     * @return quante ne ha tolte
     */
    @Transactional
    public int forgetLooseCards(UUID userId) {
        List<PlannedSession> loose = sessions.looseCards(userId, clock.today(userId));
        if (!loose.isEmpty()) {
            sessions.deleteAll(loose);
            trainingChanged(userId);
        }
        return loose.size();
    }

    /**
     * Removes one entirely: the athlete deciding it should never have been written down. Also one of more than three days
     * ago, which is otherwise final (04/11): «Elimina» is not a correction, and a session written by mistake in the past
     * would never go - the same reason a past race stays deletable (DECISIONI 2026-11-04 (8)).
     */
    @Transactional
    public void remove(UUID userId, UUID sessionId) {
        sessions.findByIdAndUserId(sessionId, userId).ifPresent(session -> {
            sessions.delete(session);
            trainingChanged(userId);
        });
    }

    /**
     * Un gesto senza campi - Salta, Rimetti - su una seduta che si cambia ancora: una di più di tre giorni fa è
     * definitiva (Luca, 04/11), e il gesto la lascia com'è. Una seduta che non c'è non risponde niente di particolare,
     * come prima.
     */
    private String onAChangeable(UUID userId, UUID sessionId, java.util.function.Consumer<PlannedSession> gesture) {
        PlannedSession session = sessions.findByIdAndUserId(sessionId, userId).orElse(null);
        if (session == null) {
            return null;
        }
        if (PlannedSession.isFinal(session.getPlannedOn(), clock.today(userId))) {
            return FINAL;
        }
        gesture.accept(session);
        trainingChanged(userId);
        return null;
    }

    /**
     * The athlete deciding not to do it — kept, not deleted.
     *
     * <p>Three skipped strength sessions is something a coach needs to see. A deleted row is a week
     * that looks like it was never planned. Not one of more than three days ago (04/11): that one is final.
     *
     * @return null, or {@code planned.error.final}
     */
    @Transactional
    public String skip(UUID userId, UUID sessionId) {
        return onAChangeable(userId, sessionId, PlannedSession::skip);
    }

    /**
     * La seduta come uno spostamento dal suo giorno a {@code to}, letta prima di spostarla (13/11): «Ho deciso di farlo un altro
     * giorno» della domanda in Home sposta la seduta, e la data «Test» del suo giorno la segue come dall'agenda
     * ({@link AthleteEventService#testsFollow}). Senza, il test restava sul giorno passato e chiedeva il risultato. Vuota per la
     * seduta di un altro atleta.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<Moved> asMove(UUID userId, UUID sessionId, LocalDate to) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .map(session -> new Moved(session.getId(), session.getSport(), session.getPlannedOn(), to));
    }

    /**
     * La risposta dell'atleta al "perche' hai saltato?".
     *
     * <p><b>Chiesto cosi':</b> <i>"quando si rileva la non esecuzione di un'attivita' pianificata,
     * il giorno dopo deve apparire un box che chiede perche' hai saltato quell'allenamento"</i>, con
     * cinque voci e una domanda diversa dietro ognuna.
     *
     * <p><b>Il motivo per cui serve</b> sta nella frase che l'accompagnava: <i>"un allenamento
     * saltato va considerato per cio' che e', saltato, ma non necessariamente deve essere
     * recuperato"</i>. Senza il motivo, l'unica cosa che si puo' fare con un buco e' sottrarlo dal
     * bersaglio e chiederne il recupero - e di domenica esce la lista della spesa.
     *
     * <p><b>Spostare non e' saltare,</b> ed e' l'unico ramo che non chiude la seduta: la sposta al
     * giorno scelto e la lascia aperta. Contarla come mancata sarebbe dire che e' andata perduta una
     * seduta che l'atleta ha semplicemente rimandato - il contrario di quello che ha appena
     * dichiarato.
     *
     * <p><b>Il testo libero sta sulla seduta</b> ({@code skip_note}, V129), e il coach lo legge nella
     * riga della settimana accanto a SKIPPED. Fino al 03/10 diventava una nota della memoria con
     * dentro la disciplina e il giorno: la copia di questa riga, che invecchiava fra le note e si
     * faceva «ricontrollare» a 56 giorni su una seduta passata da due mesi. Un dolore che dura lo dice
     * la lettura delle parole ({@code SelfReportNotes}) o un infortunio segnato, non il salto.
     *
     * @param why  la categoria scelta; null non fa niente, perche' un form senza scelta non e' una
     *             risposta
     * @param text quello che ha scritto, dove la voce lo chiedeva; puo' essere vuoto
     * @param moveTo il giorno scelto quando la voce e' {@code MOVED}; null lascia la seduta dov'e'
     * @return true se qualcosa e' cambiato
     */
    @Transactional
    public boolean explainSkip(UUID userId, UUID sessionId, SkipReason why, String text,
            LocalDate moveTo) {

        if (why == null) {
            return false;
        }
        return sessions.findByIdAndUserId(sessionId, userId).map(session -> {
            String what = session.getSport().name().toLowerCase(Locale.ROOT);
            LocalDate when = session.getPlannedOn();

            if (why == SkipReason.MOVED) {
                // Dalla stessa strada dello «Sposta»: qui la seduta si spostava direttamente, anche
                // fatta e anche al 2023 (scan, giro 4). moveTo dice di no a tutte e due, e chiude la
                // seduta se sul giorno nuovo c'e' gia' l'allenamento.
                return moveTo != null && move(userId, sessionId, moveTo, true, true) == null;
            }

            // Le parole sulla seduta, tagliate alla lunghezza di una nota: e' testo dell'atleta che
            // finira' in un prompt, e la lunghezza e' l'unica cosa da limitare. Fino al 03/10
            // diventavano una nota della memoria con dentro la disciplina e il giorno: la copia di
            // questa riga, che invecchiava fra le note con il segno «da ricontrollare» addosso.
            String note = text == null ? null : text.strip();
            if (note != null && note.length() > LONGEST_NOTE) {
                note = note.substring(0, LONGEST_NOTE);
            }
            session.skip(why, note);
            trainingChanged(userId);
            return true;
        }).orElse(false);
    }

    /**
     * Back to planned, for the athlete who skipped by mistake or did it after all - within three days (04/11).
     *
     * @return null, or {@code planned.error.final}
     */
    @Transactional
    public String reopen(UUID userId, UUID sessionId) {
        return onAChangeable(userId, sessionId, PlannedSession::reopen);
    }

    // ---------- fulfilment ----------

    /**
     * Marks a planned session done when a workout lands that matches it.
     *
     * <p>Every route in: an upload, the phone, a photo, a session finished in the app. They all
     * publish {@link ActivityImportedEvent} already, so this needed no new plumbing — and listening
     * rather than being called means the importers do not have to know this feature exists.
     *
     * <p>Matched on the athlete's own calendar day and the discipline, never on the clock. Somebody
     * who planned 07:00 and ran at 09:30 did the session; requiring the hour to agree would leave the
     * plan permanently unfulfilled and teach the athlete to stop planning.
     *
     * <p>The first open match by planned time and then id - the order of the home's list, where «Inizia» sits on that
     * same session (lotto 1b, 10/10). Since 05/12 one workout closes every open session of its sport that day
     * ({@link #closeEvery}): two runs on a day with one planned close it once, and the second run is training on top of
     * the plan; one run on a day with two planned closes both.
     */
    @EventListener
    @Transactional
    public void onWorkoutRecorded(ActivityImportedEvent event) {
        activities.findByIdAndUserId(event.activityId(), event.userId()).ifPresent(activity -> {
            // Dal 05/12 un allenamento chiude ogni seduta aperta del suo sport quel giorno (closeEvery): un orologio che si
            // unisce a un allenamento già qui annuncia lo stesso id, e trova chiuse quelle che ha già chiuso.
            ZoneId zone = clock.zoneOf(event.userId());
            LocalDate day = activity.getStartTime().atZone(zone).toLocalDate();
            closeEvery(event.userId(), day, activity);
            // No dashboard eviction here: the event that brought us in already evicts it, and the
            // advice fingerprint is read fresh on the next page load.
        });
    }

    /**
     * The other order: the session is written, or moved, onto a day whose workout is already there.
     *
     * <p>{@link #onWorkoutRecorded} closes a session when the workout arrives, and only then. Written
     * afterwards - planned in the evening for the morning's run, dragged onto today after the run,
     * or rewritten by a programme saved at lunchtime - the session stayed open, and the home and
     * the coach called it missed on a day the athlete had trained (scan S-079). Same match as there:
     * the day and the discipline, and since 05/12 also a workout that already closed another session
     * ({@link #closeEvery}). Only on days that have started: a session ahead cannot be done yet.
     */
    @Transactional
    public void closeIfAlreadyDone(UUID userId, LocalDate day) {
        closeIfAlreadyDone(userId, day, java.util.Set.of());
    }

    /**
     * Le discipline degli allenamenti fatti, giorno per giorno, da {@code from} a {@code to} compresi, nel fuso dell'atleta:
     * quello che è registrato (l'app, un dispositivo, scritto a mano), con lo sport normalizzato. Un piano nuovo le conta fra
     * le sue sedute della settimana in cui nasce (03/11, Luca: «se ci sono attività già completate devono contare nel
     * conteggio del piano per quella settimana»). Una query sola sull'intervallo.
     */
    @Transactional(readOnly = true)
    public java.util.Map<LocalDate, java.util.Set<SportType>> doneSportsBetween(UUID userId, LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) {
            return java.util.Map.of();
        }
        ZoneId zone = clock.zoneOf(userId);
        java.util.Map<LocalDate, java.util.Set<SportType>> done = new java.util.TreeMap<>();
        for (Activity activity : activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(userId,
                from.atStartOfDay(zone).toInstant(), to.plusDays(1).atStartOfDay(zone).toInstant().minusSeconds(1))) {
            done.computeIfAbsent(activity.getStartTime().atZone(zone).toLocalDate(),
                    day -> java.util.EnumSet.noneOf(SportType.class)).add(SportType.normalize(activity.getSportType()));
        }
        return done;
    }

    /** La stessa, senza gli allenamenti appena cancellati: la riga può essere ancora nella sessione di Hibernate. */
    private void closeIfAlreadyDone(UUID userId, LocalDate day, java.util.Set<UUID> gone) {
        if (day == null || day.isAfter(clock.today(userId))) {
            return;
        }
        ZoneId zone = clock.zoneOf(userId);
        List<Activity> thatDay = activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(userId,
                day.atStartOfDay(zone).toInstant(),
                day.plusDays(1).atStartOfDay(zone).toInstant().minusSeconds(1));
        for (Activity activity : thatDay) {
            // Anche un allenamento che ha già chiuso un'altra seduta (05/12): una seduta spostata su oggi dopo la corsa
            // restava aperta, e la Home diceva «Oggi la corsa - Ripetute» sopra a una corsa fatta.
            if (!gone.contains(activity.getId())) {
                closeEvery(userId, day, activity);
            }
        }
    }

    /**
     * Chiude ogni seduta aperta che l'allenamento chiude quel giorno (Luca, 05/12: <i>«Corsa normale chiude qualsiasi seduta
     * di corsa»</i>, e <i>«Idem per altre discipline, palestra se faccio una scheda diversa comunque chiude l'attività in
     * programma»</i>): conta lo sport - tutte le sedute dello sport che combacia per primo in {@link SportType#closes()} - mai il tipo della
     * seduta o la sua scheda. Fino al 05/12
     * un allenamento chiudeva una seduta sola, e una seconda dello stesso sport sullo stesso giorno - due sedute, o una
     * spostata lì dopo l'allenamento - restava da fare sopra a un allenamento fatto. <b>Tranne «Altro»</b>: due sedute con
     * nomi diversi («Motocross» e «Vela») sono due sport, e l'allenamento chiude la sua ({@link #openSessionClosedBy}).
     * Ogni chiusura lascia una riga nel registro, con l'id della seduta e dell'allenamento e niente di personale: fino al
     * 05/12 una seduta chiusa o non chiusa non lasciava traccia, e la ragione si poteva solo indovinare.
     */
    private void closeEvery(UUID userId, LocalDate day, Activity activity) {
        SportType sport = SportType.normalize(activity.getSportType());
        List<PlannedSession> toClose = new java.util.ArrayList<>();
        // Quello che l'allenamento ha già chiuso quel giorno, letto una volta (revisione del 05/12): riletto da
        // closeIfAlreadyDone dopo una seduta scritta o spostata, l'allenamento tiene lo sport che ha scelto - il trail che
        // aveva chiuso il trail scendeva alla famiglia e chiudeva anche la corsa lasciata da fare, la vela il motocross.
        Set<SportType> chosen = EnumSet.noneOf(SportType.class);
        for (PlannedSession done : sessions.findByUserIdAndDoneActivityId(userId, activity.getId())) {
            if (day.equals(done.getPlannedOn())) {
                chosen.add(done.getSport());
            }
        }
        if (sport == SportType.OTHER) {
            if (chosen.contains(SportType.OTHER)) {
                // Ha già chiuso la sua: un'altra «Altro» solo con lo stesso nome, mai la prima che capita.
                openSessionNamed(userId, day, activity.getTitle()).ifPresent(toClose::add);
            } else {
                openSessionClosedBy(userId, day, sport, activity.getTitle()).ifPresent(toClose::add);
            }
        } else {
            // Tutte le sedute dello sport che combacia per primo, nell'ordine di closes(): lo sport esatto prima della famiglia,
            // come sempre (un trail chiude il trail e la corsa resta; la forza chiude la forza e il METCON resta).
            for (SportType planned : sport.closes()) {
                List<PlannedSession> open = sessions.findByUserIdAndPlannedOnAndSportAndStatus(userId, day, planned,
                        PlannedStatus.PLANNED);
                if (!open.isEmpty()) {
                    toClose.addAll(open);
                    break;
                }
                if (chosen.contains(planned)) {
                    break;
                }
            }
        }
        for (PlannedSession open : toClose) {
            open.fulfilledBy(activity.getId());
            log.info("Planned session {} closed by workout {} ({})", open.getId(), activity.getId(), sport);
        }
    }

    /**
     * Lo sport di un allenamento è cambiato (10/10): una scheda eseguita si è unita all'orologio arrivato prima di
     * «Termina», o la riga si è ricostruita senza di lei ({@link ActivitySportChanged}).
     *
     * <p>{@link #onWorkoutRecorded} chiude una seduta quando l'allenamento arriva, con lo sport di allora: l'orologio
     * arrivato come allenamento generico non chiudeva l'Hyrox in programma, e arrivato come corsa chiudeva la corsa di
     * quel giorno. Qui si rifà con la stessa regola ({@link #openSessionClosedBy}): la seduta che il nuovo sport non chiude
     * torna da fare, una seduta aperta dello sport esatto passa davanti a una chiusa solo per famiglia, e quella che lo
     * sport chiude ancora resta com'è.
     */
    @EventListener
    @Transactional
    public void onWorkoutSportChanged(ActivitySportChanged event) {
        activities.findByIdAndUserId(event.activityId(), event.userId()).ifPresent(activity -> {
            SportType sport = SportType.normalize(activity.getSportType());
            LocalDate day = activity.getStartTime().atZone(clock.zoneOf(event.userId())).toLocalDate();
            List<PlannedSession> closed = sessions.findByUserIdAndDoneActivityId(event.userId(), activity.getId());
            PlannedSession kept = closed.stream().filter(session -> sport.closes(session.getSport()))
                    .findFirst().orElse(null);
            Optional<PlannedSession> better = openSessionClosedBy(event.userId(), day, sport, activity.getTitle())
                    .filter(open -> kept == null
                            || sport.closes().indexOf(open.getSport()) < sport.closes().indexOf(kept.getSport()));
            closed.stream().filter(session -> session != kept || better.isPresent()).forEach(session -> {
                session.reopen();
                log.info("Planned session {} reopened: the workout that closed it is now another sport",
                        session.getId());
            });
            better.ifPresent(open -> open.fulfilledBy(activity.getId()));
        });
    }

    /**
     * The open session a workout of this discipline closes on that day: the same discipline first,
     * then what else it closes ({@link SportType#closes()} - a strength workout closes a METCON,
     * scan S-073). One rule for both directions, the workout arriving and the session written
     * after it, so they cannot disagree about what counts. Its twin on the screen is
     * {@link #closedByALiveRun}, right below: who changes the order here changes it there.
     */
    private Optional<PlannedSession> openSessionClosedBy(UUID userId, LocalDate day, SportType sport, String title) {
        for (SportType planned : sport.closes()) {
            List<PlannedSession> open = sessions.findByUserIdAndPlannedOnAndSportAndStatus(
                    userId, day, planned, PlannedStatus.PLANNED);
            if (!open.isEmpty()) {
                // Due sedute di «Altro» lo stesso giorno («Motocross» e «Vela», 08/11): chiude quella con il nome
                // dell'allenamento, che dal vivo e da «Registra» si chiama come lo sport scritto; senza, la prima.
                return open.stream().filter(one -> one.getSportName() != null && title != null
                        && one.getSportName().equalsIgnoreCase(title.strip())).findFirst()
                        .or(() -> Optional.of(open.get(0)));
            }
        }
        return Optional.empty();
    }

    /**
     * Il nome di «Altro sport» di una seduta dell'atleta, o null (08/11): quello che la pagina dal vivo porta nel suo
     * indirizzo di salvataggio. Per id e non per giorno: un allenamento cominciato prima di mezzanotte e salvato dopo
     * tiene il nome della sua seduta.
     */
    @Transactional(readOnly = true)
    public String ownNameOf(UUID userId, UUID sessionId) {
        if (sessionId == null) {
            return null;
        }
        return sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> session.getSport() == SportType.OTHER).map(PlannedSession::getSportName).orElse(null);
    }

    /**
     * Se la seduta e' di uno sport «Altro» che si misura in distanza, col GPS (15/11, Luca: «metti gps anche per
     * motocross così uno sa quanti km ha fatto»): lo dice la lettura del suo nome ({@link NamedSports#measuredByDistance}).
     * La seduta si cerca per atleta, come {@link #ownNameOf}: l'id di un altro non dice niente e non fa leggere niente.
     * Falso per ogni altro sport, per un nome non ancora letto - e chiederlo qui ne fa partire la lettura - e dove
     * {@link NamedSports} non c'e' (le prove che costruiscono il servizio a mano).
     */
    @Transactional(readOnly = true)
    public boolean measuredByDistance(UUID userId, UUID sessionId) {
        String name = ownNameOf(userId, sessionId);
        return name != null && namedSports != null && namedSports.measuredByDistance(userId, name);
    }

    /**
     * Se il nome di questa seduta «Altro» non e' ancora stato letto: la pagina dal vivo nasce a tempo, e ha senso che
     * richieda fra poco come si misura ({@link #measuredByDistance}). Falso per un nome gia' letto, anche «non in
     * distanza»; per la seduta di un altro atleta, cercata per atleta come sopra; e senza {@link NamedSports}.
     */
    @Transactional(readOnly = true)
    public boolean sportNameUnread(UUID userId, UUID sessionId) {
        String name = ownNameOf(userId, sessionId);
        return name != null && namedSports != null && !namedSports.alreadyRead(userId, name);
    }

    /**
     * La seduta di oggi che una corsa dal vivo di questo sport chiude, se non ha una scheda: la prima ancora da fare di
     * quello sport, o di quello che chiude (un trail, la corsa: 13/10), nell'ordine in cui la corsa salvata la cerca
     * ({@link #openSessionClosedBy}, qui sopra, e la lista di {@link #plannedFor}, tutte e due per ora e id). Un'altra seduta dello stesso sport non si apre dal vivo: la corsa
     * avrebbe il suo bersaglio e ne chiuderebbe una diversa (revisione funzionale del lotto 1b, 10/10). Sta qui, accanto
     * alla gemella, e la usano la pagina della corsa, «Inizia» sulla home e la IT che la confronta con il salvataggio
     * (scan del lotto 1b: stava in un controller, e un altro controller la chiamava).
     *
     * @param today le sedute di oggi dell'atleta, come le da' {@link #plannedFor}
     * @param sport lo sport della corsa
     */
    public static Optional<PlannedSessionView> closedByALiveRun(List<PlannedSessionView> today, SportType sport) {
        // Lo sport esatto, poi quello che chiude ({@link SportType#closes()}: un trail prende la corsa di oggi, 13/10),
        // nello stesso ordine di openSessionClosedBy.
        for (SportType planned : sport.closes()) {
            Optional<PlannedSessionView> first = today.stream().filter(PlannedSessionView::isOpen)
                    .filter(candidate -> candidate.sport() == planned).findFirst();
            if (first.isPresent()) {
                return first.filter(candidate -> !candidate.hasPlan());
            }
        }
        return Optional.empty();
    }

    /**
     * And the other direction: a workout deleted un-ticks the session it had closed.
     *
     * <p>"Fatto" against a workout that no longer exists is the same defect the athlete reported on the
     * weekly tile, one screen over: a deleted workout still being counted. Worse here, because the
     * agenda would go on saying the session was done while the history shows nothing, and "what is left
     * this week" is built from exactly this.
     *
     * <p>Matched on the activity id, not on the day. Only the session this workout actually closed goes
     * back to open; a second session on the same day, closed by a different workout, is untouched.
     *
     * <p>Back to PLANNED rather than to SKIPPED. The athlete deleted a record of training, which says
     * nothing about whether they intend to do it - and a plan quietly marked skipped is a plan the coach
     * would stop proposing.
     *
     * <p><b>E poi si guarda il giorno</b> (16/10): un altro allenamento di quel giorno che non chiude niente la chiude lui,
     * con la regola di {@link #closeIfAlreadyDone}. Luca, con «Non hai fatto questo allenamento - Corsa 15/10 4 km» il
     * giorno di un trail di 4 km: la corsa dell'app da 0,24 km aveva chiuso la seduta, il trail letto dagli screen è
     * arrivato con la seduta già chiusa, e cancellata la corsa sbagliata la seduta è tornata da fare con il trail lì
     * accanto - *«trail running deve valere come una corsa»*.
     */
    @EventListener
    @Transactional
    public void onWorkoutRemoved(ActivityRemovedEvent event) {
        java.util.Set<LocalDate> days = new java.util.TreeSet<>();
        sessions.findByUserIdAndDoneActivityIdIn(event.userId(), event.activityIds())
                .forEach(session -> {
                    session.reopen();
                    days.add(session.getPlannedOn());
                    log.info("Planned session {} reopened: the workout that closed it was deleted",
                            session.getId());
                });
        days.forEach(day -> closeIfAlreadyDone(event.userId(), day, java.util.Set.copyOf(event.activityIds())));
    }

    // ---------- the plumbing ----------

    /**
     * Everything that has to happen because the athlete's training changed.
     *
     * <p>The standing rule for this application is that every piece of AI advice takes a change of
     * training into account. Planning Thursday is such a change, so the cached dashboard figures go —
     * the summary is what the freshness check reads — and the advice is then rewritten on the next
     * page load because the fingerprint of {@link #agenda} has moved. No completion is spent here; one is spent
     * when the athlete next looks at the page, which is the only time it can be read.
     */
    private void trainingChanged(UUID userId) {
        dashboard.invalidate(userId);
    }

    /**
     * L'agenda e' cambiata da fuori, in blocco.
     *
     * <p>Chi scrive o cancella sessanta sedute in un colpo non passa di qui - salvare un programma e
     * eliminare un piano stanno in {@code ProgrammeService}, che possiede i blocchi. Devono pero'
     * far succedere le stesse cose che fa una seduta scritta a mano, e la regola su cosa succede sta
     * scritta una volta sola, qui sopra: e' il metodo che questa classe usa per se stessa.
     *
     * <p>Esiste perche' mancava: la scrittura del programma in agenda (oggi {@code PlanCalendar.write},
     * per ogni piano) ci metteva tutte le settimane senza che i numeri del cruscotto lo sapessero. Non si vedeva - i riquadri si riscrivono comunque
     * quando l'impronta dei fatti si muove - ma faceva leggere all'atleta, per il tempo di una
     * pagina, un riepilogo scritto su una settimana che non era piu' la sua.
     */
    @Transactional
    public void agendaChanged(UUID userId) {
        trainingChanged(userId);
    }

    /**
     * The rows as the pages want them: the gym routines' names, and what was actually recorded.
     *
     * <p>Two batch lookups for the whole list rather than two per row. A week of sessions all
     * pointing at the same routine would otherwise be seven reads of the same record, and each
     * closed session would be another read for the workout that closed it — the shape of slowness
     * that only appears once somebody uses the feature properly.
     *
     * <p>Both lookups are skipped entirely when nothing in the list needs them, which is the common
     * case: an agenda of sessions still ahead has no routines and no recorded workouts.
     */
    private List<PlannedSessionView> view(UUID userId, List<PlannedSession> rows) {
        Map<UUID, String> names = new HashMap<>();
        if (rows.stream().anyMatch(session -> session.getPlanId() != null)) {
            for (TrainingPlanView plan : plans.all(userId)) {
                names.put(plan.id(), plan.name());
            }
        }

        List<UUID> recorded = rows.stream()
                .map(PlannedSession::getDoneActivityId)
                .filter(java.util.Objects::nonNull)
                .toList();
        Map<UUID, Activity> workouts = new HashMap<>();
        if (!recorded.isEmpty()) {
            activities.findByUserIdAndIdIn(userId, recorded)
                    .forEach(workout -> workouts.put(workout.getId(), workout));
        }

        List<PlannedSessionView> views = new ArrayList<>(rows.size());
        for (PlannedSession session : rows) {
            Activity done = workouts.get(session.getDoneActivityId());
            views.add(PlannedSessionView.of(session, names.get(session.getPlanId()),
                    kilometresOf(done), minutesOf(done)));
        }
        return views;
    }

    /**
     * The recorded distance in kilometres, to one decimal, or null when there is none.
     *
     * <p>A workout without a distance is normal rather than missing data: an hour of lifting has no
     * kilometres, and a zero here would read as "went out and covered nothing".
     */
    private static BigDecimal kilometresOf(Activity workout) {
        if (workout == null || workout.getDistanceMeters() == null
                || workout.getDistanceMeters().signum() <= 0) {
            return null;
        }
        return workout.getDistanceMeters()
                .divide(BigDecimal.valueOf(1000), 1, java.math.RoundingMode.HALF_UP);
    }

    /**
     * The working length in whole minutes, rounded, or null when the workout carries none: the
     * moving time, not the elapsed one with the rests ({@link app.myono.model.ActivityTime}).
     */
    static Integer minutesOf(Activity workout) {
        if (workout == null || workout.getWorkSeconds() == null || workout.getWorkSeconds() <= 0) {
            return null;
        }
        return Math.round(workout.getWorkSeconds() / 60f);
    }

    /** A form that has been believed, or the reason it was not. */
    private record Parsed(LocalDate day, LocalTime time, SportType sport, BigDecimal distanceKm,
            Short durationMin, UUID planId, String note, Short stations, String sportName, String errorKey) {

        static Parsed rejected(String errorKey) {
            return new Parsed(null, null, null, null, null, null, null, null, null, errorKey);
        }
    }

    /** Le stazioni di una gara Hyrox: una seduta ne fa da una a tutte (V141). */
    static final int MOST_STATIONS = 8;

    /**
     * Turns what the athlete typed into something worth storing, or says what was wrong with it.
     *
     * <p>Every check returns a key rather than throwing, because none of these is an exceptional
     * condition — they are all things a person does while filling in a form on a phone, and each one
     * deserves a sentence above the field rather than an error page.
     */
    private Parsed parse(UUID userId, PlannedSessionForm form, SportType alreadyStored) {
        LocalDate day;
        try {
            day = LocalDate.parse(form.day().strip());
        } catch (RuntimeException notADate) {
            return Parsed.rejected("planned.error.day");
        }
        LocalDate today = clock.today(userId);
        if (day.isBefore(today.minusDays(MOST_DAYS_BEHIND))
                || day.isAfter(today.plusDays(MOST_DAYS_AHEAD))) {
            return Parsed.rejected("planned.error.dayRange");
        }

        LocalTime time = null;
        if (isFilled(form.time())) {
            try {
                time = LocalTime.parse(form.time().strip());
            } catch (DateTimeParseException notATime) {
                return Parsed.rejected("planned.error.time");
            }
        }

        SportType sport;
        try {
            sport = SportType.valueOf(form.sport().strip().toUpperCase(java.util.Locale.ROOT));
        } catch (RuntimeException notASport) {
            return Parsed.rejected("planned.error.sport");
        }
        // Uno sport che l'app non ha (08/11): «Altro» con il nome scritto, al più TextLimits.OTHER_SPORT_NAME caratteri. Senza
        // il nome non è una seduta che si possa dire, nemmeno al coach.
        String sportName = null;
        if (sport == SportType.OTHER) {
            sportName = PlannedSession.cleanSportName(form.sportName());
            if (sportName == null && alreadyStored != SportType.OTHER) {
                return Parsed.rejected("planned.error.sportName");
            }
        }
        if (!SportType.plannable().contains(sport) && sport != SportType.OTHER && sport != alreadyStored) {
            // Il modulo ne offre tre e il server ne accetta tre: una tendina non e' un controllo,
            // e senza questa riga bastava cambiare il valore inviato per programmare una nuotata.
            // L'eccezione e' la disciplina che la seduta ha gia': vedi update().
            return Parsed.rejected("planned.error.sport");
        }

        // Quello che la disciplina non chiede non si legge nemmeno (Luca, 05/10: «Ogni disciplina deve chiedere le
        // informazioni corrette»): senza script il foglio manda tutti i campi, e un «8» rimasto nei chilometri di una
        // seduta di palestra non e' un dato. Buttato, non rifiutato: l'atleta non l'ha scritto per questa disciplina.
        BigDecimal distanceKm = null;
        if (sport.asksDistance() && isFilled(form.distanceKm())) {
            // Piu' lungo di quanto la pagina lascia scrivere non e' un numero da leggere: e' una
            // richiesta scritta a mano, e sulle cifre di un esponente setScale lavora per secondi.
            if (!TextLimits.fits(form.distanceKm(), TextLimits.PLANNED_DISTANCE_KM)) {
                return Parsed.rejected("planned.error.distance");
            }
            try {
                // A comma is what an Italian keyboard offers for a decimal point, and rejecting it
                // would be rejecting the athlete's own numbers.
                distanceKm = app.myono.dto.Decimals.parse(form.distanceKm())
                        .setScale(1, java.math.RoundingMode.HALF_UP);
            } catch (NumberFormatException notANumber) {
                return Parsed.rejected("planned.error.distance");
            }
            if (distanceKm.compareTo(SHORTEST_KM) < 0 || distanceKm.compareTo(LONGEST_KM) > 0) {
                return Parsed.rejected("planned.error.distance");
            }
        }

        Short durationMin = null;
        if (isFilled(form.durationMin())) {
            if (!TextLimits.fits(form.durationMin(), TextLimits.PLANNED_DURATION_MIN)) {
                return Parsed.rejected("planned.error.duration");
            }
            int minutes;
            try {
                minutes = Integer.parseInt(form.durationMin().strip());
            } catch (NumberFormatException notANumber) {
                return Parsed.rejected("planned.error.duration");
            }
            if (minutes < SHORTEST_MINUTES || minutes > LONGEST_MINUTES) {
                return Parsed.rejected("planned.error.duration");
            }
            durationMin = (short) minutes;
        }

        UUID planId = null;
        // La disciplina che la seduta ha già vale anche qui, come per lo sport sopra: una nuotata con la sua scheda,
        // salvata prima che il nuoto uscisse dall'app (12/12), non perde la scheda a ogni modifica.
        if ((sport.asksSchedule() || sport == alreadyStored) && isFilled(form.planId())) {
            try {
                planId = UUID.fromString(form.planId().strip());
            } catch (IllegalArgumentException notAnId) {
                return Parsed.rejected("planned.error.plan");
            }
            // Checked against this athlete's own routines, so an id from anywhere else is refused
            // rather than stored and then rendered as a name they never wrote (spec §7.6).
            Optional<TrainingPlanView> chosen = plans.find(userId, planId);
            if (chosen.isEmpty()) {
                return Parsed.rejected("planned.error.plan");
            }
            // Una corsa si lega a una scheda di corsa (V149, 09/10): la tendina mostra solo quelle del suo sport, e
            // una richiesta scritta a mano, o una pagina senza script, si ferma qui con la frase.
            if (chosen.get().sport() != sport) {
                return Parsed.rejected("planned.error.planSport");
            }
        }

        String note = isFilled(form.note()) ? form.note().strip() : null;
        if (note != null && note.length() > LONGEST_NOTE) {
            note = note.substring(0, LONGEST_NOTE);
        }

        Short stations = null;
        if (sport.asksStations() && isFilled(form.stations())) {
            int count;
            try {
                count = Integer.parseInt(form.stations().strip());
            } catch (NumberFormatException notANumber) {
                return Parsed.rejected("planned.error.stations");
            }
            if (count < 1 || count > MOST_STATIONS) {
                return Parsed.rejected("planned.error.stations");
            }
            stations = (short) count;
        }

        return new Parsed(day, time, sport, distanceKm, durationMin, planId, note, stations, sportName, null);
    }

    private static boolean isFilled(String value) {
        return value != null && !value.isBlank();
    }
}
