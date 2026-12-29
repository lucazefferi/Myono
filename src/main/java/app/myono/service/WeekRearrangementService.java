package app.myono.service;

import java.math.BigDecimal;
import java.time.Instant;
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

import app.myono.model.AthleteEvent;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SkipReason;
import app.myono.model.SportType;
import app.myono.repository.PainReportRepository;
import app.myono.repository.PlannedSessionEaseRepository;
import app.myono.repository.PlannedSessionEaseRepository.Ease;
import app.myono.repository.PlannedSessionRepository;
import app.myono.service.WeekRearranger.Change;

/**
 * La settimana riorganizzata tutta insieme: legge l'agenda, chiede a {@link WeekRearranger}, e poi
 * scrive i cambiamenti - tutti o nessuno.
 *
 * <p>Il pianificatore non sa niente di database e di atleti; questa classe sa il resto. Legge
 * <b>una volta sola</b> otto settimane indietro e fino alla settimana dopo quella da sistemare - per
 * le abitudini ({@link WeekHabits}), per la settimana da sistemare e per i lenti a cui cedere le
 * ripetute - perché due letture della stessa agenda nella stessa proposta
 * sono due risposte che un giorno non coincidono.
 *
 * <p><b>Tutti o nessuno.</b> Una proposta confermata un minuto dopo può trovare l'agenda cambiata:
 * una seduta trascinata a mano, una chiusa da un allenamento arrivato. Ogni passo porta con sé il
 * giorno e lo stato in cui l'aveva vista la proposta, e se anche uno solo non torna non si scrive
 * niente: mezza settimana riorganizzata su una settimana che non è più quella è peggio di nessuna.
 */
@Service
public class WeekRearrangementService {

    /**
     * Il rifiuto di una domanda che tocca due settimane: ogni seduta resta nella sua, e una proposta
     * ne riorganizza una sola.
     */
    static final String ONE_WEEK_AT_A_TIME = "one_week_at_a_time";

    /** I minuti più lunghi che un passo può scrivere: un giorno. Oltre, la proposta salvata è guasta. */
    private static final int MOST_MINUTES = 1440;

    private final PlannedSessionRepository sessions;
    private final UserService users;
    private final AthleteClock clock;
    private final PlannedSessionService planned;
    private final HeavyLegs heavyLegs;
    private final MemoryService memory;
    private final GymPain gymPain;
    /** Com'era una seduta prima del primo alleggerimento (V146): il taglio si conta da lì, e lo scrive {@link #apply}. */
    private final PlannedSessionEaseRepository eases;
    private final app.myono.repository.AthleteEventRepository events;
    /** Il check-up, per i DOMS sulle sedute (lotto 3, 06/10): il repository, come in {@link GymPain}. */
    private final app.myono.repository.DomsRepository domsRepository;

    /** I giorni della settimana: i riposi toccati in «Riorganizza» e i giorni «no» dei piani (13/11; prima con le ore). */
    private final WeekAvailabilityService availability;

    /** I dolori aperti (07/11): una seduta tolta oggi torna in «Riorganizza» solo se nessuno di loro la carica ancora. */
    private final PainReportRepository pains;
    private final app.myono.repository.TrainingPlanRepository testCards;

    /** Cosa carica una seduta «Altro» per il nome scritto (14/11); null nelle prove che costruiscono il servizio senza. */
    private final NamedSports namedSports;

    public WeekRearrangementService(PlannedSessionRepository sessions, UserService users,
            AthleteClock clock, PlannedSessionService planned, HeavyLegs heavyLegs, MemoryService memory,
            GymPain gymPain, app.myono.repository.AthleteEventRepository events,
            app.myono.repository.DomsRepository domsRepository,
            PlannedSessionEaseRepository eases, WeekAvailabilityService availability) {
        this(sessions, users, clock, planned, heavyLegs, memory, gymPain, events, domsRepository, eases, availability, null);
    }

    public WeekRearrangementService(PlannedSessionRepository sessions, UserService users,
            AthleteClock clock, PlannedSessionService planned, HeavyLegs heavyLegs, MemoryService memory,
            GymPain gymPain, app.myono.repository.AthleteEventRepository events,
            app.myono.repository.DomsRepository domsRepository,
            PlannedSessionEaseRepository eases, WeekAvailabilityService availability, PainReportRepository pains) {
        this(sessions, users, clock, planned, heavyLegs, memory, gymPain, events, domsRepository, eases, availability, pains,
                null);
    }

    /** Con le schede, per aprire quella del test di forza quando un dolore chiede cosa carica la settimana (12/11). */
    public WeekRearrangementService(PlannedSessionRepository sessions, UserService users,
            AthleteClock clock, PlannedSessionService planned, HeavyLegs heavyLegs, MemoryService memory,
            GymPain gymPain, app.myono.repository.AthleteEventRepository events,
            app.myono.repository.DomsRepository domsRepository,
            PlannedSessionEaseRepository eases, WeekAvailabilityService availability, PainReportRepository pains,
            app.myono.repository.TrainingPlanRepository testCards) {
        this(sessions, users, clock, planned, heavyLegs, memory, gymPain, events, domsRepository, eases, availability, pains,
                testCards, null);
    }

    /** Con le letture dei nomi degli sport «Altro», per dire cosa carica un motocross quando c'è un dolore (14/11). */
    @org.springframework.beans.factory.annotation.Autowired
    public WeekRearrangementService(PlannedSessionRepository sessions, UserService users,
            AthleteClock clock, PlannedSessionService planned, HeavyLegs heavyLegs, MemoryService memory,
            GymPain gymPain, app.myono.repository.AthleteEventRepository events,
            app.myono.repository.DomsRepository domsRepository,
            PlannedSessionEaseRepository eases, WeekAvailabilityService availability, PainReportRepository pains,
            app.myono.repository.TrainingPlanRepository testCards, NamedSports namedSports) {
        this.namedSports = namedSports;
        this.testCards = testCards;
        this.pains = pains;
        this.availability = availability;
        this.eases = eases;
        this.gymPain = gymPain;
        this.events = events;
        this.domsRepository = domsRepository;
        this.sessions = sessions;
        this.users = users;
        this.clock = clock;
        this.planned = planned;
        this.heavyLegs = heavyLegs;
        this.memory = memory;
    }

    /** The marked dates, so a test follows its session (11/12); lazy, because the rearranger sits under the coach's tools. */
    private org.springframework.beans.factory.ObjectProvider<AthleteEventService> markedDates;

    /** A setter, so the tests that build this service by hand stay as they are. */
    @org.springframework.beans.factory.annotation.Autowired
    void setMarkedDates(org.springframework.beans.factory.ObjectProvider<AthleteEventService> markedDates) {
        this.markedDates = markedDates;
    }

    /**
     * Cosa si propone, e con quali regole.
     *
     * @param refusal  la chiave del rifiuto quando la domanda non si può nemmeno porre, o null
     * @param nextWeek il lunedì della settimana dopo quando è quella che si riorganizza, o null per
     *                 il resto di questa: il riassunto dice quale delle due
     */
    public record Proposal(WeekRearranger.Plan plan, WeekRearranger.Habits habits,
            Boolean statedApart, String refusal, LocalDate nextWeek) {

        static Proposal refused(String key) {
            return new Proposal(null, null, null, key, null);
        }
    }

    /**
     * Un passo, come viene conservato fra la proposta e la conferma.
     *
     * <p>Il giorno e i chilometri {@code expected} sono quelli che la proposta ha visto: la conferma
     * li ricontrolla. Giorni come stringhe ISO, per la stessa ragione di ogni proposta del coach: un
     * documento JSON che si rilegge in un modo solo.
     *
     * <p>I minuti dal 05/10, per il dolore che accorcia una seduta senza km (un Hyrox, un nuoto a tempo):
     * {@code SHORTEN_MIN}, e indietro {@code RESIZE_MIN}. Un passo scritto prima li ha nulli.
     *
     * <p>{@code movedBefore} dal 23/10, solo sul MOVE di un inverso: il segno «spostata» che la seduta aveva prima del
     * passo che l'inverso disfa, perché l'annulla lo rimetta com'era (revisione del 22/10). Nullo in ogni altro passo, e
     * in un inverso conservato prima: quello sposta e basta, come allora.
     *
     * <p>{@code EXTEND} dal 29/10 (fase B2, seconda parte): un lento allungato per recuperare il volume del piano perso altrove
     * nella settimana ({@link PlanReconciliation#recover}), con i minuti in proporzione. Non è un alleggerimento, e non lascia la
     * riga del «prima» che i dolori leggono; il suo inverso è un altro {@code EXTEND}, all'indietro.
     *
     * <p>{@code RECOVERED} dal 30/10 (M1): i km di una seduta saltata, o tolta nello stesso passo, ripresi sui lenti con gli
     * {@code EXTEND} della stessa proposta; la seduta non si tocca, si segna ({@link PlannedSession#markVolumeRecovered}) perché
     * la riconciliazione non li conti due volte. Il suo inverso è {@code UNRECOVER}. Dal 29/11 anche su una corsa tolta perché
     * l'atleta l'ha chiesto, senza {@code EXTEND}: i suoi km non si riprendono, nemmeno alla prossima riorganizzazione.
     *
     * @param op MOVE, SHORTEN, SHORTEN_MIN, DROP, CARRY, EXTEND, RECOVERED, e per tornare indietro REOPEN, RESIZE, RESIZE_MIN
     *           e UNRECOVER
     */
    public record Step(String op, UUID sessionId, String expectedDay, BigDecimal expectedKm,
            String toDay, BigDecimal km, Integer expectedMin, Integer min, Boolean movedBefore) {

        /** Un passo senza minuti: tutti quelli della settimana riorganizzata. */
        public Step(String op, UUID sessionId, String expectedDay, BigDecimal expectedKm, String toDay,
                BigDecimal km) {
            this(op, sessionId, expectedDay, expectedKm, toDay, km, null, null, null);
        }

        /** Una seduta che passa da {@code expected} a {@code min} minuti. */
        static Step minutes(String op, UUID sessionId, String day, int expected, int min) {
            return new Step(op, sessionId, day, null, null, null, expected, min, null);
        }
    }

