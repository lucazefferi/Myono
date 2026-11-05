package app.hybrx.service;

import app.hybrx.dto.TextLimits;

import app.hybrx.dto.ProgrammeSetup;
import app.hybrx.dto.WeekProgramme;
import app.hybrx.model.MacroCycle;
import app.hybrx.model.ProgrammeAdjustment;
import app.hybrx.model.ProgrammeFeedback;
import app.hybrx.model.PlannedSession;
import app.hybrx.repository.MacroCycleRepository;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.repository.ProgrammeFeedbackRepository;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Il programma dell'atleta: le settimane riempite, e il feedback che le riscrive.
 *
 * <p>NON SALVA NIENTE DEL PROGRAMMA. Le dodici settimane si ricalcolano a ogni lettura da quattro
 * numeri e due date. È la stessa scelta del blocco, portata avanti di un passo, e qui rende
 * possibile la cosa che l'atleta ha chiesto: <i>"chiedere feedback all'utente per poter fare
 * modifiche"</i>. Con un programma salvato, "meno volume" vorrebbe dire riscrivere ottantaquattro
 * righe e sperare che nessuna resti indietro; con un programma calcolato vuol dire spostare un
 * numero. La modifica è immediata, gratuita, e soprattutto <b>prevedibile</b>: cambia quello che
 * dipende dal numero mosso e niente altro.
 *
 * <p>Il costo è ricalcolare a ogni pagina. Dodici settimane sono qualche centinaio di operazioni su
 * BigDecimal: meno di quanto costa leggere le stesse righe da una tabella.
 */
@Service
public class ProgrammeService {

    private final MacroCycleService cycles;
    private final MacroCycleRepository repository;
    private final ProgrammeFeedbackRepository feedback;
    private final PlannedSessionRepository sessions;
    /** Per dire che l'agenda e' cambiata: la regola su cosa comporta sta scritta li', non qui. */
    private final PlannedSessionService agenda;
    private final AthleteClock clock;
    /** I riposi della settimana tipo, i giorni di partenza dello scheletro: gli stessi di {@link PlanCalendar}. */
    private final WeekAvailabilityService orari;

    /**
     * Quando l'atleta non ha detto quanti giorni ha.
     *
     * <p>Cinque. Era quattro, con la logica che il ripiego si sbaglia per difetto — ed era il
     * ragionamento giusto applicato alla pagina sbagliata: <i>"chi prepara gare difficilmente sta
     * sotto i 5"</i>. Qui non si chiede a un atleta qualunque quanto si allena, si chiede a uno che
     * ha appena deciso di preparare una gara, e per lui quattro non è prudente, è sotto.
     */
    private static final short DAYS_IF_UNSAID = 5;

    /** Quando non ha detto quanto correva. Venti chilometri è poco per chiunque punti a una gara. */
    private static final BigDecimal KM_IF_UNSAID = new BigDecimal("20");

    /** E quando non ha detto a che passo. 5:00 al chilometro, che è il centro della distribuzione. */
    private static final short PACE_IF_UNSAID = 300;

    public ProgrammeService(MacroCycleService cycles, MacroCycleRepository repository,
            ProgrammeFeedbackRepository feedback, PlannedSessionRepository sessions,
            PlannedSessionService agenda, AthleteClock clock, WeekAvailabilityService orari) {
        this.cycles = cycles;
        this.repository = repository;
        this.feedback = feedback;
        this.sessions = sessions;
        this.agenda = agenda;
        this.clock = clock;
        this.orari = orari;
    }

