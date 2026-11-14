package app.myono.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
 * ({@code ExerciseReader}), e qui il commit non c'è.
 */
@Service
public class PlanProposals {

    /** Quante settimane si mostrano al più: un piano lungo un anno si legge dalla sua pagina, dopo la conferma. */
    static final int MOST_WEEKS = 26;

    /**
     * Quanti mesi di calendario si mostrano al più (07/11): i primi tre, che sono quelli che l'atleta guarda per dire «sì»; il
     * resto lo mostra la pagina del piano, dopo la conferma.
     */
    static final int MOST_MONTHS = 3;

    /**
     * Quello che la proposta mostra.
     *
     * @param outcome il risultato della creazione: un rifiuto o una domanda tornano al modulo come prima
     * @param plan    il piano come lo mostrerebbe la sua pagina (titolo, date), o null se non è nato
     * @param weeks   le sue settimane, dalla prima, al più {@link #MOST_WEEKS}
     * @param gymsInARow le coppie di giorni di fila con due palestre («mer 11 e gio 12 nov»), che la proposta segnala
     *                (06/11, Davide: «Anche palestre di fila deve essere segnalato»)
     * @param months  i mesi del piano come il calendario di «Attività programmate», al più {@link #MOST_MONTHS}, con le date
     *                segnate (07/11, Luca: «la prima schermata del piano [...] deve mostrarmi il calendario mensile»); vuoto
     *                se il piano non è nato
     * @param moreMonths quanti mesi del piano restano fuori dai {@link #MOST_MONTHS}
     */
    public record Proposal(PlanBookService.Outcome outcome, PlanCard plan, List<PlanWeekView> weeks,
            List<String> gymsInARow, List<PlannedSessionService.MonthGrid> months, int moreMonths) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Proposal {
            gymsInARow = gymsInARow == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(gymsInARow));
            months = months == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(months));
            weeks = weeks == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(weeks));
        }

        public Proposal(PlanBookService.Outcome outcome, PlanCard plan, List<PlanWeekView> weeks) {
            this(outcome, plan, weeks, List.of(), List.of(), 0);
        }

        public boolean created() {
            return outcome.created();
        }
    }

    private final PlanBookService book;
    private final PlanCalendar calendar;
    private final TransactionTemplate transactions;
    private final EntityManager entities;
    private final app.myono.repository.PlannedSessionRepository sessions;
    private final PlannedSessionService planned;
    private final AthleteEventService events;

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

    /** Il piano di questa richiesta, scritto e letto in una transazione che si annulla. */
    public Proposal propose(UUID userId, PlanBookService.Request request, Locale locale) {
        return transactions.execute(status -> {
            status.setRollbackOnly();
            PlanBookService.Outcome outcome = book.create(userId, request);
            if (!outcome.created()) {
                return new Proposal(outcome, null, List.of());
            }
            // Le righe sono ancora nella sessione di Hibernate: le letture fatte con JDBC non le vedrebbero.
            entities.flush();
            List<PlanWeekView> weeks = new ArrayList<>();
            Optional<PlanWeekView> first = calendar.week(userId, outcome.planId(), 1, locale);
            first.ifPresent(weeks::add);
            int total = first.map(PlanWeekView::total).orElse(0);
            for (int n = 2; n <= Math.min(total, MOST_WEEKS); n++) {
                calendar.week(userId, outcome.planId(), n, locale).ifPresent(weeks::add);
            }
            List<app.myono.model.PlannedSession> rows = sessions.findByUserIdAndMacroCycleIdAndPlannedOnGreaterThanEqual(
                    userId, outcome.planId(), java.time.LocalDate.of(2000, 1, 1));
            // I mesi del piano, letti anche loro prima di annullare: il calendario di «Attività programmate» con le sedute
            // della proposta, quelle che c'erano già e le date segnate - i test del piano compresi (07/11).
            List<PlannedSessionService.MonthGrid> months = new ArrayList<>();
            int more = 0;
            // Dall'inizio del piano, non dalla sua prima seduta: un mese che comincia già pieno di sedute d'altro (un altro
            // piano, scritte a mano) è quello che l'atleta deve vedere per dire sì, anche se il piano lì non scrive niente.
            var days = rows.stream().map(app.myono.model.PlannedSession::getPlannedOn)
                    .filter(java.util.Objects::nonNull).sorted().toList();
            var cycle = entities.find(app.myono.model.MacroCycle.class, outcome.planId());
            java.time.LocalDate starts = cycle != null && cycle.getStartedOn() != null ? cycle.getStartedOn()
                    : days.isEmpty() ? null : days.get(0);
            if (starts != null) {
                java.time.YearMonth from = java.time.YearMonth.from(starts);
                java.time.YearMonth to = days.isEmpty() ? from
                        : java.time.YearMonth.from(days.get(days.size() - 1));
                for (java.time.YearMonth month = from; !month.isAfter(to); month = month.plusMonths(1)) {
                    if (months.size() == MOST_MONTHS) {
                        more++;
                        continue;
                    }
                    var grid = planned.month(userId, month);
                    months.add(grid.withEvents(events.between(userId, grid.cells().get(0).day(),
                            grid.cells().get(grid.cells().size() - 1).day())));
                }
            }
            return new Proposal(outcome, book.card(userId, outcome.planId(), locale).orElse(null), List.copyOf(weeks),
                    gymsInARow(rows, locale), List.copyOf(months), more);
        });
    }
}
