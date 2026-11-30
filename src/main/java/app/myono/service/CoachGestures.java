package app.myono.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

import app.myono.dto.AthleteEventView;
import app.myono.dto.ManualActivityForm;
import app.myono.dto.PlanCard;
import app.myono.dto.PlanExerciseView;
import app.myono.dto.PlannedSessionForm;
import app.myono.dto.PlannedSessionView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Il secondo giro dei gesti dell'app che il coach propone dalla chat (04/11, DA-FARE §54): spostare o rinominare una data
 * segnata, rimettere una seduta saltata o cambiarla, mettere in pausa, riprendere o chiudere un piano, scrivere un
 * allenamento fatto senza foto, e aggiungere, sostituire o togliere un esercizio di una scheda.
 *
 * <p>Una classe sua e non altre seicento righe in {@link CoachOperations}: le proposte di qui rifanno i gesti delle pagine
 * di calendario, piani e schede, e la conferma resta una sola - il lucchetto, la proposta viva e la sua chiusura stanno in
 * {@link CoachOperations#confirmPendingChange}, che per questi tipi chiama {@link #apply}.
 *
 * <p>Le regole sono quelle del primo giro: ogni proposta si scrive con «Sì» / «No» ({@link CoachPendingActions}), al sì
 * chiama il servizio che chiama la pagina - con la proprietà dentro la query - e si ricontrolla sul dato che la proposta
 * aveva visto. Niente si cancella (Luca, 04/11: eliminare piani, schede, attività, gare, note e infortuni resta a mano): un
 * piano si chiude e una data si sposta. L'esercizio tolto da una scheda è una modifica della scheda, come nella pagina.
 */
@Service
public class CoachGestures {

    /** Una data segnata spostata, rinominata o tolta: «Modifica» ed «Elimina» del foglio della data. */
    static final String EVENT_CHANGE = "EVENT_CHANGE";
    /** Una seduta saltata rimessa in programma («Rimetti»), o cambiata: la piega «Modifica» della seduta. */
    static final String SESSION_CHANGE = "SESSION_CHANGE";
    /** «Metti in pausa», «Riprendi», «Chiudi il piano». */
    static final String PLAN_CHANGE = "PLAN_CHANGE";
    /** Un allenamento scritto a mano: il foglio «Registra». */
    static final String MANUAL_WORKOUT = "MANUAL_WORKOUT";
    /** Un esercizio di una scheda aggiunto, sostituito per sempre o tolto. */
    static final String CARD_EXERCISE = "CARD_EXERCISE";

    /** Uno o più test sostituiti con la seduta normale della loro disciplina (07/11). */
    static final String TEST_REPLACE = "TEST_REPLACE";

    /** I tipi di questa classe, che la conferma le passa. */
    static final Set<String> TYPES = Set.of(EVENT_CHANGE, SESSION_CHANGE, PLAN_CHANGE, MANUAL_WORKOUT, CARD_EXERCISE,
            TEST_REPLACE);

    /** Quante serie al più il coach propone per un esercizio nuovo: oltre è un'altra scheda, non un'aggiunta. */
    static final int MOST_SETS = 6;
    /** Fin dove si cercano le sedute da cambiare. */
    static final int SESSIONS_AHEAD = 120;

    private final CoachPendingActions pending;
    private final ObjectMapper json;
    private final AthleteLanguage language;
    private final MessageSource messages;
    private final AthleteClock clock;
    private final AthleteEventService events;
    private final PlannedSessionService planned;
    private final TrainingPlanService cards;
    private final ManualActivityService manual;
    /** I piani: provider, perché sotto gli strumenti del coach non si dipende da chi sta sopra (il cerchio di {@code a3a3f44}). */
    private final ObjectProvider<PlanBookService> book;
    private final ObjectProvider<SchedulePlanService> schedulePlans;
    /** Chi riscrive un piano senza un test: provider, come i piani qui sopra. */
    private final ObjectProvider<PlanCalendar> calendar;

    public CoachGestures(CoachPendingActions pending, ObjectMapper json, AthleteLanguage language, MessageSource messages,
            AthleteClock clock, AthleteEventService events, PlannedSessionService planned, TrainingPlanService cards,
            ManualActivityService manual, ObjectProvider<PlanBookService> book,
            ObjectProvider<SchedulePlanService> schedulePlans) {
        this(pending, json, language, messages, clock, events, planned, cards, manual, book, schedulePlans, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public CoachGestures(CoachPendingActions pending, ObjectMapper json, AthleteLanguage language, MessageSource messages,
            AthleteClock clock, AthleteEventService events, PlannedSessionService planned, TrainingPlanService cards,
            ManualActivityService manual, ObjectProvider<PlanBookService> book,
            ObjectProvider<SchedulePlanService> schedulePlans, ObjectProvider<PlanCalendar> calendar) {
        this.calendar = calendar;
        this.pending = pending;
        this.json = json;
        this.language = language;
        this.messages = messages;
        this.clock = clock;
        this.events = events;
        this.planned = planned;
        this.cards = cards;
        this.manual = manual;
        this.book = book;
        this.schedulePlans = schedulePlans;
    }

    // ---------- una data segnata ----------

    /**
     * Propone di spostare, rinominare o togliere una data segnata - una gara, un test, un rientro - come il foglio della
     * data. Tutto quello che il coach non passa resta com'era: il tipo, lo sport, la nota, l'ora e la durata (un campo non
     * mandato cancellava, S-147). Il giorno nuovo è da oggi in poi. Togliere sì, dal 04/11 (Luca: <i>«Coach deve poter
     * togliere una data gara o evento tramite chat idem metterle, sempre chiedendo conferma a utente»</i>): il riepilogo
     * dice che il risultato di una gara se ne va con lei, come nella pagina (V115).
     *
     * <p>Un test spostato sul giorno di una seduta della sua disciplina lo dice nel riepilogo (13/11), e dal 14/11 fa uscire
     * dalla proposta dello stesso giro i passi che rende superflui ({@link #madeNeedless}).
     *
     * @param eventId l'id della data; uno sbagliato fa tornare quelle dei prossimi mesi con il loro id
     * @param isoDate il giorno nuovo, YYYY-MM-DD, o null per tenerlo
     * @param title   il nome nuovo, o null per tenerlo
     * @param remove  true per toglierla: allora giorno e nome non contano
     */
    public Map<String, Object> proposeEventChange(String eventId, String isoDate, String title, Boolean remove,
            ToolContext context) {
        UUID userId = CoachOperations.userIdFrom(context);
        Locale locale = localeFor(userId);
        LocalDate today = clock.today(userId);
        UUID id = parseId(eventId);
        AthleteEventView event = id == null ? null : events.view(userId, id, today).orElse(null);
        if (event == null) {
            return Map.of("status", "rejected", "reason", "unknown_date",
                    "dates", events.between(userId, today, today.plusYears(1)).stream()
                            .map(one -> Map.of("eventId", one.id().toString(), "date", one.eventOn().toString(),
                                    "title", one.title()))
                            .toList());
        }
        // Del passato si scrive solo com'è andata (04/11, Luca: «Si deve poter modificare solo cose di oggi e future non
        // cose passate (tranne i risultati delle gare e degli allenamenti e test)»): una data già passata non si sposta,
        // non si rinomina e non si toglie da qui.
        if (event.eventOn().isBefore(today)) {
            return Map.of("status", "rejected", "reason", "date_already_past",
                    "instruction", "A date already past is not changed: only its result, with proposeRaceResult.");
        }
        if (Boolean.TRUE.equals(remove)) {
            String kindName = message(locale, "event.kind." + event.kind().messageSuffix());
            String summary = message(locale, "chat.action.summary.eventRemove", kindName, event.title(),
                    CoachOperations.fullDay(event.eventOn(), locale));
            if (event.kind().canHaveAResult() && event.eventOn().equals(today)) {
                summary += " " + message(locale, "chat.action.summary.eventRemoveResult");
            }
            return store(userId, context, EVENT_CHANGE, new EventPayload(id, null, null, seen(event), true), summary);
        }
        LocalDate day = isoDate == null || isoDate.isBlank() ? event.eventOn() : parseDate(isoDate);
        if (day == null || (!day.equals(event.eventOn()) && day.isBefore(today))) {
            return Map.of("status", "rejected", "reason", "day_not_today_or_later");
        }
        String name = title == null || title.isBlank() ? event.title() : title.strip();
        if (name.length() > app.myono.dto.TextLimits.EVENT_TITLE) {
            return Map.of("status", "rejected", "reason", "title_too_long", "most", app.myono.dto.TextLimits.EVENT_TITLE);
        }
        if (day.equals(event.eventOn()) && name.equals(event.title())) {
            return Map.of("status", "rejected", "reason", "nothing_changes");
        }
        String kind = message(locale, "event.kind." + event.kind().messageSuffix());
        String summary = day.equals(event.eventOn())
                ? message(locale, "chat.action.summary.eventRename", kind, event.title(), name)
                : message(locale, "chat.action.summary.eventMove", kind, event.title(),
                        CoachOperations.fullDay(event.eventOn(), locale), CoachOperations.fullDay(day, locale));
        if (!day.equals(event.eventOn()) && !name.equals(event.title())) {
            summary += " " + message(locale, "chat.action.summary.eventRenameToo", name);
        }
        // Un test spostato sul giorno di una seduta della sua disciplina ne prende il posto, e la seduta si toglie (13/11): lo
        // dice la domanda, prima del «sì».
        java.util.function.Predicate<CoachPendingActions.Part> superseded = part -> false;
        if (event.kind() == app.myono.model.EventKind.TEST && !day.equals(event.eventOn())) {
            UUID conversationId = CoachOperations.conversationIdFrom(context);
            Set<UUID> replaces = ids(events.wouldReplace(userId, event.sport(), event.eventOn(), day));
            // Tranne quelle che questo stesso giro ha già chiesto di spostare su un altro giorno: al «sì» non sono più lì
            // (le parti si applicano nell'ordine in cui sono nate), e la domanda non dice una seduta tolta che resta.
            long replaced = replaces.size() - pending.unsaidParts(userId, conversationId).stream()
                    .map(part -> CoachOperations.sessionEditOf(part, json))
                    .filter(edit -> edit != null && "MOVE".equals(edit.op()) && replaces.contains(edit.sessionId())
                            && edit.day() != null && !day.equals(edit.day()))
                    .map(CoachOperations.WeekSessionEditPayload::sessionId).distinct().count();
            if (replaced > 0) {
                String sport = event.sport() == null ? message(locale, "chat.action.summary.anySport")
                        : message(locale, "sport." + event.sport().name().toLowerCase(Locale.ROOT));
                summary += " " + message(locale, "chat.action.summary.testReplaces", replaced, sport.toLowerCase(locale),
                        CoachOperations.fullDay(day, locale));
            }
            superseded = part -> madeNeedless(CoachOperations.sessionEditOf(part, json), event.sport(), day, replaces);
        }
        return store(userId, context, EVENT_CHANGE, new EventPayload(id, day.toString(), name, seen(event), false),
                summary, superseded);
    }

    /**
     * Un passo sulle sedute che un test spostato rende superfluo (14/11): annullare una seduta di cui il test prende il
     * posto - la toglie già lui - o aggiungere quel giorno una seduta della sua disciplina, che è lui. Luca: <i>«Inseriscilo
     * settimana prossima al posto di una seduta di corsa»</i>, <i>«La soglia»</i>; il modello ha proposto di spostare il
     * test, di annullare la soglia e di aggiungere una corsa da 5 km, e al «Sì»: <i>«Non ho applicato niente: questa non si
     * può più fare»</i>, perché il primo passo aveva tolto la seduta che il secondo cercava. <i>«È così difficile?»</i>.
     * La regola è una, per i due ordini in cui il modello può chiamare gli strumenti: qui per i passi nati prima del test
     * ({@link CoachPendingActions#propose(UUID, UUID, String, String, String, Instant, java.util.function.Predicate)}),
     * in {@link CoachOperations#proposePlannedSessionChange} per quelli nati dopo ({@link #testsMovedThisTurn}).
     */
    private static boolean madeNeedless(CoachOperations.WeekSessionEditPayload edit, SportType sport, LocalDate day,
            Set<UUID> replaces) {
        if (edit == null) {
            return false;
        }
        return switch (edit.op() == null ? "" : edit.op()) {
            case "CANCEL" -> edit.sessionId() != null && replaces.contains(edit.sessionId());
            case "ADD" -> sport != null && sport == edit.sport() && day.equals(edit.day());
            default -> false;
        };
    }

    /**
     * Un test che una proposta di questo stesso giro sposta: la sua disciplina, il giorno nuovo, e le sedute di cui lì prende
     * il posto ({@link AthleteEventService#wouldReplace}).
     */
    record TestMoved(SportType sport, LocalDate to, Set<UUID> replaces) {

        TestMoved {
            replaces = replaces == null ? null : java.util.Collections.unmodifiableSet(new java.util.HashSet<>(replaces));
        }
    }

    /**
     * I test con una disciplina che la proposta di questo giro, non ancora detta, sposta su un altro giorno. Li legge chi
     * propone un passo sulle sedute dopo ({@link CoachOperations#proposePlannedSessionChange}), per non chiedere una seconda
     * volta quello che lo spostamento fa già ({@link #madeNeedless}). Una parte che non si legge, una data che non c'è più o
     * un test senza disciplina - che non toglie niente - non contano.
     */
    List<TestMoved> testsMovedThisTurn(UUID userId, UUID conversationId) {
        List<TestMoved> moved = new java.util.ArrayList<>();
        LocalDate today = null;
        for (CoachPendingActions.Part part : pending.unsaidParts(userId, conversationId)) {
            if (!EVENT_CHANGE.equals(part.type())) {
                continue;
            }
            try {
                EventPayload payload = json.readValue(part.payload(), EventPayload.class);
                LocalDate to = payload.remove() || payload.isoDay() == null ? null : parseDate(payload.isoDay());
                if (to == null || payload.eventId() == null) {
                    continue;
                }
                today = today == null ? clock.today(userId) : today;
                AthleteEventView event = events.view(userId, payload.eventId(), today).orElse(null);
                if (event != null && event.kind() == app.myono.model.EventKind.TEST && event.sport() != null
                        && !to.equals(event.eventOn())) {
                    moved.add(new TestMoved(event.sport(), to,
                            ids(events.wouldReplace(userId, event.sport(), event.eventOn(), to))));
                }
            } catch (JacksonException unreadable) {
                // Una parte che non si legge non sposta niente.
            }
        }
        return moved;
    }

    private static Set<UUID> ids(List<app.myono.model.PlannedSession> sessions) {
        return sessions.stream().map(app.myono.model.PlannedSession::getId).collect(java.util.stream.Collectors.toSet());
    }

    /** La data come la proposta l'ha vista: tutto tranne i giorni che mancano, che cambiano da soli a mezzanotte. */
    private static String seen(AthleteEventView event) {
        return String.join("|", String.valueOf(event.eventOn()), String.valueOf(event.kind()), event.title(),
                String.valueOf(event.note()), String.valueOf(event.sport()), String.valueOf(event.startsAt()),
                String.valueOf(event.expectedMinutes()));
    }

    /** La data da cambiare o togliere, come resta mentre l'atleta decide. */
    public record EventPayload(UUID eventId, String isoDay, String title, String seen, boolean remove) {
    }

    private Map<String, Object> applyEvent(UUID userId, String document) throws JacksonException {
        EventPayload payload = json.readValue(document, EventPayload.class);
        AthleteEventView event = payload.eventId() == null ? null
                : events.view(userId, payload.eventId(), clock.today(userId)).orElse(null);
        if (event == null || !seen(event).equals(payload.seen())) {
            return notApplied("date_changed");
        }
        if (payload.remove()) {
            return events.remove(userId, event.id()) ? applied("event_removed") : notApplied("date_changed");
        }
        LocalDate day = payload.isoDay() == null ? null : parseDate(payload.isoDay());
        if (day == null) {
            return notApplied("invalid_stored_proposal");
        }
        // Con l'id: la chat mette sotto «Fatto» il bottone che apre il foglio di questa data, per correggerla (04/11).
        return events.change(userId, event.id(), day, event.kind(), payload.title(), event.note(), event.sport(),
                event.startsAt(), event.expectedMinutes()) == AthleteEventService.Change.CHANGED
                        ? Map.of("status", "applied", "action", "event_changed", "eventId", event.id())
                        : notApplied("date_changed");
    }

    // ---------- dei test, sostituiti ----------

    /**
     * Propone di sostituire uno o più test - di un piano o segnati a mano - con le sedute normali della loro disciplina, con un
     * solo sì (Luca, 07/11: per «sostituisci le due sedute con allenamento normale della stessa disciplina» la chat ha chiesto
     * cinque messaggi, e il test dei 5 km non lo sapeva cambiare affatto). Al sì, {@link PlanCalendar#replaceTests}: tutti o
     * nessuno.
     *
     * @param eventIds gli id delle date «Test»; uno sbagliato fa tornare i test dei prossimi mesi con il loro id
     */
    public Map<String, Object> proposeTestReplacement(List<String> eventIds, ToolContext context) {
        UUID userId = CoachOperations.userIdFrom(context);
        Locale locale = localeFor(userId);
        LocalDate today = clock.today(userId);
        List<UUID> ids = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        for (String raw : eventIds == null ? List.<String>of() : eventIds) {
            UUID id = parseId(raw);
            AthleteEventView test = id == null ? null : events.view(userId, id, today).orElse(null);
            if (test == null || test.kind() != app.myono.model.EventKind.TEST || test.eventOn().isBefore(today)) {
                return Map.of("status", "rejected", "reason", "unknown_test",
                        "tests", events.between(userId, today, today.plusYears(1)).stream()
                                .filter(one -> one.kind() == app.myono.model.EventKind.TEST)
                                .map(one -> Map.of("eventId", one.id().toString(), "date", one.eventOn().toString(),
                                        "title", one.title()))
                                .toList());
            }
            if (!ids.contains(id)) {
                ids.add(id);
                String sport = test.sport() == null ? message(locale, "chat.action.summary.testReplace.same")
                        : message(locale, "sport." + test.sport().name().toLowerCase(Locale.ROOT));
                lines.add(message(locale, "chat.action.summary.testReplace", test.title(),
                        CoachOperations.fullDay(test.eventOn(), locale), sport));
            }
        }
        if (ids.isEmpty()) {
            return Map.of("status", "rejected", "reason", "no_test");
        }
        return store(userId, context, TEST_REPLACE, new TestReplacePayload(ids), String.join(" ", lines));
    }

    /** I test da sostituire, come restano mentre l'atleta decide. */
    public record TestReplacePayload(List<UUID> eventIds) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public TestReplacePayload {
            eventIds = eventIds == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(eventIds));
        }
    }

    private Map<String, Object> applyTests(UUID userId, String document) throws JacksonException {
        TestReplacePayload payload = json.readValue(document, TestReplacePayload.class);
        PlanCalendar plans = calendar == null ? null : calendar.getIfAvailable();
        if (plans == null || payload.eventIds() == null || payload.eventIds().isEmpty()) {
            return notApplied("invalid_stored_proposal");
        }
        return plans.replaceTests(userId, payload.eventIds(), localeFor(userId)) > 0 ? applied("tests_replaced")
                : notApplied("test_changed");
    }

    // ---------- una seduta ----------

    /**
     * Propone di rimettere in programma una seduta saltata di oggi o dei giorni dopo ({@code REOPEN}, «Rimetti»; del
     * passato no, dal 04/11), o di cambiare una seduta da fare
     * ({@code UPDATE}: i km, i minuti, l'ora, e il giorno quando è oltre la settimana dopo) come la piega «Modifica». Lo
     * sport, la scheda, la nota e le stazioni restano: il modulo li rimanda com'erano. Uno spostamento dentro questa
     * settimana o la prossima resta di {@code proposePlannedSessionChange}, che guarda le regole della settimana.
     *
     * @param sessionId l'id della seduta; uno sbagliato fa tornare le sedute che si possono rimettere o cambiare
     * @param action    REOPEN o UPDATE
     */
    public Map<String, Object> proposeSessionChange(String sessionId, String action, String isoDate, String time,
            String distanceKm, Integer durationMin, ToolContext context) {
        UUID userId = CoachOperations.userIdFrom(context);
        Locale locale = localeFor(userId);
        LocalDate today = clock.today(userId);
        boolean reopen = "REOPEN".equalsIgnoreCase(action == null ? "" : action.strip());
        if (!reopen && !"UPDATE".equalsIgnoreCase(action == null ? "" : action.strip())) {
            return Map.of("status", "rejected", "reason", "action_must_be_REOPEN_or_UPDATE");
        }
        // Solo da oggi in poi, anche per rimetterne una saltata (04/11, la regola del passato): una seduta di ieri è andata.
        List<PlannedSessionView> around = planned.plannedBetween(userId, today, today.plusDays(SESSIONS_AHEAD));
        UUID id = parseId(sessionId);
        PlannedStatus wanted = reopen ? PlannedStatus.SKIPPED : PlannedStatus.PLANNED;
        PlannedSessionView session = around.stream().filter(one -> one.id().equals(id) && one.status() == wanted)
                .findFirst().orElse(null);
        if (session == null) {
            return Map.of("status", "rejected", "reason", reopen ? "not_a_skipped_session" : "not_an_open_session",
                    "sessions", around.stream().filter(one -> one.status() == wanted).limit(20)
                            .map(one -> Map.of("sessionId", one.id().toString(), "date", one.plannedOn().toString(),
                                    "sport", one.sport().name()))
                            .toList());
        }
        if (reopen) {
            return store(userId, context, SESSION_CHANGE, new SessionPayload(id, seen(session), null),
                    message(locale, "chat.action.summary.sessionReopen", sessionLabel(session, locale),
                            CoachOperations.dayLabel(session.plannedOn(), locale)));
        }
        LocalDate day = isoDate == null || isoDate.isBlank() ? session.plannedOn() : parseDate(isoDate);
        if (day == null || day.isBefore(today)) {
            return Map.of("status", "rejected", "reason", "day_not_today_or_later");
        }
        if (!day.equals(session.plannedOn())
                && !day.isAfter(PlannedSessionService.lastMovableDay(today))) {
            return Map.of("status", "rejected", "reason", "move_within_two_weeks",
                    "instruction", "Within this week and next, move it with proposePlannedSessionChange MOVE.");
        }
        PlannedSessionForm form = new PlannedSessionForm(day.toString(),
                time == null || time.isBlank() ? text(session.plannedAt()) : time.strip(), session.sport().name(),
                distanceKm == null || distanceKm.isBlank() ? text(session.distanceKm()) : distanceKm.strip(),
                durationMin == null ? text(session.durationMin()) : durationMin.toString(),
                text(session.planId()), session.note(), text(session.stations()));
        if (form.equals(asForm(session))) {
            return Map.of("status", "rejected", "reason", "nothing_changes");
        }
        return store(userId, context, SESSION_CHANGE, new SessionPayload(id, seen(session), form),
                message(locale, "chat.action.summary.sessionUpdate", sessionLabel(session, locale),
                        CoachOperations.dayLabel(session.plannedOn(), locale), described(form, locale)));
    }

    /**
     * La seduta come la rimanda il suo modulo, senza cambiare niente: il confronto che dice «non cambia niente», e quello che
     * dice alla carta della chat quali campi cambiano ({@link ProposalCards}).
     */
    static PlannedSessionForm asForm(PlannedSessionView session) {
        return new PlannedSessionForm(session.plannedOn().toString(), text(session.plannedAt()), session.sport().name(),
                text(session.distanceKm()), text(session.durationMin()), text(session.planId()), session.note(),
                text(session.stations()));
    }

    /** «sabato 21/11, 10 km, 50 minuti, alle 07:00»: la seduta come diventa. */
    private String described(PlannedSessionForm form, Locale locale) {
        StringBuilder out = new StringBuilder(CoachOperations.dayLabel(LocalDate.parse(form.day()), locale));
        if (form.distanceKm() != null) {
            out.append(", ").append(form.distanceKm()).append(" km");
        }
        if (form.durationMin() != null) {
            out.append(", ").append(message(locale, "chat.action.summary.minutes", form.durationMin()));
        }
        if (form.time() != null) {
            out.append(", ").append(message(locale, "chat.action.summary.at", form.time()));
        }
        return out.toString();
    }

    /** La seduta come la proposta l'ha vista: al sì, una cambiata dalla pagina nel frattempo non si riscrive. */
    private static String seen(PlannedSessionView session) {
        return String.join("|", asForm(session).toString(), String.valueOf(session.status()));
    }

    /** La seduta, come l'ha vista, e il modulo che la cambia: null per «Rimetti». */
    public record SessionPayload(UUID sessionId, String seen, PlannedSessionForm form) {
    }

    private Map<String, Object> applySession(UUID userId, String document) throws JacksonException {
        SessionPayload payload = json.readValue(document, SessionPayload.class);
        LocalDate today = clock.today(userId);
        PlannedSessionView session = payload.sessionId() == null ? null
                : planned.plannedBetween(userId, today, today.plusDays(SESSIONS_AHEAD))
                        .stream().filter(one -> one.id().equals(payload.sessionId())).findFirst().orElse(null);
        if (session == null || !seen(session).equals(payload.seen())) {
            return notApplied("session_changed");
        }
        if (payload.form() == null) {
            String refused = planned.reopen(userId, session.id());
            return refused == null ? applied("session_reopened") : notApplied(refused);
        }
        // Il giorno lo sceglie il coach, non le mani dell'atleta: una riscrittura del piano lo può rifare.
        String refused = planned.update(userId, session.id(), payload.form(), false);
        return refused == null ? applied("session_updated") : notApplied(refused);
    }

    // ---------- un piano ----------

    /**
     * Propone di mettere in pausa, riprendere o chiudere un piano aperto, come i bottoni della sua pagina. La pausa e la
     * ripresa sono dei piani fatti di schede ({@link SchedulePlanService#pause}); la chiusura di tutti
     * ({@link PlanBookService#close}), e toglie dal calendario le sedute ancora da fare: il riepilogo lo dice.
     *
     * @param planId l'id del piano; uno sbagliato fa tornare i piani aperti con il loro id
     * @param action PAUSE, RESUME o CLOSE
     */
    public Map<String, Object> proposePlanChange(String planId, String action, ToolContext context) {
        UUID userId = CoachOperations.userIdFrom(context);
        Locale locale = localeFor(userId);
        String what = action == null ? "" : action.strip().toUpperCase(Locale.ROOT);
        if (!Set.of("PAUSE", "RESUME", "CLOSE").contains(what)) {
            return Map.of("status", "rejected", "reason", "action_must_be_PAUSE_RESUME_or_CLOSE");
        }
        List<PlanCard> open = book.getObject().book(userId, 0, locale).open();
        UUID id = parseId(planId);
        PlanCard plan = open.stream().filter(one -> one.id().equals(id)).findFirst().orElse(null);
        if (plan == null) {
            return Map.of("status", "rejected", "reason", "not_an_open_plan", "openPlans", open.stream()
                    .map(one -> Map.of("planId", one.id().toString(), "title", one.title(),
                            "paused", one.paused(), "canPause", one.ofSchedules()))
                    .toList());
        }
        if (!"CLOSE".equals(what) && !plan.ofSchedules()) {
            return Map.of("status", "rejected", "reason", "only_a_plan_of_schedules_pauses",
                    "instruction", "This plan cannot pause: it can only be closed.");
        }
        if ("PAUSE".equals(what) == plan.paused() && !"CLOSE".equals(what)) {
            return Map.of("status", "rejected", "reason", plan.paused() ? "already_paused" : "not_paused");
        }
        return store(userId, context, PLAN_CHANGE, new PlanPayload(id, what, plan.paused()),
                message(locale, switch (what) {
                    case "PAUSE" -> "chat.action.summary.planPause";
                    case "RESUME" -> "chat.action.summary.planResume";
                    default -> "chat.action.summary.planClose";
                }, plan.title()));
    }

    /** Il piano, il gesto, e se era in pausa quando la proposta l'ha visto. */
    public record PlanPayload(UUID planId, String action, boolean paused) {
    }

    private Map<String, Object> applyPlan(UUID userId, String document) throws JacksonException {
        PlanPayload payload = json.readValue(document, PlanPayload.class);
        if (payload.planId() == null || payload.action() == null) {
            return notApplied("invalid_stored_proposal");
        }
        boolean done = switch (payload.action()) {
            case "PAUSE" -> schedulePlans.getObject().pause(userId, payload.planId());
            case "RESUME" -> schedulePlans.getObject().resume(userId, payload.planId());
            case "CLOSE" -> book.getObject().close(userId, payload.planId());
            default -> false;
        };
        return done ? applied("plan_" + payload.action().toLowerCase(Locale.ROOT)) : notApplied("plan_changed");
    }

    // ---------- un allenamento scritto a mano ----------

    /**
     * Propone un allenamento scritto senza foto, fatto oggi o in uno dei {@link ManualActivityService#DAYS_BACK}
     * giorni prima: il foglio «Registra» ({@link ManualActivityService#record}), che lo scrive adesso per oggi e
     * a mezzogiorno per un giorno passato, calcola passo, calorie e carico, chiude la seduta in programma di quel giorno e
     * lo unisce a quello di un dispositivo se è lo stesso. Come la pesata, i numeri sono dell'atleta: la durata e i km
     * devono stare nel messaggio di questo turno, in cifre.
     *
     * <p><b>Il giorno lo passa il modello come data, e lo controlla Java</b> (15/11, Luca: <i>«Il coach deve poter
     * registrare allenamenti fino a 7 giorni passati, e se non può [...] deve dire specificatamente "posso caricare
     * allenamenti solo fino a 7 giorni fa"»</i>): fino al 15/11 lo strumento scriveva solo oggi, e «ieri ho fatto 10 km»
     * finiva su oggi. Un giorno più vecchio o nel futuro torna rifiutato con la frase del server in {@code tellThem}, da
     * dire così com'è: la frase non la improvvisa il modello.
     *
     * @param sport           la disciplina
     * @param isoDay          il giorno, YYYY-MM-DD, nel fuso dell'atleta; null è oggi
     * @param km              i km, per una disciplina a distanza
     * @param durationSeconds la durata, in secondi
     * @param description     cosa ha fatto, per «Altro»
     */
    public Map<String, Object> proposeManualWorkout(String sport, String isoDay, String km, Integer durationSeconds,
            String description, ToolContext context) {
        UUID userId = CoachOperations.userIdFrom(context);
        Locale locale = localeFor(userId);
        SportType type = sport == null ? null : SportType.normalize(sport.strip());
        if (type == null || !ManualActivityService.recordable().contains(type)) {
            return Map.of("status", "rejected", "reason", "sport_not_recordable");
        }
        LocalDate today = clock.today(userId);
        LocalDate day = isoDay == null || isoDay.isBlank() ? today : parseDay(isoDay);
        if (day == null) {
            return Map.of("status", "rejected", "reason", "day_unreadable", "instruction", "Pass the day as YYYY-MM-DD.");
        }
        if (day.isAfter(today)) {
            return refusedWith("day_ahead", message(locale, "chat.manualWorkout.dayAhead",
                    ManualActivityService.DAYS_BACK), context);
        }
        if (day.isBefore(today.minusDays(ManualActivityService.DAYS_BACK))) {
            return refusedWith("too_far_back", message(locale, "chat.manualWorkout.tooFarBack",
                    ManualActivityService.DAYS_BACK), context);
        }
        if (durationSeconds == null || durationSeconds <= 0) {
            return Map.of("status", "rejected", "reason", "duration_required");
        }
        String message = CoachOperations.currentMessageOrNull(context);
        if (!durationSaid(durationSeconds, message)) {
            return Map.of("status", "rejected", "reason", "duration_not_in_their_message",
                    "instruction", "Only a workout the athlete wrote in this message, with its time in figures.");
        }
        BigDecimal distance = null;
        if (type.isDistanceBased()) {
            try {
                distance = app.myono.dto.Decimals.parse(km == null ? "" : km.strip());
            } catch (NumberFormatException notANumber) {
                return Map.of("status", "rejected", "reason", "distance_required");
            }
            if (!CoachOperations.saidInFigures(distance, message)) {
                return Map.of("status", "rejected", "reason", "distance_not_in_their_message");
            }
        }
        BigDecimal whole = distance == null ? null : distance.setScale(0, java.math.RoundingMode.DOWN);
        // Oggi senza «Quando», come il foglio di prima; un giorno passato come «Altro giorno» con la sua data.
        boolean past = day.isBefore(today);
        ManualActivityForm form = new ManualActivityForm(type.name(),
                whole == null ? null : whole.toPlainString(),
                distance == null ? null : distance.subtract(whole).movePointRight(3)
                        .setScale(0, java.math.RoundingMode.HALF_UP).toPlainString(),
                String.valueOf(durationSeconds / 3600), String.valueOf(durationSeconds % 3600 / 60),
                String.valueOf(durationSeconds % 60), List.of(), description,
                past ? ManualActivityForm.ANOTHER_DAY : null, past ? day.toString() : null);
        String what = message(locale, "sport." + type.name().toLowerCase(Locale.ROOT))
                + (distance == null ? "" : " " + distance.stripTrailingZeros().toPlainString() + " km")
                + ", " + Durations.asWritten(durationSeconds);
        String summary = message(locale, "chat.action.summary.manualWorkout",
                DaysInWords.phrase(day, today, language.of(userId)), what);
        // Lo stesso sport già scritto quel giorno (revisione del 15/11): detto prima del «sì», non rifiutato.
        String already = manual.sameSportOn(userId, type, day).map(found -> labelOf(found, locale)).orElse(null);
        if (already != null) {
            summary = summary + " " + message(locale, "chat.action.summary.manualWorkout.already", already);
        }
        Map<String, Object> proposed = store(userId, context, MANUAL_WORKOUT, new ManualPayload(form, today.toString()),
                summary);
        if (already == null) {
            return proposed;
        }
        Map<String, Object> told = new java.util.LinkedHashMap<>(proposed);
        told.put("alreadyThatDay", already);
        return told;
    }

    /**
     * Un rifiuto con la frase che l'atleta deve leggere (15/11): al modello in {@code tellThem}, da dire com'è, e nella
     * lista del turno ({@link CoachTools#mustSay}), così la chat la aggiunge se il modello la riscrive a modo suo.
     */
    private static Map<String, Object> refusedWith(String reason, String sentence, ToolContext context) {
        CoachTools.mustSay(context, sentence);
        return Map.of("status", "rejected", "reason", reason, "tellThem", sentence, "instruction", SAY_IT_AS_IT_IS);
    }

    /** Al modello, accanto alla frase di un rifiuto: dirla com'è, senza aggiungere un altro modo per scriverlo. */
    private static final String SAY_IT_AS_IT_IS = "Tell the athlete the tellThem sentence as it is.";

    /** «Corsa 10,0 km, 50:00»: la disciplina, i km quando ci sono, la durata quando c'è. */
    private String labelOf(app.myono.model.Activity found, Locale locale) {
        StringBuilder label = new StringBuilder(message(locale,
                "sport." + SportType.normalize(found.getSportType()).name().toLowerCase(Locale.ROOT)));
        if (found.getDistanceMeters() != null && found.getDistanceMeters().signum() > 0) {
            label.append(' ').append(String.format(locale, "%.1f", found.getDistanceMeters().doubleValue() / 1000))
                    .append(" km");
        }
        if (found.getDurationSeconds() != null && found.getDurationSeconds() > 0) {
            label.append(", ").append(Durations.asWritten(found.getDurationSeconds()));
        }
        return label.toString();
    }

    private static LocalDate parseDay(String raw) {
        try {
            return LocalDate.parse(raw.strip());
        } catch (java.time.format.DateTimeParseException notADate) {
            return null;
        }
    }

    /** «50:12», «1:05:00», «45 minuti», «1h05», «un'ora e 5»: la durata scritta in un modo che dice questi secondi. */
    static boolean durationSaid(int seconds, String message) {
        if (message == null) {
            return false;
        }
        Matcher clockTime = A_CLOCK.matcher(message);
        while (clockTime.find()) {
            int a = Integer.parseInt(clockTime.group(1));
            int b = Integer.parseInt(clockTime.group(2));
            Integer c = clockTime.group(3) == null ? null : Integer.parseInt(clockTime.group(3));
            if (c != null ? a * 3600 + b * 60 + c == seconds : a * 60 + b == seconds || a * 3600 + b * 60 == seconds) {
                return true;
            }
        }
        if (seconds % 60 != 0) {
            return false;
        }
        int minutes = seconds / 60;
        List<Integer> figures = A_NUMBER.matcher(message).results().map(found -> Integer.parseInt(found.group()))
                .toList();
        if (figures.contains(minutes)) {
            return true;
        }
        int hours = minutes / 60;
        int rest = minutes % 60;
        boolean saidHours = hours == 1 ? figures.contains(1) || ONE_HOUR.matcher(message).find() : figures.contains(hours);
        return hours > 0 && saidHours && (rest == 0 || figures.contains(rest));
    }

    private static final Pattern A_CLOCK = Pattern.compile("(\\d{1,2})[:.](\\d{2})(?:[:.](\\d{2}))?");
    private static final Pattern A_NUMBER = Pattern.compile("\\d{1,3}");
    private static final Pattern ONE_HOUR = Pattern.compile("(?i)\\b(un'ora|un ora|one hour|an hour)\\b");

    /**
     * Il modulo del foglio, con il giorno dell'allenamento, e il giorno della proposta: il sì del giorno dopo non scrive
     * un allenamento di «oggi» sul giorno dopo, e non sposta di un giorno il conto dei sette.
     */
    public record ManualPayload(ManualActivityForm form, String isoDay) {
    }

    /**
     * Il sì: scritto con il foglio, e la conferma che dice in che settimana è andato (15/11) - «Adesso conta nella tua
     * settimana» o «È registrato nella settimana scorsa», una risposta per caso ({@code CoachActionTurns}).
     */
    private Map<String, Object> applyManual(UUID userId, String document) throws JacksonException {
        ManualPayload payload = json.readValue(document, ManualPayload.class);
        if (payload.form() == null || !clock.today(userId).toString().equals(payload.isoDay())) {
            return notApplied("day_changed");
        }
        ManualActivityService.Recorded recorded = manual.record(userId, payload.form());
        if (!recorded.isSaved()) {
            return notApplied(recorded.errorKey());
        }
        return applied(recorded.lastWeek() ? "manual_workout_saved_last_week" : "manual_workout_saved");
    }

    // ---------- un esercizio di una scheda ----------

    /**
     * Propone di aggiungere ({@code ADD}), sostituire per sempre ({@code REPLACE}) o togliere ({@code REMOVE}) un esercizio
     * di una scheda, come la pagina della scheda. Aggiunto, prende il nome del catalogo se lo riconosce, le serie e le
     * ripetizioni dette, i carichi dell'ultima volta e il recupero delle ripetizioni
     * ({@link TrainingPlanService#addNamedExercise}); sostituito, i carichi dell'ultima volta del nuovo
     * ({@link TrainingPlanService#replaceForGood}). Tolto, le sedute fatte restano nello storico.
     *
     * @param planId       l'id della scheda
     * @param action       ADD, REPLACE o REMOVE
     * @param exerciseName l'esercizio com'è sulla scheda, per REPLACE e REMOVE
     * @param newName      l'esercizio nuovo, per ADD e REPLACE
     * @param sets         le serie, per ADD
     * @param reps         le ripetizioni di ogni serie, per ADD: «10», «8-10»
     */
    public Map<String, Object> proposeCardExercise(String planId, String action, String exerciseName, String newName,
            Integer sets, String reps, ToolContext context) {
        UUID userId = CoachOperations.userIdFrom(context);
        Locale locale = localeFor(userId);
        String what = action == null ? "" : action.strip().toUpperCase(Locale.ROOT);
        if (!Set.of("ADD", "REPLACE", "REMOVE").contains(what)) {
            return Map.of("status", "rejected", "reason", "action_must_be_ADD_REPLACE_or_REMOVE");
        }
        UUID id = parseId(planId);
        TrainingPlanView card = id == null ? null : cards.find(userId, id).orElse(null);
        if (card == null) {
            return Map.of("status", "rejected", "reason", "unknown_schedule");
        }
        String name = newName == null ? "" : newName.strip();
        if (!"REMOVE".equals(what) && (name.isEmpty() || name.length() > app.myono.dto.TextLimits.EXERCISE_NAME)) {
            return Map.of("status", "rejected", "reason", "new_name_required");
        }
        if ("ADD".equals(what)) {
            if (card.exercises().size() >= WorkoutSessionService.MAX_EXERCISES_PER_SESSION) {
                return Map.of("status", "rejected", "reason", "schedule_full");
            }
            String written = reps == null ? "" : reps.strip();
            if (sets == null || sets < 1 || sets > MOST_SETS || written.isEmpty()
                    || written.length() > app.myono.dto.TextLimits.SET_REPS) {
                return Map.of("status", "rejected", "reason", "sets_and_reps_required", "mostSets", MOST_SETS);
            }
            return store(userId, context, CARD_EXERCISE,
                    new ExercisePayload(id, what, null, null, name, sets, written, card.exercises().size()),
                    message(locale, "chat.action.summary.exerciseAdd", name, sets, written, card.name()));
        }
        String wanted = exerciseName == null ? "" : exerciseName.strip();
        PlanExerciseView exercise = card.exercises().stream().filter(one -> one.name().equalsIgnoreCase(wanted))
                .findFirst().orElse(null);
        if (exercise == null) {
            return Map.of("status", "rejected", "reason", "unknown_exercise",
                    "exercises", card.exercises().stream().map(PlanExerciseView::name).toList());
        }
        String summary = "REMOVE".equals(what)
                ? message(locale, "chat.action.summary.exerciseRemove", exercise.name(), card.name())
                : message(locale, "chat.action.summary.exerciseReplace", exercise.name(), name, card.name());
        return store(userId, context, CARD_EXERCISE, new ExercisePayload(id, what, exercise.id(), exercise.name(),
                "REMOVE".equals(what) ? null : name, null, null, card.exercises().size()), summary);
    }

    /** L'esercizio, il gesto, e la scheda come la proposta l'ha vista: quanti esercizi aveva, e il nome di quello toccato. */
    public record ExercisePayload(UUID planId, String action, UUID exerciseId, String nameSeen, String newName,
            Integer sets, String reps, int exercisesSeen) {
    }

    private Map<String, Object> applyExercise(UUID userId, String document) throws JacksonException {
        ExercisePayload payload = json.readValue(document, ExercisePayload.class);
        TrainingPlanView card = payload.planId() == null ? null : cards.find(userId, payload.planId()).orElse(null);
        if (card == null || card.exercises().size() != payload.exercisesSeen()) {
            return notApplied("schedule_changed");
        }
        if ("ADD".equals(payload.action())) {
            return cards.addNamedExercise(userId, card.id(), payload.newName(),
                    payload.sets() == null ? 0 : payload.sets(), payload.reps()).isPresent()
                            ? applied("exercise_added") : notApplied("schedule_changed");
        }
        boolean asSeen = card.exercises().stream().anyMatch(one -> one.id().equals(payload.exerciseId())
                && one.name().equals(payload.nameSeen()));
        if (!asSeen) {
            return notApplied("schedule_changed");
        }
        if ("REMOVE".equals(payload.action())) {
            cards.removeExercise(userId, card.id(), payload.exerciseId());
            return applied("exercise_removed");
        }
        return cards.replaceForGood(userId, card.id(), payload.exerciseId(), payload.newName(), null,
                language.of(userId).toLocale().getLanguage())
                        ? applied("exercise_replaced") : notApplied("schedule_changed");
    }

    // ---------- la conferma ----------

    /**
     * Il sì a una proposta di questa classe, sotto il lucchetto di {@link CoachOperations#confirmPendingChange}: ogni
     * gesto si ricontrolla sul dato che la proposta aveva visto, e scrive con il servizio della pagina.
     */
    Map<String, Object> apply(String type, UUID userId, String document) throws JacksonException {
        return switch (type) {
            case EVENT_CHANGE -> applyEvent(userId, document);
            case SESSION_CHANGE -> applySession(userId, document);
            case PLAN_CHANGE -> applyPlan(userId, document);
            case MANUAL_WORKOUT -> applyManual(userId, document);
            case CARD_EXERCISE -> applyExercise(userId, document);
            case TEST_REPLACE -> applyTests(userId, document);
            default -> notApplied("unknown_action");
        };
    }

    private Map<String, Object> store(UUID userId, ToolContext context, String type, Object payload, String summary) {
        return store(userId, context, type, payload, summary, part -> false);
    }

    /** La stessa, per una proposta che rende superflue altre parti dello stesso giro ({@link #madeNeedless}). */
    private Map<String, Object> store(UUID userId, ToolContext context, String type, Object payload, String summary,
            java.util.function.Predicate<CoachPendingActions.Part> superseded) {
        final String document;
        try {
            document = json.writeValueAsString(payload);
        } catch (JacksonException impossible) {
            return Map.of("status", "not_created", "reason", "proposal_serialization_failed");
        }
        CoachPendingActions.Proposed proposed = pending.propose(userId, CoachOperations.conversationIdFrom(context), type,
                document, summary, Instant.now(), superseded);
        return Map.of("status", proposed.stored() ? "confirmation_required" : "pending_proposal_exists",
                "summary", proposed.pending().summary(),
                "expiresAt", proposed.pending().expiresAt().toString());
    }

    private static Map<String, Object> applied(String action) {
        return Map.of("status", "applied", "action", action);
    }

    private static Map<String, Object> notApplied(String reason) {
        return Map.of("status", "not_applied", "reason", reason == null ? "refused" : reason);
    }

    /** «Corsa 8 km»: la disciplina, e i km quando ne ha. */
    private String sessionLabel(PlannedSessionView session, Locale locale) {
        String label = message(locale, "sport." + session.sport().name().toLowerCase(Locale.ROOT));
        return session.distanceKm() == null ? label
                : label + " " + session.distanceKm().stripTrailingZeros().toPlainString() + " km";
    }

    private static String text(Object value) {
        if (value instanceof BigDecimal decimal) {
            return decimal.stripTrailingZeros().toPlainString();
        }
        if (value instanceof LocalTime time) {
            return time.toString();
        }
        return value == null ? null : value.toString();
    }

    private Locale localeFor(UUID userId) {
        return language.of(userId).toLocale();
    }

    private String message(Locale locale, String key, Object... arguments) {
        return messages.getMessage(key, arguments, locale);
    }

    private static UUID parseId(String raw) {
        try {
            return raw == null ? null : UUID.fromString(raw.strip());
        } catch (RuntimeException notAnId) {
            return null;
        }
    }

    private static LocalDate parseDate(String raw) {
        try {
            return LocalDate.parse(raw.strip());
        } catch (RuntimeException notADate) {
            return null;
        }
    }
}
