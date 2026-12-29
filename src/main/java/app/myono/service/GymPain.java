package app.myono.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.SetDescription;
import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSetLogView;
import app.myono.event.UnreadExercisesSeen;
import app.myono.model.BodyArea;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.PainReportRepository;
import app.myono.repository.PainReportRepository.PainReport;
import app.myono.repository.TrainingPlanExerciseRepository;

/**
 * Quale esercizio di una scheda carica una zona che fa male (lotto 2 del dolore, 06/10).
 *
 * <p>Una classe e non un metodo di {@link HeavyLegs}: quella risponde a «stanca le gambe per la corsa di domani?», e
 * una gamba leggera non è pesante ma carica la gamba. Ne copia la forma: una lettura per tutte le schede, vero, falso
 * o «non si sa», e chi trova un esercizio non ancora letto lo fa leggere con un evento. Mai una dipendenza dal
 * lettore degli esercizi o dal check-up: chi chiama questa classe sta sotto gli strumenti del coach, e il cerchio fra
 * bean sarebbe quello di {@code a3a3f44}.
 *
 * <p>Le zone di un esercizio le dice il catalogo ({@link PainAdaptation#loadedBy(app.myono.dto.CatalogExercise)}: lo
 * schema, l'attrezzo e dal 10/10 i muscoli principali); per un nome non collegato, dal 04/11 il catalogo per nome, poi le
 * zone lette dal nome, e solo alla fine la lettura «gambe pesanti» o «core» ({@link #placed}).
 * <b>Uno sconosciuto non è leggero</b>: non fa scattare un avviso, ma non dice nemmeno che la scheda non carica la zona.
 *
 * <p>Cosa alleggerisce un esercizio nella seduta ({@link #forWorkout}): un dolore aperto da 3 in su, un infortunio aperto
 * con una zona - la sua, o dal 02/11 quella che dice il nome ({@link app.myono.model.AthleteInjury#zones}) -, i DOMS del
 * check-up, e dal 02/11 <b>la stanchezza dei giorni prima</b>: una zona allenata ieri o l'altro ieri vale come un dolore,
 * con la tabella di {@link WeekAdaptation#equivalent} e la condizione dell'anello. Era il 20% in meno della palestra che
 * la settimana adattiva lasciava «esercizio per esercizio, nella seduta» (29/10) e che nessuno aveva scritto: Luca, il
 * giorno dopo una gara di 10 km, <i>«neanche una volta mi ha consigliato di abbassare o sostituire un carico»</i>.
 */
@Service
public class GymPain {

    private final TrainingPlanExerciseRepository exercises;
    private final ExerciseCatalog catalog;
    private final ApplicationEventPublisher events;
    private final PainReportRepository pains;
    private final MessageSource messages;
    /** Il check-up, per i DOMS: il repository e non il servizio, che sta sopra al client del modello (il cerchio). */
    private final app.myono.repository.DomsRepository domsRepository;
    /** Gli infortuni aperti: il consiglio continua finché non sono guariti (Luca, L1). */
    private final app.myono.repository.AthleteInjuryRepository injuries;
    /** Le zone lavorate ieri e l'altro ieri, le stesse del controllo del mattino (02/11). */
    private final RecentlyTrained recentlyTrained;
    /**
     * L'anello, per la tabella della stanchezza: il riepilogo della home, in cache per atleta. Non il servizio della
     * condizione, che dipende dal check-up (il cerchio); il riepilogo lo tiene dietro a un {@code ObjectProvider}.
     */
    private final DashboardService dashboard;

    /**
     * Il giorno dell'atleta per i DOMS e la finestra di un infortunio (revisione del 30/11): era quello di Roma, e il
     * controllo del mattino, il riorganizzatore e la chat usano quello dell'atleta - vicino alla mezzanotte, o per chi sta
     * in un altro fuso, la palestra e il riorganizzatore dicevano due livelli di DOMS sulla stessa seduta.
     */
    private final AthleteClock clock;

    public GymPain(TrainingPlanExerciseRepository exercises, ExerciseCatalog catalog,
            ApplicationEventPublisher events, PainReportRepository pains, MessageSource messages,
            app.myono.repository.DomsRepository domsRepository,
            app.myono.repository.AthleteInjuryRepository injuries, RecentlyTrained recentlyTrained,
            DashboardService dashboard, AthleteClock clock) {
        this.exercises = exercises;
        this.catalog = catalog;
        this.events = events;
        this.pains = pains;
        this.messages = messages;
        this.domsRepository = domsRepository;
        this.injuries = injuries;
        this.recentlyTrained = recentlyTrained;
        this.dashboard = dashboard;
        this.clock = clock;
    }