    /**
     * I piani che occupano ancora l'agenda, il più recente per primo.
     *
     * <p><i>"Attualmente non esiste possibilità di cancellare un piano di allenamento prolungato, e
     * più piani di allenamento generano più allenamenti che si sovrappongono agli altri."</i>
     *
     * <p>ERANO INVISIBILI, ed è metà del difetto. Aprire un piano nuovo abbandona quello di prima —
     * un blocco aperto alla volta, per non avere due risposte alla domanda «cosa faccio martedì» —
     * ma le sedute che il primo aveva già scritto restano in agenda, deliberatamente (vedi la
     * migrazione V84: un blocco che finisce non può cancellare dall'agenda le sedute che l'atleta ha
     * già davanti). Quella scelta prevedeva il piano che <i>finisce</i>, non quello che si
     * <i>sostituisce</i>: da nessuna pagina si vedeva che il calendario pieno di novembre veniva da
     * due programmi invece che da uno, perché un blocco abbandonato non compare da nessuna parte.
     *
     * <p>Qui compaiono tutti quelli che tengono ancora una riga, più quello aperto anche se non ne
     * tiene nessuna — è il piano di adesso, e non vederlo nell'elenco dei piani sarebbe la domanda
     * successiva.
     *
     * <p>NON PASSA DALL'INTERRUTTORE del generatore. {@code MacroCycleService.current} risponde
     * «nessuno» a generatore spento, ed è giusto per chi disegna un programma; qui sarebbe la cosa
     * sbagliata: le sedute in agenda restano scritte anche a interruttore spento, e poter fare
     * pulizia non può dipendere da una funzione accesa o spenta.
     */
    @Transactional(readOnly = true)
    public List<app.hybrx.dto.PlanInTheAgenda> plans(UUID userId, java.util.Locale locale) {
        if (userId == null) {
            return List.of();
        }
        LocalDate today = clock.now(userId).today();
        var counted = sessions.countByCycle(userId, today).stream()
                .collect(Collectors.toMap(app.hybrx.dto.PlanSessionCount::cycleId, count -> count));
        return repository.findByUserIdOrderByRaceOnDesc(userId).stream()
                .map(cycle -> {
                    var count = counted.get(cycle.getId());
                    boolean active = cycle.getStatus() == app.hybrx.model.CycleStatus.ACTIVE;
                    if (count == null) {
                        return active ? plan(cycle, locale, 0, 0) : null;
                    }
                    return count.total() == 0 && !active ? null
                            : plan(cycle, locale, count.upcoming(), count.done());
                })
                .filter(plan -> plan != null)
                .toList();
    }

    private static app.hybrx.dto.PlanInTheAgenda plan(MacroCycle cycle, java.util.Locale locale,
            long upcoming, long done) {
        return new app.hybrx.dto.PlanInTheAgenda(cycle.getId(), cycle.getGoal(),
                java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", locale)
                        .format(cycle.getRaceOn()),
                cycle.getStatus() == app.hybrx.model.CycleStatus.ACTIVE, upcoming, done);
    }

    /**
     * Elimina un piano, e con lui gli allenamenti che aveva scritto.
     *
     * <p><i>"Devo poter eliminare un piano di allenamento e conseguentemente tutti gli allenamenti
     * programmati in quel piano devono sparire ovunque."</i>
     *
     * <p>OVUNQUE E' UNA CONSEGUENZA, non una lista di posti da aggiornare. La striscia della home, il
     * calendario del mese, la settimana di /planned, i riquadri del coach e il prompt leggono tutti
     * la stessa tabella: tolte le righe, sono spariti da tutti e cinque senza che nessuno dei cinque
     * sappia che esistono i piani. È la ragione per cui questa funzione cancella righe invece di
     * marcarle — una seduta «nascosta» avrebbe avuto bisogno di una condizione in più in ognuna di
     * quelle cinque letture, e la quinta ce la si dimentica.
     *
     * <p>TRANNE QUELLE GIA' ESEGUITE, che restano e perdono solo il legame col piano. Un allenamento
     * fatto è un fatto: cancellare il piano che lo aveva previsto non lo disfa, e toglierlo vorrebbe
     * dire riscrivere all'indietro la percentuale della settimana e lo storico di una persona che ha
     * chiesto tutt'altro. Sono anche le uniche righe di un piano che non stanno «davanti»: quello che
     * l'atleta guardava quando ha chiesto di eliminare — il mese pieno — sparisce per intero.
     *
     * <p>Il feedback del piano se ne va con lui, per via del vincolo in V83 ({@code ON DELETE
     * CASCADE}): sono note scritte su un programma che non c'è più.
     *
     * @return quante sedute sono state tolte, o -1 se quel piano non è di questo atleta
     */
    @Transactional
    public int deletePlan(UUID userId, UUID planId) {
        if (userId == null || planId == null) {
            return -1;
        }
        var plan = repository.findByIdAndUserId(planId, userId);
        if (plan.isEmpty()) {
            return -1;
        }
        int removed = dropSessionsOf(userId, planId);
        repository.delete(plan.get());
        agenda.agendaChanged(userId);
        return removed;
    }

