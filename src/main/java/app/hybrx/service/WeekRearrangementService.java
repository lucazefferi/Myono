package app.hybrx.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.model.PlannedSession;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SkipReason;
import app.hybrx.model.SportType;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.service.WeekRearranger.Change;

/**
 * La settimana riorganizzata tutta insieme: legge l'agenda, chiede a {@link WeekRearranger}, e poi
 * scrive i cambiamenti - tutti o nessuno.
 *
 * <p>Il pianificatore non sa niente di database e di atleti; questa classe sa il resto. Legge
 * <b>una volta sola</b> otto settimane indietro e due avanti - per le abitudini ({@link WeekHabits})
 * e per la settimana da sistemare - perché due letture della stessa agenda nella stessa proposta
 * sono due risposte che un giorno non coincidono.
 *
 * <p><b>Tutti o nessuno.</b> Una proposta confermata un minuto dopo può trovare l'agenda cambiata:
 * una seduta trascinata a mano, una chiusa da un allenamento arrivato. Ogni passo porta con sé il
 * giorno e lo stato in cui l'aveva vista la proposta, e se anche uno solo non torna non si scrive
 * niente: mezza settimana riorganizzata su una settimana che non è più quella è peggio di nessuna.
 */
@Service
public class WeekRearrangementService {

    /** Quanti giorni avanti può finire una seduta: il resto di questa settimana e tutta la prossima. */
    static final int MOST_DAYS_AHEAD = 13;

    private final PlannedSessionRepository sessions;
    private final UserService users;
    private final AthleteClock clock;
    private final PlannedSessionService planned;
    private final HeavyLegs heavyLegs;

    public WeekRearrangementService(PlannedSessionRepository sessions, UserService users,
            AthleteClock clock, PlannedSessionService planned, HeavyLegs heavyLegs) {
        this.sessions = sessions;
        this.users = users;
        this.clock = clock;
        this.planned = planned;
        this.heavyLegs = heavyLegs;
    }

    /**
     * Cosa si propone, e con quali regole.
     *
     * @param refusal la chiave del rifiuto quando la domanda non si può nemmeno porre, o null
     */
    public record Proposal(WeekRearranger.Plan plan, WeekRearranger.Habits habits,
            WeekHabits.Learned learned, Boolean statedApart, LocalDate today, String refusal) {

        static Proposal refused(String key) {
            return new Proposal(null, null, null, null, null, key);
        }
    }

    /**
     * Un passo, come viene conservato fra la proposta e la conferma.
     *
     * <p>Il giorno e i chilometri {@code expected} sono quelli che la proposta ha visto: la conferma
     * li ricontrolla. Giorni come stringhe ISO, per la stessa ragione di ogni proposta del coach: un
     * documento JSON che si rilegge in un modo solo.
     *
     * @param op MOVE, SHORTEN, DROP, CARRY, e per tornare indietro REOPEN e RESIZE
     */
    public record Step(String op, UUID sessionId, String expectedDay, BigDecimal expectedKm,
            String toDay, BigDecimal km) {
    }

    // ---------- abitudini ----------

    /** Cosa dice lo storico di questo atleta, per la pagina della settimana e per il coach. */
    @Transactional(readOnly = true)
    public WeekHabits.Learned learned(UUID userId) {
        LocalDate today = clock.today(userId);
        return WeekHabits.learn(sessions.between(userId,
                today.minusWeeks(WeekHabits.WEEKS_FOR_THE_SPLIT), today.minusDays(1)), today);
    }

    // ---------- proporre ----------