    /**
     * Cosa carica ogni scheda per una zona, e cosa non si sa (04/11).
     *
     * @param loads    per scheda: TRUE se almeno un esercizio carica la zona, FALSE se si sa di tutti e nessuno la carica,
     *                 null se non si sa
     * @param unplaced per una scheda che non si sa, i nomi degli esercizi che non si sono saputi collocare, nell'ordine
     *                 della scheda: la frase del coach li nomina, così l'atleta può rispondere (Luca, 03/11, su «non so
     *                 cosa carica»: <i>«dovrebbe leggere la scheda e capire cosa tocca, analizza»</i>)
     */
    public record Cards(Map<UUID, Boolean> loads, Map<UUID, List<String>> unplaced) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Cards {
            loads = loads == null ? null : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(loads));
            unplaced = unplaced == null ? null : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(unplaced));
        }
    }

    /**
     * Per ogni scheda: TRUE se almeno un esercizio carica la zona, FALSE se si sa di tutti e nessuno la carica, null
     * se non si sa, con gli esercizi che lo lasciano non detto. Una scheda senza esercizi è FALSE: non c'è niente che
     * carichi. La riga «Nuovo esercizio» di una carta appena creata non conta: non è ancora un esercizio.
     *
     * <p>Fino al 04/11 bastava un esercizio scritto a mano letto «busto» o «condizionamento» per fare la scheda intera
     * «non so cosa carica»: le zone le diceva solo il collegamento al catalogo o la lettura grossa. Ora le cerca nel
     * catalogo anche per nome, e le legge dalla lettura del nome ({@link #placed}).
     */
    @Transactional(readOnly = true)
    public Cards plansLoading(UUID userId, Collection<UUID> planIds, BodyArea area) {
        Map<UUID, Boolean> verdict = new HashMap<>();
        Map<UUID, List<String>> unplaced = new HashMap<>();
        if (planIds == null || planIds.isEmpty()) {
            return new Cards(verdict, unplaced);
        }
        planIds.forEach(id -> verdict.put(id, Boolean.FALSE));
        boolean anyToRead = false;
        for (TrainingPlanExercise exercise : exercises.inPlans(userId, planIds)) {
            // Il test di forza non carica niente che si cambi (02/12, DA-FARE §118 B): il controllo del mattino e «Riorganizza»
            // non lo toccano.
            if (TrainingPlanService.NEW_EXERCISE_NAME.equals(exercise.getName()) || exercise.isOfTheStrengthTest()) {
                continue;
            }
            anyToRead |= HeavyLegs.unread(exercise) || exercise.needsZones();
            Boolean loads = placed(exercise).map(zones -> zones.loads(area)).orElse(null);
            UUID plan = exercise.getPlanId();
            if (Boolean.TRUE.equals(loads)) {
                verdict.put(plan, Boolean.TRUE);
            } else if (loads == null) {
                verdict.computeIfPresent(plan, (id, was) -> Boolean.TRUE.equals(was) ? was : null);
                List<String> names = unplaced.computeIfAbsent(plan, id -> new java.util.ArrayList<>());
                if (names.stream().noneMatch(exercise.getName()::equalsIgnoreCase)) {
                    names.add(exercise.getName());
                }
            }
        }
        // I nomi servono solo a una scheda che non si sa: una che carica la zona lo dice già.
        unplaced.keySet().removeIf(plan -> verdict.get(plan) != null);
        if (anyToRead) {
            events.publishEvent(new UnreadExercisesSeen(userId));
        }
        return new Cards(verdict, unplaced);
    }

    /**
     * Cosa si sa delle zone di un esercizio (04/11): quelle che carica di sicuro, e quelle su cui le letture possibili
     * del nome non sono d'accordo. Fuori da tutte e due, non le carica.
     */
    record Zones(Set<BodyArea> loaded, Set<BodyArea> unsure) {

        static Zones sure(Set<BodyArea> zones) {
            return new Zones(Set.copyOf(zones), Set.of());
        }

        /** TRUE se la carica, FALSE se no, null se le letture possibili non sono d'accordo. */
        Boolean loads(BodyArea area) {
            return loaded.contains(area) ? Boolean.TRUE : unsure.contains(area) ? null : Boolean.FALSE;
        }
    }

    /** Le zone che un esercizio della scheda carica di sicuro, o vuoto quando non si sa (vedi {@link #placed}). */
    Optional<Set<BodyArea>> zonesOf(TrainingPlanExercise exercise) {
        return placed(exercise).map(Zones::loaded);
    }

    /**
     * Le zone di un esercizio della scheda, o vuoto quando non si sa niente. Prima Java, poi la lettura del modello, poi la
     * lettura grossa (04/11; fino ad allora il collegamento al catalogo, o la lettura grossa e basta):
     * <ol>
     * <li>il catalogo, per l'esercizio collegato o per quello che il nome dice senza dubbi
     * ({@link ExerciseCatalog#named}), come fa già {@link RecentlyTrained};</li>
     * <li>gli esercizi che il nome vuole dire ({@link ExerciseCatalog#meaning}, «Rematore»: i rematori), quando
     * caricano tutti le stesse zone;</li>
     * <li>le zone lette dal nome ({@code ExerciseReader}, V200);</li>
     * <li>gli esercizi che il nome vuole dire anche quando non sono d'accordo su tutto: sulla zona su cui lo sono,
     * vale;</li>
     * <li>la lettura grossa, che dice una zona solo per «gambe pesanti» e «core».</li>
     * </ol>
     */
    Optional<Zones> placed(TrainingPlanExercise exercise) {
        Optional<Set<BodyArea>> linked = catalog.find(exercise.getCatalogId()).flatMap(PainAdaptation::loadedBy);
        if (linked.isPresent()) {
            return linked.map(Zones::sure);
        }
        Optional<Zones> meant = meant(catalog, exercise.getName());
        if (meant.isPresent() && meant.get().unsure().isEmpty()) {
            return meant;
        }
        Optional<Set<BodyArea>> read = exercise.getLoadedZones();
        if (read.isPresent()) {
            return read.map(Zones::sure);
        }
        return meant.or(() -> PainAdaptation.loadedBy(exercise.getMuscleLoad()).map(Zones::sure));
    }

    /**
     * Le zone di un nome che il catalogo colloca senza dubbi, per tutte le zone: l'esercizio che il nome dice, o gli
     * esercizi che vuole dire quando caricano tutti le stesse. Vuoto quando il catalogo non basta, e allora la lettura del
     * nome chiede le zone al modello ({@code ExerciseReader}). Statico, perché il lettore non può dipendere da questa
     * classe senza un cerchio fra bean (vedi la testata).
     */
    static Optional<Set<BodyArea>> placedByTheCatalogue(ExerciseCatalog catalog, String name) {
        return meant(catalog, name).filter(zones -> zones.unsure().isEmpty()).map(Zones::loaded);
    }

    /**
     * Le zone degli esercizi del catalogo che un nome vuole dire ({@link ExerciseCatalog#meaning}: quello che nomina, o
     * quelli che portano il nome fra le parole di ricerca): sicure quelle che caricano tutti, incerte quelle che caricano
     * solo alcuni. Vuoto quando il nome non vuole dire niente, o uno degli esercizi non sa dire le sue zone.
     */
    private static Optional<Zones> meant(ExerciseCatalog catalog, String name) {
        List<app.myono.dto.CatalogExercise> candidates = catalog.meaning(name);
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        Set<BodyArea> all = java.util.EnumSet.noneOf(BodyArea.class);
        Set<BodyArea> every = java.util.EnumSet.allOf(BodyArea.class);
        for (app.myono.dto.CatalogExercise candidate : candidates) {
            Optional<Set<BodyArea>> zones = PainAdaptation.loadedBy(candidate);
            if (zones.isEmpty()) {
                return Optional.empty();
            }
            all.addAll(zones.get());
            every.retainAll(zones.get());
        }
        Set<BodyArea> unsure = java.util.EnumSet.copyOf(all);
        unsure.removeAll(every);
        return Optional.of(new Zones(Set.copyOf(every), Set.copyOf(unsure)));
    }

    // ---------- l'allenamento (lotto 2, 06/10) ----------

    /** Le due azioni dei bottoni sotto l'avviso, un elenco chiuso: «Abbassa» e «Decido io». */
    public enum Choice {
        EASE, KEEP,
        /** Tolto per oggi (01/12): la proposta di un dolore forte. */
        LEAVE_OUT,
        /** Rimesso, dopo «Toglilo per oggi» (01/12): dalla riga dell'esercizio tolto. */
        PUT_BACK
    }

    /**
     * Cosa si propone per un esercizio, dalla fascia del dolore (Luca, 01/12: <i>«Dolore forte sarebbe meglio togliere
     * esercizi che caricano, dolore medio sostituire dolore leggero alleggerite»</i>). Un infortunio, i DOMS e la stanchezza
     * dei giorni prima alleggeriscono, come prima.
     */
    enum Proposal {
        LEAVE_OUT, SWAP, LIGHTEN;

        static Proposal of(Worst worst) {
            if (worst.pain() == null) {
                return LIGHTEN;
            }
            return switch (PainAdaptation.Band.of(worst.pain().intensity())) {
                case SEVERE -> LEAVE_OUT;
                case MODERATE -> SWAP;
                case MILD -> LIGHTEN;
            };
        }
    }

    /**
     * Quanto resta del carico con un dolore da 1 a 2, in palestra (01/12): il 10% in meno, come i DOMS a 5
     * ({@link PainAdaptation#DOMS_FIVE_KEEPS}). Fuori dalla palestra un dolore lieve non cambia le sedute
     * ({@link PainAdaptation#keeps}).
     */
    static final BigDecimal MILD_KEEPS = PainAdaptation.DOMS_FIVE_KEEPS;

    /** Quanto resta del carico per un dolore in palestra: le fasce di {@link PainAdaptation#keeps}, e il lieve. */
    static Optional<BigDecimal> keepsInTheGym(int intensity, boolean early) {
        return PainAdaptation.Band.of(intensity) == PainAdaptation.Band.MILD ? Optional.of(MILD_KEEPS)
                : PainAdaptation.keeps(intensity, early);
    }

    /**
     * Un bottone sotto l'avviso: l'azione, la scritta, e se è quello pieno.
     */
    public record Button(Choice action, String label, boolean primary) {
    }

    /**
     * L'avviso sopra un esercizio, finché non si è scelto: la frase, con la causa a parole e il carico a cui scendere, e i due
     * bottoni; sotto, la sostituzione.
     *
     * @param lighter l'alternativa più leggera che la scheda ha per questo esercizio, o null (02/11, Luca: <i>«addirittura
     *                consigliava esercizi più leggeri con cui sostituire»</i>): quella della lettura «gambe pesanti»
     *                ({@code TrainingPlanExercise#getLighterAlternative}). Dal 06/11 la frase la nomina, e la sostituzione
     *                passa da «Sostituisci con un altro esercizio». Senza una lettura non se ne inventa una.
     */
    public record Advice(String text, List<Button> buttons, String lighter, List<String> zones, boolean swapFirst) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Advice {
            buttons = buttons == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(buttons));
            zones = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(zones == null ? List.of() : zones));
        }

        /** Se la proposta è toglierlo per oggi (01/12): l'elenco in cima alla scheda dice «evita», non «alleggerisci». */
        public boolean leavesOut() {
            return buttons != null && buttons.stream().anyMatch(button -> button.action() == Choice.LEAVE_OUT);
        }

        /** Un avviso in cui la sostituzione non è la proposta: come fino al 01/12. */
        public Advice(String text, List<Button> buttons, String lighter, List<String> zones) {
            this(text, buttons, lighter, zones, false);
        }

        /** Un avviso senza le zone dette a parole (20/11): come fino ad allora. */
        public Advice(String text, List<Button> buttons, String lighter) {
            this(text, buttons, lighter, null);
        }
    }

    /**
     * Quello che decide per un esercizio, e quanto resta del carico: un dolore aperto ({@code pain}), un infortunio con
     * una zona ({@code injury}), i DOMS di una zona del check-up ({@code sore}, con il suo livello in {@code level}), o
     * le zone stanche dei giorni prima ({@code tired}, con il dolore equivalente in {@code level}). Uno solo dei quattro
     * c'è.
     */
    private record Worst(PainReport pain, Hurt injury, app.myono.model.SorenessArea sore, Set<BodyArea> tired,
            int level, BigDecimal keeps) {

        /** Chi vince a parità di carico: un dolore detto adesso, poi un infortunio, poi i DOMS, poi la stanchezza. */
        int rank() {
            return pain != null ? 0 : injury != null ? 1 : sore != null ? 2 : 3;
        }
    }

    /** Un infortunio aperto su una zona: la sua, o una di quelle che il nome dice. */
    private record Hurt(BodyArea area, BodyArea.Side side) {
    }

    /**
     * La stanchezza dei giorni prima: il dolore equivalente di ogni zona che conta (da 3 in su), e cosa l'ha caricata.
     */
    private record Tired(Map<BodyArea, Integer> zones, RecentlyTrained.Recent recent) {

        static final Tired NONE = new Tired(Map.of(), null);
    }

    /**
     * Tutto quello che può alleggerire un esercizio, letto una volta: i dolori, gli infortuni con una zona, i DOMS, la
     * stanchezza.
     */
    private record Causes(List<PainReport> pains, List<Hurt> injuries, Optional<PainAdaptation.Sore> sore,
            Tired tired) {

        boolean none() {
            return pains.isEmpty() && injuries.isEmpty() && sore.isEmpty() && tired.zones().isEmpty();
        }
    }

    /**
     * Per ogni esercizio dell'allenamento che carica una zona che fa male da 3 in su, o stanca dai giorni prima: l'avviso,
     * per l'id della riga. Una lettura per causa, e quella delle voci della scheda solo per i nomi non collegati al
     * catalogo e per gli esercizi con un avviso, che possono avere un'alternativa più leggera.
     *
     * <p>Fuori un esercizio tolto o sostituito per oggi, uno già finito, uno aggiunto in palestra senza catalogo: non
     * c'è niente da alleggerire, o non si sa cosa carica. Con più zone vince il consiglio più prudente: le riduzioni non
     * si moltiplicano.
     */
    @Transactional(readOnly = true)
    public Map<UUID, Advice> forWorkout(UUID userId, List<WorkoutExerciseLogView> workout, Instant now,
            Locale locale) {
        return forWorkout(userId, workout, now, locale, without -> Map.of());
    }

    /**
     * Lo stesso, con il carico dell'ultima volta per gli esercizi senza chili nella scheda (06/11): {@code lastLoads} si
     * chiama una volta, e solo con gli esercizi che hanno un avviso e nessun carico previsto - per gli altri non serve, e
     * senza un dolore non si legge niente.
     */
    @Transactional(readOnly = true)
    public Map<UUID, Advice> forWorkout(UUID userId, List<WorkoutExerciseLogView> workout, Instant now,
            Locale locale, java.util.function.Function<List<WorkoutExerciseLogView>, Map<UUID, BigDecimal>> lastLoads) {
        Causes causes = causes(userId, now);
        Map<UUID, Advice> advice = new HashMap<>();
        if (causes.none()) {
            return advice;
        }
        List<WorkoutExerciseLogView> candidates = workout.stream()
                .filter(e -> !e.leftOut() && e.replacedFrom() == null && !e.allSetsDone()).toList();
        Map<UUID, TrainingPlanExercise> unlinked = planLinesOf(userId, candidates);
        Map<UUID, Worst> worsts = new java.util.LinkedHashMap<>();
        for (WorkoutExerciseLogView exercise : candidates) {
            Optional<Set<BodyArea>> zones = exercise.catalogId() != null
                    ? zonesOfCatalogue(exercise.catalogId())
                    : Optional.ofNullable(unlinked.get(exercise.planExerciseId())).flatMap(this::zonesOf);
            worst(causes, zones, now).ifPresent(worst -> worsts.put(exercise.id(), worst));
        }
        List<WorkoutExerciseLogView> withoutWeights = candidates.stream()
                .filter(exercise -> worsts.containsKey(exercise.id()) && plannedWeights(exercise).isEmpty()).toList();
        Map<UUID, BigDecimal> last = withoutWeights.isEmpty() ? Map.of() : lastLoads.apply(withoutWeights);
        Map<UUID, String> lighters = lighterOf(userId, candidates, unlinked, worsts.keySet());
        for (WorkoutExerciseLogView exercise : candidates) {
            Worst worst = worsts.get(exercise.id());
            Advice found = worst == null ? null : adviceFor(exercise, worst, causes.tired(), last.get(exercise.id()),
                    lighters.get(exercise.id()), locale);
            if (found != null) {
                advice.put(exercise.id(), found);
            }
        }
        return advice;
    }

    /**
     * L'alternativa più leggera della scheda per ogni esercizio con un avviso, per id della riga: una lettura sola delle voci
     * che mancano, e solo quando c'è un avviso.
     */
    private Map<UUID, String> lighterOf(UUID userId, List<WorkoutExerciseLogView> candidates,
            Map<UUID, TrainingPlanExercise> lines, Set<UUID> advised) {
        List<UUID> missing = candidates.stream()
                .filter(e -> advised.contains(e.id()) && e.planExerciseId() != null
                        && !lines.containsKey(e.planExerciseId()))
                .map(WorkoutExerciseLogView::planExerciseId).toList();
        Map<UUID, TrainingPlanExercise> all = new HashMap<>(lines);
        if (!missing.isEmpty()) {
            exercises.findOwned(userId, missing).forEach(line -> all.put(line.getId(), line));
        }
        Map<UUID, String> lighter = new HashMap<>();
        for (WorkoutExerciseLogView exercise : candidates) {
            TrainingPlanExercise line = exercise.planExerciseId() == null ? null : all.get(exercise.planExerciseId());
            String name = line == null ? null : line.getLighterAlternative();
            if (name != null && !name.isBlank() && advised.contains(exercise.id())
                    && !name.equalsIgnoreCase(exercise.exerciseName())) {
                lighter.put(exercise.id(), name);
            }
        }
        return lighter;
    }

    /**
     * Quanto resta del carico di questo esercizio adesso, per il tasto «Abbassa»: ricalcolato al tocco dalle stesse cause
     * dell'avviso, mai preso dal modulo. Vuoto quando la causa è passata o non c'entra.
     */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> keepsNow(UUID userId, String catalogId, UUID planExerciseId, Instant now) {
        Optional<Set<BodyArea>> zones = catalogId != null ? zonesOfCatalogue(catalogId)
                : planExerciseId == null ? Optional.empty()
                        : exercises.findOwned(userId, List.of(planExerciseId)).stream().findFirst().flatMap(this::zonesOf);
        return worst(causes(userId, now), zones, now).map(Worst::keeps);
    }

    /**
     * Le voci di una scheda che caricano una zona che fa male da 3 in su, o stanca dai giorni prima (02/11): all'inizio di
     * un allenamento l'aumento del coach non si applica a loro. Salire di carico su una zona che fa male, o che ha corso
     * una gara ieri, contraddice l'avviso che la riga mostra.
     */
    @Transactional(readOnly = true)
    public Set<UUID> linesUnderPain(UUID userId, Collection<TrainingPlanExercise> lines, Instant now) {
        Causes causes = causes(userId, now);
        if (causes.none()) {
            return Set.of();
        }
        Set<UUID> under = new java.util.HashSet<>();
        for (TrainingPlanExercise line : lines) {
            if (!line.isOfTheStrengthTest() && worst(causes, zonesOf(line), now).isPresent()) {
                under.add(line.getId());
            }
        }
        return under;
    }

    // ---------- la scheda, sulla home e sulla sua pagina (lotto 2, 06/10) ----------

    /**
     * Dove fa male, per i dolori che la scheda carica («ginocchio, lato destro, 5 su 10»), e gli esercizi che li
     * caricano, nell'ordine della scheda.
     */
    public record PlanUnderPain(String where, List<String> exercises) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public PlanUnderPain {
            exercises = exercises == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(exercises));
        }

        /** I primi nomi, per la riga della home: il resto lo mostra la scheda. */
        public String fewNames() {
            return HeavyLegs.firstNames(exercises);
        }
    }

    /**
     * Una scheda e i dolori aperti da 3 in su che carica: per la riga della home nel giorno di palestra e per la pagina
     * della scheda. Vuoto quando nessun dolore aperto c'entra, e allora gli esercizi non si leggono nemmeno: senza un
     * dolore è una lettura sola, sull'indice.
     */
    @Transactional(readOnly = true)
    public Optional<PlanUnderPain> forPlan(UUID userId, UUID planId, Locale locale) {
        return forPlan(userId, planId, pains.openFor(userId), locale);
    }

    /**
     * Lo stesso, con i dolori aperti già letti: la home li legge una volta per «Come va?» e per questa riga, invece di
     * due nei giorni di palestra (06/10).
     */
    @Transactional(readOnly = true)
    public Optional<PlanUnderPain> forPlan(UUID userId, UUID planId, List<PainReport> openPains, Locale locale) {
        List<PainReport> open = strong(openPains);
        if (open.isEmpty() || planId == null) {
            return Optional.empty();
        }
        List<String> names = new java.util.ArrayList<>();
        Set<PainReport> loaded = new java.util.HashSet<>();
        for (TrainingPlanExercise exercise : exercises.inPlans(userId, List.of(planId))) {
            if (exercise.isOfTheStrengthTest()) {
                return Optional.empty();
            }
            Set<BodyArea> zones = zonesOf(exercise).orElse(Set.of());
            List<PainReport> hit = open.stream().filter(pain -> zones.contains(pain.area())).toList();
            if (!hit.isEmpty()) {
                names.add(exercise.getName());
                loaded.addAll(hit);
            }
        }
        if (names.isEmpty()) {
            return Optional.empty();
        }
        String where = open.stream().filter(loaded::contains)
                .map(pain -> text("pain.where", locale,
                        PainAdaptation.label(messages, pain.area(), pain.side(), locale), pain.intensity()))
                .collect(java.util.stream.Collectors.joining("; "));
        return Optional.of(new PlanUnderPain(where, List.copyOf(names)));
    }

    /** I dolori da 3 in su: uno da 1 o 2 non cambia i carichi. */
    private static List<PainReport> strong(List<PainReport> open) {
        return open.stream().filter(pain -> PainAdaptation.Band.of(pain.intensity()) != PainAdaptation.Band.MILD)
                .toList();
    }

    private Causes causes(UUID userId, Instant now) {
        List<PainReport> open = pains.openFor(userId);
        // Ogni dolore aperto, anche da 1 a 2: in palestra alleggerisce (01/12, MILD_KEEPS).
        return new Causes(open, openInjuries(userId, open, LocalDate.ofInstant(now, clock.zoneOf(userId))),
                soreNow(userId, now), tiredNow(userId, now));
    }

    /**
     * Gli infortuni aperti, una riga per zona: quella nata da un dolore (V145) o quelle che il nome dice
     * ({@link app.myono.model.AthleteInjury#zones}). Uno il cui nome non dice una zona resta fuori, come prima: non si
     * indovina. Al più dieci aperti ({@link HistoryAndRecordsService#MOST_OPEN_INJURIES}). Dal 30/11 solo quelli che limitano
     * ancora, nei giorni della loro natura ({@link InjuryWindow}): dopo, la scheda li allena con attenzione, senza togliere.
     */
    private List<Hurt> openInjuries(UUID userId, List<PainReport> openPains, LocalDate today) {
        List<Hurt> hurts = new java.util.ArrayList<>();
        for (app.myono.model.AthleteInjury injury : injuries.findByUserIdAndResolvedOnIsNullOrderByStartedOnDesc(userId)) {
            if (!InjuryWindow.stillLimits(injury, openPains, today)) {
                continue;
            }
            BodyArea.Side side = injury.side();
            injury.zones().forEach(area -> hurts.add(new Hurt(area, side)));
        }
        return hurts;
    }

    /**
     * Le zone stanche dei giorni prima che contano (02/11): il dolore equivalente della tabella di
     * {@link WeekAdaptation#equivalent}, da 3 in su - uno da 1 o 2 non cambia niente, come per un dolore. Senza l'anello
     * (nessuna storia di carico) le righe della condizione da 50 in su, che dal 02/12 (la tabella invertita) non cambiano
     * niente né ieri né l'altro ieri. La condizione si legge solo quando c'è stato un allenamento.
     */
    private Tired tiredNow(UUID userId, Instant now) {
        RecentlyTrained.Recent recent = recentlyTrained.at(userId, now);
        if (!recent.worked().any()) {
            return Tired.NONE;
        }
        Integer readiness = dashboard.summaryFor(userId).readiness();
        int condition = readiness != null ? readiness : WeekAdaptation.MIDDLE;
        Map<BodyArea, Integer> zones = new java.util.EnumMap<>(BodyArea.class);
        Set<BodyArea> worked = java.util.EnumSet.noneOf(BodyArea.class);
        worked.addAll(recent.worked().yesterday());
        worked.addAll(recent.worked().dayBefore());
        for (BodyArea area : worked) {
            int equivalent = WeekAdaptation.equivalent(area, recent.worked(), condition);
            if (PainAdaptation.Band.of(equivalent) != PainAdaptation.Band.MILD) {
                zones.put(area, equivalent);
            }
        }
        return zones.isEmpty() ? Tired.NONE : new Tired(zones, recent);
    }

    /** I DOMS del check-up più recente, se contano ({@link PainAdaptation.Sore#of}). */
    private Optional<PainAdaptation.Sore> soreNow(UUID userId, Instant now) {
        return PainAdaptation.Sore.of(domsRepository.openFor(userId), LocalDate.ofInstant(now, clock.zoneOf(userId)));
    }


    private Optional<Set<BodyArea>> zonesOfCatalogue(String catalogId) {
        return catalog.find(catalogId).flatMap(PainAdaptation::loadedBy);
    }

    /** Le voci della scheda degli esercizi non collegati, lette una volta per tutto l'allenamento. */
    private Map<UUID, TrainingPlanExercise> planLinesOf(UUID userId, List<WorkoutExerciseLogView> candidates) {
        List<UUID> ids = candidates.stream().filter(e -> e.catalogId() == null && e.planExerciseId() != null)
                .map(WorkoutExerciseLogView::planExerciseId).toList();
        Map<UUID, TrainingPlanExercise> lines = new HashMap<>();
        if (!ids.isEmpty()) {
            exercises.findOwned(userId, ids).forEach(line -> lines.put(line.getId(), line));
        }
        return lines;
    }

    /**
     * Il più prudente fra i dolori, gli infortuni, i DOMS e la stanchezza che l'esercizio carica: prima chi lascia meno
     * carico, poi un dolore prima di un infortunio, dei DOMS e della stanchezza (un dolore sulla stessa zona vince), poi il
     * numero più alto. Le riduzioni non si moltiplicano.
     */
    private static Optional<Worst> worst(Causes causes, Optional<Set<BodyArea>> zones, Instant now) {
        if (zones.isEmpty()) {
            return Optional.empty();
        }
        java.util.stream.Stream<Worst> fromPains = causes.pains().stream()
                .filter(pain -> zones.get().contains(pain.area())).map(pain -> {
                    boolean early = pain.ratedAt() != null && pain.ratedAt().isAfter(now.minus(
                            java.time.Duration.ofDays(PainAdaptation.SEVERE_DAYS)));
                    return keepsInTheGym(pain.intensity(), early)
                            .map(keeps -> new Worst(pain, null, null, null, 0, keeps));
                }).flatMap(Optional::stream);
        // Un infortunio con una zona (V145, o dal nome): il 20% in meno finché non è guarito (Luca, L1).
        java.util.stream.Stream<Worst> fromInjuries = causes.injuries().stream()
                .filter(injury -> zones.get().contains(injury.area()))
                .map(injury -> new Worst(null, injury, null, null, 0, PainAdaptation.MODERATE_KEEPS));
        java.util.stream.Stream<Worst> fromSoreness = causes.sore().stream().flatMap(found -> found.areas().stream()
                .filter(area -> area.parts().stream().anyMatch(zones.get()::contains))
                .map(area -> new Worst(null, null, area, null, found.level(), PainAdaptation.domsKeeps(found.level()))));
        return java.util.stream.Stream.of(fromPains, fromInjuries, fromSoreness, fromTiredness(causes.tired(), zones.get()))
                .flatMap(stream -> stream)
                .min(java.util.Comparator.comparing(Worst::keeps).thenComparingInt(Worst::rank)
                        .thenComparing(worst -> worst.pain() != null ? -worst.pain().intensity() : -worst.level()));
    }

    /**
     * La stanchezza che l'esercizio carica: il numero più alto fra le sue zone stanche, e le zone che l'hanno deciso.
     * Come un dolore detto ieri (02/11): da 3 a 5 il 20% in meno, da 6 - una zona allenata ieri con la condizione sotto
     * 35, che il controllo del mattino fa saltare - metà carico, o saltarlo non spuntando le serie.
     */
    private static java.util.stream.Stream<Worst> fromTiredness(Tired tired, Set<BodyArea> loads) {
        int highest = 0;
        Set<BodyArea> deciding = java.util.EnumSet.noneOf(BodyArea.class);
        for (BodyArea area : loads) {
            int level = tired.zones().getOrDefault(area, 0);
            if (level > highest) {
                highest = level;
                deciding.clear();
            }
            if (level > 0 && level == highest) {
                deciding.add(area);
            }
        }
        int decided = highest;
        return PainAdaptation.keeps(decided, true).stream()
                .map(keeps -> new Worst(null, null, null, Set.copyOf(deciding), decided, keeps));
    }

    /** I carichi previsti delle serie ancora da fare. */
    private static List<BigDecimal> plannedWeights(WorkoutExerciseLogView exercise) {
        return exercise.sets().stream().filter(set -> !set.completed()).map(WorkoutSetLogView::plannedWeightKg)
                .filter(java.util.Objects::nonNull).toList();
    }

    /**
     * La frase e i bottoni di un esercizio ancora da scegliere, o null quando si è già scelto (06/11).
     *
     * <p>Cosa propone e la causa a parole, mai la regola (Luca, 02/11: <i>«all'utente non interessano i tecnicismi e
     * soprattutto li considero segreti industriali»</i>): «Le zone che hai allenato ieri (gambe: gara «Corsa dei Santi») sono
     * ancora stanche: ti consiglio di abbassare il carico a 50 kg o di sostituirlo con uno più leggero. Applico le modifiche?»
     * (06/11, Davide). I chili proposti restano: sono la proposta.
     */
    private Advice adviceFor(WorkoutExerciseLogView exercise, Worst worst, Tired tired, BigDecimal last,
            String lighter, Locale locale) {
        // La causa: cosa carica l'esercizio (un dolore, un infortunio, i DOMS del check-up, la stanchezza dei giorni prima).
        String cause = worst.pain() != null
                ? text("pain.gym.cause.pain", locale,
                        PainAdaptation.label(messages, worst.pain().area(), worst.pain().side(), locale))
                : worst.injury() != null
                        ? text("pain.gym.cause.injury", locale, PainAdaptation.label(messages,
                                worst.injury().area(), worst.injury().side(), locale))
                        : worst.sore() != null
                                ? text("pain.gym.cause.doms", locale,
                                        messages.getMessage(worst.sore().messageKey(), null, locale).toLowerCase(locale))
                                : tiredCause(worst.tired(), tired.recent(), locale);
        // La fascia del dolore decide la proposta (01/12): forte, toglierlo; medio, sostituirlo; lieve, alleggerirlo.
        Proposal proposal = Proposal.of(worst);
        // Metà carico per la stanchezza (una zona allenata ieri con la condizione bassa): si può anche saltare.
        String skip = proposal == Proposal.LIGHTEN && worst.keeps().compareTo(PainAdaptation.MODERATE_KEEPS) < 0
                ? " " + messages.getMessage("pain.gym.skip", null, locale) : "";
        List<WorkoutSetLogView> toDo = exercise.sets().stream().filter(set -> !set.completed()).toList();
        List<BigDecimal> planned = plannedWeights(exercise);
        boolean bodyweight = isBodyweight(exercise.catalogId());
        Button lower = new Button(Choice.EASE, messages.getMessage("pain.gym.lower", null, locale), true);
        Button mine = new Button(Choice.KEEP, messages.getMessage("pain.gym.mine", null, locale), false);
        // Solo finché non si è scelto (06/11, Davide: «Una volta che utente decide non serve più mostrare questo»): dopo
        // «Abbassa» o «Decido io» il riquadro non c'è più, e l'esercizio torna corto. Che è stato alleggerito lo dice la riga,
        // e la scheda resta com'è ({@code WorkoutExerciseLog.countsForThePlan}).
        if (exercise.painEased() != null) {
            return null;
        }
        String how = howMuch(toDo, planned, worst.keeps(), bodyweight, last, locale);
        String swapTo = lighter == null ? "" : text("pain.gym.ask.lighter", locale, lighter);
        // La zona a parole, per l'elenco in cima alla scheda (20/11): «ginocchio destro», «spalla sinistra», i DOMS del check-up.
        return switch (proposal) {
            case LEAVE_OUT -> new Advice(text("pain.gym.ask.leaveOut", locale, capitalized(cause, locale), swapTo),
                    List.of(new Button(Choice.LEAVE_OUT, messages.getMessage("pain.gym.leaveOut", null, locale), true),
                            mine), lighter, zonesOf(worst, tired, locale));
            // La sostituzione è il bottone pieno, sotto i due (il modulo «Sostituisci»): «Abbassa» resta come seconda strada.
            case SWAP -> new Advice(text("pain.gym.ask.swap", locale, capitalized(cause, locale), swapTo),
                    List.of(new Button(Choice.EASE, lower.label(), false), mine), lighter, zonesOf(worst, tired, locale), true);
            case LIGHTEN -> new Advice(text("pain.gym.ask", locale, capitalized(cause, locale), how, swapTo) + skip,
                    List.of(lower, mine), lighter, zonesOf(worst, tired, locale));
        };
    }

    /**
     * A che carico scendere, in parole e numeri (06/11, Davide: «È meglio dire a che carico consigli non di quanto abbassarlo»):
     * il carico di «Abbassa» ({@link WorkoutSetLog#easedLoad}) da quello della scheda; con serie di carichi diversi ognuno,
     * nell'ordine delle serie («a 48, 64 e 80 kg»), e con più di {@value #NAMED_LOADS} solo il più basso e il più alto («fra 48
     * e 80 kg»: «da 48 a 80» si leggeva come una salita); senza chili nella scheda, dall'ultima volta, che si nomina; a corpo
     * libero, le ripetizioni ({@link WorkoutSetLog#easedReps}). Senza un numero da cui partire, «il carico» e basta. Mai la
     * percentuale.
     */
    private String howMuch(List<WorkoutSetLogView> toDo, List<BigDecimal> planned, BigDecimal keeps, boolean bodyweight,
            BigDecimal last, Locale locale) {
        if (!planned.isEmpty()) {
            List<BigDecimal> eased = planned.stream().map(kg -> WorkoutSetLog.easedLoad(kg, keeps))
                    .filter(java.util.Objects::nonNull).toList();
            if (eased.isEmpty()) {
                return text("pain.gym.how.some", locale);
            }
            if (eased.stream().distinct().count() == 1) {
                return text("pain.gym.how.kg", locale, SetDescription.kg(eased.get(0), locale));
            }
            return named(eased.stream().map(kg -> SetDescription.kg(kg, locale)).toList(),
                    eased.stream().min(java.util.Comparator.naturalOrder()).map(kg -> SetDescription.kg(kg, locale)).orElseThrow(),
                    eased.stream().max(java.util.Comparator.naturalOrder()).map(kg -> SetDescription.kg(kg, locale)).orElseThrow(),
                    "pain.gym.how.kgEach", "pain.gym.how.kgRange", locale);
        }
        if (bodyweight) {
            List<Integer> reps = toDo.stream().map(set -> WorkoutSetLog.easedReps(set.plannedReps(), keeps).orElse(null))
                    .filter(java.util.Objects::nonNull).toList();
            if (reps.isEmpty()) {
                return text("pain.gym.how.some", locale);
            }
            if (reps.stream().distinct().count() == 1) {
                return text("pain.gym.how.reps", locale, reps.get(0));
            }
            return named(reps.stream().map(String::valueOf).toList(),
                    String.valueOf(reps.stream().min(Integer::compare).orElseThrow()),
                    String.valueOf(reps.stream().max(Integer::compare).orElseThrow()), "pain.gym.how.repsEach",
                    "pain.gym.how.repsRange", locale);
        }
        BigDecimal fromLast = WorkoutSetLog.easedLoad(last, keeps);
        return fromLast == null ? text("pain.gym.how.some", locale)
                : text("pain.gym.how.kgLast", locale, SetDescription.kg(fromLast, locale), SetDescription.kg(last, locale));
    }

    /** Quanti carichi diversi la frase nomina uno per uno; oltre, il più basso e il più alto. */
    static final int NAMED_LOADS = 3;

    /**
     * Più valori di {@link #howMuch} in parole: fino a {@value #NAMED_LOADS} diversi uno per uno nell'ordine delle serie,
     * senza ripetere quelli uguali di fila («a 48, 64 e 80 kg»), oltre «fra 48 e 80 kg».
     */
    private String named(List<String> values, String low, String high, String eachKey, String rangeKey, Locale locale) {
        List<String> each = new java.util.ArrayList<>();
        for (String value : values) {
            if (each.isEmpty() || !each.get(each.size() - 1).equals(value)) {
                each.add(value);
            }
        }
        if (values.stream().distinct().count() > NAMED_LOADS) {
            return text(rangeKey, locale, low, high);
        }
        return text(eachKey, locale, String.join(", ", each.subList(0, each.size() - 1)), each.get(each.size() - 1));
    }

    /** Un esercizio del catalogo a corpo libero: si alleggerisce nelle ripetizioni, non nei chili. */
    boolean isBodyweight(String catalogId) {
        return catalogId != null && catalog.find(catalogId)
                .map(found -> found.equipment() == app.myono.dto.CatalogExercise.Equipment.BODY_ONLY).orElse(false);
    }

    private static String capitalized(String text, Locale locale) {
        return text.isEmpty() ? text : text.substring(0, 1).toUpperCase(locale) + text.substring(1);
    }

    /**
     * «ieri hai allenato collo e polso con curl alla panca scott e curl su panca inclinata, e questo esercizio torna su quelle
     * zone prima che abbiano recuperato»: quando, quali zone, con cosa - la gara per titolo, gli esercizi della palestra, o le
     * discipline - e perché conta. In prosa e senza parentesi (02/12, DA-FARE §118, Luca: «va sempre spiegato in modo chiaro e
     * che faccia capire l'adattività intelligente all'utente il motivo per cui abbassare o sostituire»): era «le zone che hai
     * allenato ieri (colloe polso: palestra (curl ...)) sono ancora stanche». It names only what
     * loaded those zones (29/12, {@link RecentlyTrained.Done#on}).
     */
    private String tiredCause(Set<BodyArea> zones, RecentlyTrained.Recent recent, Locale locale) {
        boolean yesterday = zones.stream().anyMatch(recent.worked().yesterday()::contains);
        RecentlyTrained.Done day = (yesterday ? recent.yesterday() : recent.dayBefore()).on(zones);
        return text(yesterday ? "pain.gym.cause.tiredYesterday" : "pain.gym.cause.tiredDayBefore", locale,
                RecentlyTrained.zonesInWords(zones, messages, locale), withWhat(day, locale));
    }

    /** «con curl alla panca scott e curl su panca inclinata», «nella gara «Corsa dei Santi»», «nella seduta di corsa». */
    private String withWhat(RecentlyTrained.Done day, Locale locale) {
        if (!day.races().isEmpty()) {
            return text("pain.gym.tired.race", locale, day.races().get(0));
        }
        if (!day.exercises().isEmpty()) {
            return text("pain.gym.tired.exercises", locale, inWords(day.exercises().stream().limit(2)
                    .map(name -> name.toLowerCase(locale)).toList(), locale));
        }
        return text("pain.gym.tired.sports", locale, day.sports().stream()
                .map(sport -> messages.getMessage("sport." + sport.name().toLowerCase(Locale.ROOT), null, locale)
                        .toLowerCase(locale))
                .distinct().collect(java.util.stream.Collectors.joining(", ")));
    }

    /**
     * Le zone a parole di quello che pesa su un esercizio, ognuna con il suo articolo («la spalla sinistra», «il ginocchio
     * destro», «le spalle» per i DOMS, «i polpacci» per la stanchezza): per le frasi in elenco, dove l'articolo o c'è su tutte o
     * non c'è su nessuna (20/11, Davide: «se metti un articolo poi lo metti sempre»).
     */
    private List<String> zonesOf(Worst worst, Tired tired, Locale locale) {
        // Con la causa accanto (02/12, DA-FARE §118): «il collo e il polso, che hai allenato ieri», «il polpaccio destro, che
        // ti fa male». Con le sole zone, la carta in cima alla seduta e quella della Home suonavano come un dolore anche
        // quando era la stanchezza di ieri.
        Map<String, java.util.LinkedHashSet<String>> byCause = new java.util.LinkedHashMap<>();
        addZones(byCause, worst, tired, locale);
        return sentences(byCause, locale);
    }

    /**
     * Le zone di un esercizio sotto la loro causa: la chiave della frase ({@code session.changes.why.*}) e le zone a parole. Più
     * esercizi della stessa scheda si sommano qui, e ogni causa si dice una volta sola con tutte le sue zone (revisione del
     * 02/12: una frase per esercizio, con le stanche di ieri diverse da esercizio a esercizio, ripeteva «i quadricipiti, che
     * hai allenato ieri» dopo «i quadricipiti e i glutei, che hai allenato ieri»).
     */
    private void addZones(Map<String, java.util.LinkedHashSet<String>> byCause, Worst worst, Tired tired, Locale locale) {
        if (worst.pain() != null) {
            byCause.computeIfAbsent("session.changes.why.pain", key -> new java.util.LinkedHashSet<>())
                    .add(PainAdaptation.zonePhrase(messages, worst.pain().area(), worst.pain().side(), locale));
            return;
        }
        if (worst.injury() != null) {
            byCause.computeIfAbsent("session.changes.why.injury", key -> new java.util.LinkedHashSet<>())
                    .add(PainAdaptation.zonePhrase(messages, worst.injury().area(), worst.injury().side(), locale));
            return;
        }
        if (worst.sore() != null) {
            byCause.computeIfAbsent("session.changes.why.doms", key -> new java.util.LinkedHashSet<>()).add(messages
                    .getMessage("session.zone.sore." + worst.sore().name().toLowerCase(Locale.ROOT), null, locale));
            return;
        }
        boolean yesterday = tired.recent() == null
                || worst.tired().stream().anyMatch(tired.recent().worked().yesterday()::contains);
        java.util.LinkedHashSet<String> zones = byCause.computeIfAbsent(
                yesterday ? "session.changes.why.tiredYesterday" : "session.changes.why.tiredDayBefore",
                key -> new java.util.LinkedHashSet<>());
        worst.tired().stream().sorted()
                .forEach(area -> zones.add(PainAdaptation.zonePhrase(messages, area, BodyArea.Side.NONE, locale)));
    }

    /** Una frase per causa, con le sue zone in elenco (al più tre). */
    private List<String> sentences(Map<String, java.util.LinkedHashSet<String>> byCause, Locale locale) {
        return byCause.entrySet().stream()
                .map(cause -> text(cause.getKey(), locale,
                        inWords(cause.getValue().stream().limit(3).toList(), locale)))
                .toList();
    }

    /** Un elenco a parole: «A», «A e B», «A, B e C». */
    public String inWords(List<String> items, Locale locale) {
        if (items.size() < 2) {
            return String.join("", items);
        }
        return String.join(", ", items.subList(0, items.size() - 1)) + " "
                + messages.getMessage("session.changes.and", null, locale) + " " + items.get(items.size() - 1);
    }

    /**
     * Le zone che una scheda carica e che oggi pesano - un dolore, un infortunio, i DOMS del check-up, la stanchezza dei giorni
     * prima -, a parole e senza doppioni, per la carta della Home (20/11, Davide: «idem per qualsiasi altra parte del corpo che
     * fosse sotto infortunio o dolori»). Le stesse cause e le stesse zone dell'avviso di ogni esercizio in seduta: la Home dice
     * che ci saranno modifiche, la seduta dice quali. Vuoto quando niente pesa, e allora gli esercizi non si leggono nemmeno.
     */
    @Transactional(readOnly = true)
    public List<String> zonesFor(UUID userId, UUID planId, Instant now, Locale locale) {
        return zonesFor(userId, planId, now, locale, false);
    }

    /**
     * Lo stesso; con {@code theTest} anche per la scheda del test di forza, che non si adatta ma su cui la Home dice una frase
     * sola - spostarlo - quando oggi qualcosa pesa (02/12, DA-FARE §118 B). Senza, il test non pesa mai.
     */
    @Transactional(readOnly = true)
    public List<String> zonesFor(UUID userId, UUID planId, Instant now, Locale locale, boolean theTest) {
        if (planId == null) {
            return List.of();
        }
        Causes causes = causes(userId, now);
        if (causes.none()) {
            return List.of();
        }
        Map<String, java.util.LinkedHashSet<String>> byCause = new java.util.LinkedHashMap<>();
        for (TrainingPlanExercise exercise : exercises.inPlans(userId, List.of(planId))) {
            if (exercise.isOfTheStrengthTest() && !theTest) {
                return List.of();
            }
            worst(causes, zonesOf(exercise), now).ifPresent(worst -> addZones(byCause, worst, causes.tired(), locale));
        }
        return sentences(byCause, locale);
    }

    /** «le gambe»: la zona che dicono le gambe pesanti prima di una corsa dura, per l'elenco in cima alla scheda (20/11). */
    public String legsWord(Locale locale) {
        return messages.getMessage("session.changes.zone.legs", null, locale);
    }

    private String text(String key, Locale locale, Object... args) {
        return messages.getMessage(key, args, locale);
    }
}

