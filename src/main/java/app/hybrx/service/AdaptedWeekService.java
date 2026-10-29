package app.hybrx.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.AdaptedWeek;
import app.hybrx.dto.AvailableWeek;
import app.hybrx.dto.DayAvailability;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SessionKind;
import app.hybrx.service.WeekRearranger.Change;
import app.hybrx.service.WeekRearranger.Op;

/**
 * La settimana del piano a lungo termine messa nei giorni e nei minuti di «Stile di vita e orari», e la sua conferma (Luca,
 * 29/10: «La settimana deve di default [essere] caricata con le attività previste dal piano a lungo termine, modificata in
 * base alle disponibilità dell'utente», con «Va bene così» sempre; docs/lavoro/SETTIMANA-ADATTIVA.md §3.8, fase B2).
 *
 * <p>Una responsabilità che nessuna classe aveva: <b>dire alla pagina degli orari come il piano sta nei suoi giorni</b>. Il
 * calendario lo calcola {@link WeekRearranger} attraverso {@link WeekRearrangementService#forTheWeek}, con le regole di
 * sempre; qui si mettono in due file (il piano, la settimana adattata), si scrive il perché di ogni cambiamento a parole -
 * mai una soglia né una regola, la stessa scelta della carta del mattino (§5.3) - e si conferma.
 *
 * <p><b>Niente passa dal modello</b>: le frasi sono di Java, dai fatti che ha in mano (il riposo, i minuti, le abitudini). La
 * pagina le paga zero, e una settimana che non cambia non costa niente.
 */
@Service
public class AdaptedWeekService {

    private final WeekRearrangementService rearrangement;
    private final WeekAvailabilityService availability;
    private final MessageSource messages;

    public AdaptedWeekService(WeekRearrangementService rearrangement, WeekAvailabilityService availability,
            MessageSource messages) {
        this.rearrangement = rearrangement;
        this.availability = availability;
        this.messages = messages;
    }

    /**
     * Il piano della settimana del lunedì {@code monday} e la stessa adattata, o vuoto quando non c'è niente da adattare: gli
     * orari mai impostati (nessun limite: «adattata ai tuoi orari» sarebbe falso), o nessuna seduta di un piano.
     */
    @Transactional(readOnly = true)
    public Optional<AdaptedWeek> of(UUID userId, LocalDate monday, Locale locale) {
        WeekRearrangementService.ForTheWeek week = rearrangement.forTheWeek(userId, monday);
        if (!week.days().isSet() || week.rows().stream().noneMatch(row -> row.getMacroCycleId() != null)) {
            return Optional.empty();
        }
        return Optional.of(build(monday, week, locale));
    }

    /**
     * «Va bene così» ({@code adapt}) o «Tieni il piano com'era»: la settimana degli orari diventa confermata, e con il primo
     * i cambiamenti si applicano tutti o nessuno ({@link WeekRearrangementService#apply(UUID, List, LocalDate)}).
     *
     * <p>I passi non arrivano dalla pagina: si ricalcolano qui, e si applicano solo se sono quelli che la pagina mostrava
     * ({@code seen}, l'impronta). Una settimana cambiata nel frattempo - un giorno degli orari salvato in un'altra scheda,
     * una seduta spostata a mano - torna sulla pagina com'è adesso, invece di applicare qualcosa che l'atleta non ha visto.
     *
     * @return la chiave del rifiuto, o null quando è fatto
     */
    @Transactional
    public String confirm(UUID userId, LocalDate today, LocalDate monday, boolean adapt, String seen) {
        if (!WeekAvailabilityService.settable(monday, today)) {
            return "availability.error.confirm";
        }
        if (adapt) {
            WeekRearrangementService.ForTheWeek week = rearrangement.forTheWeek(userId, monday);
            List<Change> changes = shown(week.plan());
            List<WeekRearrangementService.Step> steps = WeekRearrangementService.stepsOf(changes);
            if (!fingerprint(steps).equals(seen)) {
                return "adapted.error.changed";
            }
            if (!steps.isEmpty()
                    && rearrangement.apply(userId, steps, TrainingWeek.containing(monday).sunday()).problem() != null) {
                return "adapted.error.changed";
            }
        }
        return availability.confirm(userId, today, monday).isPresent() ? null : "availability.error.confirm";
    }

    /** I cambiamenti che la pagina mostra: nessuno quando il riorganizzatore non trova una settimana che tenga le regole. */
    private static List<Change> shown(WeekRearranger.Plan plan) {
        return plan.found() ? plan.changes() : List.of();
    }

