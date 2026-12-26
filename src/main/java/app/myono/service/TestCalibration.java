package app.myono.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AthleteDiscipline;
import app.myono.model.AthleteEvent;
import app.myono.model.AthleteResult;
import app.myono.model.PlanEvent;
import app.myono.model.SportType;
import app.myono.repository.AthleteEventRepository;
import app.myono.repository.AthleteResultRepository;
import app.myono.repository.PlanEventRepository;
import app.myono.repository.UserDisciplineRepository;

/**
 * <b>Il test muove il passo, e solo lui</b> (Luca, 03/11: *«dopo i risultati dei test si confermano o migliorano o
 * abbassano»*, con il 2% *«solamente [...] sul passo»*; `docs/lavoro/SCHEDE-A-BLOCCHI.md` §3.1). Dal risultato di un test di
 * corsa o di nuoto Java conta il passo che il test dice, lo confronta con quello di riferimento - il chilometro secco o il
 * passo sui 100 m dichiarati, da cui il piano scrive le sue sedute - e propone: alzarlo, del 2% al più; rimettere il test in
 * piano al posto di una seduta dura, se è venuto peggio di oltre il 3% ({@link TestPlacement}; fino al 26/12 una carta che
 * diceva «rifallo» e non faceva niente: *«Al massimo deve proporre di rimettere in piano una seduta»*); abbassarlo, del 2% al più,
 * solo se anche un test nei dieci giorni prima era venuto peggio. Entro il 2% il test conferma, e non c'è niente da proporre.
 * Sempre una proposta con «Applica» e «Lascia com'è» (*«comunicare sempre che propone delle modifiche e chiedere conferma a
 * utente»*), mai un cambio da solo.
 */
@Service
public class TestCalibration {

    /** Entro quanto il test conferma il passo. */
    static final double CONFIRM_WITHIN = 0.02;
    /** Oltre quanto, più lento, il test chiede di essere rifatto prima di abbassare. */
    static final double RETEST_BEYOND = 0.03;
    /** Di quanto al più il passo si muove per un test (Luca, 03/11). */
    static final double MOST_STEP = 0.02;
    /** Per quanti giorni dopo il test la proposta resta in home. */
    static final int ASK_DAYS = 14;
    /** Entro quanti giorni prima un secondo test peggiore conferma il primo. */
    static final int RETEST_DAYS = 10;
    /** Da quanti giorni dopo il test lo si rimette in piano: due giorni per recuperare da uno sforzo massimo (26/12). */
    static final int RETEST_FROM_DAYS = 3;
    /** L'esponente di Riegel, uno solo per i test e per il livello ({@link AthleteDiscipline.Level#RIEGEL}). */
    static final double RIEGEL = AthleteDiscipline.Level.RIEGEL;
    /** Il passo di chi non l'ha dichiarato, come i piani e i modelli. */
    static final int RUN_IF_UNSAID = ScheduleTemplates.PACE_IF_UNSAID;
    static final int SWIM_IF_UNSAID = PlanWriter.SWIM_PACE_IF_UNSAID;

    /** Cosa propone. */
    public enum Verdict { UP, DOWN, RETEST }

    /** Il giudizio: cosa, e il passo proposto (per {@link Verdict#RETEST}, quello di adesso). */
    public record Judged(Verdict verdict, int proposed) {
    }

    /** Una riga della proposta: la chiave della seduta, il passo di prima e quello nuovo. */
    public record Row(String key, int before, int after) {

        public String beforeLabel() {
            return app.myono.dto.BlockFields.clock(before);
        }

        public String afterLabel() {
            return app.myono.dto.BlockFields.clock(after);
        }
    }