    /**
     * Toglie dall'agenda le sedute che un piano aveva scritto, tranne quelle gia' fatte.
     *
     * <p>Le fatte restano e perdono solo il legame col piano: vedi {@link #deletePlan}. Serve anche a
     * un piano fuso in un altro ({@code PlanBookService.merge}): le sue sedute erano la risposta di un
     * piano che non c'e' piu', e quelle del piano che resta le riscrive {@code PlanCalendar}.
     * Chi chiama dice all'agenda che e' cambiata.
     *
     * @return quante sedute sono state tolte
     */
    @Transactional
    public int dropSessionsOf(UUID userId, UUID planId) {
        int removed = 0;
        for (PlannedSession session : sessions.findByUserIdAndMacroCycleId(userId, planId)) {
            if (session.getStatus() == app.hybrx.model.PlannedStatus.DONE) {
                session.forgetTheCycle();
                continue;
            }
            sessions.delete(session);
            removed++;
        }
        return removed;
    }

    public boolean isAvailable() {
        return cycles.isAvailable();
    }

    /**
     * Il blocco aperto, come lo vede una pagina.
     *
     * <p>Una vista e non l'entità: {@code LayeredArchitectureTest} vieta alle entità JPA di
     * raggiungere un controller, e la regola ha fermato la prima stesura di questa pagina.
     */
    @Transactional(readOnly = true)
    public Optional<app.hybrx.dto.CycleView> view(UUID userId, java.util.Locale locale) {
        return cycles.current(userId).map(cycle -> viewOf(cycle, locale));
    }

    static app.hybrx.dto.CycleView viewOf(MacroCycle cycle, java.util.Locale locale) {
        return new app.hybrx.dto.CycleView(cycle.getGoal(),
                java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", locale)
                        .format(cycle.getRaceOn()));
    }

    /**
     * Tutte le settimane del programma, sui giorni di partenza che usa il calendario ({@link
     * WeekAvailabilityService#restForThePlan}). Vuoto se non c'è un blocco aperto o se è spento.
     */
    @Transactional(readOnly = true)
    public List<WeekProgramme> programme(UUID userId) {
        return cycles.current(userId)
                .map(cycle -> ProgrammeWriter.write(cycle.getGoal(), cycles.blockFor(userId),
                        cycle.getRaceOn(), setupFor(userId, cycle), cycle.wishes()))
                .orElse(List.of());
    }

    /** I numeri del ciclo, con i riposi della settimana tipo al posto dei giorni detti alla nascita quando ci sono. */
    private ProgrammeSetup setupFor(UUID userId, MacroCycle cycle) {
        ProgrammeSetup setup = setupOf(cycle);
        return setup.withUnavailable(orari.restForThePlan(userId, clock.now(userId).today(), setup.daysPerWeek(),
                setup.unavailable()));
    }

    /** La settimana in cui si è oggi, che è quella su cui la pagina si apre. */
    @Transactional(readOnly = true)
    public int weekNumberOn(UUID userId, LocalDate day) {
        return cycles.weekOn(userId, day).map(week -> week.number()).orElse(1);
    }