    /** L'impronta dei passi: corta, e la stessa per gli stessi passi. */
    static String fingerprint(List<WeekRearrangementService.Step> steps) {
        return Integer.toHexString(steps.toString().hashCode());
    }

    // ---------- le due file ----------

    private AdaptedWeek build(LocalDate monday, WeekRearrangementService.ForTheWeek week, Locale locale) {
        List<Change> changes = shown(week.plan());
        // Gli spostamenti nell'ordine dei giorni di partenza: il primo ha la tinta più chiara.
        List<Change> moves = changes.stream().filter(c -> c.op() == Op.MOVE)
                .sorted(Comparator.comparing((Change c) -> c.session().day()).thenComparing(Change::to)).toList();
        Map<UUID, String> lookOf = new HashMap<>();
        for (int n = 0; n < moves.size(); n++) {
            lookOf.put(moves.get(n).session().id(), AdaptedWeek.LOOKS.get(n % AdaptedWeek.LOOKS.size()));
        }
        Map<UUID, LocalDate> dayOf = new HashMap<>();
        Map<UUID, BigDecimal> shorterOf = new HashMap<>();
        java.util.Set<UUID> dropped = new java.util.HashSet<>();
        for (Change change : changes) {
            switch (change.op()) {
                case MOVE -> dayOf.put(change.session().id(), change.to());
                case SHORTEN -> shorterOf.put(change.session().id(), change.km());
                case DROP -> dropped.add(change.session().id());
                case CARRY -> {
                    // Mai qui: forTheWeek non passa la settimana dopo.
                }
            }
        }

        List<AdaptedWeek.Change> drawn = new ArrayList<>();
        for (Change move : moves) {
            drawn.add(change(drawn.size(), AdaptedWeek.Op.MOVE, move, lookOf.get(move.session().id()), week, locale));
        }
        // Il riorganizzatore accorcia solo un lento che ha spostato: il perché va sul giorno dove arriva, non su quello che lascia.
        changes.stream().filter(c -> c.op() == Op.SHORTEN)
                .forEach(c -> drawn.add(change(drawn.size(), AdaptedWeek.Op.SHORTEN,
                        new Change(Op.SHORTEN, c.session(), dayOf.get(c.session().id()), c.km()), null, week, locale)));
        changes.stream().filter(c -> c.op() == Op.DROP)
                .forEach(c -> drawn.add(change(drawn.size(), AdaptedWeek.Op.DROP, c, null, week, locale)));

        List<AdaptedWeek.Day> plan = new ArrayList<>();
        List<AdaptedWeek.Day> adapted = new ArrayList<>();
        for (int col = 0; col < 7; col++) {
            LocalDate date = monday.plusDays(col);
            int at = col;
            List<AdaptedWeek.Item> planned = week.rows().stream().filter(row -> row.getPlannedOn().equals(date))
                    .map(row -> item(row, row.getDistanceKm(), lookOf.get(row.getId()), false, dropped.contains(row.getId())))
                    .toList();
            String leaving = planned.stream().map(AdaptedWeek.Item::look).filter(java.util.Objects::nonNull).findFirst()
                    .orElse(null);
            plan.add(new AdaptedWeek.Day(col, date, planned, leaving, touches(drawn, c -> c.from() == at)));

            List<AdaptedWeek.Item> there = week.rows().stream()
                    .filter(row -> !dropped.contains(row.getId())
                            && dayOf.getOrDefault(row.getId(), row.getPlannedOn()).equals(date))
                    .map(row -> item(row, shorterOf.getOrDefault(row.getId(), row.getDistanceKm()), lookOf.get(row.getId()),
                            shorterOf.containsKey(row.getId()), false))
                    .toList();
            String arriving = week.rows().stream().filter(row -> date.equals(dayOf.get(row.getId())))
                    .map(row -> lookOf.get(row.getId())).findFirst().orElse(null);
            adapted.add(new AdaptedWeek.Day(col, date, there, arriving,
                    touches(drawn, c -> c.to() == at || c.from() == at)));
        }
        return new AdaptedWeek(monday, plan, adapted, drawn,
                fingerprint(WeekRearrangementService.stepsOf(changes)));
    }

    private static AdaptedWeek.Item item(PlannedSession row, BigDecimal km, String look, boolean eased, boolean dropped) {
        return new AdaptedWeek.Item(row.getSport(), km, row.getDurationMin() == null ? null : row.getDurationMin().intValue(),
                look, eased, dropped);
    }

    private static String touches(List<AdaptedWeek.Change> drawn, java.util.function.Predicate<AdaptedWeek.Change> which) {
        return drawn.stream().filter(which).map(c -> String.valueOf(c.k())).collect(Collectors.joining(" "));
    }