    /**
     * La proposta di un test.
     *
     * @param perHundred vero per il nuoto: i passi sono sui 100 m, non sul chilometro
     * @param retest     per {@link Verdict#RETEST}, la seduta dura di cui il test prende il posto ({@link TestPlacement}); null
     *                   altrimenti
     */
    public record Proposal(UUID resultId, String title, LocalDate day, SportType sport, Verdict verdict, int testPace,
            int before, int after, boolean perHundred, List<Row> rows, TestPlacement.Placement retest) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Proposal {
            rows = rows == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(rows));
        }

        /** Il passo che il test dice, «4:18». */
        public String testLabel() {
            return app.myono.dto.BlockFields.clock(testPace);
        }

        /** Il passo di riferimento di adesso, «4:30». */
        public String beforeLabel() {
            return app.myono.dto.BlockFields.clock(before);
        }
    }

    private final AthleteResultRepository results;
    private final AthleteEventRepository events;
    private final UserDisciplineRepository disciplines;
    private final PlanEventRepository links;
    private final PlanCalendar calendar;
    private final TestPlacement placement;
    private final AthleteEventService dates;

    public TestCalibration(AthleteResultRepository results, AthleteEventRepository events,
            UserDisciplineRepository disciplines, PlanEventRepository links, PlanCalendar calendar,
            TestPlacement placement, AthleteEventService dates) {
        this.results = results;
        this.events = events;
        this.disciplines = disciplines;
        this.links = links;
        this.calendar = calendar;
        this.placement = placement;
        this.dates = dates;
    }

    /** Il chilometro secco che un test su {@code metres} vale, con Riegel: il passo del test per (1000 / metri)^0,06. */
    public static int flatKilometre(int seconds, double metres) {
        return AthleteDiscipline.Level.flatKilometreOf(seconds, metres);
    }

    /** La velocità critica del nuoto, in secondi sui 100 m: (T400 − T200) / 2 (Wakayoshi 1992). */
    static int criticalSpeed(int seconds400, int seconds200) {
        return (int) Math.round((seconds400 - seconds200) / 2.0);
    }

    /**
     * Il giudizio su un test: {@code implied} è il passo che il test dice, {@code current} quello di riferimento, in secondi
     * (più basso è più veloce). {@code alsoWorseBefore}: un test nei dieci giorni prima era venuto peggio di oltre il 3%.
     */
    static Optional<Judged> judge(int current, int implied, boolean alsoWorseBefore) {
        double ratio = implied / (double) current;
        if (ratio < 1 - CONFIRM_WITHIN) {
            return Optional.of(new Judged(Verdict.UP, (int) Math.round(Math.max(implied, current * (1 - MOST_STEP)))));
        }
        if (ratio > 1 + RETEST_BEYOND) {
            return Optional.of(alsoWorseBefore
                    ? new Judged(Verdict.DOWN, (int) Math.round(Math.min(implied, current * (1 + MOST_STEP))))
                    : new Judged(Verdict.RETEST, current));
        }
        return Optional.empty();
    }

    /** Il passo che un risultato dice, o vuoto se il test non è di corsa o di nuoto, o non ha i numeri che servono. */
    static Optional<Integer> impliedPace(AthleteResult result) {
        SportType sport = result.getSport();
        if (sport == SportType.SWIMMING) {
            return result.getDurationSeconds() == null || result.getSplitSeconds() == null
                    || result.getSplitSeconds() >= result.getDurationSeconds() ? Optional.empty()
                    : Optional.of(criticalSpeed(result.getDurationSeconds(), result.getSplitSeconds()));
        }
        if (sport == SportType.RUNNING || sport == SportType.TRAIL) {
            return result.getDurationSeconds() == null || result.getDistanceMetres() == null
                    || result.getDistanceMetres().signum() <= 0 ? Optional.empty()
                    : Optional.of(flatKilometre(result.getDurationSeconds(), result.getDistanceMetres().doubleValue()));
        }
        return Optional.empty();
    }

    /** La proposta da mostrare in home, o vuoto: il test più recente degli ultimi due settimane senza una risposta. */
    @Transactional(readOnly = true)
    public Optional<Proposal> pending(UUID userId, LocalDate today) {
        List<AthleteResult> tests = results.testsSince(userId, today.minusDays(ASK_DAYS + RETEST_DAYS));
        Optional<AthleteResult> open = tests.stream()
                .filter(one -> one.getPaceDecision() == null && !one.getHappenedOn().isBefore(today.minusDays(ASK_DAYS))
                        && impliedPace(one).isPresent())
                .findFirst();
        if (open.isEmpty()) {
            return Optional.empty();
        }
        AthleteResult test = open.get();
        boolean swim = test.getSport() == SportType.SWIMMING;
        int current = currentPace(userId, swim);
        int implied = impliedPace(test).orElseThrow();
        boolean alsoWorseBefore = tests.stream()
                .filter(one -> one != test && one.getSport() != null && (one.getSport() == SportType.SWIMMING) == swim
                        && one.getHappenedOn().isBefore(test.getHappenedOn())
                        && !one.getHappenedOn().isBefore(test.getHappenedOn().minusDays(RETEST_DAYS)))
                .anyMatch(one -> impliedPace(one).filter(pace -> pace > current * (1 + RETEST_BEYOND)).isPresent());
        String title = events.findByIdAndUserId(test.getEventId(), userId).map(AthleteEvent::getTitle).orElse(null);
        Optional<Judged> judged = judge(current, implied, alsoWorseBefore);
        if (judged.isEmpty()) {
            return Optional.empty();
        }
        TestPlacement.Placement retest = null;
        if (judged.get().verdict() == Verdict.RETEST) {
            // Nowhere to put the test back - no hard session of its discipline without a clash - and nothing to propose.
            Optional<TestPlacement.Placement> found = placement.placeFor(userId, test.getSport(), plansOf(userId, test),
                    later(today.plusDays(1), test.getHappenedOn().plusDays(RETEST_FROM_DAYS)));
            if (found.isEmpty()) {
                return Optional.empty();
            }
            retest = found.get();
        }
        return Optional.of(new Proposal(test.getId(), title, test.getHappenedOn(), test.getSport(), judged.get().verdict(),
                implied, current, judged.get().proposed(), swim, rows(current, judged.get().proposed(), swim), retest));
    }

    /** The plans a test belongs to. */
    private List<UUID> plansOf(UUID userId, AthleteResult test) {
        return links.findByUserIdAndEventId(userId, test.getEventId()).stream().map(PlanEvent::getCycleId).toList();
    }

    private static LocalDate later(LocalDate one, LocalDate other) {
        return one.isAfter(other) ? one : other;
    }

    /** Le sedute che cambiano, con gli scarti dei piani: ripetute, soglia, lento e lungo; per il nuoto le serie e il lento. */
    static List<Row> rows(int before, int after, boolean swim) {
        List<Row> rows = new ArrayList<>();
        if (swim) {
            rows.add(new Row("swim.pace", before + PlanWriter.SWIM_PACE_OFFSET, after + PlanWriter.SWIM_PACE_OFFSET));
            rows.add(new Row("swim.easy", before + PlanWriter.SWIM_EASY_OFFSET, after + PlanWriter.SWIM_EASY_OFFSET));
            return rows;
        }
        rows.add(new Row("run.intervals", before + PlanWriter.INTERVALS_OFFSET, after + PlanWriter.INTERVALS_OFFSET));
        rows.add(new Row("run.threshold", before + PlanWriter.THRESHOLD_OFFSET, after + PlanWriter.THRESHOLD_OFFSET));
        rows.add(new Row("run.easy", before + PlanWriter.EASY_OFFSET, after + PlanWriter.EASY_OFFSET));
        rows.add(new Row("run.long", before + PlanWriter.LONG_OFFSET, after + PlanWriter.LONG_OFFSET));
        return rows;
    }

    private int currentPace(UUID userId, boolean swim) {
        Map<SportType, AthleteDiscipline> mine = disciplines.findFor(userId).stream()
                .collect(Collectors.toMap(AthleteDiscipline::sport, Function.identity(), (a, b) -> a));
        AthleteDiscipline row = mine.get(swim ? SportType.SWIMMING : SportType.RUNNING);
        Integer pace = row == null || row.level() == null ? null
                : swim ? row.level().paceHundredM() : row.level().flatKilometre();
        return pace != null && pace > 0 ? pace : swim ? SWIM_IF_UNSAID : RUN_IF_UNSAID;
    }

    /**
     * «Applica»: il passo proposto diventa quello dichiarato, e i piani legati al test si riscrivono da oggi con lui - anche
     * quelli che il passo lo tengono loro ({@link PlanCalendar#recalibrate}). La risposta si ricorda: la proposta non torna.
     *
     * @return what was applied, or empty when there was no proposal to apply
     */
    @Transactional
    public Optional<Verdict> apply(UUID userId, UUID resultId, LocalDate today, Locale locale) {
        Optional<Proposal> found = pending(userId, today).filter(one -> one.resultId().equals(resultId));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Proposal proposal = found.get();
        if (proposal.verdict() == Verdict.RETEST) {
            return putTheTestBack(userId, proposal) ? Optional.of(Verdict.RETEST) : Optional.empty();
        }
        disciplines.setPace(userId, proposal.perHundred() ? SportType.SWIMMING : SportType.RUNNING, proposal.after());
        AthleteResult result = results.findByIdAndUserId(resultId, userId).orElseThrow();
        result.decidePace(true);
        results.save(result);
        Integer runPace = proposal.perHundred() ? null : proposal.after();
        for (PlanEvent link : links.findByUserIdAndEventId(userId, result.getEventId())) {
            calendar.recalibrate(userId, link.getCycleId(), runPace, locale);
        }
        return Optional.of(proposal.verdict());
    }

    /**
     * «Applica» on a slower test (26/12): the test goes back in the plan in the place of the hard session of {@link
     * Proposal#retest}, with its title, sport and note ({@link AthleteEventService#addInPlaceOf}), linked to the plans of the
     * first one. The paces stay; the proposal does not come back.
     */
    private boolean putTheTestBack(UUID userId, Proposal proposal) {
        AthleteResult result = results.findByIdAndUserId(proposal.resultId(), userId).orElseThrow();
        Optional<AthleteEvent> first = events.findByIdAndUserId(result.getEventId(), userId);
        String title = first.map(AthleteEvent::getTitle).filter(one -> !one.isBlank()).orElse(proposal.title());
        Optional<UUID> added = dates.addInPlaceOf(userId, proposal.retest().sessionId(), title,
                first.map(AthleteEvent::getNote).orElse(null), proposal.sport());
        if (added.isEmpty()) {
            return false;
        }
        for (PlanEvent link : links.findByUserIdAndEventId(userId, result.getEventId())) {
            links.save(new PlanEvent(userId, link.getCycleId(), added.get()));
        }
        result.decidePace(false);
        results.save(result);
        return true;
    }

    /** «Lascia com'è»: niente cambia, e la proposta non torna. */
    @Transactional
    public boolean keep(UUID userId, UUID resultId) {
        return results.findByIdAndUserId(resultId, userId).map(result -> {
            result.decidePace(false);
            results.save(result);
            return true;
        }).orElse(false);
    }
}
