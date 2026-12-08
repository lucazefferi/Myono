package app.myono.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

import app.myono.dto.AdaptedWeek;
import app.myono.dto.AthleteEventView;
import app.myono.dto.PlannedSessionView;
import app.myono.dto.ProposalCard;
import app.myono.model.AppSection;
import app.myono.model.EventKind;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.model.SupportedLanguage;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * La carta di una proposta del coach in chat (16/11, Luca, con le catture della vetrina: <i>«voglio che il coach in chat
 * risponda come in questi screenshot [...] le sedute che sposta e che modifica, e allo stesso modo deve mostrare
 * un'anteprima del box di riorganizzazione settimanale facendo vedere con le linee [...] E sempre con un rimando link alla
 * sezione apposita»</i>).
 *
 * <p>Una responsabilità sola: leggere la proposta conservata - i suoi passi, il suo contenuto - e scriverne le righe. Le
 * righe e i valori li scrive Java dai passi salvati e dalle sedute come sono adesso; il modello non ci entra, e nessun
 * numero è suo. Solo le proposte che toccano sedute o date hanno una carta: le altre (obiettivi, note, pesate, schede)
 * restano la frase del riepilogo, com'erano.
 *
 * <p>La carta prende il posto del primo paragrafo del riepilogo nel fumetto ({@link #placed}): quello che nomina le sedute.
 * Il messaggio salvato non cambia - è lui che dice che la proposta è stata detta ({@link CoachPendingActions#spokenSince}),
 * ed è lui che il modello rilegge -; cambia come la chat lo disegna.
 */
@Service
public class ProposalCards {

    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("d/MM", Locale.ROOT);

    private final PlannedSessionService planned;
    private final AthleteEventService events;
    private final ObjectProvider<AdaptedWeekService> weeks;
    private final CoachReplyRenderer renderer;
    private final MessageSource messages;
    private final ObjectMapper json;
    private final AthleteClock clock;
    private final app.myono.repository.PainReportRepository pains;
    private final HistoryAndRecordsService history;

    public ProposalCards(PlannedSessionService planned, AthleteEventService events,
            ObjectProvider<AdaptedWeekService> weeks, CoachReplyRenderer renderer, MessageSource messages,
            ObjectMapper json, AthleteClock clock, app.myono.repository.PainReportRepository pains,
            HistoryAndRecordsService history) {
        this.pains = pains;
        this.history = history;
        this.planned = planned;
        this.events = events;
        this.weeks = weeks;
        this.renderer = renderer;
        this.messages = messages;
        this.json = json;
        this.clock = clock;
    }

    /** La carta della proposta, o vuoto per una proposta che non tocca sedute né date, o che non si legge più. */
    public Optional<ProposalCard> of(UUID userId, CoachPendingActions.Pending proposal, Locale locale) {
        if (proposal == null || proposal.type() == null || proposal.payload() == null) {
            return Optional.empty();
        }
        LocalDate today = clock.today(userId);
        Sessions sessions = new Sessions(userId, today);
        Optional<ProposalCard> card;
        try {
            card = CoachPendingActions.TOGETHER.equals(proposal.type()) ? together(userId, proposal, sessions, today, locale)
                    : card(userId, proposal.type(), proposal.payload(), sessions, today, locale, null);
        } catch (JacksonException unreadable) {
            return Optional.empty();
        }
        // Una seduta, una data o un valore che la proposta nomina e la carta non sa dire: la carta resta sotto al paragrafo.
        return sessions.saysAll() ? card : card.map(ProposalCard::partial);
    }

    /** I titoli delle proposte che hanno un «Fatto» al passato (08/12): {@code chat.proposal.title.X} diventa {@code done.X}. */
    private static final List<String> TITLES = List.of("pain", "doms", "undo", "rearrange", "change", "cancel", "move",
            "add", "reopen", "test");

    /**
     * La stessa carta detta a cosa fatta (08/12, «Fatto, ho spostato:»): il titolo al passato, e niente settimana con le
     * linee, che dopo si disegnerebbe dallo stato nuovo. Un titolo che non è fra quelli noti resta com'è.
     */
    public ProposalCard done(ProposalCard card, Locale locale) {
        String title = card.title();
        for (String which : TITLES) {
            if (title != null && title.equals(text(locale, "chat.proposal.title." + which))) {
                title = text(locale, "chat.proposal.done." + which);
                break;
            }
        }
        return new ProposalCard(title, card.rows(), null, card.link(), card.linkText(), "", "", false);
    }

    /** Un pacchetto: le righe di ogni parte in fila, e la settimana con le linee calcolata una volta per tutte le parti. */
    private Optional<ProposalCard> together(UUID userId, CoachPendingActions.Pending proposal, Sessions sessions,
            LocalDate today, Locale locale) {
        List<ProposalCard.Row> rows = new ArrayList<>();
        List<WeekRearrangementService.Step> moving = new ArrayList<>();
        AppSection link = null;
        for (CoachPendingActions.Part part : CoachPendingActions.partsOf(proposal)) {
            Optional<ProposalCard> one = card(userId, part.type(), part.payload(), sessions, today, locale, moving);
            if (one.isEmpty()) {
                // Un pacchetto con una parte senza carta resta la frase: una carta che ne dice metà mentirebbe.
                return Optional.empty();
            }
            rows.addAll(one.get().rows());
            link = link == null ? one.get().link() : link;
        }
        AdaptedWeek week = moving.isEmpty() ? null : weeks.getObject().ofSteps(userId, moving, locale).orElse(null);
        return rows.isEmpty() ? Optional.empty()
                : Optional.of(new ProposalCard(text(locale, "chat.proposal.title.change"), rows, week, link,
                        text(locale, linkKey(link)), "", "", false));
    }

    /**
     * La carta di una proposta sola, o di una parte di un pacchetto.
     *
     * @param moving per una parte di un pacchetto, dove vanno i passi che spostano sedute: la settimana la disegna il
     *               pacchetto, una volta; null per una proposta sola, che la disegna da sé
     */
    private Optional<ProposalCard> card(UUID userId, String type, String payload, Sessions sessions, LocalDate today,
            Locale locale, List<WeekRearrangementService.Step> moving) {
        return switch (type) {
            case CoachOperations.WEEK_REARRANGE -> rearranged(userId,
                    json.readValue(payload, CoachOperations.RearrangePayload.class), sessions, today, locale, moving);
            case CoachOperations.PAIN_CHOICE -> painChoice(
                    json.readValue(payload, CoachOperations.PainChoicePayload.class), sessions, today, locale);
            case CoachOperations.WEEK_SESSION_EDIT -> sessionEdit(
                    json.readValue(payload, CoachOperations.WeekSessionEditPayload.class), sessions, today, locale);
            case CoachGestures.SESSION_CHANGE -> sessionChange(
                    json.readValue(payload, CoachGestures.SessionPayload.class), sessions, today, locale);
            case CoachGestures.EVENT_CHANGE -> eventChange(userId,
                    json.readValue(payload, CoachGestures.EventPayload.class), sessions, today, locale);
            case CoachGestures.TEST_REPLACE -> testsReplaced(userId,
                    json.readValue(payload, CoachGestures.TestReplacePayload.class), sessions, today, locale);
            case CoachOperations.PAIN_CHECK -> painCheck(userId,
                    json.readValue(payload, CoachOperations.PainCheckPayload.class), locale);
            default -> Optional.empty();
        };
    }

    // ---------- la settimana riorganizzata, un dolore, i DOMS ----------

    private Optional<ProposalCard> rearranged(UUID userId, CoachOperations.RearrangePayload payload, Sessions sessions,
            LocalDate today, Locale locale, List<WeekRearrangementService.Step> moving) {
        if (payload.steps() == null) {
            return Optional.empty();
        }
        CoachOperations.PainCard extra = payload.card();
        java.util.Set<UUID> easy = extra == null || extra.easy() == null ? java.util.Set.of()
                : new java.util.HashSet<>(extra.easy());
        List<ProposalCard.Row> rows = rowsOf(payload.steps(), easy, sessions, today, locale);
        gymRow(extra, sessions, today, locale).ifPresent(rows::add);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        boolean moves = payload.steps().stream()
                .anyMatch(step -> "CARRY".equals(step.op()) || AdaptedWeekService.drawnAsAMove(step));
        // L'inverso per primo: quello di una proposta per un dolore porta il dolore anche lui (CoachOperations.applySteps),
        // e si chiamava «Per il dolore cambio così:» mentre rimetteva la settimana com'era (revisione del 16/11).
        String title = payload.undo() ? "chat.proposal.title.undo"
                : payload.pain() != null || extra != null && "pain".equals(extra.cause()) ? "chat.proposal.title.pain"
                : extra != null && "doms".equals(extra.cause()) ? "chat.proposal.title.doms"
                : moves ? "chat.proposal.title.rearrange" : "chat.proposal.title.change";
        // Le linee della riorganizzazione quando la proposta sposta sedute dentro una settimana (F6): la stessa carta di
        // «Riorganizza la settimana». Un dolore che accorcia senza spostare resta righe. In un pacchetto le disegna lui.
        AdaptedWeek week = null;
        if (moves && moving != null) {
            moving.addAll(payload.steps());
        } else if (moves) {
            week = weeks.getObject().ofSteps(userId, payload.steps(), locale).orElse(null);
        }
        AppSection link = moves && !payload.undo() ? AppSection.REPLAN : AppSection.SCHEDULED;
        return Optional.of(new ProposalCard(text(locale, title), rows, week, link, text(locale, linkKey(link)), "", "",
                false));
    }

    /**
     * Una riga per seduta, nell'ordine dei passi: i passi di una seduta (spostata e accorciata) si dicono insieme.
     */
    private List<ProposalCard.Row> rowsOf(List<WeekRearrangementService.Step> steps, java.util.Set<UUID> easy,
            Sessions sessions, LocalDate today, Locale locale) {
        Map<UUID, List<WeekRearrangementService.Step>> bySession = new LinkedHashMap<>();
        for (WeekRearrangementService.Step step : steps) {
            if (step.sessionId() != null && !"RECOVERED".equals(step.op()) && !"UNRECOVER".equals(step.op())) {
                bySession.computeIfAbsent(step.sessionId(), id -> new ArrayList<>()).add(step);
            }
        }
        List<ProposalCard.Row> rows = new ArrayList<>();
        for (Map.Entry<UUID, List<WeekRearrangementService.Step>> one : bySession.entrySet()) {
            PlannedSessionView session = sessions.get(one.getKey());
            if (session == null) {
                // Sparita nel frattempo: la riga non c'è, e Sessions lo ricorda (la carta non prende il posto del paragrafo).
                continue;
            }
            LocalDate from = session.plannedOn();
            LocalDate to = null;
            String before = null;
            String after = null;
            String word = null;
            for (WeekRearrangementService.Step step : one.getValue()) {
                LocalDate seen = date(step.expectedDay());
                from = seen != null ? seen : from;
                switch (step.op()) {
                    case "MOVE" -> to = date(step.toDay());
                    case "CARRY" -> to = date(step.toDay());
                    case "SHORTEN", "RESIZE", "EXTEND" -> {
                        before = km(step.expectedKm() != null ? step.expectedKm() : session.distanceKm(), locale);
                        after = km(step.km(), locale);
                    }
                    case "SHORTEN_MIN", "RESIZE_MIN" -> {
                        before = minutes(step.expectedMin(), locale);
                        after = minutes(step.min(), locale);
                    }
                    case "DROP" -> word = text(locale, "chat.proposal.word.dropped");
                    case "REOPEN" -> {
                        // Rifatta in un altro giorno (PlanReconciliation.stepsOf, e l'inverso di un DROP con giorno).
                        word = text(locale, "chat.proposal.word.back");
                        to = date(step.toDay());
                    }
                    default -> sessions.unsaid();
                }
            }
            // Lo spostamento sta nella riga piccola, con la freccia («giovedì → venerdì»), e a destra resta la parola: «spostata
            // a mercoledì» a destra si prendeva lo spazio del nome a 360 punti. Con i due valori in fila il giorno è corto.
            String when = moved(from, to, today, locale, before != null && after != null);
            if (to != null && after == null && word == null) {
                word = text(locale, "chat.proposal.word.moved");
            }
            if (easy.contains(one.getKey())) {
                when = when + " · " + text(locale, "chat.proposal.note.easy");
            }
            rows.add(new ProposalCard.Row(icon(session.sport()), name(session, locale), when, before, after, word));
        }
        return rows;
    }

    /** La palestra che carica la zona e resta in calendario: si alleggerisce all'apertura, e la carta lo dice in una riga. */
    private Optional<ProposalCard.Row> gymRow(CoachOperations.PainCard extra, Sessions sessions, LocalDate today,
            Locale locale) {
        if (extra == null || extra.gymDays() == null || extra.gymDays().isEmpty()) {
            return Optional.empty();
        }
        List<LocalDate> read = extra.gymDays().stream().map(ProposalCards::date).filter(Objects::nonNull).toList();
        if (read.size() < extra.gymDays().size()) {
            sessions.unsaid();
        }
        List<String> days = read.stream().map(day -> day(day, today, locale)).toList();
        if (days.isEmpty()) {
            return Optional.empty();
        }
        String when = days.size() == 1 ? days.get(0)
                : String.join(", ", days.subList(0, days.size() - 1)) + text(locale, "pain.around.and")
                        + days.get(days.size() - 1);
        return Optional.of(new ProposalCard.Row(icon(SportType.STRENGTH), text(locale, "sport.strength"), when, null,
                null, text(locale, "chat.proposal.word.lighter")));
    }

    /** Le due strade di un dolore forte: ogni seduta con quello che diventa riducendola, e «o tolta». */
    private Optional<ProposalCard> painChoice(CoachOperations.PainChoicePayload payload, Sessions sessions,
            LocalDate today, Locale locale) {
        if (payload.drop() == null) {
            return Optional.empty();
        }
        java.util.Set<UUID> easy = payload.card() == null || payload.card().easy() == null ? java.util.Set.of()
                : new java.util.HashSet<>(payload.card().easy());
        Map<UUID, ProposalCard.Row> reduced = new HashMap<>();
        if (payload.reduce() != null) {
            for (WeekRearrangementService.Step step : payload.reduce()) {
                rowsOf(List.of(step), easy, sessions, today, locale).forEach(row -> reduced.put(step.sessionId(), row));
            }
        }
        List<ProposalCard.Row> rows = new ArrayList<>();
        for (WeekRearrangementService.Step step : payload.drop()) {
            ProposalCard.Row shorter = reduced.get(step.sessionId());
            List<ProposalCard.Row> dropped = rowsOf(List.of(step), easy, sessions, today, locale);
            if (dropped.isEmpty()) {
                continue;
            }
            ProposalCard.Row row = dropped.get(0);
            rows.add(shorter != null && "DROP".equals(step.op())
                    ? new ProposalCard.Row(row.icon(), row.name(), shorter.when(), shorter.before(), shorter.after(),
                            text(locale, "chat.proposal.word.orDropped"))
                    : row);
        }
        gymRow(payload.card(), sessions, today, locale).ifPresent(rows::add);
        return rows.isEmpty() ? Optional.empty()
                : Optional.of(new ProposalCard(text(locale, "chat.proposal.title.pain"), rows, null,
                        AppSection.SCHEDULED, text(locale, linkKey(AppSection.SCHEDULED)), "", "", false));
    }

    // ---------- una seduta ----------

    private Optional<ProposalCard> sessionEdit(CoachOperations.WeekSessionEditPayload edit, Sessions sessions,
            LocalDate today, Locale locale) {
        String op = edit.op() == null ? "" : edit.op();
        LocalDate day = date(edit.isoDay());
        ProposalCard.Row row;
        String title;
        switch (op) {
            case "CANCEL", "MOVE" -> {
                PlannedSessionView session = sessions.get(edit.sessionId());
                if (session == null || "MOVE".equals(op) && day == null) {
                    return Optional.empty();
                }
                row = new ProposalCard.Row(icon(session.sport()), name(session, locale),
                        moved(session.plannedOn(), "MOVE".equals(op) ? day : null, today, locale, false), null, null,
                        text(locale, "CANCEL".equals(op) ? "chat.proposal.word.dropped" : "chat.proposal.word.moved"));
                title = "CANCEL".equals(op) ? "chat.proposal.title.cancel" : "chat.proposal.title.move";
            }
            case "ADD" -> {
                if (day == null || edit.sport() == null) {
                    return Optional.empty();
                }
                row = new ProposalCard.Row(icon(edit.sport()), text(locale, "sport."
                        + edit.sport().name().toLowerCase(Locale.ROOT)), day(day, today, locale), null,
                        km(edit.km(), locale), edit.km() == null ? text(locale, "chat.proposal.word.added") : null);
                title = "chat.proposal.title.add";
            }
            default -> {
                return Optional.empty();
            }
        }
        return Optional.of(new ProposalCard(text(locale, title), List.of(row), null, AppSection.SCHEDULED,
                text(locale, linkKey(AppSection.SCHEDULED)), "", "", false));
    }

    private Optional<ProposalCard> sessionChange(CoachGestures.SessionPayload payload, Sessions sessions,
            LocalDate today, Locale locale) {
        PlannedSessionView session = sessions.get(payload.sessionId());
        if (session == null) {
            return Optional.empty();
        }
        String when = day(session.plannedOn(), today, locale);
        if (payload.form() == null) {
            return Optional.of(new ProposalCard(text(locale, "chat.proposal.title.reopen"),
                    List.of(new ProposalCard.Row(icon(session.sport()), name(session, locale), when, null, null,
                            text(locale, "chat.proposal.word.back"))),
                    null, AppSection.SCHEDULED, text(locale, linkKey(AppSection.SCHEDULED)), "", "", false));
        }
        var form = payload.form();
        var seen = CoachGestures.asForm(session);
        // Quello che la riga non sa dire - lo sport, il piano, la nota, le stazioni, un valore tolto - lascia il paragrafo:
        // la carta che lo sostituisce deve dire tutto quello che si conferma (revisione del 16/11).
        if (!Objects.equals(form.sport(), seen.sport()) || !Objects.equals(form.planId(), seen.planId())
                || !Objects.equals(form.note(), seen.note()) || !Objects.equals(form.stations(), seen.stations())
                || !Objects.equals(form.sportName(), seen.sportName())) {
            sessions.unsaid();
        }
        LocalDate to = date(form.day());
        if (to == null) {
            sessions.unsaid();
        }
        boolean moves = to != null && !to.equals(session.plannedOn());
        BigDecimal km = number(form.distanceKm());
        boolean kmChanges = !Objects.equals(blank(form.distanceKm()), seen.distanceKm())
                && (km == null || session.distanceKm() == null || km.compareTo(session.distanceKm()) != 0);
        String newKm = kmChanges ? km(km, locale) : null;
        Integer min = whole(form.durationMin());
        Integer was = session.durationMin() == null ? null : session.durationMin().intValue();
        boolean minChanges = !Objects.equals(blank(form.durationMin()), seen.durationMin()) && !Objects.equals(min, was);
        String newMin = minChanges ? minutes(min, locale) : null;
        String time = blank(form.time());
        boolean timeChanges = !Objects.equals(time, seen.time());
        if (kmChanges && newKm == null || minChanges && newMin == null || timeChanges && time == null) {
            sessions.unsaid();
        }
        // I km a destra, in fila; i minuti a destra quando sono loro il cambio, nella riga piccola quando ci sono i km; l'ora
        // nella parola, sotto i valori o da sola: nella riga piccola, a 360, «ven · 1h05 · alle 07:00» si tagliava (misurato
        // nel banco). Fino al 16/11 un cambio di km, minuti e ora diceva i km soli.
        String before = null;
        String after = null;
        String note = null;
        if (newKm != null) {
            before = km(session.distanceKm(), locale);
            after = newKm;
            note = newMin;
        } else if (newMin != null) {
            before = minutes(was, locale);
            after = newMin;
        }
        String word = timeChanges && time != null ? text(locale, "chat.action.summary.at", time) : null;
        when = moved(session.plannedOn(), moves ? to : null, today, locale, after != null);
        if (note != null) {
            when = when + " · " + note;
        }
        if (after == null && word == null) {
            word = text(locale, moves ? "chat.proposal.word.moved" : "chat.proposal.word.changed");
        }
        return Optional.of(new ProposalCard(text(locale, "chat.proposal.title.change"),
                List.of(new ProposalCard.Row(icon(session.sport()), name(session, locale), when, before, after, word)),
                null, AppSection.SCHEDULED, text(locale, linkKey(AppSection.SCHEDULED)), "", "", false));
    }

    // ---------- una data: un test, una gara ----------

    private Optional<ProposalCard> eventChange(UUID userId, CoachGestures.EventPayload payload, Sessions sessions,
            LocalDate today, Locale locale) {
        AthleteEventView event = payload.eventId() == null ? null
                : events.view(userId, payload.eventId(), today).orElse(null);
        if (event == null) {
            return Optional.empty();
        }
        String icon = event.kind() == EventKind.TEST ? "clock" : event.kind() == EventKind.RACE ? "race-flag" : "calendar";
        String when = day(event.eventOn(), today, locale);
        List<ProposalCard.Row> rows = new ArrayList<>();
        String title;
        if (payload.remove()) {
            rows.add(new ProposalCard.Row(icon, event.title(), when, null, null, text(locale, "chat.proposal.word.dropped")));
            title = "chat.proposal.title.cancel";
        } else {
            LocalDate to = date(payload.isoDay());
            boolean moves = to != null && !to.equals(event.eventOn());
            boolean renames = payload.title() != null && !payload.title().equals(event.title());
            // Il nome nuovo sta nel nome della riga, che va a capo con i puntini, e a destra la parola: i due titoli liberi
            // nella colonna di destra, che non cede, a 360 uscivano dal fumetto (revisione del 16/11). Lo spostamento lo dice
            // la freccia nella riga piccola.
            boolean test = event.kind() == EventKind.TEST;
            String word = renames ? text(locale, test ? "chat.proposal.word.testRenamed" : "chat.proposal.word.renamed")
                    : moves ? text(locale, test ? "chat.proposal.word.testMoved" : "chat.proposal.word.moved") : null;
            if (word == null) {
                // Né il giorno né il nome: un cambio che la riga non sa dire.
                sessions.unsaid();
                word = text(locale, "chat.proposal.word.changed");
            }
            rows.add(new ProposalCard.Row(icon, renames ? payload.title() : event.title(),
                    moved(event.eventOn(), moves ? to : null, today, locale, false), null, null, word));
            // Il test prende il posto delle sedute della sua disciplina in quel giorno (13/11): una riga per seduta, «al suo
            // posto il test», dalle sedute di adesso come la proposta le ha trovate.
            if (moves && event.kind() == EventKind.TEST && event.sport() != null) {
                for (var replaced : events.wouldReplace(userId, event.sport(), event.eventOn(), to)) {
                    // Una seduta che non si trova fra quelle lette lo segna in Sessions, e la carta resta sotto al paragrafo.
                    PlannedSessionView session = sessions.get(replaced.getId());
                    if (session != null) {
                        rows.add(new ProposalCard.Row(icon(session.sport()), name(session, locale),
                                day(session.plannedOn(), today, locale), null, null,
                                text(locale, "chat.proposal.word.testInstead")));
                    }
                }
            }
            title = moves ? (event.kind() == EventKind.TEST ? "chat.proposal.title.test" : "chat.proposal.title.move")
                    : "chat.proposal.title.change";
        }
        AppSection link = event.kind() == EventKind.TEST ? AppSection.SCHEDULED : AppSection.DATES;
        return Optional.of(new ProposalCard(text(locale, title), rows, null, link, text(locale, linkKey(link)), "", "",
                false));
    }

    /** I test che tornano sedute normali, letti insieme in una lettura sola: una per test era una query per riga. */
    private Optional<ProposalCard> testsReplaced(UUID userId, CoachGestures.TestReplacePayload payload, Sessions sessions,
            LocalDate today, Locale locale) {
        java.util.Set<UUID> ids = payload.eventIds() == null ? java.util.Set.of()
                : new java.util.LinkedHashSet<>(payload.eventIds());
        List<AthleteEventView> found = ids.isEmpty() ? List.of() : events.byIds(userId, ids);
        if (found.size() < ids.size()) {
            sessions.unsaid();
        }
        List<ProposalCard.Row> rows = new ArrayList<>();
        for (AthleteEventView test : found) {
            rows.add(new ProposalCard.Row("clock", test.title(), day(test.eventOn(), today, locale), null, null,
                    text(locale, "chat.proposal.word.normal")));
        }
        return rows.isEmpty() ? Optional.empty()
                : Optional.of(new ProposalCard(text(locale, "chat.proposal.title.change"), rows, null,
                        AppSection.SCHEDULED, text(locale, linkKey(AppSection.SCHEDULED)), "", "", false));
    }

    // ---------- com'è adesso un dolore o un infortunio ----------

    /**
     * La carta di «com'è adesso?» (16/11): il dolore o l'infortunio aperto in una riga - la zona e il lato, e sotto quello che
     * c'è scritto («dolore · 6 su 10 · dal 12/11», «infortunio · dal 03/11») -, poi i tre bottoni colorati e «Dolori e
     * infortuni». Vuota quando non è più aperto.
     */
    private Optional<ProposalCard> painCheck(UUID userId, CoachOperations.PainCheckPayload payload, Locale locale) {
        app.myono.model.BodyArea area;
        app.myono.model.BodyArea.Side side;
        try {
            area = payload.area() == null ? null : app.myono.model.BodyArea.valueOf(payload.area());
            side = payload.side() == null ? app.myono.model.BodyArea.Side.NONE
                    : app.myono.model.BodyArea.Side.valueOf(payload.side());
        } catch (IllegalArgumentException unreadable) {
            return Optional.empty();
        }
        ProposalCard.Row row;
        if (payload.injuryId() != null) {
            var injury = history.openInjuries(userId).stream().filter(one -> one.getId().equals(payload.injuryId()))
                    .findFirst().orElse(null);
            if (injury == null) {
                return Optional.empty();
            }
            row = new ProposalCard.Row("pulse", injury.getName(), text(locale, "chat.proposal.check.injury",
                    injury.getStartedOn().format(DAY_MONTH)), null, null, null);
        } else {
            var pain = pains.openFor(userId).stream().filter(one -> one.area() == area && one.side() == side).findFirst()
                    .orElse(null);
            if (pain == null) {
                return Optional.empty();
            }
            String where = PainAdaptation.label(messages, area, side, locale);
            row = new ProposalCard.Row("pulse", where.substring(0, 1).toUpperCase(locale) + where.substring(1),
                    text(locale, "chat.proposal.check.pain", pain.intensity(), pain.startedOn().format(DAY_MONTH)), null,
                    null, null);
        }
        return Optional.of(new ProposalCard(text(locale, "chat.proposal.title.check"), List.of(row), null, AppSection.PAINS,
                text(locale, linkKey(AppSection.PAINS)), "", "", false));
    }

    // ---------- la carta nel fumetto ----------

    /**
     * La carta al posto del primo paragrafo del riepilogo, dentro al messaggio che lo porta: quello che il messaggio dice
     * prima resta sopra, il resto della prosa di Java sotto, e la domanda finale («Confermi?», «Le tolgo, le riduco…») la
     * dice la carta sopra ai bottoni. Se il paragrafo non si trova - un messaggio scritto in un altro modo - o la carta non
     * dice tutto quello che si conferma ({@link ProposalCard#complete}), il fumetto resta com'è e la carta viene sotto.
     *
     * <p>Tutto in HTML già passato dal sanitizer: il messaggio intero e il paragrafo reso da solo con lo stesso renderer; i
     * pezzi tagliati ai bordi dei blocchi restano HTML pulito.
     *
     * @param html il messaggio del coach come la chat lo disegna
     */
    public ProposalCard placed(ProposalCard card, String html, CoachPendingActions.Pending proposal, Locale locale) {
        if (card == null || html == null || proposal == null || proposal.summary() == null) {
            return card;
        }
        String first = renderer.toSafeHtml(proposal.summary().split("\n\n", 2)[0]).strip();
        int at = first.isEmpty() ? -1 : html.indexOf(first);
        if (at < 0 || !card.complete()) {
            return card.around("", "", false);
        }
        String lead = html.substring(0, at).strip();
        String tail = html.substring(at + first.length()).strip();
        // In tutte e due le lingue: il messaggio è scritto nella lingua di quando la proposta è nata, e un atleta che ha
        // cambiato lingua dopo vedeva «Riepilogo:» e «Confermi?» accanto alla domanda della carta.
        for (SupportedLanguage language : SupportedLanguage.values()) {
            for (String key : List.of("chat.action.confirmation", "pain.confirm", "pain.choice.question")) {
                String[] around = messages.getMessage(key, new Object[] {"\u0001"}, language.toLocale()).split("\u0001", 2);
                if (around.length == 2) {
                    lead = withoutEnd(lead, around[0]);
                    tail = withoutEnd(tail, around[1]);
                }
            }
        }
        return card.around(lead, tail, true);
    }

    /** Il testo senza il pezzo della domanda che la carta dice da sé, se finisce con lui. */
    private String withoutEnd(String html, String markdown) {
        String piece = markdown.isBlank() ? "" : renderer.toSafeHtml(markdown.strip()).strip();
        return !piece.isEmpty() && html.endsWith(piece) ? html.substring(0, html.length() - piece.length()).strip()
                : html;
    }

    // ---------- le parole ----------

    /** «Ripetute», «Fondo lento», «Lungo», «Palestra», o il nome scritto di un «Altro sport». */
    private String name(PlannedSessionView session, Locale locale) {
        if (session.sport() == SportType.OTHER && session.ownName() != null && !session.ownName().isBlank()) {
            return session.ownName();
        }
        SessionKind kind = session.kind();
        // Il tipo («Ripetute», «Lungo») è delle sedute di corsa: un nuoto di qualità resta «Nuoto», e la palestra «Palestra»
        // come nella vetrina, non «Forza».
        boolean running = session.sport() == SportType.RUNNING || session.sport() == SportType.TRAIL;
        if (running && kind != null && kind != SessionKind.REST && kind != SessionKind.STRENGTH) {
            return text(locale, "programme.kind." + kind.messageSuffix());
        }
        return text(locale, "sport." + session.sport().name().toLowerCase(Locale.ROOT));
    }

    private static String icon(SportType sport) {
        return SportType.iconFor(sport == null ? null : sport.name());
    }

    /**
     * «lunedì»: il giorno nei sette da oggi, dove il nome non è ambiguo (12/11, Luca: «troppi numeri»); oltre, il nome corto e
     * la data, «lun 23/11», perché la riga piccola ci stia a 360 punti.
     */
    private static String day(LocalDate day, LocalDate today, Locale locale) {
        return day(day, today, locale, false);
    }

    /**
     * Lo stesso, corto quando {@code compact}: «lun» nei sette giorni, «23/11» oltre. È la riga con il valore di prima e quello
     * nuovo in fila, come nella vetrina (16/11, Luca: «Valori in fila»): a 360 «lunedì · ritmo facile» accanto a «9,5 km
     * 7,5 km» non ci stava.
     */
    private static String day(LocalDate day, LocalDate today, Locale locale, boolean compact) {
        if (day == null) {
            return "";
        }
        long inDays = java.time.temporal.ChronoUnit.DAYS.between(today, day);
        boolean thisWeek = inDays >= 0 && inDays < 7;
        if (compact) {
            return thisWeek ? day.getDayOfWeek().getDisplayName(TextStyle.SHORT, locale) : day.format(DAY_MONTH);
        }
        return thisWeek ? day.getDayOfWeek().getDisplayName(TextStyle.FULL, locale)
                : day.getDayOfWeek().getDisplayName(TextStyle.SHORT, locale) + " " + day.format(DAY_MONTH);
    }

    /**
     * «giovedì → venerdì» quando la cosa si sposta, il giorno solo altrimenti: lo spostamento sta nella riga piccola, e a
     * destra resta la parola («spostata»). «spostata a mercoledì» a destra si prendeva lo spazio del nome a 360 punti.
     */
    private static String moved(LocalDate from, LocalDate to, LocalDate today, Locale locale, boolean compact) {
        return to == null || to.equals(from) ? day(from, today, locale, compact)
                : day(from, today, locale, compact) + " → " + day(to, today, locale, compact);
    }

    private static String km(BigDecimal km, Locale locale) {
        return km == null || km.signum() <= 0 ? null : PlannedSessionView.kilometres(km, locale) + " km";
    }

    private static String minutes(Integer min, Locale locale) {
        return min == null || min <= 0 ? null : new AdaptedWeek.Item(null, null, min, null, false, false).label(locale);
    }

    private static LocalDate date(String iso) {
        try {
            return iso == null || iso.isBlank() ? null : LocalDate.parse(iso);
        } catch (java.time.format.DateTimeParseException unreadable) {
            return null;
        }
    }

    /** I km scritti nel modulo della proposta: dalla porta di tutti i decimali, che guarda la forma prima del conto. */
    private static BigDecimal number(String raw) {
        try {
            return raw == null || raw.isBlank() ? null : app.myono.dto.Decimals.parse(raw);
        } catch (NumberFormatException unreadable) {
            return null;
        }
    }

    /** Il testo del modulo, o null quando è vuoto: come {@link CoachGestures#asForm} scrive un valore che non c'è. */
    private static String blank(String raw) {
        return raw == null || raw.isBlank() ? null : raw.strip();
    }

    private static Integer whole(String raw) {
        try {
            return raw == null || raw.isBlank() ? null : Integer.valueOf(raw.strip());
        } catch (NumberFormatException unreadable) {
            return null;
        }
    }

    private static String linkKey(AppSection link) {
        return link == AppSection.REPLAN ? "chat.proposal.link.replan"
                : link == AppSection.DATES ? "chat.proposal.link.dates"
                : link == AppSection.PAINS ? "chat.proposal.link.pains" : "chat.proposal.link.calendar";
    }

    private String text(Locale locale, String key, Object... arguments) {
        return messages.getMessage(key, arguments, locale);
    }

    /**
     * Le sedute dell'atleta lette una volta per carta, da una settimana fa a quattro mesi avanti: le stesse che i passi
     * nominano (una proposta guarda questa settimana e la prossima, un cambio fino a {@link CoachGestures#SESSIONS_AHEAD}).
     *
     * <p>E ricorda se la carta ha lasciato fuori qualcosa che la proposta nomina: una seduta sparita nel frattempo, un test che
     * non c'è più, un valore che la riga non sa dire. Saltata in silenzio, la carta prendeva il posto del paragrafo che la
     * diceva (revisione del 16/11).
     */
    private final class Sessions {
        private final UUID userId;
        private final LocalDate today;
        private Map<UUID, PlannedSessionView> byId;
        private boolean unsaid;

        /** Qualcosa che la proposta cambia e che la carta non dice. */
        void unsaid() {
            unsaid = true;
        }

        boolean saysAll() {
            return !unsaid;
        }

        Sessions(UUID userId, LocalDate today) {
            this.userId = userId;
            this.today = today;
        }

        PlannedSessionView get(UUID id) {
            if (id == null) {
                return null;
            }
            if (byId == null) {
                byId = new HashMap<>();
                planned.plannedBetween(userId, today.minusDays(7), today.plusDays(CoachGestures.SESSIONS_AHEAD))
                        .forEach(session -> byId.put(session.id(), session));
            }
            PlannedSessionView session = byId.get(id);
            if (session == null) {
                unsaid();
            }
            return session;
        }
    }
}