    // ---------- il perché, a parole ----------

    private AdaptedWeek.Change change(int k, AdaptedWeek.Op op, Change change, String look,
            WeekRearrangementService.ForTheWeek week, Locale locale) {
        WeekRearranger.Session session = change.session();
        LocalDate monday = TrainingWeek.containing(session.day()).monday();
        int from = (int) java.time.temporal.ChronoUnit.DAYS.between(monday, session.day());
        // Per SHORTEN il giorno dove la seduta finisce, o null se resta dov'è; per DROP sempre null.
        int to = change.to() == null ? from : (int) java.time.temporal.ChronoUnit.DAYS.between(monday, change.to());
        AdaptedWeek.Item item = new AdaptedWeek.Item(session.sport(), session.km(), session.minutes(), null, false, false);
        String name = name(session, locale);
        String title = switch (op) {
            case MOVE, DROP -> joined(name, item.label(locale));
            case SHORTEN -> joined(name, item.label(locale) + " → "
                    + new AdaptedWeek.Item(session.sport(), change.km(), null, null, false, false).label(locale));
        };
        String why = switch (op) {
            case MOVE -> word("adapted.why.moved", locale, dayName(session.day(), locale), dayName(change.to(), locale))
                    + " " + leaving(session, week, locale) + arriving(change.to(), week.days(), locale);
            case SHORTEN -> word("adapted.why.shorter", locale);
            case DROP -> word(session.minutes() != null && !fitsSomewhere(session, week.days())
                    ? "adapted.why.drop.time" : "adapted.why.drop", locale,
                    session.minutes() == null ? "" : DayAvailability.longLabel(session.minutes()));
        };
        return new AdaptedWeek.Change(k, op, from, to, look, title, why);
    }

    /** Perché lascia il suo giorno: il riposo, un giorno in cui non si allena mai, il tempo, o le altre sedute. */
    private String leaving(WeekRearranger.Session session, WeekRearrangementService.ForTheWeek week, Locale locale) {
        LocalDate day = session.day();
        Integer room = week.days().minutesOn(day);
        String name = capitalized(dayName(day, locale), locale);
        if (room != null && room == 0) {
            return word("adapted.why.rest", locale, name);
        }
        if (week.habits().never().contains(day.getDayOfWeek())) {
            return word("adapted.why.never", locale, name);
        }
        if (room != null && session.minutes() != null && session.minutes() > room) {
            return word("adapted.why.short", locale, name, DayAvailability.longLabel(room),
                    DayAvailability.longLabel(session.minutes()));
        }
        return word("adapted.why.balance", locale);
    }

    /** Il tempo del giorno d'arrivo e quando, se la settimana degli orari lo dice. */
    private String arriving(LocalDate day, AvailableWeek days, Locale locale) {
        DayAvailability there = days.day(day.getDayOfWeek());
        if (!there.trains()) {
            return "";
        }
        String moments = there.momentsInOrder().stream()
                .map(m -> word("availability.moment." + m.name(), locale).toLowerCase(locale))
                .collect(Collectors.joining(", "));
        return " " + word("adapted.why.there", locale, capitalized(dayName(day, locale), locale),
                DayAvailability.longLabel(there.minutes()), moments);
    }

    /** Se c'è almeno un giorno della settimana con il tempo che la seduta chiede. */
    private static boolean fitsSomewhere(WeekRearranger.Session session, AvailableWeek days) {
        return days.days().stream().anyMatch(day -> day.trains() && day.minutes() >= session.minutes());
    }

    /** «Il lungo», «Le ripetute», o il nome della disciplina quando il tipo non c'è. */
    private String name(WeekRearranger.Session session, Locale locale) {
        SessionKind kind = session.kind();
        if (kind != null) {
            return word("adapted.kind." + kind.name(), locale);
        }
        return session.sport() == null ? word("adapted.kind.session", locale)
                : word("sport." + session.sport().name().toLowerCase(Locale.ROOT), locale);
    }

    private static String joined(String name, String label) {
        return label.isEmpty() ? name : name + " · " + label;
    }

    private static String dayName(LocalDate day, Locale locale) {
        return day.getDayOfWeek().getDisplayName(TextStyle.FULL, locale);
    }

    private static String capitalized(String text, Locale locale) {
        return text.isEmpty() ? text : text.substring(0, 1).toUpperCase(locale) + text.substring(1);
    }

    private String word(String key, Locale locale, Object... args) {
        return messages.getMessage(key, args, locale);
    }
}