    /**
     * La settimana che costa meno, dati i giorni in cui l'atleta non può e la seduta che ha chiesto
     * di mettere in un giorno preciso.
     */
    @Transactional(readOnly = true)
    public Proposal propose(UUID userId, Set<LocalDate> unavailable, UUID pinned, LocalDate pinnedDay) {
        LocalDate today = clock.today(userId);
        TrainingWeek week = TrainingWeek.containing(today);
        for (LocalDate day : unavailable) {
            if (day.isBefore(today) || day.isAfter(week.sunday())) {
                return Proposal.refused("day_not_in_current_week");
            }
        }
        if (pinnedDay != null && (pinnedDay.isBefore(today) || pinnedDay.isAfter(week.sunday()))) {
            return Proposal.refused("day_not_in_current_week");
        }

        List<PlannedSession> rows = sessions.between(userId,
                today.minusWeeks(WeekHabits.WEEKS_FOR_THE_SPLIT), week.sunday().plusDays(7));
        WeekHabits.Learned learned = WeekHabits.learn(rows, today);
        UserService.WeekPreferences stated = users.getWeekPreferences(userId);
        WeekRearranger.Habits habits = WeekHabits.habits(stated.separateRunAndGym(),
                stated.neverTrainDays(), learned);

        List<PlannedSession> thisWeek = rows.stream()
                .filter(s -> !s.getPlannedOn().isBefore(week.monday())
                        && !s.getPlannedOn().isAfter(week.sunday())
                        && s.getStatus() != PlannedStatus.SKIPPED)
                .toList();
        List<PlannedSession> nextWeek = rows.stream()
                .filter(s -> s.getPlannedOn().isAfter(week.sunday())
                        && s.getStatus() == PlannedStatus.PLANNED)
                .toList();
        if (pinned != null && thisWeek.stream().noneMatch(s -> s.getId().equals(pinned)
                && s.getStatus() == PlannedStatus.PLANNED && !s.getPlannedOn().isBefore(today))) {
            return Proposal.refused("session_not_in_current_week");
        }

        // Quali schede caricano le gambe: la palestra il giorno prima delle ripetute costa solo se sì.
        Map<UUID, Boolean> heavy = heavyLegs.ofPlans(userId, java.util.stream.Stream
                .concat(thisWeek.stream(), nextWeek.stream())
                .map(PlannedSession::getPlanId).filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        WeekRearranger.Plan plan = WeekRearranger.rearrange(asSessions(thisWeek, heavy),
                asSessions(nextWeek, heavy), habits,
                new WeekRearranger.Ask(today, week.sunday(), Set.copyOf(unavailable), pinned,
                        pinnedDay));
        return new Proposal(plan, habits, learned, stated.separateRunAndGym(), today, null);
    }

    /**
     * Le righe come le vede il pianificatore, con il tipo ricavato dove nessuno l'ha scritto.
     *
     * <p>Il lungo si riconosce solo guardando le altre corse della stessa settimana, quindi il tipo
     * si ricava qui, dove la settimana c'è intera, e non riga per riga.
     */
    static List<WeekRearranger.Session> asSessions(List<PlannedSession> rows) {
        return asSessions(rows, Map.of());
    }

    /**
     * Le stesse righe, sapendo quali schede caricano le gambe.
     *
     * @param heavyLegs per id di scheda, da {@link HeavyLegs#ofPlans}; una scheda assente è «non si sa»
     */
    static List<WeekRearranger.Session> asSessions(List<PlannedSession> rows,
            Map<UUID, Boolean> heavyLegs) {
        List<WeekRearranger.Session> out = new ArrayList<>();
        for (PlannedSession row : rows) {
            BigDecimal longestOther = rows.stream()
                    .filter(other -> other != row && other.getSport() == SportType.RUNNING
                            && other.getDistanceKm() != null
                            && TrainingWeek.containing(other.getPlannedOn()).monday()
                                    .equals(TrainingWeek.containing(row.getPlannedOn()).monday()))
                    .map(PlannedSession::getDistanceKm)
                    .max(BigDecimal::compareTo).orElse(null);
            out.add(new WeekRearranger.Session(row.getId(), row.getSport(),
                    WeekRearranger.kindOf(row.getSessionKind(), row.getSport(), row.getNote(),
                            row.getDistanceKm(), longestOther),
                    row.getPlannedOn(), row.getDistanceKm(),
                    row.getStatus() == PlannedStatus.PLANNED,
                    row.getPlanId() == null ? null : heavyLegs.get(row.getPlanId())));
        }
        return out;
    }

    /** I cambiamenti del piano come passi da conservare e ricontrollare. */
    public static List<Step> stepsOf(List<Change> changes) {
        return changes.stream().map(change -> new Step(change.op().name(), change.session().id(),
                change.session().day().toString(), change.session().km(),
                change.to() == null ? null : change.to().toString(), change.km())).toList();
    }

    // ---------- applicare ----------

    /**
     * Applica i passi, tutti o nessuno.
     *
     * @return null quando è fatto, o la chiave del motivo per cui non si è scritto niente
     */
    @Transactional
    public String apply(UUID userId, List<Step> steps) {
        if (steps == null || steps.isEmpty()) {
            return "empty_rearrangement";
        }
        LocalDate today = clock.today(userId);
        Map<UUID, PlannedSession> rows = sessions.findAllById(steps.stream()
                        .map(Step::sessionId).filter(Objects::nonNull).collect(Collectors.toSet()))
                .stream()
                .filter(row -> row.getUserId().equals(userId))
                .collect(Collectors.toMap(PlannedSession::getId, Function.identity()));

        for (Step step : steps) {
            String problem = problemWith(step, rows.get(step.sessionId()), today);
            if (problem != null) {
                return problem;
            }
        }
        for (Step step : steps) {
            PlannedSession row = rows.get(step.sessionId());
            switch (step.op()) {
                case "MOVE", "CARRY" -> row.moveTo(LocalDate.parse(step.toDay()));
                case "SHORTEN", "RESIZE" -> row.resize(step.km());
                // "Ho deciso di non farlo": l'atleta ha confermato che salta. Non un salto senza
                // motivo, che WeekHabits conterebbe come un giorno difficile (vedi isAMiss).
                case "DROP" -> row.skip(SkipReason.CHOSE_NOT_TO);
                case "REOPEN" -> row.reopen();
                default -> throw new IllegalStateException("validated above");
            }
        }
        planned.agendaChanged(userId);
        return null;
    }

    /** Perché questo passo non si può applicare, o null. */
    private static String problemWith(Step step, PlannedSession row, LocalDate today) {
        if (row == null || step.op() == null) {
            return "session_no_longer_available";
        }
        if (!row.getPlannedOn().toString().equals(step.expectedDay())) {
            return "week_changed_since";
        }
        boolean wantsOpen = !"REOPEN".equals(step.op());
        PlannedStatus needed = wantsOpen ? PlannedStatus.PLANNED : PlannedStatus.SKIPPED;
        if (row.getStatus() != needed) {
            return "week_changed_since";
        }
        switch (step.op()) {
            case "MOVE", "CARRY" -> {
                LocalDate to = parse(step.toDay());
                if (to == null || to.isBefore(today) || to.isAfter(today.plusDays(MOST_DAYS_AHEAD))) {
                    return "day_not_in_current_week";
                }
            }
            case "SHORTEN", "RESIZE" -> {
                if (!Objects.equals(scaled(row.getDistanceKm()), scaled(step.expectedKm()))) {
                    return "week_changed_since";
                }
                if (step.km() == null || step.km().signum() <= 0
                        || step.km().compareTo(BigDecimal.valueOf(500)) > 0) {
                    return "invalid_stored_proposal";
                }
            }
            case "DROP", "REOPEN" -> {
                // Niente da controllare oltre al giorno e allo stato.
            }
            default -> {
                return "invalid_stored_proposal";
            }
        }
        return null;
    }

    /** Lo stesso numero scritto con una o due cifre dopo la virgola resta lo stesso numero. */
    private static BigDecimal scaled(BigDecimal km) {
        return km == null ? null : km.stripTrailingZeros();
    }

    private static LocalDate parse(String iso) {
        try {
            return iso == null ? null : LocalDate.parse(iso);
        } catch (java.time.format.DateTimeParseException unreadable) {
            return null;
        }
    }

    /**
     * Il contrario dei passi appena applicati, per tornare indietro.
     *
     * <p>Ogni passo inverso parte da dove il passo lo ha lasciato: una seduta spostata a giovedì si
     * rimette a mercoledì solo se è ancora a giovedì, per la stessa regola del tutti o nessuno.
     */
    public static List<Step> inverseOf(List<Step> applied) {
        // Dove sta ogni seduta DOPO i passi: un lento spostato e accorciato si riallunga dove e'
        // finito, non dove era.
        Map<UUID, String> landed = new java.util.HashMap<>();
        applied.stream().filter(s -> "MOVE".equals(s.op()) || "CARRY".equals(s.op()))
                .forEach(s -> landed.put(s.sessionId(), s.toDay()));
        List<Step> back = new ArrayList<>();
        for (Step step : applied) {
            switch (step.op()) {
                case "MOVE", "CARRY" -> back.add(new Step("MOVE", step.sessionId(), step.toDay(),
                        null, step.expectedDay(), null));
                case "SHORTEN", "RESIZE" -> back.add(new Step("RESIZE", step.sessionId(),
                        landed.getOrDefault(step.sessionId(), step.expectedDay()), step.km(), null,
                        step.expectedKm()));
                case "DROP" -> back.add(new Step("REOPEN", step.sessionId(), step.expectedDay(),
                        null, null, null));
                case "REOPEN" -> back.add(new Step("DROP", step.sessionId(), step.expectedDay(),
                        null, null, null));
                default -> {
                    // Un passo sconosciuto non ha inverso: apply lo avrebbe già rifiutato.
                }
            }
        }
        return back;
    }
}
