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

    public ProposalCards(PlannedSessionService planned, AthleteEventService events,
            ObjectProvider<AdaptedWeekService> weeks, CoachReplyRenderer renderer, MessageSource messages,
            ObjectMapper json, AthleteClock clock) {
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
        try {
            if (CoachPendingActions.TOGETHER.equals(proposal.type())) {
                List<ProposalCard.Row> rows = new ArrayList<>();
                AppSection link = null;
                for (CoachPendingActions.Part part : CoachPendingActions.partsOf(proposal)) {
                    Optional<ProposalCard> one = card(userId, part.type(), part.payload(), sessions, today, locale);
                    if (one.isEmpty()) {
                        // Un pacchetto con una parte senza carta resta la frase: una carta che ne dice metà mentirebbe.
                        return Optional.empty();
                    }
                    rows.addAll(one.get().rows());
                    link = link == null ? one.get().link() : link;
                }
                return rows.isEmpty() ? Optional.empty()
                        : Optional.of(new ProposalCard(text(locale, "chat.proposal.title.change"), rows, null, link,
                                text(locale, linkKey(link)), "", "", false));
            }
            return card(userId, proposal.type(), proposal.payload(), sessions, today, locale);
        } catch (JacksonException unreadable) {
            return Optional.empty();
        }
    }

    private Optional<ProposalCard> card(UUID userId, String type, String payload, Sessions sessions, LocalDate today,
            Locale locale) {
        return switch (type) {
            case CoachOperations.WEEK_REARRANGE -> rearranged(userId,
                    json.readValue(payload, CoachOperations.RearrangePayload.class), sessions, today, locale);
            case CoachOperations.PAIN_CHOICE -> painChoice(
                    json.readValue(payload, CoachOperations.PainChoicePayload.class), sessions, today, locale);
            case CoachOperations.WEEK_SESSION_EDIT -> sessionEdit(
                    json.readValue(payload, CoachOperations.WeekSessionEditPayload.class), sessions, today, locale);
            case CoachGestures.SESSION_CHANGE -> sessionChange(
                    json.readValue(payload, CoachGestures.SessionPayload.class), sessions, today, locale);
            case CoachGestures.EVENT_CHANGE -> eventChange(userId,
                    json.readValue(payload, CoachGestures.EventPayload.class), sessions, today, locale);
            case CoachGestures.TEST_REPLACE -> testsReplaced(userId,
                    json.readValue(payload, CoachGestures.TestReplacePayload.class), today, locale);
            default -> Optional.empty();
        };
    }

    // ---------- la settimana riorganizzata, un dolore, i DOMS ----------

    private Optional<ProposalCard> rearranged(UUID userId, CoachOperations.RearrangePayload payload, Sessions sessions,
            LocalDate today, Locale locale) {
        if (payload.steps() == null) {
            return Optional.empty();
        }
        CoachOperations.PainCard extra = payload.card();
        java.util.Set<UUID> easy = extra == null || extra.easy() == null ? java.util.Set.of()
                : new java.util.HashSet<>(extra.easy());
        List<ProposalCard.Row> rows = rowsOf(payload.steps(), easy, sessions, today, locale);
        gymRow(extra, today, locale).ifPresent(rows::add);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        boolean moves = payload.steps().stream().anyMatch(step -> "MOVE".equals(step.op()) || "CARRY".equals(step.op()));
        String title = payload.pain() != null || extra != null && "pain".equals(extra.cause()) ? "chat.proposal.title.pain"
                : extra != null && "doms".equals(extra.cause()) ? "chat.proposal.title.doms"
                : payload.undo() ? "chat.proposal.title.undo"
                : moves ? "chat.proposal.title.rearrange" : "chat.proposal.title.change";
        // Le linee della riorganizzazione quando la proposta sposta sedute dentro una settimana (F6): la stessa carta di
        // «Riorganizza la settimana». Un dolore che accorcia senza spostare resta righe.
        AdaptedWeek week = moves ? weeks.getObject().ofSteps(userId, payload.steps(), locale).orElse(null) : null;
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
                    case "REOPEN" -> word = text(locale, "chat.proposal.word.back");
                    default -> {
                        // Un passo che non si vede in una riga.
                    }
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
    private Optional<ProposalCard.Row> gymRow(CoachOperations.PainCard extra, LocalDate today, Locale locale) {
        if (extra == null || extra.gymDays() == null || extra.gymDays().isEmpty()) {
            return Optional.empty();
        }
        List<String> days = extra.gymDays().stream().map(ProposalCards::date).filter(Objects::nonNull)
                .map(day -> day(day, today, locale)).toList();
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
        gymRow(payload.card(), today, locale).ifPresent(rows::add);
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
        LocalDate to = date(form.day());
        boolean moves = to != null && !to.equals(session.plannedOn());
        String before = null;
        String after = null;
        BigDecimal km = number(form.distanceKm());
        if (km != null && (session.distanceKm() == null || km.compareTo(session.distanceKm()) != 0)) {
            before = km(session.distanceKm(), locale);
            after = km(km, locale);
        }
        Integer min = whole(form.durationMin());
        Integer was = session.durationMin() == null ? null : session.durationMin().intValue();
        if (after == null && min != null && !min.equals(was)) {
            before = minutes(was, locale);
            after = minutes(min, locale);
        }
        String word = null;
        if (after == null && form.time() != null && !form.time().isBlank()
                && !form.time().equals(session.hasTime() ? session.timeLabel() : null)) {
            word = text(locale, "chat.action.summary.at", form.time());
        }
        when = moved(session.plannedOn(), moves ? to : null, today, locale, before != null && after != null);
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
            rows.add(new ProposalCard.Row(icon, event.title(), moved(event.eventOn(), moves ? to : null, today, locale, renames),
                    renames ? event.title() : null, renames ? payload.title() : null,
                    moves ? text(locale, event.kind() == EventKind.TEST ? "chat.proposal.word.testMoved"
                            : "chat.proposal.word.moved") : null));
            // Il test prende il posto delle sedute della sua disciplina in quel giorno (13/11): una riga per seduta, «al suo
            // posto il test», dalle sedute di adesso come la proposta le ha trovate.
            if (moves && event.kind() == EventKind.TEST && event.sport() != null) {
                for (var replaced : events.wouldReplace(userId, event.sport(), event.eventOn(), to)) {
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

    private Optional<ProposalCard> testsReplaced(UUID userId, CoachGestures.TestReplacePayload payload, LocalDate today,
            Locale locale) {
        List<ProposalCard.Row> rows = new ArrayList<>();
        for (UUID id : payload.eventIds() == null ? List.<UUID>of() : payload.eventIds()) {
            events.view(userId, id, today).ifPresent(test -> rows.add(new ProposalCard.Row("clock", test.title(),
                    day(test.eventOn(), today, locale), null, null, text(locale, "chat.proposal.word.normal"))));
        }
        return rows.isEmpty() ? Optional.empty()
                : Optional.of(new ProposalCard(text(locale, "chat.proposal.title.change"), rows, null,
                        AppSection.SCHEDULED, text(locale, linkKey(AppSection.SCHEDULED)), "", "", false));
    }

    // ---------- la carta nel fumetto ----------

    /**
     * La carta al posto del primo paragrafo del riepilogo, dentro al messaggio che lo porta: quello che il messaggio dice
     * prima resta sopra, il resto della prosa di Java sotto, e la domanda finale («Confermi?», «Le tolgo, le riduco…») la
     * dice la carta sopra ai bottoni. Se il paragrafo non si trova - un messaggio scritto in un altro modo - il fumetto resta
     * com'è e la carta viene sotto.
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
        if (at < 0) {
            return card.around("", "", false);
        }
        String lead = html.substring(0, at).strip();
        String tail = html.substring(at + first.length()).strip();
        for (String key : List.of("chat.action.confirmation", "pain.confirm", "pain.choice.question")) {
            String[] around = messages.getMessage(key, new Object[] {"\u0001"}, locale).split("\u0001", 2);
            if (around.length == 2) {
                lead = withoutEnd(lead, around[0]);
                tail = withoutEnd(tail, around[1]);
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

    private static Integer whole(String raw) {
        try {
            return raw == null || raw.isBlank() ? null : Integer.valueOf(raw.strip());
        } catch (NumberFormatException unreadable) {
            return null;
        }
    }

    private static String linkKey(AppSection link) {
        return link == AppSection.REPLAN ? "chat.proposal.link.replan"
                : link == AppSection.DATES ? "chat.proposal.link.dates" : "chat.proposal.link.calendar";
    }

    private String text(Locale locale, String key, Object... arguments) {
        return messages.getMessage(key, arguments, locale);
    }

    /**
     * Le sedute dell'atleta lette una volta per carta, da una settimana fa a quattro mesi avanti: le stesse che i passi
     * nominano (una proposta guarda questa settimana e la prossima, un cambio fino a {@link CoachGestures#SESSIONS_AHEAD}).
     */
    private final class Sessions {
        private final UUID userId;
        private final LocalDate today;
        private Map<UUID, PlannedSessionView> byId;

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
            return byId.get(id);
        }
    }
}