    /**
     * Com'è andata un'applicazione dei passi: il motivo per cui non si è scritto niente, o null; e i passi che la
     * disfano, letti dalle sedute prima di toccarle.
     */
    public record Applied(String problem, List<Step> inverse) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Applied {
            inverse = inverse == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(inverse));
        }
    }

    // ---------- abitudini ----------

    /** Cosa dice lo storico di questo atleta, per la pagina della settimana e per il coach. */
    @Transactional(readOnly = true)
    /**
     * Come l'atleta ha risposto in «Organizza», per chi sposta una seduta fuori da qui: il controllo del mattino, che dal
     * 05/11 guarda «Due attività uguali di fila» quando sposta la seduta chiave.
     */
    public UserService.WeekPreferences preferencesOf(UUID userId) {
        return users.getWeekPreferences(userId);
    }

    public WeekHabits.Learned learned(UUID userId) {
        LocalDate today = clock.today(userId);
        return WeekHabits.learn(sessions.between(userId,
                today.minusWeeks(WeekHabits.WEEKS_FOR_THE_SPLIT), today.minusDays(1)), today);
    }

    // ---------- proporre ----------

    /**
     * La settimana che costa meno, dati i giorni in cui l'atleta non può e la seduta che ha chiesto
     * di mettere in un giorno preciso.
     *
     * <p><b>Quale settimana.</b> Il resto di questa, o la prossima intera: la dicono i giorni nominati.
     * Fino al 04/10 era solo questa, e la domenica sera vuol dire un giorno solo - Luca ha chiesto di
     * scambiare le ripetute di lunedì con il lento di mercoledì e il coach ha risposto «la settimana
     * del 5 ottobre è già chiusa» ({@link TrainingWeek#lastDayTheCoachChanges}). Giorni di tutte e due
     * le settimane in una domanda si rifiutano ({@link #ONE_WEEK_AT_A_TIME}): ogni seduta resta nella
     * sua settimana, così il conto di una settimana non passa nell'altra.
     *
     * <p>Per la settimana dopo le sedute di questa ci sono lo stesso, ferme: la domenica è il «ieri» del
     * lunedì, e le ripetute di lunedì dopo il lungo di domenica sono due giorni duri di fila.
     */
    @Transactional(readOnly = true)
    public Proposal propose(UUID userId, Set<LocalDate> unavailable, UUID pinned, LocalDate pinnedDay) {
        return propose(userId, unavailable, pinned, pinnedDay, Set.of());
    }

    /**
     * Come sopra, con i giorni in cui l'atleta non vuole una disciplina (08/11): contano solo per sapere di quale settimana
     * si parla, non come giorni in cui non si allena - le loro sedute le sposta il calcolo della chat
     * ({@code AdaptedWeekService.forChat}, con la richiesta che li porta).
     */
    public Proposal propose(UUID userId, Set<LocalDate> unavailable, UUID pinned, LocalDate pinnedDay,
            Set<LocalDate> offDays) {
        LocalDate today = clock.today(userId);
        TrainingWeek thisWeek = TrainingWeek.containing(today);
        LocalDate lastDay = TrainingWeek.lastDayTheCoachChanges(today);
        Set<LocalDate> named = new java.util.HashSet<>(unavailable);
        if (offDays != null) {
            named.addAll(offDays);
        }
        if (pinnedDay != null) {
            named.add(pinnedDay);
        }
        for (LocalDate day : named) {
            if (day.isBefore(today) || day.isAfter(lastDay)) {
                return Proposal.refused("day_not_this_week_or_next");
            }
        }
        Set<TrainingWeek> weeks = named.stream().map(TrainingWeek::containing).collect(Collectors.toSet());
        if (weeks.size() > 1) {
            return Proposal.refused(ONE_WEEK_AT_A_TIME);
        }
        TrainingWeek week = weeks.isEmpty() ? thisWeek : weeks.iterator().next();
        boolean next = !week.equals(thisWeek);
        LocalDate firstDay = next ? week.monday() : today;

        List<PlannedSession> rows = sessions.between(userId,
                today.minusWeeks(WeekHabits.WEEKS_FOR_THE_SPLIT), week.sunday().plusDays(7));
        UserService.WeekPreferences stated = users.getWeekPreferences(userId);
        Limits limits = limitsOf(userId, week, unavailable, null);
        WeekRearranger.Habits habits = habitsOf(userId, rows, today, stated, limits.days());

        List<PlannedSession> theWeek = rows.stream()
                .filter(s -> !s.getPlannedOn().isBefore(thisWeek.monday())
                        && !s.getPlannedOn().isAfter(week.sunday())
                        && s.getStatus() != PlannedStatus.SKIPPED)
                .toList();
        List<PlannedSession> weekAfter = rows.stream()
                .filter(s -> s.getPlannedOn().isAfter(week.sunday())
                        && s.getStatus() == PlannedStatus.PLANNED)
                .toList();
        if (pinned != null) {
            PlannedSession row = theWeek.stream().filter(s -> Objects.equals(s.getId(), pinned)).findFirst()
                    .orElse(null);
            if (row == null || row.getStatus() != PlannedStatus.PLANNED || row.getPlannedOn().isBefore(today)) {
                return Proposal.refused("session_not_this_week_or_next");
            }
            if (!TrainingWeek.containing(row.getPlannedOn()).equals(week)) {
                return Proposal.refused(ONE_WEEK_AT_A_TIME);
            }
        }

        // Cosa carica ogni scheda (gambe e busto): la palestra il giorno prima delle ripetute, o del nuoto duro, costa solo se sì.
        Map<UUID, SessionLoads.Load> heavy = heavyLegs.loadsOf(userId, java.util.stream.Stream
                .concat(theWeek.stream(), weekAfter.stream())
                .map(PlannedSession::getPlanId).filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        List<AthleteEvent> marked = events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(userId,
                week.monday().minusDays(1), week.sunday().plusDays(1));
        WeekRearranger.Plan plan = WeekRearranger.rearrange(asSessions(theWeek, heavy),
                asSessions(weekAfter, heavy), habits,
                new WeekRearranger.Ask(firstDay, week.sunday(), limits.cannot(), pinned, pinnedDay, limits.minutes(),
                        raceDays(marked))
                        .withTired(tiredDays(userId, null))
                        .withTests(testDays(marked, Map.of())));
        return new Proposal(plan, habits, stated.separateRunAndGym(), null, next ? week.monday() : null);
    }

    /**
     * Le regole che una seduta spostata a mano rompe nel giorno dove sta adesso (M2, 01/11): la gara quel giorno, la vigilia,
     * il giorno dopo, due giorni duri di fila, due uguali di fila per chi ha scelto «mai», una zona stanca. Si dicono e basta:
     * la seduta resta dove l'atleta l'ha messa ({@link WeekRearranger#breaks}). Vuoto per una seduta che non è sua o già fatta.
     */
    @Transactional(readOnly = true)
    public Set<WeekRearranger.Broken> breaksOfAHandMove(UUID userId, UUID sessionId) {
        PlannedSession row = sessions.findByIdAndUserId(sessionId, userId).orElse(null);
        if (row == null || row.getStatus() != PlannedStatus.PLANNED) {
            return Set.of();
        }
        LocalDate day = row.getPlannedOn();
        List<PlannedSession> around = sessions.between(userId, day.minusDays(1), day.plusDays(1)).stream()
                .filter(s -> s.getStatus() != PlannedStatus.SKIPPED).toList();
        Map<UUID, SessionLoads.Load> heavy = heavyLegs.loadsOf(userId, around.stream()
                .map(PlannedSession::getPlanId).filter(Objects::nonNull).collect(Collectors.toSet()));
        List<WeekRearranger.Session> read = asSessions(around, heavy);
        WeekRearranger.Session moved = read.stream().filter(s -> s.id().equals(sessionId)).findFirst().orElse(null);
        if (moved == null) {
            return Set.of();
        }
        // Le due scelte di «Organizza» (M4, 02/11): quelle dette, non quelle imparate dallo storico - l'avviso dice «hai scelto».
        UserService.WeekPreferences stated = users.getWeekPreferences(userId);
        WeekRearranger.Habits habits = new WeekRearranger.Habits(Boolean.TRUE.equals(stated.separateRunAndGym()), false,
                Set.of(), Set.of(), false, stated.neverAlikeBackToBack());
        List<AthleteEvent> marked = events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(userId, day.minusDays(1),
                day.plusDays(1));
        WeekRearranger.Ask ask = new WeekRearranger.Ask(day, day, Set.of(), Map.of(), Map.of(),
                raceDays(marked)).withTired(tiredDays(userId, null))
                .withTests(testDays(marked, Map.of()));
        return WeekRearranger.breaks(moved, day, read, habits, ask);
    }

    /**
     * Le abitudini con cui si riorganizza: corsa e palestra e le attività uguali di fila come le ha scelte in «Organizza», i
     * giorni in cui non si allena quella settimana ({@link app.myono.dto.AvailableWeek#restDays}: i tocchi di «Riorganizza»,
     * poi i giorni «no» dei piani, dal 13/11), quelle imparate dallo storico e quelle che la notte ha imparato dai dati - «dopo due corse di fila gli fa male il
     * ginocchio» e' un costo qui, non solo una riga nel prompt (03/10, lotto B8).
     */
    private WeekRearranger.Habits habitsOf(UUID userId, List<PlannedSession> rows, LocalDate today,
            UserService.WeekPreferences stated, app.myono.dto.AvailableWeek days) {
        WeekHabits.Learned learned = WeekHabits.learn(rows, today);
        return WeekHabits.habits(stated.separateRunAndGym(), days.restDays(), learned, memory.habitKeys(userId))
                .alikeApart(stated.neverAlikeBackToBack());
    }

    /** I giorni in cui non si può e i minuti detti a parole per gli altri, per una settimana. */
    private record Limits(Set<LocalDate> cannot, Map<LocalDate, Integer> minutes, app.myono.dto.AvailableWeek days) {
    }

    /**
     * I sette giorni dell'atleta: un giorno di riposo è un giorno in cui non può. La chat, il mattino e «Riorganizza»
     * propongono così la stessa settimana. Dal 13/11 nessun limite di minuti viene dai giorni (Luca: <i>«Togliamo la
     * gestione degli orari»</i>): fino ad allora una seduta più lunga delle ore del suo giorno di «Stile di vita e orari» non
     * ci andava. I minuti restano solo quelli detti a parole in una richiesta («giovedì ho mezz'ora»), stretti da chi chiama.
     */
    private Limits limitsOf(UUID userId, TrainingWeek week, Set<LocalDate> unavailable, OnePageReads reads) {
        app.myono.dto.AvailableWeek days = availability.week(userId, week.monday(), reads);
        Set<LocalDate> cannot = new java.util.HashSet<>(unavailable);
        for (LocalDate day = week.monday(); !day.isAfter(week.sunday()); day = day.plusDays(1)) {
            if (!days.day(day.getDayOfWeek()).trains()) {
                cannot.add(day);
            }
        }
        return new Limits(Set.copyOf(cannot), Map.of(), days);
    }

    /**
     * Una settimana del piano messa nei giorni dell'atleta, per «Riorganizza la settimana», la chat e il mattino (Luca, 29/10:
     * «La settimana deve di default [essere] caricata con le attività previste dal piano a lungo termine, modificata in base
     * alle disponibilità dell'utente»; docs/lavoro/SETTIMANA-ADATTIVA.md §3.8).
     *
     * @param rows   le sedute della settimana, senza quelle saltate, in ordine di giorno
     * @param plan   cosa cambierebbe: si muovono solo le sedute di un piano ancora da fare, da oggi in poi; le altre restano
     *               ferme e contano per i giorni vicini
     * @param days   i giorni della settimana: i tocchi di «Riorganizza», poi i giorni «no» dei piani
     * @param sessions le sedute come le legge il riorganizzatore, la domenica prima compresa (conta come vicina): per la
     *                 riconciliazione col piano ({@link PlanReconciliation}, fase B2)
     * @param firstDay il primo giorno che si può cambiare: oggi, o il lunedì di una settimana che viene
     * @param minutes  0 per un riposo, e i minuti detti a parole per un giorno; un giorno che non c'è non ha limite
     * @param races    i giorni delle gare segnate fino a {@link PlanReconciliation#TAPER_DAYS} dopo la domenica: lo scarico
     * @param skipped  le corse di un piano saltate in questa settimana, i cui km nessuno ha ancora ripreso (M1, 30/10): la
     *                 riconciliazione li conta fra quelli persi, una volta sola ({@link PlannedSession#isVolumeRecovered})
     * @param doublesWouldKeep quante sedute in meno salterebbero con due sedute nello stesso giorno (02/11): l'anteprima lo
     *                 chiede quando è più di zero; zero quando la richiesta ha già la risposta, o non c'è una richiesta
     * @param alikeWouldKeep quante sedute in meno salterebbero con due attività uguali in giorni di fila (05/11), per chi ha
     *                 scelto «Quando approvo io»: l'anteprima lo chiede quando è più di zero; zero per le altre risposte, quando la
     *                 richiesta ha già la risposta, o non c'è una richiesta
     */
    public record ForTheWeek(List<PlannedSession> rows, WeekRearranger.Plan plan, app.myono.dto.AvailableWeek days,
            List<WeekRearranger.Session> sessions, LocalDate firstDay, Map<LocalDate, Integer> minutes,
            Set<LocalDate> races, List<WeekRearranger.Session> skipped, long doublesWouldKeep, List<MarkedTest> tests,
            long alikeWouldKeep, Set<UUID> back) {

        public ForTheWeek {
            tests = tests == null ? List.of() : List.copyOf(tests);
            back = back == null ? Set.of() : Set.copyOf(back);
            minutes = minutes == null ? null : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(minutes));
            races = races == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(races));
            rows = rows == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(rows));
            sessions = sessions == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sessions));
            skipped = skipped == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(skipped));
        }

        /**
         * Senza sedute tolte oggi per un dolore che tornano ({@link #back}): tutte le settimane tranne quella di
         * «Riorganizza» del giorno in cui una seduta è stata tolta.
         */
        public ForTheWeek(List<PlannedSession> rows, WeekRearranger.Plan plan, app.myono.dto.AvailableWeek days,
                List<WeekRearranger.Session> sessions, LocalDate firstDay, Map<LocalDate, Integer> minutes,
                Set<LocalDate> races, List<WeekRearranger.Session> skipped, long doublesWouldKeep, List<MarkedTest> tests,
                long alikeWouldKeep) {
            this(rows, plan, days, sessions, firstDay, minutes, races, skipped, doublesWouldKeep, tests, alikeWouldKeep,
                    Set.of());
        }

        /** Se la seduta è una tolta oggi per un dolore che «Riorganizza» propone di rimettere (07/11). */
        public boolean comesBack(UUID id) {
            return back.contains(id);
        }

        /** Senza la domanda sulle attività uguali di fila. */
        public ForTheWeek(List<PlannedSession> rows, WeekRearranger.Plan plan, app.myono.dto.AvailableWeek days,
                List<WeekRearranger.Session> sessions, LocalDate firstDay, Map<LocalDate, Integer> minutes,
                Set<LocalDate> races, List<WeekRearranger.Session> skipped, long doublesWouldKeep, List<MarkedTest> tests) {
            this(rows, plan, days, sessions, firstDay, minutes, races, skipped, doublesWouldKeep, tests, 0);
        }

        /** Senza i test segnati della settimana. */
        public ForTheWeek(List<PlannedSession> rows, WeekRearranger.Plan plan, app.myono.dto.AvailableWeek days,
                List<WeekRearranger.Session> sessions, LocalDate firstDay, Map<LocalDate, Integer> minutes,
                Set<LocalDate> races, List<WeekRearranger.Session> skipped, long doublesWouldKeep) {
            this(rows, plan, days, sessions, firstDay, minutes, races, skipped, doublesWouldKeep, List.of());
        }

        /** Senza sedute saltate da recuperare. */
        public ForTheWeek(List<PlannedSession> rows, WeekRearranger.Plan plan, app.myono.dto.AvailableWeek days,
                List<WeekRearranger.Session> sessions, LocalDate firstDay, Map<LocalDate, Integer> minutes,
                Set<LocalDate> races) {
            this(rows, plan, days, sessions, firstDay, minutes, races, List.of(), 0);
        }

        /** Se la seduta è di un piano, cioè una che la riconciliazione può toccare. */
        public boolean ofAPlan(UUID id) {
            return rows.stream().anyMatch(row -> Objects.equals(row.getId(), id) && row.getMacroCycleId() != null);
        }

        /** Il piano di una seduta, o null. */
        public UUID planOf(UUID id) {
            return rows.stream().filter(row -> Objects.equals(row.getId(), id)).map(PlannedSession::getMacroCycleId)
                    .filter(Objects::nonNull).findFirst().orElse(null);
        }

        /**
         * I test che la richiesta sposta davvero: segnati in questa settimana, da oggi in poi, verso un altro giorno da
         * {@link #firstDay} alla domenica. Il resto della richiesta sui test si butta, come un codice che non c'è.
         */
        public Map<UUID, LocalDate> testMoves(app.myono.dto.WeekRequest request) {
            if (request == null || request.tests().isEmpty()) {
                return Map.of();
            }
            LocalDate sunday = TrainingWeek.containing(firstDay).sunday();
            Map<UUID, LocalDate> moves = new java.util.LinkedHashMap<>();
            for (MarkedTest test : tests) {
                LocalDate to = request.tests().get(test.id());
                if (to != null && !test.day().isBefore(firstDay) && !to.equals(test.day()) && !to.isBefore(firstDay)
                        && !to.isAfter(sunday)) {
                    moves.put(test.id(), to);
                }
            }
            return Map.copyOf(moves);
        }
    }

    /**
     * Un test segnato della settimana (una data di tipo «test»): il giorno, la disciplina, e il nome che l'atleta gli ha dato,
     * per l'anteprima. Non è una seduta, e il riorganizzatore non lo sposta da solo: lo sposta solo la richiesta che lo nomina.
     */
    public record MarkedTest(UUID id, LocalDate day, SportType sport, String title) {
    }

    /**
     * La settimana del lunedì {@code monday} riorganizzata con i giorni dell'atleta, senza chiedere niente.
     *
     * <p>Diversa da {@link #propose} in tre cose. <b>Si muovono solo le sedute di un piano</b> ({@code macro_cycle_id}): quelle
     * scritte a mano le ha messe l'atleta, e il motore ci gira intorno (§3.3). Una seduta di un piano già spostata si muove
     * ancora, ma solo se deve: restare dov'è non costa niente, quindi una settimana approvata non si ripropone, e un giorno
     * diventato di riposo dopo l'approvazione la sposta di nuovo. <b>Niente alla settimana
     * dopo</b>: le ripetute che non stanno in nessun giorno saltano, e la pagina lo dice, invece di prendere il posto di un
     * lento di una settimana che la pagina non mostra. E <b>questa settimana o la prossima</b>, le due di «Riorganizza»: «Applica»
     * applica con {@link #apply(UUID, List, LocalDate)} fino alla sua domenica.
     */
    @Transactional(readOnly = true)
    public ForTheWeek forTheWeek(UUID userId, LocalDate monday) {
        return forTheWeek(userId, monday, null, null);
    }

    /**
     * La stessa settimana, con la settimana dei giorni e l'ultimo check-up letti una volta per la pagina (20/11, {@link
     * OnePageReads}): la carta «Sistema la settimana» della Home li rileggeva.
     *
     * @param reads le letture di questa pagina, o null per leggere qui
     */
    @Transactional(readOnly = true)
    public ForTheWeek forTheWeek(UUID userId, LocalDate monday, OnePageReads reads) {
        return forTheWeek(userId, monday, null, OnePageReads.forThe(reads, userId));
    }

    /**
     * La stessa settimana con quello che l'atleta ha chiesto a parole in «Ripianifica la settimana» (30/10): i giorni in cui
     * non può si aggiungono ai giorni di riposo della settimana, i minuti di un giorno si stringono, e le sedute chieste in un giorno ci vanno.
     * E <b>una seduta scritta a mano si muove quando la richiesta la tocca</b> - è sul giorno in cui non può o con meno tempo, o è
     * una di quelle da mettere in un altro giorno - e solo allora: su un giorno di riposo l'atleta l'ha messa sapendolo, e una
     * richiesta su sabato non la sposta da giovedì.
     */
    @Transactional(readOnly = true)
    public ForTheWeek forTheRequest(UUID userId, LocalDate monday, app.myono.dto.WeekRequest request) {
        return forTheWeek(userId, monday, request, null);
    }

    /**
     * Se la richiesta tocca una seduta: il suo giorno, lei, o il giorno dove la richiesta porta un'altra seduta (30/10, F1:
     * «le ripetute giovedì» con la palestra scritta a mano di giovedì, per chi le tiene separate, non aveva una settimana
     * possibile - la palestra non si spostava perché nessuno l'aveva nominata). E dal 08/11 la seduta di uno sport in un
     * giorno in cui l'atleta non lo vuole («Domenica niente palestra»), anche se scritta a mano.
     */
    private static boolean asks(app.myono.dto.WeekRequest request, WeekRearranger.Session session) {
        return request != null && (request.cannot().contains(session.day()) || request.minutes().containsKey(session.day())
                || request.asksToMove(session.id()) || request.moves().containsValue(session.day())
                || request.keepsOff(session.day(), session.sport())
                // E dal 29/11 una seduta da togliere, e una che stanca in un giorno leggero.
                || request.asksToDrop(session.id())
                || (request.easy().contains(session.day()) && WeekRearranger.Ask.tires(session)));
    }

    /**
     * La settimana con i suoi test segnati, e con la richiesta che ne sposta uno: la seduta del test - da fare, lo stesso
     * giorno e la stessa disciplina - va con lui (Luca, 04/11: «test corsa sabato»; il test restava mercoledì, perché la
     * richiesta nominava solo sedute). Una seduta che la richiesta mette già in un giorno resta dove la richiesta la mette.
     */
    private ForTheWeek forTheWeek(UUID userId, LocalDate monday, app.myono.dto.WeekRequest request, OnePageReads reads) {
        TrainingWeek week = TrainingWeek.containing(monday);
        // One read of the marked dates for the week's tests, its races and the days around it: it was three, and the home
        // pays them on Sunday and Monday (27/12, TheHomeCountsItsQueriesIT).
        List<AthleteEvent> marked = events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(userId,
                week.monday().minusDays(1), week.sunday().plusDays(PlanReconciliation.TAPER_DAYS));
        List<MarkedTest> tests = within(marked, week.monday(), week.sunday())
                .stream().filter(event -> event.getKind() == app.myono.model.EventKind.TEST)
                .map(event -> new MarkedTest(event.getId(), event.getEventOn(), event.getSport(), event.getTitle()))
                .toList();
        app.myono.dto.WeekRequest asked = request;
        if (request != null && !request.tests().isEmpty()) {
            Map<UUID, LocalDate> sessionsToo = new java.util.HashMap<>(request.moves());
            for (MarkedTest test : tests) {
                LocalDate to = request.tests().get(test.id());
                if (to == null || test.sport() == null) {
                    continue;
                }
                sessions.between(userId, test.day(), test.day()).stream()
                        .filter(row -> row.getStatus() == PlannedStatus.PLANNED && row.getSport() == test.sport())
                        .forEach(row -> sessionsToo.putIfAbsent(row.getId(), to));
            }
            asked = request.moving(sessionsToo);
        }
        ForTheWeek computed = arrange(userId, monday, asked, reads, marked);
        return new ForTheWeek(computed.rows(), computed.plan(), computed.days(), computed.sessions(), computed.firstDay(),
                computed.minutes(), computed.races(), computed.skipped(), computed.doublesWouldKeep(), tests,
                computed.alikeWouldKeep(), computed.back());
    }

    /** @param marked the marked dates from the day before the week to the end of a race's taper after it */
    private ForTheWeek arrange(UUID userId, LocalDate monday, app.myono.dto.WeekRequest request, OnePageReads reads,
            List<AthleteEvent> marked) {
        LocalDate today = clock.today(userId);
        TrainingWeek week = TrainingWeek.containing(monday);
        LocalDate firstDay = today.isAfter(week.monday()) ? today : week.monday();
        // Le settimane impostabili partono da questa: otto settimane indietro da oggi coprono anche la domenica prima.
        List<PlannedSession> rows = sessions.between(userId, today.minusWeeks(WeekHabits.WEEKS_FOR_THE_SPLIT),
                week.sunday());
        Limits limits = limitsOf(userId, week, request == null ? Set.of() : request.cannot(), reads);
        if (request != null && !request.minutes().isEmpty()) {
            Map<LocalDate, Integer> tighter = new java.util.HashMap<>(limits.minutes());
            request.minutes().forEach((day, room) -> tighter.merge(day, room, Math::min));
            limits = new Limits(limits.cannot(), Map.copyOf(tighter), limits.days());
        }
        UserService.WeekPreferences stated = users.getWeekPreferences(userId);
        // «Quando approvo io» con il sì di questa richiesta (05/11): stavolta due attività uguali possono stare di fila.
        boolean alikeThisTime = stated.asksForAlike() && request != null && request.allowsAlike();
        WeekRearranger.Habits habits = habitsOf(userId, rows, today, stated, limits.days());
        if (alikeThisTime) {
            habits = habits.alikeApart(false);
        }
        // Le sedute tolte oggi per un dolore che non le carica più (07/11): con una richiesta tornano fra quelle da sistemare.
        Set<UUID> back = request == null ? Set.of() : backToday(userId, rows, firstDay, week.sunday(), today);
        // Il giorno prima del lunedì resta fermo e conta come vicino: la domenica del lungo e il lunedì delle ripetute.
        List<PlannedSession> around = rows.stream()
                .filter(s -> !s.getPlannedOn().isBefore(week.monday().minusDays(1))
                        && (s.getStatus() != PlannedStatus.SKIPPED || back.contains(s.getId())))
                .toList();
        Map<UUID, SessionLoads.Load> heavy = heavyLegs.loadsOf(userId, around.stream()
                .map(PlannedSession::getPlanId).filter(Objects::nonNull).collect(Collectors.toSet()));
        List<WeekRearranger.Session> read = asSessions(around, heavy);
        List<WeekRearranger.Session> asked = new ArrayList<>();
        for (int i = 0; i < around.size(); i++) {
            PlannedSession row = around.get(i);
            WeekRearranger.Session session = read.get(i);
            if (back.contains(row.getId())) {
                // Tolta, ma da rimettere: per la ricerca è una seduta da fare come le altre, e si può spostare. Se non sta da
                // nessuna parte la ricerca la toglie, e resta tolta.
                asked.add(new WeekRearranger.Session(session.id(), session.sport(), session.kind(), session.day(),
                        session.km(), true, session.heavyLegs(), session.minutes(), session.heavyUpper()));
                continue;
            }
            // «Lasciale così» (30/10): una seduta spostata a mano resta dove l'atleta l'ha messa, se la richiesta non la nomina.
            boolean kept = request != null && request.keepsTheHandMoved() && row.isMovedByHand()
                    && !request.asksToMove(row.getId()) && !request.asksToDrop(row.getId());
            // Oggi resta (Luca, 02/11: «oggi non ho detto che non posso allenarmi e doveva lasciarlo»): una seduta di oggi si
            // sposta o salta solo se oggi è un giorno in cui non può, o se la richiesta la nomina.
            boolean todayStays = row.getPlannedOn().equals(today) && !limits.cannot().contains(today)
                    && !(request != null && (request.asksToMove(row.getId()) || request.asksToDrop(row.getId())));
            // I giorni di riposo valgono anche per le sedute scritte a mano (Luca, 02/11: «Ora sembra che le
            // disponibilità in stile di vita e orari non vengano considerate»): con una richiesta - «Riorganizza», «Sistema la
            // settimana», la chat - una seduta su un giorno di riposo, o più lunga del tempo detto a parole, si sposta anche lei; o,
            // dal 13/11, resta più corta se è un lento, una bici, un nuoto o una palestra (WeekRearranger.Search#keepsItsDay).
            boolean outOfTheHours = request != null && (limits.cannot().contains(session.day())
                    || (session.minutes() != null && limits.minutes().containsKey(session.day())
                            && session.minutes() > limits.minutes().get(session.day())));
            boolean movable = session.open() && !kept && !todayStays
                    && (row.getMacroCycleId() != null || asks(request, session) || outOfTheHours);
            asked.add(movable ? session : new WeekRearranger.Session(session.id(), session.sport(), session.kind(),
                    session.day(), session.km(), false, session.heavyLegs(), session.minutes(), session.heavyUpper()));
        }
        // Una seduta chiesta in un giorno ci va solo se è ancora da fare e sta in questa settimana: il resto della domanda vale.
        Map<UUID, LocalDate> pins = new java.util.HashMap<>();
        if (request != null) {
            asked.stream().filter(s -> request.asksToMove(s.id()) && s.open() && !s.day().isBefore(firstDay))
                    .forEach(s -> pins.put(s.id(), request.moves().get(s.id())));
        }
        // Dalla domenica prima (30/10): il lunedì dopo una gara di corsa non ha una corsa.
        Map<LocalDate, SportType> raceSports = raceDays(marked);
        Set<LocalDate> races = raceSports.keySet().stream().filter(day -> !day.isBefore(week.monday()))
                .collect(Collectors.toSet());
        // Le sedute già fatte (02/11): il giorno dopo una di loro non si mette la stessa disciplina.
        Set<UUID> done = around.stream().filter(s -> s.getStatus() == PlannedStatus.DONE).map(PlannedSession::getId)
                .collect(Collectors.toSet());
        WeekRearranger.Ask ask = new WeekRearranger.Ask(firstDay, week.sunday(), limits.cannot(), pins, limits.minutes(),
                raceSports).withTired(tiredDays(userId, reads)).withDone(done)
                .withTests(testDays(within(marked, week.monday().minusDays(1), week.sunday().plusDays(1)),
                        request == null ? Map.of() : request.tests()))
                .withOff(request == null ? Map.of() : request.off())
                .withEasy(request == null ? Set.of() : request.easy());
        // Le sedute che la richiesta toglie (29/11, «annulla una seduta»): ancora da fare, da oggi in poi. Escono dalla ricerca,
        // che sistema le altre senza di loro, e nella proposta saltano.
        List<WeekRearranger.Session> dropped = request == null ? List.of() : asked.stream()
                .filter(s -> request.asksToDrop(s.id()) && s.open() && !s.day().isBefore(firstDay))
                .toList();
        // Tutte, per chi le elenca (i codici del lettore): una seduta tolta c'è ancora finché la proposta non si applica.
        List<WeekRearranger.Session> every = asked;
        if (!dropped.isEmpty()) {
            asked = new ArrayList<>(asked);
            asked.removeAll(dropped);
        }
        boolean together = request != null && request.allowsDoubles();
        WeekRearranger.Plan searched = WeekRearranger.rearrange(asked, List.of(), habits, ask.withDoubles(together));
        WeekRearranger.Plan plan = withTheDrops(searched, dropped);
        // La domanda dell'anteprima (Luca, 02/11): se saltano sedute che due nello stesso giorno terrebbero, si chiede. Solo a
        // chi scrive una richiesta e non ha ancora risposto; la chat e il mattino sacrificano senza chiedere. Si conta sulla
        // ricerca, senza le sedute tolte a richiesta: quelle saltano comunque, e la domanda non le terrebbe.
        long doublesWouldKeep = 0;
        if (request != null && request.doubles() == null && dropsOf(searched) > 0) {
            doublesWouldKeep = dropsOf(searched)
                    - dropsOf(WeekRearranger.rearrange(asked, List.of(), habits, ask.withDoubles(true)));
        }
        // E la domanda di «Quando approvo io» (Luca, 05/11): se tenere separate due attività uguali fa saltare sedute che di fila
        // starebbero, si chiede. Solo a chi l'ha scelto, con una richiesta, e finché non ha risposto.
        long alikeWouldKeep = 0;
        if (stated.asksForAlike() && request != null && request.alike() == null && dropsOf(searched) > 0) {
            alikeWouldKeep = dropsOf(searched)
                    - dropsOf(WeekRearranger.rearrange(asked, List.of(), habits.alikeApart(false), ask.withDoubles(together)));
        }
        Map<LocalDate, Integer> minutes = new java.util.HashMap<>(limits.minutes());
        limits.cannot().forEach(day -> minutes.put(day, 0));
        // Le corse di un piano saltate in settimana, da riprendere (M1, 30/10, DA-FARE §49): fino a qui un lento saltato martedì
        // era perso in silenzio, perché la riconciliazione riprendeva solo i km che toglieva lei.
        List<WeekRearranger.Session> skipped = rows.stream()
                .filter(s -> s.getStatus() == PlannedStatus.SKIPPED && !back.contains(s.getId())
                        && s.getMacroCycleId() != null && !s.isVolumeRecovered()
                        && s.getSport() != null && s.getSport().isRun() && s.getDistanceKm() != null
                        && !s.getPlannedOn().isBefore(week.monday()) && !s.getPlannedOn().isAfter(week.sunday()))
                .map(s -> new WeekRearranger.Session(s.getId(), s.getSport(), s.getSessionKind(), s.getPlannedOn(),
                        s.getDistanceKm(), false))
                .toList();
        return new ForTheWeek(around.stream().filter(s -> !s.getPlannedOn().isBefore(week.monday())).toList(),
                plan, limits.days(), every, firstDay, Map.copyOf(minutes), Set.copyOf(races), skipped,
                Math.max(0, doublesWouldKeep), List.of(), Math.max(0, alikeWouldKeep), back);
    }

    /** La proposta con le sedute che la richiesta toglie, in testa: saltano, come quelle che non stanno (29/11). */
    private static WeekRearranger.Plan withTheDrops(WeekRearranger.Plan plan, List<WeekRearranger.Session> dropped) {
        if (dropped.isEmpty()) {
            return plan;
        }
        List<WeekRearranger.Change> changes = new ArrayList<>();
        dropped.forEach(session -> changes.add(new WeekRearranger.Change(WeekRearranger.Op.DROP, session, null, null)));
        changes.addAll(plan.changes());
        return new WeekRearranger.Plan(changes, plan.compromises(), plan.found(), plan.eveShakeouts());
    }

    /**
     * Una seduta tolta per un dolore fuori da {@link #apply(UUID, List, PlannedSessionEaseRepository.ForPain)}: il controllo del mattino, che toglie per il
     * dolore che ha deciso (07/11). La riga che fa tornare la seduta quando il dolore passa.
     */
    public void rememberDrop(UUID userId, UUID sessionId, PlannedSessionEaseRepository.ForPain pain) {
        eases.rememberDrop(userId, sessionId, pain);
    }

    /**
     * Le sedute di questa settimana tolte oggi per un dolore, che «Riorganizza» propone di rimettere (07/11, Luca: <i>«Seduta
     * saltata per dolore, riorganizza, deve proporre di rimetterla. Dipende quando. Riorganizza stesso giorno? Sì, deve
     * proporre di rimetterla»</i>). Tolte vuol dire con il nome del dolore ({@code planned_session_drops}), scritto oggi
     * nell'ora dell'atleta: da «Toglile» e dal controllo del mattino. E solo quelle che nessun dolore aperto, da 3 in su,
     * carica ancora (Luca: «solo se non la carica»): la regola di {@link PainAdaptation#stillLoadedBy}, come quando un dolore
     * passa.
     */
    private Set<UUID> backToday(UUID userId, List<PlannedSession> rows, LocalDate firstDay, LocalDate sunday,
            LocalDate today) {
        // Prima le righe già lette: senza una seduta saltata da qui a domenica non c'è niente da chiedere al database.
        List<PlannedSession> skipped = rows.stream()
                .filter(row -> row.getStatus() == PlannedStatus.SKIPPED
                        && !row.getPlannedOn().isBefore(firstDay) && !row.getPlannedOn().isAfter(sunday))
                .toList();
        if (skipped.isEmpty()) {
            return Set.of();
        }
        Set<UUID> droppedToday = eases.droppedSince(userId, firstDay,
                today.atStartOfDay(clock.zoneOf(userId)).toInstant());
        List<PlannedSession> candidates = skipped.stream().filter(row -> droppedToday.contains(row.getId())).toList();
        if (candidates.isEmpty()) {
            return Set.of();
        }
        List<PainReportRepository.PainReport> open = pains == null ? List.of() : pains.openFor(userId);
        return plannedFrom(userId, candidates).stream()
                .filter(session -> PainAdaptation.stillLoadedBy(session, open).isEmpty())
                .map(PainAdaptation.Planned::id).collect(Collectors.toSet());
    }

    /**
     * Se i test da spostare sono ancora quelli dell'anteprima: dell'atleta, test, sul giorno in cui l'anteprima li ha visti, e
     * non nel passato. Si chiede prima di scrivere qualunque cosa, perché «Applica» scrive tutto o niente.
     */
    @Transactional(readOnly = true)
    public boolean testsStillThere(UUID userId, ForTheWeek week, Map<UUID, LocalDate> moves) {
        LocalDate today = clock.today(userId);
        for (Map.Entry<UUID, LocalDate> move : moves.entrySet()) {
            LocalDate seen = week.tests().stream().filter(test -> test.id().equals(move.getKey()))
                    .map(MarkedTest::day).findFirst().orElse(null);
            boolean holds = seen != null && events.findByIdAndUserId(move.getKey(), userId)
                    .filter(event -> event.getKind() == app.myono.model.EventKind.TEST && seen.equals(event.getEventOn())
                            && !event.getEventOn().isBefore(today) && !move.getValue().isBefore(today))
                    .isPresent();
            if (!holds) {
                return false;
            }
        }
        return true;
    }

    /**
     * Sposta i test segnati nei giorni chiesti (04/11, Luca: «test corsa sabato»): solo la data, il resto della data segnata -
     * il nome, la nota, la disciplina, l'ora - resta com'è. Tutti o nessuno: con un test cambiato intanto non scrive niente.
     * La Home, il calendario e il prompt leggono le date segnate, quindi si spostano tutti con lui.
     *
     * @return false quando un test non è più quello dell'anteprima, e allora niente è scritto
     */
    @Transactional
    public boolean moveTests(UUID userId, ForTheWeek week, Map<UUID, LocalDate> moves) {
        if (moves.isEmpty()) {
            return true;
        }
        if (!testsStillThere(userId, week, moves)) {
            return false;
        }
        moves.forEach((id, to) -> events.findByIdAndUserId(id, userId).ifPresent(event -> event.correct(to, event.getKind(),
                event.getTitle(), event.getNote(), event.getSport())));
        planned.agendaChanged(userId);
        return true;
    }

    /** Quante sedute una settimana fa saltare. */
    private static long dropsOf(WeekRearranger.Plan plan) {
        return plan.found() ? plan.changes().stream().filter(c -> c.op() == WeekRearranger.Op.DROP).count() : 0;
    }

    /** The marked dates of a wider reading that fall between two days, both included. */
    private static List<AthleteEvent> within(List<AthleteEvent> marked, LocalDate from,
            LocalDate to) {
        return marked.stream().filter(event -> !event.getEventOn().isBefore(from) && !event.getEventOn().isAfter(to))
                .toList();
    }

    /**
     * Le date «Test» fra quelle segnate, ognuna con il suo sport (null quando non si sa), nel giorno dove la richiesta le porta
     * ({@code moved}, per id): per il riorganizzatore un test è la seduta del suo giorno (05/11, Luca: «Il test vale come
     * allenamento e in più si riportano i risultati. Quindi non può assolutamente stare assieme a una seduta dura»).
     */
    private static Map<LocalDate, SportType> testDays(List<AthleteEvent> marked, Map<UUID, LocalDate> moved) {
        Map<LocalDate, SportType> tests = new java.util.HashMap<>();
        marked.stream()
                .filter(event -> event.getKind() == app.myono.model.EventKind.TEST)
                .forEach(event -> tests.put(moved.getOrDefault(event.getId(), event.getEventOn()), event.getSport()));
        return tests;
    }

    /**
     * Le gare fra le date segnate, ognuna con il suo sport (null quando non c'è). La gara è una data segnata e non
     * una seduta: il riorganizzatore non ci mette niente da un altro giorno, e il giorno dopo niente del suo sport
     * ({@link WeekRearranger.Ask#races}); la riconciliazione ci conta lo scarico. Due gare lo stesso giorno: vale la prima.
     */
    private static Map<LocalDate, SportType> raceDays(List<AthleteEvent> marked) {
        Map<LocalDate, SportType> races = new java.util.HashMap<>();
        marked.stream()
                .filter(event -> event.getKind() == app.myono.model.EventKind.RACE)
                .forEach(event -> races.putIfAbsent(event.getEventOn(), event.getSport()));
        return races;
    }

    /**
     * Le sedute dei prossimi sette giorni che un dolore tocca, con cosa proporre per ognuna, e le gare e i test segnati
     * negli stessi giorni ({@link PainAdaptation#week}).
     *
     * <p>Una lettura sola per tabella, dei sette giorni, e il tipo di ogni seduta letto come lo legge il
     * pianificatore: le ripetute sono «dure» qui come lì.
     */
    @Transactional(readOnly = true)
    PainAdaptation.Week forPain(UUID userId, app.myono.model.BodyArea area, int intensity, LocalDate today) {
        return painWeek(userId, area, intensity, today, null);
    }

    /**
     * La stessa settimana, ma solo con le sedute nate dopo {@code after}, l'ultimo numero del dolore (06/10): la
     * proposta di «Proponimelo in chat» sotto la riga della home. Le gare restano fuori: le ha già dette la risposta al
     * numero, e non sono sedute aggiunte.
     */
    @Transactional(readOnly = true)
    PainAdaptation.Week forPainSince(UUID userId, app.myono.model.BodyArea area, int intensity, LocalDate today,
            Instant after) {
        return painWeek(userId, area, intensity, today, after);
    }

    /**
     * Per ogni dolore, quante sedute dei prossimi sette giorni nate dopo il suo ultimo numero - o dopo che la home le ha
     * proposte, se è venuto dopo ({@code PainReport.addedSince}, V147) - si possono alleggerire (06/10): la riga della
     * home, che le propone. Prima nessuno le guardava: il dolore si leggeva solo quando si
     * diceva il numero, e una corsa aggiunta il giorno dopo restava intera fino alla domanda successiva.
     *
     * <p>Una lettura delle sedute e una delle loro righe di alleggerimento per tutti i dolori, e nessuna quando non ci
     * sono dolori o sedute nuove: la home le paga a ogni visita.
     */
    @Transactional(readOnly = true)
    List<Added> addedAfter(UUID userId, List<PainReportRepository.PainReport> pains, LocalDate today) {
        if (pains.isEmpty()) {
            return List.of();
        }
        Instant oldest = pains.stream().map(PainReportRepository.PainReport::addedSince).min(Instant::compareTo)
                .orElseThrow();
        List<PlannedSession> fresh = sessions.between(userId, today, today.plusDays(PainAdaptation.DAYS_AHEAD - 1))
                .stream().filter(s -> s.getStatus() == PlannedStatus.PLANNED && s.getCreatedAt().isAfter(oldest))
                .toList();
        if (fresh.isEmpty()) {
            return List.of();
        }
        List<PainAdaptation.Planned> planned = plannedFrom(userId, fresh);
        List<Added> added = new ArrayList<>();
        for (PainReportRepository.PainReport pain : pains) {
            List<PainAdaptation.Planned> after = new ArrayList<>();
            for (int i = 0; i < fresh.size(); i++) {
                if (fresh.get(i).getCreatedAt().isAfter(pain.addedSince())) {
                    after.add(planned.get(i));
                }
            }
            int rows = PainAdaptation.rows(pain.area(), pain.intensity(), today, after).size();
            if (rows > 0) {
                added.add(new Added(pain, rows));
            }
        }
        return added;
    }

    /** Un dolore, e quante sedute nate dopo il suo ultimo numero si possono alleggerire. */
    record Added(PainReportRepository.PainReport pain, int sessions) {
    }

    /** La settimana di un dolore: tutte le sedute da fare, o solo quelle nate dopo {@code after}, senza le gare. */
    private PainAdaptation.Week painWeek(UUID userId, app.myono.model.BodyArea area, int intensity, LocalDate today,
            Instant after) {
        LocalDate lastDay = today.plusDays(PainAdaptation.DAYS_AHEAD - 1);
        List<PlannedSession> rows = sessions.between(userId, today, lastDay)
                .stream().filter(s -> s.getStatus() == PlannedStatus.PLANNED)
                .filter(s -> after == null || s.getCreatedAt().isAfter(after)).toList();
        List<PainAdaptation.Race> races = after != null ? List.of()
                : events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(userId, today, lastDay).stream().filter(event -> event.getKind() == app.myono.model.EventKind.RACE
                        || event.getKind() == app.myono.model.EventKind.TEST)
                .map(event -> new PainAdaptation.Race(event.getEventOn(), event.getTitle(), event.getSport(),
                        event.getKind() == app.myono.model.EventKind.TEST))
                .toList();
        // Il test di forza si apre e si legge (12/11): senza la palestra del suo giorno con una scheda, la scheda del test.
        boolean strengthTest = races.stream().anyMatch(race -> race.test() && race.sport() == SportType.STRENGTH);
        UUID testCard = strengthTest && testCards != null
                ? testCards.findFirstByUserIdAndStrengthTestTrue(userId).map(app.myono.model.TrainingPlan::getId)
                        .orElse(null)
                : null;
        List<PainAdaptation.Planned> planned = PainAdaptation.withTheTestCard(plannedFrom(userId, rows), races, testCard);
        // Le schede della palestra di questi giorni, lette una volta: un giorno di petto non c'entra con il ginocchio.
        // E quali esercizi non si sanno collocare (04/11): la frase li nomina invece di dire «non so cosa carica».
        GymPain.Cards cards = gymPain.plansLoading(userId, planned.stream()
                .filter(s -> s.sport() == SportType.STRENGTH).map(PainAdaptation.Planned::planId)
                .filter(Objects::nonNull).collect(Collectors.toSet()), area);
        return PainAdaptation.week(area, intensity, today, planned, cards.loads(), cards.unplaced(), races);
    }

    /**
     * I distretti stanchi giorno per giorno, per il riorganizzatore (M3, 01/11): i DOMS dell'ultimo check-up valgono il suo
     * giorno e tutto il giorno dopo; un check-up nuovo senza DOMS li chiude (Davide: «salvo diverse comunicazioni da utente o
     * da check-up»). Vuoto senza DOMS che contano ({@link PainAdaptation.Sore#of}). Il check-up dalle letture della pagina
     * quando ci sono ({@link OnePageReads}), o letto qui.
     */
    private Map<LocalDate, Set<SessionLoads.Region>> tiredDays(UUID userId, OnePageReads reads) {
        LocalDate today = clock.today(userId);
        return tiredDays(PainAdaptation.Sore.of(doms(userId, reads), today), today);
    }

    /**
     * I DOMS detti, dal check-up e dalla chat (30/11, V267): dalle letture della pagina quando ci sono, o letti qui.
     */
    private List<app.myono.repository.DomsRepository.Doms> doms(UUID userId, OnePageReads reads) {
        OnePageReads page = OnePageReads.forThe(reads, userId);
        if (page != null) {
            return page.doms();
        }
        return domsRepository.openFor(userId);
    }


    /** I distretti stanchi dei giorni in cui i DOMS contano ancora, scendendo di un punto al giorno da oggi. */
    static Map<LocalDate, Set<SessionLoads.Region>> tiredDays(java.util.Optional<PainAdaptation.Sore> sore, LocalDate today) {
        if (sore.isEmpty()) {
            return Map.of();
        }
        Set<SessionLoads.Region> regions = java.util.EnumSet.noneOf(SessionLoads.Region.class);
        sore.get().parts().forEach(part -> regions.add(regionOf(part)));
        Map<LocalDate, Set<SessionLoads.Region>> days = new java.util.HashMap<>();
        for (LocalDate day = today; sore.get().levelOn(today, day) >= PainAdaptation.DOMS_FROM; day = day.plusDays(1)) {
            days.put(day, Set.copyOf(regions));
        }
        return Map.copyOf(days);
    }

    /** Il distretto di una zona del corpo: le gambe, il busto, o il core (la schiena bassa con lui). */
    static SessionLoads.Region regionOf(app.myono.model.BodyArea area) {
        return switch (area) {
            case HIP, GLUTES, QUADS, HAMSTRINGS, KNEE, CALF, ANKLE_FOOT -> SessionLoads.Region.LOWER;
            case CORE, LOWER_BACK -> SessionLoads.Region.CORE;
            case NECK, SHOULDER, CHEST, UPPER_BACK, BICEPS, TRICEPS, ELBOW, WRIST -> SessionLoads.Region.UPPER;
        };
    }

    /**
     * I DOMS del check-up e le sedute di oggi e del giorno dopo il check-up che caricano quei muscoli, fuori dalla
     * palestra (lotto 3, 06/10): la riga della home e la proposta in chat. Vuoto quando il check-up non dice DOMS da 4
     * in su con una zona nelle ultime 48 ore; le righe vuote quando nessuna seduta si può alleggerire.
     */
    @Transactional(readOnly = true)
    java.util.Optional<DomsWeek> forDoms(UUID userId, LocalDate today, java.time.Instant now) {
        return forDoms(userId, today, now, null);
    }

    /**
     * Gli stessi DOMS, con il check-up letto una volta per la pagina (20/11, {@link OnePageReads}): la Home lo leggeva anche
     * per la settimana della carta «Sistema la settimana».
     *
     * @param reads le letture di questa pagina, o null per leggere qui
     */
    @Transactional(readOnly = true)
    java.util.Optional<DomsWeek> forDoms(UUID userId, LocalDate today, java.time.Instant now, OnePageReads reads) {
        return PainAdaptation.Sore.of(doms(userId, reads), today).map(sore -> {
            List<PlannedSession> rows = sessions.between(userId, today,
                    today.plusDays(Math.max(0, sore.level() - PainAdaptation.DOMS_FROM))).stream()
                    .filter(s -> s.getStatus() == PlannedStatus.PLANNED).toList();
            List<PainAdaptation.Planned> planned = plannedFrom(userId, rows);
            return new DomsWeek(sore, PainAdaptation.domsRows(sore, today, planned),
                    PainAdaptation.domsTooShort(sore, today, planned), PainAdaptation.domsEased(sore, today, planned));
        });
    }

    /**
     * I DOMS che contano, le sedute che alleggeriscono, ognuna con il suo passo e il perché, quelle già troppo corte
     * per alleggerirle e quelle già alleggerite (V146), che la proposta nomina e lascia com'è.
     */
    record DomsWeek(PainAdaptation.Sore sore, List<PainAdaptation.Row> rows, List<PainAdaptation.Planned> tooShort,
            List<PainAdaptation.Planned> eased) {
    }

    /**
     * Le sedute di un piano ancora da fare in un giorno, come le leggono le regole del dolore: quelle del controllo del
     * mattino (fase B, 29/10). Quelle scritte a mano no: le ha messe l'atleta, e il motore ci gira intorno
     * (docs/lavoro/SETTIMANA-ADATTIVA.md §3.3).
     */
    @Transactional(readOnly = true)
    List<PainAdaptation.Planned> fromAPlanOn(UUID userId, LocalDate day) {
        return plannedFrom(userId, sessions.between(userId, day, day).stream()
                .filter(s -> s.getStatus() == PlannedStatus.PLANNED && s.getMacroCycleId() != null).toList());
    }

    /**
     * Per seduta, il dolore che l'ha già alleggerita (V194), fra queste: solo quelle ancora com'erano dopo
     * ({@link PainAdaptation.Planned#wasEased}), perché una seduta cambiata a mano è dell'atleta. Il controllo del mattino non
     * propone di nuovo per lo stesso dolore (01/12). Una lettura, e nessuna quando nessuna seduta è stata alleggerita.
     */
    @Transactional(readOnly = true)
    Map<UUID, Ease> easedForAPain(UUID userId, List<PainAdaptation.Planned> planned) {
        List<UUID> eased = planned.stream().filter(PainAdaptation.Planned::wasEased).map(PainAdaptation.Planned::id)
                .toList();
        Map<UUID, Ease> found = new java.util.HashMap<>();
        if (eased.isEmpty()) {
            return found;
        }
        eases.of(userId, eased).forEach((id, ease) -> {
            if (ease.pain() != null) {
                found.put(id, ease);
            }
        });
        return found;
    }

    /**
     * Le sedute ancora da fare come le leggono le regole del dolore: il tipo come lo legge il pianificatore (le ripetute
     * sono «dure» qui come lì), i minuti e la scheda.
     */
    private List<PainAdaptation.Planned> plannedFrom(UUID userId, List<PlannedSession> rows) {
        // Com'erano prima del primo alleggerimento, in una lettura: vale solo per una seduta ancora com'era dopo.
        Map<UUID, Ease> known = eases.of(userId,
                rows.stream().map(PlannedSession::getId).toList());
        List<WeekRearranger.Session> read = asSessions(rows, Map.of());
        // Cosa carica ogni sport «Altro» per il suo nome, in una lettura; senza, le zone della corsa (14/11).
        List<String> names = rows.stream().filter(row -> row.getSport() == SportType.OTHER)
                .map(PlannedSession::getSportName).filter(java.util.Objects::nonNull).toList();
        Map<String, SportLoad> named = namedSports == null || names.isEmpty() ? Map.of() : namedSports.of(userId, names);
        List<PainAdaptation.Planned> planned = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            WeekRearranger.Session session = read.get(i);
            // «Altro allenamento» è un metcon solo quando l'ha scritto un programma (il tipo salvato): il pianificatore
            // lo deduce per tutti, e per il dolore un corso scritto a mano sarebbe diventato tutto il corpo, e «Metcon».
            app.myono.model.SessionKind kind = session.sport() == SportType.TRAINING ? rows.get(i).getSessionKind()
                    : session.kind();
            PlannedSession row = rows.get(i);
            var ease = known.get(row.getId());
            boolean holds = ease != null && ease.holdsFor(row.getDistanceKm(), row.getDurationMin());
            planned.add(new PainAdaptation.Planned(session.id(), session.sport(), kind, session.day(),
                    session.km(), row.getDurationMin(), row.getPlanId(), holds ? ease.kmBefore() : null,
                    holds ? ease.minBefore() : null, row.getSportName(),
                    NamedSports.readFor(named, row.getSportName())));
        }
        return planned;
    }

    /**
     * Le stesse righe, sapendo cosa carica ogni scheda: le gambe e il busto (31/10).
     *
     * @param loads per id di scheda, da {@link HeavyLegs#loadsOf}; una scheda assente è «non si sa»
     */
    static List<WeekRearranger.Session> asSessions(List<PlannedSession> rows,
            Map<UUID, SessionLoads.Load> loads) {
        List<WeekRearranger.Session> out = new ArrayList<>();
        for (PlannedSession row : rows) {
            BigDecimal longestOther = rows.stream()
                    .filter(other -> other != row && other.getSport() != null && other.getSport().isRun()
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
                    heavy(loads, row.getPlanId(), SessionLoads.Region.LOWER),
                    row.getDurationMin() == null ? null : row.getDurationMin().intValue(),
                    heavy(loads, row.getPlanId(), SessionLoads.Region.UPPER)));
        }
        return out;
    }

    /** Se la scheda carica pesante questo distretto: TRUE, FALSE, o null quando non si sa (nessuna scheda, o non letta). */
    private static Boolean heavy(Map<UUID, SessionLoads.Load> loads, UUID planId, SessionLoads.Region region) {
        SessionLoads.Load load = planId == null ? null : loads.get(planId);
        return load == null ? null : load.heavyOrUnknown(region);
    }

    /** I cambiamenti del piano come passi da conservare e ricontrollare. */
    public static List<Step> stepsOf(List<Change> changes) {
        return changes.stream().map(change -> new Step(change.op().name(), change.session().id(),
                change.session().day().toString(), change.session().km(),
                change.to() == null ? null : change.to().toString(), change.km())).toList();
    }

    // ---------- applicare ----------

    /**
     * Applica i passi, tutti o nessuno, e dice come disfarli.
     *
     * @return il motivo per cui non si è scritto niente (null quando è fatto), e l'inverso
     */
    @Transactional
    public Applied apply(UUID userId, List<Step> steps) {
        return apply(userId, steps, TrainingWeek.lastDayTheCoachChanges(clock.today(userId)));
    }

    /**
     * Gli stessi passi, con un ultimo giorno scelto da chi chiama: «Riorganizza» applica anche la settimana dopo, e il suo
     * ultimo giorno è la domenica di quella settimana, non quella che il coach può cambiare (fino al 13/11 anche gli orari).
     */
    @Transactional
    public Applied apply(UUID userId, List<Step> steps, LocalDate lastDay) {
        return apply(userId, steps, lastDay, null);
    }

    /**
     * I passi di una proposta nata da un dolore (03/11, V194): le sedute che accorcia ricordano per quale, e tornano
     * com'erano quando passa o scende a 1 o 2 ({@link #restoreAfterPain}). Anche l'«annulla» di quella proposta lo porta,
     * perché una seduta rimessa a metà strada resta sua.
     *
     * @param pain il dolore della proposta, o null per ogni altra
     */
    @Transactional
    public Applied apply(UUID userId, List<Step> steps, PlannedSessionEaseRepository.ForPain pain) {
        return apply(userId, steps, TrainingWeek.lastDayTheCoachChanges(clock.today(userId)), pain);
    }

    private Applied apply(UUID userId, List<Step> steps, LocalDate lastDay, PlannedSessionEaseRepository.ForPain pain) {
        if (steps == null || steps.isEmpty()) {
            return new Applied("empty_rearrangement", List.of());
        }
        LocalDate today = clock.today(userId);
        Map<UUID, PlannedSession> rows = sessions.findByUserIdAndIdIn(userId, steps.stream()
                        .map(Step::sessionId).filter(Objects::nonNull).collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(PlannedSession::getId, Function.identity()));

        for (Step step : steps) {
            String problem = problemWith(step, rows.get(step.sessionId()), today, lastDay);
            if (problem != null) {
                return new Applied(problem, List.of());
            }
        }
        // Il segno «spostata» di prima, per l'inverso: dopo il ciclo qui sotto non si sa più (revisione del 22/10).
        Map<UUID, Boolean> movedBefore = rows.values().stream()
                .collect(Collectors.toMap(PlannedSession::getId, PlannedSession::isMoved));
        // E i minuti di prima, per l'inverso di un accorciamento: un conto all'indietro arrotonderebbe (02/11).
        Map<UUID, Short> minutesBefore = new java.util.HashMap<>();
        rows.values().forEach(row -> minutesBefore.put(row.getId(), row.getDurationMin()));
        Map<UUID, LocalDate> dayBefore = new java.util.HashMap<>();
        rows.values().forEach(row -> dayBefore.put(row.getId(), row.getPlannedOn()));
        Map<UUID, Ease> known = eases.of(userId, rows.keySet());
        // La lingua delle note, per la virgola dei km che una seduta accorciata riscrive (13/10).
        app.myono.model.SupportedLanguage speaks = users.getPreferredLanguage(userId);
        java.util.Locale notes = speaks == null ? java.util.Locale.ITALIAN : speaks.toLocale();
        for (Step step : steps) {
            PlannedSession row = rows.get(step.sessionId());
            BigDecimal kmWas = row.getDistanceKm();
            Short minWas = row.getDurationMin();
            switch (step.op()) {
                case "MOVE", "CARRY" -> {
                    // L'inverso rimette anche il segno com'era; un inverso conservato prima del 23/10 non lo sa.
                    if (step.movedBefore() != null) {
                        row.moveBack(LocalDate.parse(step.toDay()), step.movedBefore());
                    } else {
                        row.moveTo(LocalDate.parse(step.toDay()));
                    }
                }
                case "SHORTEN", "RESIZE" -> {
                    row.resize(step.km(), notes);
                    // I minuti seguono i km (02/11, DA-FARE §49 punto 10): un lento accorciato teneva quelli di prima,
                    // «6 km · 60′». Allo stesso passo; l'inverso porta i minuti com'erano.
                    if (step.min() != null) {
                        row.resizeMinutes(step.min());
                    } else if ("SHORTEN".equals(step.op()) && minWas != null && kmWas != null && kmWas.signum() > 0) {
                        row.resizeMinutes(Math.max(1, BigDecimal.valueOf(minWas).multiply(step.km())
                                .divide(kmWas, 0, java.math.RoundingMode.HALF_UP).intValue()));
                    }
                    remember(userId, row, known.get(row.getId()), kmWas, minWas, pain);
                }
                case "SHORTEN_MIN", "RESIZE_MIN" -> {
                    row.resizeMinutes(step.min());
                    remember(userId, row, known.get(row.getId()), kmWas, minWas, pain);
                }
                // "Ho deciso di non farlo": l'atleta ha confermato che salta. Non un salto senza
                // motivo, che WeekHabits conterebbe come un giorno difficile (vedi isAMiss).
                case "EXTEND" -> {
                    row.resize(step.km(), notes);
                    if (step.min() != null) {
                        row.resizeMinutes(step.min());
                    }
                }
                case "DROP" -> {
                    // L'inverso di una seduta chiave rifatta in un altro giorno (M1b, 02/11) la rimette al suo giorno, saltata.
                    if (step.toDay() != null) {
                        row.moveTo(LocalDate.parse(step.toDay()));
                    }
                    row.skip(SkipReason.CHOSE_NOT_TO);
                    // «Toglile» per un dolore lo ricorda (V196, 03/11): quando passa la seduta torna in programma. Tolta
                    // per altro, non è più del dolore di prima.
                    if (pain != null) {
                        eases.rememberDrop(userId, row.getId(), pain);
                    } else {
                        eases.forgetDrop(userId, row.getId());
                    }
                }
                case "REOPEN" -> {
                    row.reopen();
                    eases.forgetDrop(userId, row.getId());
                    // Una seduta chiave saltata, rifatta in un giorno libero («Il piano non torna», M1b, 02/11).
                    if (step.toDay() != null) {
                        row.moveTo(LocalDate.parse(step.toDay()));
                    }
                }
                case "RECOVERED" -> row.markVolumeRecovered(true);
                case "UNRECOVER" -> row.markVolumeRecovered(false);
                default -> throw new IllegalStateException("validated above");
            }
        }
        testsFollow(userId, rows.values(), dayBefore);
        planned.agendaChanged(userId);
        return new Applied(null, inverseOf(steps, movedBefore, minutesBefore));
    }

    /**
     * A test's date goes with its session when the session leaves the test's day, as from the agenda (11/12, a tester: «Riorganizza»
     * moved Friday's session to Saturday and the strength test stayed on Friday). Not when another session of its discipline stays
     * on that day: that one is the test ({@link PlannedSessionService#moveAll}).
     */
    private void testsFollow(UUID userId, java.util.Collection<PlannedSession> rows, Map<UUID, LocalDate> dayBefore) {
        AthleteEventService marked = markedDates == null ? null : markedDates.getIfAvailable();
        if (marked == null) {
            return;
        }
        List<PlannedSessionService.Moved> moves = new ArrayList<>();
        List<UUID> movedIds = new ArrayList<>();
        for (PlannedSession row : rows) {
            LocalDate from = dayBefore.get(row.getId());
            if (from == null || from.equals(row.getPlannedOn()) || row.getStatus() != PlannedStatus.PLANNED) {
                continue;
            }
            movedIds.add(row.getId());
            if (row.getSport() != null
                    && sessions.findByUserIdAndPlannedOnAndSportAndStatus(userId, from, row.getSport(), PlannedStatus.PLANNED)
                            .isEmpty()
                    && sessions.findByUserIdAndPlannedOnAndSportAndStatus(userId, from, row.getSport(), PlannedStatus.DONE)
                            .isEmpty()) {
                moves.add(new PlannedSessionService.Moved(row.getId(), row.getSport(), from, row.getPlannedOn()));
            }
        }
        if (!moves.isEmpty()) {
            marked.testsFollow(userId, moves, movedIds);
        }
    }

    /**
     * Com'era la seduta prima del primo alleggerimento, e com'è adesso (V146): il «prima» di una riga che vale ancora
     * resta, se no è la seduta di un attimo fa. Tornata com'era prima - «annulla» - la riga se ne va. Vale per ogni
     * taglio, anche di una riorganizzazione chiesta al coach: il prossimo dolore conta dalla seduta intera. E il dolore che
     * l'ha alleggerita (V194), o nessuno quando il taglio non viene da un dolore: quella seduta non torna da sola.
     */
    private void remember(UUID userId, PlannedSession row, Ease known,
            BigDecimal kmWas, Short minWas, PlannedSessionEaseRepository.ForPain pain) {
        boolean holds = known != null && known.holdsFor(kmWas, minWas);
        BigDecimal kmBefore = holds ? known.kmBefore() : kmWas;
        Short minBefore = holds ? known.minBefore() : minWas;
        if (PlannedSessionEaseRepository.sameKm(kmBefore, row.getDistanceKm())
                && Objects.equals(minBefore, row.getDurationMin())) {
            if (known != null) {
                eases.forget(userId, row.getId());
            }
            return;
        }
        eases.remember(userId, row.getId(), kmBefore, minBefore, row.getDistanceKm(), row.getDurationMin(), pain);
    }

    /**
     * Un dolore passato, o sceso a 1 o 2 (03/11): le sedute alleggerite per lui, ancora da fare e ancora come le aveva
     * lasciate l'alleggerimento, tornano com'erano prima - i km, i minuti, e i km nella nota - e la loro riga se ne va.
     * Quelle che un altro dolore aperto carica ancora restano alleggerite, e passano al suo nome. La regola è
     * {@link PainAdaptation#back}; qui si legge e si scrive, tutto per l'atleta. Due volte di fila non fa niente la
     * seconda: le righe non ci sono più.
     *
     * <p>E le sedute <b>tolte</b> per lui con «Toglile» (V196, 03/11: Luca, <i>«Seduta tolta riappare se dolore passa»</i>)
     * tornano in programma sul loro giorno, da oggi in avanti ({@link PainAdaptation#backFromDropped}); anche qui un altro
     * dolore che le carica le tiene tolte, al suo nome.
     *
     * @param rating il numero appena detto, 0 per «è passato» (e la X del dolore): da 3 in su non torna niente
     * @param open   i dolori aperti dopo questo numero
     * @return le sedute rimesse com'erano, già con i km e i minuti di prima, e quelle di nuovo in programma, in ordine di
     *         giorno
     */
    @Transactional
    public Restored restoreAfterPain(UUID userId, PlannedSessionEaseRepository.ForPain pain,
            int rating, LocalDate today, List<PainReportRepository.PainReport> open) {
        if (PainAdaptation.Band.of(rating) != PainAdaptation.Band.MILD) {
            return Restored.NOTHING;
        }
        Map<UUID, Ease> linked = eases.easedFor(userId, pain, today);
        Set<UUID> dropped = eases.droppedFor(userId, pain, today);
        if (linked.isEmpty() && dropped.isEmpty()) {
            return Restored.NOTHING;
        }
        Set<UUID> wanted = new java.util.HashSet<>(linked.keySet());
        wanted.addAll(dropped);
        List<PlannedSession> all = sessions.findByUserIdAndIdIn(userId, wanted).stream()
                .sorted(java.util.Comparator.comparing(PlannedSession::getPlannedOn)).toList();
        List<PlannedSession> rows = all.stream().filter(row -> linked.containsKey(row.getId())).toList();
        List<PlannedSession> taken = all.stream().filter(row -> dropped.contains(row.getId())).toList();
        List<PainAdaptation.Planned> eased = plannedFrom(userId, rows);
        List<PainAdaptation.Planned> back = PainAdaptation.back(rating, today, eased, open);
        for (PainAdaptation.Planned session : eased) {
            if (!back.contains(session) && session.wasEased()) {
                PainAdaptation.stillLoadedBy(session, open).ifPresent(other -> eases.blame(userId, session.id(),
                        new PlannedSessionEaseRepository.ForPain(other.area(), other.side())));
            }
        }
        List<PainAdaptation.Planned> off = plannedFrom(userId, taken);
        List<PainAdaptation.Planned> again = PainAdaptation.backFromDropped(rating, today, off, open);
        for (PainAdaptation.Planned session : off) {
            if (!again.contains(session)) {
                PainAdaptation.stillLoadedBy(session, open).ifPresent(other -> eases.blameDrop(userId, session.id(),
                        new PlannedSessionEaseRepository.ForPain(other.area(), other.side())));
            }
        }
        if (back.isEmpty() && again.isEmpty()) {
            return Restored.NOTHING;
        }
        app.myono.model.SupportedLanguage speaks = users.getPreferredLanguage(userId);
        java.util.Locale notes = speaks == null ? java.util.Locale.ITALIAN : speaks.toLocale();
        Map<UUID, PlannedSession> byId = all.stream()
                .collect(Collectors.toMap(PlannedSession::getId, Function.identity()));
        List<PainAdaptation.Planned> restored = new ArrayList<>();
        for (PainAdaptation.Planned session : back) {
            PlannedSession row = byId.get(session.id());
            Ease ease = linked.get(session.id());
            if (ease.kmBefore() != null) {
                row.resize(ease.kmBefore(), notes);
            }
            if (ease.minBefore() != null) {
                row.resizeMinutes(ease.minBefore());
            }
            eases.forget(userId, row.getId());
            restored.add(new PainAdaptation.Planned(session.id(), session.sport(), session.kind(), session.day(),
                    row.getDistanceKm(), row.getDurationMin(), session.planId()));
        }
        for (PainAdaptation.Planned session : again) {
            byId.get(session.id()).reopen();
            eases.forgetDrop(userId, session.id());
        }
        planned.agendaChanged(userId);
        return new Restored(restored, again);
    }

    /**
     * Quello che un dolore passato rimette (03/11): le sedute alleggerite, con i km e i minuti di prima, e quelle tolte, di
     * nuovo in programma; tutte e due in ordine di giorno.
     */
    public record Restored(List<PainAdaptation.Planned> resized, List<PainAdaptation.Planned> reopened) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Restored {
            reopened = reopened == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(reopened));
            resized = resized == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(resized));
        }

        static final Restored NOTHING = new Restored(List.of(), List.of());

        public boolean isEmpty() {
            return resized.isEmpty() && reopened.isEmpty();
        }
    }

    /** I minuti di una seduta come li porta un passo. */
    private static Integer toInteger(Short minutes) {
        return minutes == null ? null : minutes.intValue();
    }

    /** Perché questo passo non si può applicare, o null. */
    private static String problemWith(Step step, PlannedSession row, LocalDate today, LocalDate lastDay) {
        if (row == null || step.op() == null) {
            return "session_no_longer_available";
        }
        if (!row.getPlannedOn().toString().equals(step.expectedDay())) {
            return "week_changed_since";
        }
        // Il segno dei km ripresi (M1, 30/10) vale per una seduta saltata, o tolta nello stesso «Applica»: lo stato non conta.
        if ("RECOVERED".equals(step.op()) || "UNRECOVER".equals(step.op())) {
            return null;
        }
        boolean wantsOpen = !"REOPEN".equals(step.op());
        PlannedStatus needed = wantsOpen ? PlannedStatus.PLANNED : PlannedStatus.SKIPPED;
        if (row.getStatus() != needed) {
            return "week_changed_since";
        }
        switch (step.op()) {
            case "MOVE", "CARRY" -> {
                // Una seduta si muove fino all'ultimo giorno di chi chiama (per il coach la domenica della settimana
                // dopo); le ripetute portate al posto di un lento vanno alla settimana dopo quella che si
                // riorganizza, cioè fino a una settimana oltre.
                LocalDate to = parse(step.toDay());
                LocalDate last = lastDay.plusDays("CARRY".equals(step.op()) ? 7 : 0);
                if (to == null || to.isBefore(today) || to.isAfter(last)) {
                    return "day_not_this_week_or_next";
                }
            }
            case "SHORTEN", "RESIZE", "EXTEND" -> {
                if ("EXTEND".equals(step.op()) && step.min() != null && (step.min() <= 0 || step.min() > MOST_MINUTES)) {
                    return "invalid_stored_proposal";
                }
                if (!Objects.equals(scaled(row.getDistanceKm()), scaled(step.expectedKm()))) {
                    return "week_changed_since";
                }
                if (step.km() == null || step.km().signum() <= 0
                        || step.km().compareTo(BigDecimal.valueOf(500)) > 0) {
                    return "invalid_stored_proposal";
                }
            }
            case "SHORTEN_MIN", "RESIZE_MIN" -> {
                Short now = row.getDurationMin();
                if (now == null || step.expectedMin() == null || now.intValue() != step.expectedMin()) {
                    return "week_changed_since";
                }
                if (step.min() == null || step.min() <= 0 || step.min() > MOST_MINUTES) {
                    return "invalid_stored_proposal";
                }
            }
            case "REOPEN" -> {
                // Rifatta in un altro giorno (M1b, 02/11): da oggi all'ultimo giorno di chi chiama, come uno spostamento.
                LocalDate to = step.toDay() == null ? null : parse(step.toDay());
                if (step.toDay() != null && (to == null || to.isBefore(today) || to.isAfter(lastDay))) {
                    return "day_not_this_week_or_next";
                }
            }
            case "DROP" -> {
                // L'inverso di una riapertura in un altro giorno torna al giorno di prima, che può essere passato.
                if (step.toDay() != null && parse(step.toDay()) == null) {
                    return "invalid_stored_proposal";
                }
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
     * I passi che toccano solo oggi e i giorni dopo: un «annulla» non riapre, non sposta e non riallunga una seduta di
     * un giorno passato (06/10). Il giorno passato è storia; prima l'inverso riapriva le ripetute di mercoledì il
     * venerdì, o non applicava niente perché una seduta fatta non era più quella della proposta.
     */
    public static List<Step> fromToday(List<Step> steps, LocalDate today) {
        return steps.stream().filter(step -> notBefore(step.expectedDay(), today)
                && (step.toDay() == null || notBefore(step.toDay(), today))).toList();
    }

    private static boolean notBefore(String iso, LocalDate today) {
        LocalDate day = parse(iso);
        return day != null && !day.isBefore(today);
    }

    /**
     * Il contrario dei passi appena applicati, per tornare indietro.
     *
     * <p>Ogni passo inverso parte da dove il passo lo ha lasciato: una seduta spostata a giovedì si
     * rimette a mercoledì solo se è ancora a giovedì, per la stessa regola del tutti o nessuno. E con il segno
     * «spostata» che aveva prima ({@code movedBefore}, letto da {@link #apply} prima di toccarla), e un accorciamento con i
     * minuti che aveva ({@code minutesBefore}, 02/11).
     */
    static List<Step> inverseOf(List<Step> applied, Map<UUID, Boolean> movedBefore, Map<UUID, Short> minutesBefore) {
        // Dove sta ogni seduta DOPO i passi: un lento spostato e accorciato si riallunga dove e'
        // finito, non dove era.
        Map<UUID, String> landed = new java.util.HashMap<>();
        applied.stream().filter(s -> "MOVE".equals(s.op()) || "CARRY".equals(s.op()))
                .forEach(s -> landed.put(s.sessionId(), s.toDay()));
        List<Step> back = new ArrayList<>();
        for (Step step : applied) {
            switch (step.op()) {
                case "MOVE", "CARRY" -> back.add(new Step("MOVE", step.sessionId(), step.toDay(),
                        null, step.expectedDay(), null, null, null, movedBefore.get(step.sessionId())));
                case "SHORTEN", "RESIZE" -> back.add(new Step("RESIZE", step.sessionId(),
                        landed.getOrDefault(step.sessionId(), step.expectedDay()), step.km(), null,
                        step.expectedKm(), null, toInteger(minutesBefore.get(step.sessionId())), null));
                case "SHORTEN_MIN", "RESIZE_MIN" -> back.add(Step.minutes("RESIZE_MIN", step.sessionId(),
                        step.expectedDay(), step.min(), step.expectedMin()));
                case "EXTEND" -> back.add(new Step("EXTEND", step.sessionId(), step.expectedDay(), step.km(), null,
                        step.expectedKm(), step.min(), step.expectedMin(), null));
                case "DROP" -> back.add(new Step("REOPEN", step.sessionId(), step.toDay() != null ? step.toDay()
                        : step.expectedDay(), null, step.toDay() != null ? step.expectedDay() : null, null));
                case "REOPEN" -> back.add(new Step("DROP", step.sessionId(), step.toDay() != null ? step.toDay()
                        : step.expectedDay(), null, step.toDay() != null ? step.expectedDay() : null, null));
                case "RECOVERED" -> back.add(new Step("UNRECOVER", step.sessionId(), step.expectedDay(),
                        null, null, null));
                case "UNRECOVER" -> back.add(new Step("RECOVERED", step.sessionId(), step.expectedDay(),
                        null, null, null));
                default -> {
                    // Un passo sconosciuto non ha inverso: apply lo avrebbe già rifiutato.
                }
            }
        }
        return back;
    }
}
