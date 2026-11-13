package app.myono.service;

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

import app.myono.dto.AdaptedWeek;
import app.myono.dto.AvailableWeek;
import app.myono.dto.DayAvailability;
import app.myono.model.PlannedSession;
import app.myono.model.SessionKind;
import app.myono.service.WeekRearranger.Change;
import app.myono.service.WeekRearranger.Op;

/**
 * La settimana del piano a lungo termine messa nei giorni e nei minuti di «Stile di vita e orari», e la sua conferma (Luca,
 * 29/10: «La settimana deve di default [essere] caricata con le attività previste dal piano a lungo termine, modificata in
 * base alle disponibilità dell'utente», con «Applica» sempre (era «Va bene così» fino al 01/11); docs/lavoro/SETTIMANA-ADATTIVA.md §3.8, fase B2).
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
    private final PlanCalendar calendar;
    private final MessageSource messages;
    private final app.myono.repository.PlannedSessionRepository sessions;

    /**
     * Le regole della settimana che le sedute spostate a mano rompono adesso (M2, 01/11), come chiavi della frase
     * ({@code planned.broken.*}): dette sotto «Spostata», senza spostare niente. Una per regola, nell'ordine dell'elenco.
     */
    public List<String> brokenByHand(UUID userId, java.util.Collection<UUID> moved) {
        java.util.Set<WeekRearranger.Broken> broken = java.util.EnumSet.noneOf(WeekRearranger.Broken.class);
        for (UUID id : moved) {
            broken.addAll(rearrangement.breaksOfAHandMove(userId, id));
        }
        return broken.stream().map(rule -> "planned.broken." + rule.name()).toList();
    }

    public AdaptedWeekService(WeekRearrangementService rearrangement, WeekAvailabilityService availability,
            PlanCalendar calendar, MessageSource messages, app.myono.repository.PlannedSessionRepository sessions) {
        this.rearrangement = rearrangement;
        this.availability = availability;
        this.calendar = calendar;
        this.messages = messages;
        this.sessions = sessions;
    }

    /**
     * Quante sedute di un piano ha la settimana del lunedì {@code monday}, e quante sono chiave (il lungo, le ripetute: {@link
     * PlanReconciliation#isKey(app.myono.model.SessionKind)}): la carta «Sistema la settimana» in home (31/10, F4 di DA-FARE §49) lo dice prima di chiedere
     * gli orari. Letta solo la domenica e il lunedì, quando la carta c'è.
     */
    @Transactional(readOnly = true)
    public PlannedWeek plannedOf(UUID userId, LocalDate monday) {
        LocalDate sunday = monday.plusDays(6);
        List<app.myono.model.PlannedSession> ofThePlan = rearrangement.forTheWeek(userId, monday).rows().stream()
                .filter(row -> row.getMacroCycleId() != null && !row.getPlannedOn().isBefore(monday)
                        && !row.getPlannedOn().isAfter(sunday))
                .toList();
        int key = (int) ofThePlan.stream().filter(row -> PlanReconciliation.isKey(row.getSessionKind())).count();
        return new PlannedWeek(ofThePlan.size(), key);
    }

    /** Le sedute di un piano in una settimana, e quante sono chiave. */
    public record PlannedWeek(int sessions, int key) {
        public boolean any() {
            return sessions > 0;
        }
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
        return Optional.of(build(monday, week, reconcile(userId, monday, week), null, locale));
    }

    /**
     * L'anteprima di «Ripianifica la settimana» (30/10): la settimana del lunedì {@code monday} con quello che l'atleta ha
     * chiesto, nelle due file con le frecce come sotto gli orari. Vuota quando la settimana non ha sedute da qui alla
     * domenica. Il riorganizzatore che non trova una settimana che tenga le regole lascia la settimana com'è: la pagina lo
     * dice ({@link Preview#possible}).
     */
    @Transactional(readOnly = true)
    public Optional<Preview> ofRequest(UUID userId, LocalDate monday, app.myono.dto.WeekRequest request, Locale locale) {
        WeekRearrangementService.ForTheWeek week = rearrangement.forTheRequest(userId, monday, request);
        if (week.rows().stream().noneMatch(row -> !row.getPlannedOn().isBefore(week.firstDay()))) {
            return Optional.empty();
        }
        return Optional.of(new Preview(build(monday, week, reconcile(userId, monday, week), request, locale),
                week.plan().found(), week.doublesWouldKeep(), week.alikeWouldKeep()));
    }

    /**
     * La settimana che il coach in chat propone, calcolata come quella di «Riorganizza» (F1, 30/10, DA-FARE §49: «un motore,
     * una porta»). Fino a qui la chat aveva un calcolo suo ({@link WeekRearrangementService#propose}): spostava anche le sedute
     * scritte a mano, mandava le ripetute alla settimana dopo, e non riconciliava col piano, quindi la stessa frase dava una
     * settimana in chat e un'altra nel foglio. Ora i passi sono quelli dell'anteprima: le sedute di un piano e quelle che la
     * richiesta tocca, i km persi ripresi sui lenti, e la seduta chiave che non sta detta, non tolta in silenzio.
     *
     * @param planDoesNotFit una seduta chiave non sta: le soluzioni si scelgono nell'anteprima di «Riorganizza», non in chat
     * @param handMoved      i passi toccano sedute che l'atleta ha spostato a mano nell'agenda: la proposta lo dice
     * @param alikeWouldKeep quante sedute in meno salterebbero con due attività uguali di fila, per chi ha scelto «Quando
     *                       approvo io» e non ha ancora risposto (05/11): il coach lo chiede prima di proporre
     */
    public record ForChat(WeekRearranger.Plan plan, List<WeekRearrangementService.Step> steps,
            List<PlanReconciliation.Extension> extensions, boolean planDoesNotFit, boolean handMoved,
            long alikeWouldKeep) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public ForChat {
            extensions = extensions == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(extensions));
            steps = steps == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(steps));
        }

        /** Senza la domanda delle attività uguali di fila. */
        public ForChat(WeekRearranger.Plan plan, List<WeekRearrangementService.Step> steps,
                List<PlanReconciliation.Extension> extensions, boolean planDoesNotFit, boolean handMoved) {
            this(plan, steps, extensions, planDoesNotFit, handMoved, 0);
        }
    }

    /** La proposta della chat per la settimana del lunedì {@code monday}, con la richiesta tradotta dal coach. */
    @Transactional(readOnly = true)
    public ForChat forChat(UUID userId, LocalDate monday, app.myono.dto.WeekRequest request) {
        WeekRearrangementService.ForTheWeek week = rearrangement.forTheRequest(userId, monday, request);
        Reconciled reconciled = reconcile(userId, monday, week);
        return new ForChat(week.plan(), reconciled.steps(), reconciled.extensions(), reconciled.key() != null,
                touchesTheHandMoved(week, reconciled.steps()), week.alikeWouldKeep());
    }

    /**
     * L'anteprima di una richiesta.
     *
     * @param possible false quando nessuna settimana tiene le regole con quello che è stato chiesto: niente cambia
     */
    public record Preview(AdaptedWeek week, boolean possible, long doublesWouldKeep, long alikeWouldKeep) {

        /** Senza la domanda sulle due sedute nello stesso giorno. */
        public Preview(AdaptedWeek week, boolean possible) {
            this(week, possible, 0);
        }

        /** Senza la domanda di «Quando approvo io» sulle attività uguali di fila (05/11). */
        public Preview(AdaptedWeek week, boolean possible, long doublesWouldKeep) {
            this(week, possible, doublesWouldKeep, 0);
        }
    }

    /**
     * «Applica» sotto l'anteprima: i passi ricalcolati dalla stessa richiesta, tutti o nessuno, solo se sono quelli che
     * l'anteprima mostrava ({@code seen}); con «Il piano non torna», la soluzione scelta. La settimana degli orari non si
     * tocca: la richiesta vale per questa settimana, non per le prossime. Se i passi toccano una seduta spostata a mano e
     * l'atleta non ha ancora risposto, non si scrive niente e torna {@link #HAND_MOVED}: la pagina fa la domanda. Una
     * settimana che va già bene (nessun passo, la stessa impronta) è fatta senza scrivere niente (04/11).
     *
     * @return la chiave del rifiuto, {@link #HAND_MOVED}, o null quando è fatto
     */
    @Transactional
    public String applyRequest(UUID userId, LocalDate monday, app.myono.dto.WeekRequest request, String seen,
            String choice, Locale locale) {
        WeekRearrangementService.ForTheWeek week = rearrangement.forTheRequest(userId, monday, request);
        Reconciled reconciled = reconcile(userId, monday, week);
        List<WeekRearrangementService.Step> steps = reconciled.steps();
        Map<UUID, LocalDate> tests = week.testMoves(request);
        if (!fingerprint(steps, tests).equals(seen)) {
            return "replan.error.changed";
        }
        // Una settimana che va già bene si applica anche lei (04/11, Luca, sull'anteprima «non cambia niente» senza un modo di
        // chiuderla: «non permette di salvarla»): niente da scrivere, ed è fatto. Fino a qui era «la settimana è cambiata
        // intanto», che non era vero. I test spostati sì: la loro data si scrive anche senza passi (04/11).
        if (steps.isEmpty() && reconciled.key() == null) {
            return rearrangement.moveTests(userId, week, tests) ? null : "replan.error.changed";
        }
        // Prima di toccare una seduta spostata a mano si chiede (Luca, 30/10: «hai spostato manualmente delle sedute, vuoi
        // spostarle o preferisci lasciarle così?»), una volta: la risposta viaggia nella richiesta.
        if (request.handMoved() == null && touchesTheHandMoved(week, steps)) {
            return HAND_MOVED;
        }
        PlanReconciliation.Solution solution = null;
        if (reconciled.key() != null) {
            solution = PlanReconciliation.chosen(reconciled.solutions(), choice).orElse(null);
            if (solution == null) {
                return "replan.error.changed";
            }
            steps = reconciled.withSolution(solution);
        }
        // I test prima delle sedute, e tutti o nessuno: un test cambiato intanto ferma tutto prima che si scriva una seduta.
        if (!rearrangement.testsStillThere(userId, week, tests)) {
            return "replan.error.changed";
        }
        if (rearrangement.apply(userId, steps, TrainingWeek.containing(monday).sunday()).problem() != null) {
            return "replan.error.changed";
        }
        rearrangement.moveTests(userId, week, tests);
        if (solution != null && solution.kind() == PlanReconciliation.Kind.REPLAN) {
            calendar.replanFrom(userId, week.planOf(reconciled.key().id()), monday.plusWeeks(1), locale);
        }
        return null;
    }

    /** La risposta di {@link #applyRequest} quando prima va chiesto delle sedute spostate a mano: niente è scritto. */
    public static final String HAND_MOVED = "replan.ask.handMoved";

    /** Se un passo sposta, accorcia o toglie una seduta che l'atleta ha spostato a mano nell'agenda. */
    private static boolean touchesTheHandMoved(WeekRearrangementService.ForTheWeek week,
            List<WeekRearrangementService.Step> steps) {
        java.util.Set<UUID> byHand = week.rows().stream().filter(app.myono.model.PlannedSession::isMovedByHand)
                .map(app.myono.model.PlannedSession::getId).collect(java.util.stream.Collectors.toSet());
        return steps.stream().anyMatch(step -> byHand.contains(step.sessionId()));
    }

    /**
     * «Applica» ({@code adapt}) o «Lascia com'è»: la settimana degli orari diventa confermata, e con il primo
     * i cambiamenti si applicano tutti o nessuno ({@link WeekRearrangementService#apply(UUID, List, LocalDate)}).
     *
     * <p>I passi non arrivano dalla pagina: si ricalcolano qui, e si applicano solo se sono quelli che la pagina mostrava
     * ({@code seen}, l'impronta). Una settimana cambiata nel frattempo - un giorno degli orari salvato in un'altra scheda,
     * una seduta spostata a mano - torna sulla pagina com'è adesso, invece di applicare qualcosa che l'atleta non ha visto.
     *
     * <p>Con «Il piano non torna» la soluzione scelta ({@code choice}, un codice dell'elenco chiuso) prende il posto del salto
     * della seduta chiave; «Ripianificare il resto del blocco» riscrive le settimane del piano dal lunedì dopo, quando il
     * resto è applicato. Una soluzione che non c'è più, o un riquadro senza scelta, non applica niente.
     *
     * @return la chiave del rifiuto, o null quando è fatto
     */
    @Transactional
    public String confirm(UUID userId, LocalDate today, LocalDate monday, boolean adapt, String seen, String choice,
            Locale locale) {
        if (!WeekAvailabilityService.settable(monday, today)) {
            return "availability.error.confirm";
        }
        if (adapt) {
            WeekRearrangementService.ForTheWeek week = rearrangement.forTheWeek(userId, monday);
            Reconciled reconciled = reconcile(userId, monday, week);
            List<WeekRearrangementService.Step> steps = reconciled.steps();
            if (!fingerprint(steps).equals(seen)) {
                return "adapted.error.changed";
            }
            PlanReconciliation.Solution solution = null;
            if (reconciled.key() != null) {
                solution = PlanReconciliation.chosen(reconciled.solutions(), choice).orElse(null);
                if (solution == null) {
                    return "adapted.error.changed";
                }
                steps = reconciled.withSolution(solution);
            }
            if (!steps.isEmpty()
                    && rearrangement.apply(userId, steps, TrainingWeek.containing(monday).sunday()).problem() != null) {
                return "adapted.error.changed";
            }
            if (solution != null && solution.kind() == PlanReconciliation.Kind.REPLAN) {
                calendar.replanFrom(userId, week.planOf(reconciled.key().id()), monday.plusWeeks(1), locale);
            }
        }
        return availability.confirm(userId, today, monday).isPresent() ? null : "availability.error.confirm";
    }

    // ---------- il piano, riconciliato ----------

    /**
     * La settimana riconciliata col piano (fase B2, seconda parte, §3.8): i cambiamenti del riorganizzatore, i lenti allungati
     * per riprendere i chilometri persi, e la seduta chiave che salta con le sue soluzioni.
     *
     * @param key       la seduta chiave che salta, o null
     * @param asks      i chilometri di corsa che il piano chiede alla settimana
     * @param without   quelli che restano con i cambiamenti, senza la seduta chiave
     */
    record Reconciled(List<Change> changes, List<PlanReconciliation.Extension> extensions, WeekRearranger.Session key,
            List<PlanReconciliation.Solution> solutions, BigDecimal asks, BigDecimal without,
            List<WeekRearranger.Session> recovered, List<Back> back) {

        Reconciled {
            back = back == null ? List.of() : List.copyOf(back);
        }

        /** I passi che la pagina mostra, e che la sua impronta riassume: il salto della seduta chiave compreso. */
        List<WeekRearrangementService.Step> steps() {
            List<WeekRearrangementService.Step> steps = new ArrayList<>(WeekRearrangementService.stepsOf(changes));
            // Le sedute tolte oggi per un dolore che tornano (07/11): si riaprono, nel loro giorno o dove le ha messe la
            // ricerca. «Applica» ricontrolla che siano ancora saltate e sul loro giorno.
            for (Back returning : back) {
                WeekRearranger.Session session = returning.session();
                steps.add(new WeekRearrangementService.Step("REOPEN", session.id(), session.day().toString(), session.km(),
                        returning.to().equals(session.day()) ? null : returning.to().toString(), null));
            }
            for (PlanReconciliation.Extension extension : extensions) {
                WeekRearranger.Session run = extension.session();
                steps.add(new WeekRearrangementService.Step("EXTEND", run.id(), run.day().toString(), run.km(), null,
                        extension.km(), run.minutes(), extension.minutes(), null));
            }
            // Le sedute i cui km gli allungamenti riprendono si segnano (M1, 30/10): la prossima anteprima non li riconta.
            if (!extensions.isEmpty()) {
                for (WeekRearranger.Session gone : recovered) {
                    steps.add(new WeekRearrangementService.Step("RECOVERED", gone.id(), gone.day().toString(), null, null,
                            null));
                }
            }
            return steps;
        }

        /** Gli stessi passi, con la soluzione scelta al posto del salto della seduta chiave. */
        List<WeekRearrangementService.Step> withSolution(PlanReconciliation.Solution solution) {
            List<WeekRearrangementService.Step> steps = new ArrayList<>(steps().stream()
                    .filter(step -> !(key.id().equals(step.sessionId()) && "DROP".equals(step.op()))).toList());
            steps.addAll(PlanReconciliation.stepsOf(key, solution));
            return steps;
        }
    }

    /** Una seduta tolta oggi per un dolore che torna, e il giorno dove torna (07/11). */
    record Back(WeekRearranger.Session session, LocalDate to) {
    }

    private Reconciled reconcile(UUID userId, LocalDate monday, WeekRearrangementService.ForTheWeek week) {
        List<Change> all = shown(week.plan());
        // Le sedute che tornano (07/11) non sono cambiamenti del piano: la ricerca le ha trattate da fare, e dove le ha
        // lasciate o spostate tornano lì; se le ha tolte restano tolte, senza una riga «salta» né km da riprendere.
        List<Back> back = new ArrayList<>();
        for (WeekRearranger.Session session : week.sessions()) {
            if (!week.comesBack(session.id())) {
                continue;
            }
            Change about = all.stream().filter(c -> c.session().id().equals(session.id())).findFirst().orElse(null);
            if (about == null) {
                back.add(new Back(session, session.day()));
            } else if (about.op() == Op.MOVE) {
                back.add(new Back(session, about.to()));
            }
        }
        List<Change> changes = all.stream().filter(c -> !week.comesBack(c.session().id())).toList();
        LocalDate sunday = monday.plusDays(6);
        Map<UUID, WeekRearranger.Session> after = new java.util.LinkedHashMap<>();
        week.sessions().stream().filter(session -> !week.comesBack(session.id()))
                .forEach(session -> after.put(session.id(), session));
        back.forEach(returning -> after.put(returning.session().id(), with(returning.session(), returning.to(),
                returning.session().km(), returning.session().minutes())));
        BigDecimal asks = PlanReconciliation.runKm(inTheWeek(week.sessions(), week, monday, sunday));
        // I km delle corse di un piano saltate in settimana e non ancora ripresi (M1, 30/10, DA-FARE §49): un lento saltato
        // martedì si riprende sugli altri lenti, come quelli che toglie la riorganizzazione.
        List<WeekRearranger.Session> recovered = new ArrayList<>(week.skipped());
        BigDecimal lost = week.skipped().stream().map(WeekRearranger.Session::km).reduce(BigDecimal.ZERO, BigDecimal::add);
        WeekRearranger.Session key = null;
        for (Change change : changes.stream().sorted(Comparator.comparing(c -> c.session().day())).toList()) {
            WeekRearranger.Session was = change.session();
            boolean run = was.sport() == app.myono.model.SportType.RUNNING && was.km() != null;
            switch (change.op()) {
                case MOVE -> after.computeIfPresent(was.id(), (id, s) -> with(s, change.to(), s.km(), s.minutes()));
                case SHORTEN -> {
                    after.computeIfPresent(was.id(), (id, s) -> with(s, s.day(), change.km(), s.minutes()));
                    // La sgambata della vigilia (02/11) non è un km perso: la settimana della gara non lo riprende altrove.
                    if (run && change.km() != null && !week.plan().eveShakeouts().contains(was.id())) {
                        lost = lost.add(was.km().subtract(change.km()));
                    }
                }
                case DROP -> {
                    after.remove(was.id());
                    if (key == null && PlanReconciliation.isKey(was) && week.ofAPlan(was.id())) {
                        key = was;
                    } else if (run) {
                        lost = lost.add(was.km());
                        if (week.ofAPlan(was.id())) {
                            recovered.add(was);
                        }
                    }
                }
                case CARRY -> {
                    // Mai qui: forTheWeek non passa la settimana dopo.
                }
            }
        }
        // Una seduta chiave saltata (M1b, 02/11, DA-FARE §49): non km sparsi sui lenti, ma «Il piano non torna», con rifarla in un
        // giorno libero o la settimana più leggera - sceglie l'atleta (Luca: «Tutte e due»).
        if (key == null) {
            WeekRearranger.Session skippedKey = week.skipped().stream().filter(PlanReconciliation::isKey).findFirst().orElse(null);
            if (skippedKey != null) {
                key = skippedKey;
                recovered.remove(skippedKey);
                lost = lost.subtract(skippedKey.km());
            }
        }
        java.util.Set<UUID> touched = changes.stream().map(c -> c.session().id()).collect(Collectors.toSet());
        java.util.Set<UUID> movable = after.values().stream()
                .filter(s -> s.open() && week.ofAPlan(s.id()) && !touched.contains(s.id())
                        && !s.day().isBefore(week.firstDay()))
                .map(WeekRearranger.Session::id).collect(Collectors.toSet());
        List<PlanReconciliation.Extension> extensions = lost.signum() > 0
                ? PlanReconciliation.recover(lost, List.copyOf(after.values()), movable, week.minutes(), week.races())
                : List.of();
        extensions.forEach(e -> after.computeIfPresent(e.session().id(), (id, s) -> with(s, s.day(), e.km(), e.minutes())));
        BigDecimal without = PlanReconciliation.runKm(inTheWeek(List.copyOf(after.values()), week, monday, sunday));
        List<PlanReconciliation.Solution> solutions = key == null ? List.of()
                : PlanReconciliation.solutions(key, List.copyOf(after.values()), week.minutes(), week.firstDay(), sunday,
                        false, calendar.canReplan(userId, week.planOf(key.id()), monday), week.races());
        if (key != null && !key.open()) {
            // Una seduta già saltata si rifà intera o si lascia: accorciata in un altro giorno sarebbe un'altra seduta.
            solutions = solutions.stream().filter(s -> s.kind() != PlanReconciliation.Kind.SHORTEN).toList();
        }
        return new Reconciled(changes, extensions, key, solutions, asks, without, List.copyOf(recovered), back);
    }

    /** Le sedute di un piano della settimana, dal lunedì alla domenica: il volume che il piano chiede o che resta. */
    private static List<WeekRearranger.Session> inTheWeek(List<WeekRearranger.Session> sessions,
            WeekRearrangementService.ForTheWeek week, LocalDate monday, LocalDate sunday) {
        return sessions.stream().filter(s -> week.ofAPlan(s.id()) && !s.day().isBefore(monday) && !s.day().isAfter(sunday))
                .toList();
    }

    private static WeekRearranger.Session with(WeekRearranger.Session s, LocalDate day, BigDecimal km, Integer minutes) {
        return new WeekRearranger.Session(s.id(), s.sport(), s.kind(), day, km, s.open(), s.heavyLegs(), minutes);
    }

    /** I cambiamenti che la pagina mostra: nessuno quando il riorganizzatore non trova una settimana che tenga le regole. */
    private static List<Change> shown(WeekRearranger.Plan plan) {
        return plan.found() ? plan.changes() : List.of();
    }

    /**
     * Le due file con le frecce di una proposta già calcolata, dai suoi passi: la chat (F6 di DA-FARE §49, 31/10, Luca: «Sì,
     * come nel mock»). Ogni proposta che sposta sedute si disegna come «Riorganizza», non solo in una frase: la riorganizzazione
     * del coach, la strada di un dolore, il ritorno indietro. Vuoto quando i passi non spostano niente, o escono dalla
     * settimana di lunedì-domenica del primo (la seduta portata alla settimana dopo): lì resta la frase.
     *
     * <p>Il perché di ogni freccia è corto («Da martedì a lunedì.»): quello vero l'ha già detto il coach nel messaggio sopra.
     */
    @Transactional(readOnly = true)
    public Optional<AdaptedWeek> ofSteps(UUID userId, List<WeekRearrangementService.Step> steps, Locale locale) {
        if (steps == null || steps.stream().noneMatch(step -> "MOVE".equals(step.op()))
                || steps.stream().anyMatch(step -> step.expectedDay() == null || "CARRY".equals(step.op()))) {
            return Optional.empty();
        }
        LocalDate monday;
        try {
            monday = TrainingWeek.containing(LocalDate.parse(steps.get(0).expectedDay())).monday();
            for (WeekRearrangementService.Step step : steps) {
                if (!TrainingWeek.containing(LocalDate.parse(step.expectedDay())).monday().equals(monday)
                        || (step.toDay() != null
                                && !TrainingWeek.containing(LocalDate.parse(step.toDay())).monday().equals(monday))) {
                    return Optional.empty();
                }
            }
        } catch (java.time.format.DateTimeParseException unreadable) {
            return Optional.empty();
        }
        List<PlannedSession> rows = sessions.between(userId, monday, monday.plusDays(6)).stream()
                .filter(row -> row.getStatus() == app.myono.model.PlannedStatus.PLANNED
                        || steps.stream().anyMatch(step -> java.util.Objects.equals(row.getId(), step.sessionId())))
                .toList();
        Map<UUID, PlannedSession> byId = new HashMap<>();
        rows.forEach(row -> byId.put(row.getId(), row));
        if (steps.stream().anyMatch(step -> !byId.containsKey(step.sessionId()))) {
            return Optional.empty();
        }
        // Gli spostamenti nell'ordine dei giorni di partenza, come in build: il primo ha la tinta più chiara.
        List<WeekRearrangementService.Step> moves = steps.stream().filter(step -> "MOVE".equals(step.op()))
                .sorted(Comparator.comparing(WeekRearrangementService.Step::expectedDay)
                        .thenComparing(WeekRearrangementService.Step::toDay))
                .toList();
        Map<UUID, String> lookOf = new HashMap<>();
        Map<UUID, LocalDate> dayOf = new HashMap<>();
        List<int[]> lines = new ArrayList<>();
        for (WeekRearrangementService.Step move : moves) {
            dayOf.put(move.sessionId(), LocalDate.parse(move.toDay()));
            lines.add(new int[] {col(monday, LocalDate.parse(move.expectedDay())), col(monday, LocalDate.parse(move.toDay()))});
        }
        // Uguali, tranne le linee che si incrociano (07/11, AdaptedWeek.looksFor).
        List<String> looks = AdaptedWeek.looksFor(lines);
        for (int n = 0; n < moves.size(); n++) {
            lookOf.put(moves.get(n).sessionId(), looks.get(n));
        }
        Map<UUID, BigDecimal> kmOf = new HashMap<>();
        Map<UUID, Integer> minOf = new HashMap<>();
        java.util.Set<UUID> longer = new java.util.HashSet<>();
        java.util.Set<UUID> dropped = new java.util.HashSet<>();
        List<AdaptedWeek.Change> drawn = new ArrayList<>();
        for (WeekRearrangementService.Step move : moves) {
            PlannedSession row = byId.get(move.sessionId());
            LocalDate to = dayOf.get(row.getId());
            drawn.add(new AdaptedWeek.Change(drawn.size(), AdaptedWeek.Op.MOVE, col(monday, row.getPlannedOn()),
                    col(monday, to), lookOf.get(row.getId()), joined(name(row, locale), item(row, row.getDistanceKm(),
                            null, false, false).label(locale)),
                    word("adapted.why.moved", locale, dayName(row.getPlannedOn(), locale), dayName(to, locale))));
        }
        for (WeekRearrangementService.Step step : steps) {
            PlannedSession row = byId.get(step.sessionId());
            int at = col(monday, dayOf.getOrDefault(row.getId(), row.getPlannedOn()));
            switch (step.op()) {
                case "DROP" -> {
                    dropped.add(row.getId());
                    drawn.add(new AdaptedWeek.Change(drawn.size(), AdaptedWeek.Op.DROP, at, at, null,
                            joined(name(row, locale), item(row, row.getDistanceKm(), null, false, false).label(locale)),
                            word("adapted.why.proposed.drop", locale)));
                }
                case "SHORTEN", "RESIZE", "EXTEND" -> {
                    boolean up = "EXTEND".equals(step.op());
                    if (step.km() != null) {
                        kmOf.put(row.getId(), step.km());
                    }
                    if (step.min() != null) {
                        minOf.put(row.getId(), step.min());
                    }
                    if (up) {
                        longer.add(row.getId());
                    }
                    AdaptedWeek.Item before = item(row, row.getDistanceKm(), null, false, false);
                    AdaptedWeek.Item after = new AdaptedWeek.Item(row.getSport(), kmOf.getOrDefault(row.getId(),
                            row.getDistanceKm()), minOf.getOrDefault(row.getId(), minutes(row)), null, false, false);
                    drawn.add(new AdaptedWeek.Change(drawn.size(), up ? AdaptedWeek.Op.EXTEND : AdaptedWeek.Op.SHORTEN,
                            at, at, null, joined(name(row, locale), before.label(locale) + " → " + after.label(locale)),
                            word(up ? "adapted.why.proposed.longer" : "adapted.why.proposed.shorter", locale)));
                }
                default -> {
                    // MOVE è sopra; un passo di un altro tipo (riaprire, recuperare) non ha un disegno suo.
                }
            }
        }
        List<AdaptedWeek.Day> plan = new ArrayList<>();
        List<AdaptedWeek.Day> adapted = new ArrayList<>();
        for (int c = 0; c < 7; c++) {
            LocalDate date = monday.plusDays(c);
            int at = c;
            List<AdaptedWeek.Item> planned = rows.stream().filter(row -> row.getPlannedOn().equals(date))
                    .map(row -> item(row, row.getDistanceKm(), lookOf.get(row.getId()), false, dropped.contains(row.getId())))
                    .toList();
            String leaving = planned.stream().map(AdaptedWeek.Item::look).filter(java.util.Objects::nonNull).findFirst()
                    .orElse(null);
            plan.add(new AdaptedWeek.Day(c, date, planned, leaving, touches(drawn, change -> change.from() == at), false,
                    false));
            List<AdaptedWeek.Item> there = rows.stream()
                    .filter(row -> !dropped.contains(row.getId())
                            && dayOf.getOrDefault(row.getId(), row.getPlannedOn()).equals(date))
                    .map(row -> new AdaptedWeek.Item(row.getSport(), kmOf.getOrDefault(row.getId(), row.getDistanceKm()),
                            minOf.getOrDefault(row.getId(), minutes(row)), lookOf.get(row.getId()),
                            (kmOf.containsKey(row.getId()) || minOf.containsKey(row.getId())) && !longer.contains(row.getId()),
                            false, longer.contains(row.getId())))
                    .toList();
            String arriving = rows.stream().filter(row -> date.equals(dayOf.get(row.getId())))
                    .map(row -> lookOf.get(row.getId())).findFirst().orElse(null);
            adapted.add(new AdaptedWeek.Day(c, date, there, arriving,
                    touches(drawn, change -> change.to() == at || change.from() == at), false, false));
        }
        return Optional.of(new AdaptedWeek(monday, plan, adapted, drawn, fingerprint(steps)));
    }

    private static int col(LocalDate monday, LocalDate day) {
        return (int) java.time.temporal.ChronoUnit.DAYS.between(monday, day);
    }

    private static Integer minutes(PlannedSession row) {
        return row.getDurationMin() == null ? null : row.getDurationMin().intValue();
    }

    /** «Il lungo», «Le ripetute», o la disciplina: come {@link #name(WeekRearranger.Session, Locale)}, da una riga. */
    private String name(PlannedSession row, Locale locale) {
        return row.getSessionKind() != null ? word("adapted.kind." + row.getSessionKind().name(), locale)
                : row.getSport() == null ? word("adapted.kind.session", locale)
                : word("sport." + row.getSport().name().toLowerCase(Locale.ROOT), locale);
    }

    /** L'impronta dei passi: corta, e la stessa per gli stessi passi. */
    static String fingerprint(List<WeekRearrangementService.Step> steps) {
        return Integer.toHexString(steps.toString().hashCode());
    }

    /** L'impronta dei passi e dei test spostati (04/11): «Applica» sposta solo i test che l'anteprima mostrava. */
    static String fingerprint(List<WeekRearrangementService.Step> steps, Map<UUID, LocalDate> tests) {
        return tests.isEmpty() ? fingerprint(steps)
                : fingerprint(steps) + "-" + Integer.toHexString(new java.util.TreeMap<>(tests).toString().hashCode());
    }

    // ---------- le due file ----------

    private AdaptedWeek build(LocalDate monday, WeekRearrangementService.ForTheWeek week, Reconciled reconciled,
            app.myono.dto.WeekRequest request, Locale locale) {
        List<Change> changes = reconciled.changes();
        // Gli spostamenti nell'ordine dei giorni di partenza: il primo ha la tinta più chiara.
        List<Change> moves = changes.stream().filter(c -> c.op() == Op.MOVE)
                .sorted(Comparator.comparing((Change c) -> c.session().day()).thenComparing(Change::to)).toList();
        // Le sedute che tornano in un altro giorno (07/11), e i test segnati che la richiesta sposta (04/11): dopo le sedute.
        List<Back> backElsewhere = reconciled.back().stream().filter(b -> !b.to().equals(b.session().day())).toList();
        java.util.Set<UUID> returning = reconciled.back().stream().map(b -> b.session().id())
                .collect(Collectors.toSet());
        Map<UUID, LocalDate> testTo = week.testMoves(request);
        List<WeekRearrangementService.MarkedTest> testsMoved = week.tests().stream()
                .filter(test -> testTo.containsKey(test.id())).toList();
        // Ogni linea, nell'ordine in cui si disegna: uguali, tranne quelle che si incrociano (07/11, AdaptedWeek.looksFor).
        List<int[]> lines = new ArrayList<>();
        moves.forEach(move -> lines.add(new int[] {col(monday, move.session().day()), col(monday, move.to())}));
        backElsewhere.forEach(back -> lines.add(new int[] {col(monday, back.session().day()), col(monday, back.to())}));
        testsMoved.forEach(test -> lines.add(new int[] {col(monday, test.day()), col(monday, testTo.get(test.id()))}));
        List<String> looks = AdaptedWeek.looksFor(lines);
        Map<UUID, String> lookOf = new HashMap<>();
        int n = 0;
        for (Change move : moves) {
            lookOf.put(move.session().id(), looks.get(n++));
        }
        for (Back back : backElsewhere) {
            lookOf.put(back.session().id(), looks.get(n++));
        }
        Map<UUID, String> testLook = new HashMap<>();
        for (WeekRearrangementService.MarkedTest test : testsMoved) {
            testLook.put(test.id(), looks.get(n++));
        }
        Map<UUID, LocalDate> dayOf = new HashMap<>();
        reconciled.back().forEach(b -> dayOf.put(b.session().id(), b.to()));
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
            drawn.add(change(drawn.size(), AdaptedWeek.Op.MOVE, move, lookOf.get(move.session().id()), week, request,
                    locale));
        }
        for (Back back : reconciled.back()) {
            WeekRearranger.Session session = back.session();
            AdaptedWeek.Item item = new AdaptedWeek.Item(session.sport(), session.km(), session.minutes(), null, false, false);
            drawn.add(new AdaptedWeek.Change(drawn.size(), AdaptedWeek.Op.BACK, col(monday, session.day()),
                    col(monday, back.to()), lookOf.get(session.id()), joined(name(session, locale), item.label(locale)),
                    back.to().equals(session.day()) ? word("adapted.why.back.same", locale, dayName(back.to(), locale))
                            : word("adapted.why.back", locale, dayName(back.to(), locale))));
        }
        for (WeekRearrangementService.MarkedTest test : week.tests()) {
            LocalDate to = testTo.get(test.id());
            if (to != null) {
                drawn.add(new AdaptedWeek.Change(drawn.size(), AdaptedWeek.Op.MOVE, col(monday, test.day()), col(monday, to),
                        testLook.get(test.id()), test.title(),
                        word("adapted.why.testMoved", locale, dayName(test.day(), locale), dayName(to, locale))));
            }
        }
        // Il riorganizzatore accorcia solo un lento che ha spostato: il perché va sul giorno dove arriva, non su quello che lascia.
        changes.stream().filter(c -> c.op() == Op.SHORTEN)
                .forEach(c -> drawn.add(change(drawn.size(), AdaptedWeek.Op.SHORTEN,
                        new Change(Op.SHORTEN, c.session(), dayOf.get(c.session().id()), c.km()), null, week, request, locale)));
        changes.stream().filter(c -> c.op() == Op.DROP)
                .forEach(c -> drawn.add(change(drawn.size(), AdaptedWeek.Op.DROP, c, null, week, request, locale)));
        Map<UUID, PlanReconciliation.Extension> longerOf = new HashMap<>();
        for (PlanReconciliation.Extension extension : reconciled.extensions()) {
            longerOf.put(extension.session().id(), extension);
            drawn.add(change(drawn.size(), AdaptedWeek.Op.EXTEND,
                    new Change(Op.SHORTEN, extension.session(), null, extension.km()), null, week, request, locale));
        }

        List<AdaptedWeek.Day> plan = new ArrayList<>();
        List<AdaptedWeek.Day> adapted = new ArrayList<>();
        for (int col = 0; col < 7; col++) {
            LocalDate date = monday.plusDays(col);
            int at = col;
            List<AdaptedWeek.Item> planned = week.rows().stream().filter(row -> row.getPlannedOn().equals(date))
                    .map(row -> item(row, row.getDistanceKm(), lookOf.get(row.getId()), false,
                            dropped.contains(row.getId()) || week.comesBack(row.getId())))
                    .toList();
            // Il test segnato anche lui in tutte e due le file (04/11): nel piano dov'è, nella settimana dove va.
            List<WeekRearrangementService.MarkedTest> testsHere = week.tests().stream()
                    .filter(test -> test.day().equals(date)).toList();
            List<WeekRearrangementService.MarkedTest> testsThere = week.tests().stream()
                    .filter(test -> testTo.getOrDefault(test.id(), test.day()).equals(date)).toList();
            String leaving = java.util.stream.Stream.concat(planned.stream().map(AdaptedWeek.Item::look),
                            testsHere.stream().map(test -> testLook.get(test.id())))
                    .filter(java.util.Objects::nonNull).findFirst().orElse(null);
            // La gara segnata in tutte e due le file (Luca, 30/10: «Gara mostrare nel piano»): è una data segnata e non una
            // seduta, e la domenica della 10k sembrava un giorno vuoto.
            boolean race = week.races().contains(date);
            plan.add(new AdaptedWeek.Day(col, date, planned, leaving, touches(drawn, c -> c.from() == at), false, race,
                    !testsHere.isEmpty()));

            List<AdaptedWeek.Item> there = week.rows().stream()
                    .filter(row -> !dropped.contains(row.getId())
                            && (!week.comesBack(row.getId()) || returning.contains(row.getId()))
                            && dayOf.getOrDefault(row.getId(), row.getPlannedOn()).equals(date))
                    .map(row -> longerOf.containsKey(row.getId())
                            ? longer(row, longerOf.get(row.getId()))
                            : item(row, shorterOf.getOrDefault(row.getId(), row.getDistanceKm()), lookOf.get(row.getId()),
                                    shorterOf.containsKey(row.getId()), false))
                    .toList();
            String arriving = java.util.stream.Stream.concat(
                            week.rows().stream().filter(row -> date.equals(dayOf.get(row.getId())))
                                    .map(row -> lookOf.get(row.getId())),
                            testsThere.stream().filter(test -> testTo.containsKey(test.id()))
                                    .map(test -> testLook.get(test.id())))
                    .filter(java.util.Objects::nonNull).findFirst().orElse(null);
            boolean test = !testsThere.isEmpty();
            adapted.add(new AdaptedWeek.Day(col, date, there, arriving,
                    touches(drawn, c -> c.to() == at || c.from() == at),
                    Integer.valueOf(0).equals(week.minutes().get(date)) && !race && !test, race, test));
        }
        app.myono.dto.PlanConflict conflict = reconciled.key() == null ? null
                : PlanReconciliation.conflict(reconciled.key(), reconciled.asks(), reconciled.without(),
                        reconciled.solutions(), messages, locale);
        // I compromessi (M5, 01/11): «Restano due corse vicine», detto nell'anteprima e non solo in chat. Le stesse frasi.
        List<String> compromises = week.plan().compromises().stream().map(WeekRearranger.Compromise::messageKey).toList();
        return new AdaptedWeek(monday, plan, adapted, drawn, fingerprint(reconciled.steps(), testTo), conflict,
                compromises);
    }

    private static AdaptedWeek.Item longer(PlannedSession row, PlanReconciliation.Extension extension) {
        return new AdaptedWeek.Item(row.getSport(), extension.km(), extension.minutes() != null ? extension.minutes()
                : row.getDurationMin() == null ? null : row.getDurationMin().intValue(), null, false, false, true);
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
            WeekRearrangementService.ForTheWeek week, app.myono.dto.WeekRequest request, Locale locale) {
        WeekRearranger.Session session = change.session();
        LocalDate monday = TrainingWeek.containing(session.day()).monday();
        int from = (int) java.time.temporal.ChronoUnit.DAYS.between(monday, session.day());
        // Per SHORTEN il giorno dove la seduta finisce, o null se resta dov'è; per DROP sempre null.
        int to = change.to() == null ? from : (int) java.time.temporal.ChronoUnit.DAYS.between(monday, change.to());
        AdaptedWeek.Item item = new AdaptedWeek.Item(session.sport(), session.km(), session.minutes(), null, false, false);
        String name = name(session, locale);
        String title = switch (op) {
            case MOVE, DROP, BACK -> joined(name, item.label(locale));
            case SHORTEN, EXTEND -> joined(name, item.label(locale) + " → "
                    + new AdaptedWeek.Item(session.sport(), change.km(), null, null, false, false).label(locale));
        };
        String why = switch (op) {
            case MOVE -> word("adapted.why.moved", locale, dayName(session.day(), locale), dayName(change.to(), locale))
                    + " " + leaving(session, week, request, locale) + arriving(change.to(), week.days(), locale);
            case SHORTEN -> word(week.plan().eveShakeouts().contains(session.id()) ? "adapted.why.eve"
                    : "adapted.why.shorter", locale);
            case EXTEND -> word("adapted.why.longer", locale);
            case BACK -> word("adapted.why.back", locale, dayName(change.to() == null ? session.day() : change.to(), locale));
            case DROP -> word(session.minutes() != null && !fitsSomewhere(session, week.days())
                    ? "adapted.why.drop.time" : "adapted.why.drop", locale,
                    session.minutes() == null ? "" : DayAvailability.longLabel(session.minutes()));
        };
        return new AdaptedWeek.Change(k, op, from, to, look, title, why);
    }

    /**
     * Perché lascia il suo giorno: il riposo, il tempo, o le altre sedute. Un giorno in cui non si allena mai è un riposo
     * degli orari dal 29/10, e lo dice la prima frase.
     */
    private String leaving(WeekRearranger.Session session, WeekRearrangementService.ForTheWeek week,
            app.myono.dto.WeekRequest request, Locale locale) {
        LocalDate day = session.day();
        Integer room = week.days().minutesOn(day);
        String name = capitalized(dayName(day, locale), locale);
        // Quello che l'atleta ha chiesto viene prima degli orari: è il motivo per cui la settimana cambia (30/10).
        if (request != null && request.asksToMove(session.id())) {
            return word("adapted.why.asked.move", locale);
        }
        if (request != null && request.cannot().contains(day)) {
            return word("adapted.why.asked.cannot", locale, name);
        }
        if (request != null && request.keepsOff(day, session.sport())) {
            return word("adapted.why.asked.off", locale, name);
        }
        if (request != null && request.minutes().containsKey(day) && session.minutes() != null
                && session.minutes() > request.minutes().get(day)) {
            return word("adapted.why.asked.short", locale, name, DayAvailability.longLabel(request.minutes().get(day)));
        }
        if (room != null && room == 0) {
            return word("adapted.why.rest", locale, name);
        }
        if (room != null && session.minutes() != null && session.minutes() > room) {
            return word("adapted.why.short", locale, name, DayAvailability.longLabel(room),
                    DayAvailability.longLabel(session.minutes()));
        }
        return word("adapted.why.balance", locale);
    }

    /** Il tempo del giorno d'arrivo, se la settimana degli orari lo dice (fino al 02/11 anche quando: i momenti). */
    private String arriving(LocalDate day, AvailableWeek days, Locale locale) {
        DayAvailability there = days.day(day.getDayOfWeek());
        if (!there.trains()) {
            return "";
        }
        return " " + word("adapted.why.there", locale, capitalized(dayName(day, locale), locale),
                DayAvailability.longLabel(there.minutes()));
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