    /**
     * Applica quello che l'atleta ha detto.
     *
     * <p>La correzione muove un ingresso e il programma si riscrive da sé; la nota viene salvata in
     * ogni caso, anche quando la correzione non ha potuto muovere niente perché era già al bordo.
     * Salvarla comunque è il punto: <i>"ho premuto meno volume tre volte"</i> è esattamente
     * l'informazione che dice che il programma è sbagliato dall'inizio, e si vede solo se le tre
     * pressioni sono tutte registrate.
     *
     * @return se qualcosa nei numeri si è mosso davvero
     */
    @Transactional
    public boolean applyFeedback(UUID userId, int weekNumber, ProgrammeAdjustment adjustment,
            String note) {
        if (adjustment == null) {
            return false;
        }
        Optional<MacroCycle> open = cycles.current(userId);
        if (open.isEmpty()) {
            return false;
        }
        MacroCycle cycle = open.get();

        boolean moved = false;
        if (adjustment.movesVolume()) {
            moved = cycle.nudgeVolume(adjustment == ProgrammeAdjustment.LESS_VOLUME
                    ? ProgrammeAdjustment.VOLUME_STEP.negate()
                    : ProgrammeAdjustment.VOLUME_STEP);
        } else if (adjustment.movesDays()) {
            moved = cycle.nudgeDays(adjustment == ProgrammeAdjustment.FEWER_DAYS ? -1 : 1);
        }

        // Tagliata come la taglia la pagina: la colonna e' VARCHAR(600), e una richiesta scritta a
        // mano piu' lunga faceva fallire tutta la transazione, cioe' un 500 e nessun cambio.
        String trimmed = TextLimits.clip(note, TextLimits.PROGRAMME_FEEDBACK);
        feedback.save(new ProgrammeFeedback(cycle.getId(), (short) weekNumber, adjustment, trimmed));
        repository.save(cycle);
        return moved;
    }

    /** I giorni in cui l'atleta ha detto che non può. */
    @Transactional
    public void setUnavailable(UUID userId, Set<DayOfWeek> days) {
        cycles.current(userId).ifPresent(cycle -> {
            cycle.setUnavailableDays(daysColumn(days));
            repository.save(cycle);
        });
    }

    /**
     * I giorni come li tiene la colonna: i nomi in ordine, separati da virgole, o null per nessuno. Una
     * scrittura sola, per il blocco e per ogni altro piano ({@code PlanBookService.create}), come una e'
     * la lettura ({@link #readDays}).
     */
    static String daysColumn(Set<DayOfWeek> days) {
        return days == null || days.isEmpty() ? null
                : days.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
    }

    /**
     * I numeri con cui si scrive il programma, presi dal ciclo.
     *
     * <p>Ogni valore di ripiego è qui e in nessun altro posto. Sparsi nel generatore sarebbero tre
     * punti in cui un atleta che ha saltato il modulo riceve tre programmi diversi a seconda di quale
     * ramo del codice ha risposto per primo.
     */
    public static ProgrammeSetup setupOf(MacroCycle cycle) {
        return new ProgrammeSetup(
                cycle.getDaysPerWeek() == null ? DAYS_IF_UNSAID : cycle.getDaysPerWeek(),
                cycle.getBaselineKmPerWeek() == null ? KM_IF_UNSAID : cycle.getBaselineKmPerWeek(),
                cycle.getBaselinePaceSecPerKm() == null ? PACE_IF_UNSAID
                        : cycle.getBaselinePaceSecPerKm(),
                cycle.getVolumeFactor() == null ? BigDecimal.ONE : cycle.getVolumeFactor(),
                readDays(cycle.getUnavailableDays()));
    }

    /**
     * Dalla stringa all'insieme, ignorando in silenzio quello che non riconosce.
     *
     * <p>In silenzio di proposito: la colonna la scrive solo questa applicazione, quindi un valore
     * illeggibile è un dato corrotto e non l'errore di un atleta. Far fallire il disegno di una
     * pagina per una virgola di troppo vorrebbe dire che un programma di dodici settimane diventa
     * irraggiungibile per una stringa.
     */
    static Set<DayOfWeek> readDays(String stored) {
        if (stored == null || stored.isBlank()) {
            return Set.of();
        }
        EnumSet<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        Arrays.stream(stored.split(",")).map(String::trim).filter(one -> !one.isEmpty())
                .forEach(one -> {
                    try {
                        days.add(DayOfWeek.valueOf(one.toUpperCase(java.util.Locale.ROOT)));
                    } catch (IllegalArgumentException ignored) {
                        // Vedi sopra: un giorno illeggibile vale come non dichiarato.
                    }
                });
        return Set.copyOf(days);
    }
}
