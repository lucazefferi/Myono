package app.hybrx.service;

import app.hybrx.dto.TextLimits;

import app.hybrx.dto.ProgrammeSetup;
import app.hybrx.dto.WeekProgramme;
import app.hybrx.model.MacroCycle;
import app.hybrx.model.ProgrammeAdjustment;
import app.hybrx.model.ProgrammeFeedback;
import app.hybrx.dto.PlannedDay;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SportType;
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
    private final org.springframework.context.MessageSource messages;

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
            PlannedSessionService agenda, AthleteClock clock,
            org.springframework.context.MessageSource messages) {
        this.cycles = cycles;
        this.repository = repository;
        this.feedback = feedback;
        this.sessions = sessions;
        this.agenda = agenda;
        this.clock = clock;
        this.messages = messages;
    }

    /**
     * Scrive il programma nell'agenda: una seduta pianificata per ogni giornata che ne ha una.
     *
     * <p><i>"Manca un comando per salvare e caricare il piano di allenamento."</i> Fino a qui le
     * dodici settimane si guardavano e si correggevano, e non atterravano da nessuna parte: erano un
     * conto, e restavano un conto. Da qui diventano righe nell'agenda — spostabili, cancellabili,
     * chiudibili da un allenamento che arriva.
     *
     * <p>SI PUO' PREMERE DUE VOLTE, ed e' il requisito che ha deciso la forma. Dopo un "troppo" o
     * una gara spostata il programma e' un altro, e risalvarlo deve sostituire invece di aggiungere:
     * ogni riga porta l'id del blocco che l'ha scritta, quindi le sue precedenti si riconoscono e si
     * tolgono. Senza, la seconda pressione lascerebbe l'agenda doppia e nessun modo di distinguere
     * le righe vecchie dalle nuove.
     *
     * <p>DA OGGI IN AVANTI. Il passato non si riscrive: una seduta di mercoledi' scorso e' un fatto,
     * anche quando il programma che la conteneva e' cambiato. E la gara non si scrive affatto — e'
     * gia' sul calendario come evento, ed e' li' che l'atleta l'ha messa.
     *
     * <p>QUELLO CHE LA SEDUTA NON PUO' CONTENERE FINISCE NELLA NOTA. Una riga dell'agenda ha uno
     * sport, dei chilometri e dei minuti: non ha le ripetizioni, il passo bersaglio o le stazioni di
     * Hyrox. La nota li porta scritti, nella lingua dell'atleta e con le stesse parole della pagina
     * del programma. E' un ripiego dichiarato e non una soluzione: la seduta strutturata non esiste
     * ancora, e finche' non esiste questo e' il modo di non buttare via i tre quarti del calcolo.
     *
     * @return quante sedute sono state scritte
     */
    @Transactional
    public int saveToCalendar(UUID userId, java.util.Locale locale) {
        var open = cycles.current(userId);
        if (open.isEmpty()) {
            return 0;
        }
        UUID cycleId = open.get().getId();
        LocalDate today = clock.now(userId).today();

        sessions.deleteAll(sessions.findByUserIdAndMacroCycleIdAndPlannedOnGreaterThanEqual(
                userId, cycleId, today));

        int written = 0;
        for (var week : programme(userId)) {
            for (PlannedDay day : week.days()) {
                if (day.day().isBefore(today) || sportOf(day.kind()) == null) {
                    continue;
                }
                PlannedSession session = new PlannedSession(userId);
                session.describe(sportOf(day.kind()), day.day(), null,
                        day.km(), minutesOf(day), null, noteFor(day, locale));
                session.writtenBy(cycleId);
                // Il tipo, che solo il generatore sa: riorganizzare la settimana ne ha bisogno per
                // sapere cosa si accorcia e cosa non va il giorno dopo un lungo (V106).
                session.classify(day.kind());
                sessions.save(session);
                written++;
            }
        }
        // Oggi e' stato cancellato e riscritto: se la seduta di oggi era gia' fatta, la riga nuova
        // lo deve sapere, o la home la chiamerebbe saltata (S-079).
        agenda.closeIfAlreadyDone(userId, today);
        agenda.agendaChanged(userId);
        return written;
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
        return new app.hybrx.dto.PlanInTheAgenda(cycle.getId(), cycle.getGoal(), cycle.getRaceOn(),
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
        int removed = 0;
        for (PlannedSession session : sessions.findByUserIdAndMacroCycleId(userId, planId)) {
            if (session.getStatus() == app.hybrx.model.PlannedStatus.DONE) {
                session.forgetTheCycle();
                continue;
            }
            sessions.delete(session);
            removed++;
        }
        repository.delete(plan.get());
        agenda.agendaChanged(userId);
        return removed;
    }

    /**
     * Che disciplina diventa una giornata del programma.
     *
     * <p>Nulla per il riposo, che non e' una seduta, e per la gara, che sul calendario c'e' gia'
     * come evento: scriverla anche qui vorrebbe dire due righe per lo stesso giorno, e la seconda
     * sarebbe cancellabile senza che la gara sparisca — cioe' una riga che dice il falso.
     */
    private static SportType sportOf(app.hybrx.model.SessionKind kind) {
        return switch (kind) {
            case EASY_RUN, LONG_RUN, QUALITY, COMPROMISED -> SportType.RUNNING;
            case STRENGTH -> SportType.STRENGTH;
            case METCON -> SportType.TRAINING;
            case RACE, REST -> null;
        };
    }

    private static Short minutesOf(PlannedDay day) {
        return day.minutes() == null ? null : day.minutes().shortValue();
    }

    /**
     * Cosa c'e' scritto sulla riga dell'agenda.
     *
     * <p>Le stesse chiavi della pagina del programma, non una seconda formulazione: la stessa seduta
     * deve leggersi uguale nei due posti, e due testi paralleli sono due testi che divergono al
     * primo ritocco.
     */
    private String noteFor(PlannedDay day, java.util.Locale locale) {
        String what = say("programme.kind." + day.kind().messageSuffix(), locale);
        String detail = detailOf(day, locale);
        String note = detail == null ? what : what + " \u00b7 " + detail;
        return note.length() > 300 ? note.substring(0, 300) : note;
    }

    private String detailOf(PlannedDay day, java.util.Locale locale) {
        if (day.hasIntervals()) {
            String reps = say("programme.detail.reps", locale, day.reps(), day.repMetres(),
                    day.pace(), day.recoverySec());
            return day.hasStations()
                    ? reps + " \u00b7 " + day.stations().stream()
                            .map(station -> say("programme.station." + station.messageSuffix(),
                                    locale))
                            .collect(Collectors.joining(", "))
                    : reps;
        }
        if (day.hasKm()) {
            return say("programme.detail.km", locale, day.km(), day.pace());
        }
        if (day.hasMinutes()) {
            return say("programme.detail.minutes", locale, day.minutes());
        }
        return null;
    }

    private String say(String key, java.util.Locale locale, Object... args) {
        return messages.getMessage(key, args, key, locale);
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
        ProgrammeSetup setup = setupOf(cycle);
        return new app.hybrx.dto.CycleView(
                cycle.getId(), cycle.getGoal(), cycle.getStartedOn(), cycle.getRaceOn(),
                java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", locale)
                        .format(cycle.getRaceOn()),
                setup.daysPerWeek(), setup.volumeFactor(), setup.unavailable());
    }

    /** Tutte le settimane del programma. Vuoto se non c'è un blocco aperto o se è spento. */
    @Transactional(readOnly = true)
    public List<WeekProgramme> programme(UUID userId) {
        return cycles.current(userId)
                .map(cycle -> ProgrammeWriter.write(cycle.getGoal(), cycles.blockFor(userId),
                        cycle.getRaceOn(), setupOf(cycle)))
                .orElse(List.of());
    }

    /**
     * Una settimana sola, per numero.
     *
     * <p><i>"Visionabili una ad una."</i> Il numero arriva da un parametro della pagina, quindi
     * fuori intervallo non è un errore da segnalare: è una freccia premuta una volta di troppo, e la
     * risposta giusta è la prima o l'ultima.
     */
    @Transactional(readOnly = true)
    public Optional<WeekProgramme> week(UUID userId, int number) {
        List<WeekProgramme> all = programme(userId);
        if (all.isEmpty()) {
            return Optional.empty();
        }
        int clamped = Math.max(1, Math.min(all.size(), number));
        return Optional.of(all.get(clamped - 1));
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
            cycle.setUnavailableDays(days == null || days.isEmpty() ? null
                    : days.stream().map(Enum::name).sorted().collect(Collectors.joining(",")));
            repository.save(cycle);
        });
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
