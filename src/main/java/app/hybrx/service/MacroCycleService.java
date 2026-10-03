package app.hybrx.service;

import app.hybrx.dto.CycleWeek;
import app.hybrx.model.CycleStatus;
import app.hybrx.model.MacroCycle;
import app.hybrx.model.RaceGoal;
import app.hybrx.repository.MacroCycleRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Il blocco di preparazione dell'atleta, e l'interruttore che lo spegne.
 *
 * <p><i>"Valuta dove e come implementare, sempre pronti a tornare alla versione base (che è
 * l'attuale)."</i>
 *
 * <p>TORNARE INDIETRO NON PUO' VOLER DIRE RIDISTRIBUIRE. Un tag in git è un punto di ritorno per chi
 * scrive il codice, non per chi ha l'applicazione aperta: rimette a posto il repository in un minuto
 * e l'applicazione in sei, che è quanto ci mette una build. Quindi la via di ritorno vera è qui:
 * {@code app.plan.generator.enabled}, con {@code PLAN_GENERATOR_ENABLED} dall'ambiente. A interruttore
 * spento nessuna superficie cambia — niente etichetta sulla striscia, nessun blocco letto — e
 * l'applicazione è quella di prima senza toccare una riga.
 *
 * <p>Spento non vuol dire cancellato: le righe restano dove sono e tornano visibili riaccendendo. È
 * la differenza fra una prova che si può interrompere e una che si può solo subire.
 *
 * <p>Il percorso non è salvato: {@link Periodisation} lo ricalcola dalle due date ogni volta. Vedi
 * {@link MacroCycle} per il perché — due verità sullo stesso fatto diventano due verità diverse il
 * giorno in cui una data si sposta.
 */
@Service
public class MacroCycleService {

    private final MacroCycleRepository cycles;
    private final AthleteClock clock;
    private final boolean enabled;

    public MacroCycleService(MacroCycleRepository cycles, AthleteClock clock,
            @Value("${app.plan.generator.enabled:true}") boolean enabled) {
        this.cycles = cycles;
        this.clock = clock;
        this.enabled = enabled;
    }

    /** L'interruttore. Chi disegna una pagina lo chiede prima di chiedere qualunque altra cosa. */
    public boolean isAvailable() {
        return enabled;
    }

    /** Il blocco aperto, se c'è e se il generatore è acceso. */
    @Transactional(readOnly = true)
    public Optional<MacroCycle> current(UUID userId) {
        if (!enabled || userId == null) {
            return Optional.empty();
        }
        return cycles.findByUserIdAndStatusAndGoalIsNotNull(userId, CycleStatus.ACTIVE);
    }

    /**
     * Le settimane del blocco aperto, dalla prima a quella della gara.
     *
     * <p>Lista vuota quando non c'è niente da mostrare, che copre tre casi diversi con una risposta
     * sola: interruttore spento, nessun blocco, blocco senza settimane. Chi chiama sta disegnando una
     * striscia e in tutti e tre i casi deve disegnare quella di sempre.
     */
    @Transactional(readOnly = true)
    public List<CycleWeek> blockFor(UUID userId) {
        return current(userId)
                .map(cycle -> Periodisation.of(cycle.getGoal(), cycle.getStartedOn(),
                        cycle.getRaceOn()))
                .orElse(List.of());
    }

    /** La settimana del blocco in cui cade un giorno. */
    @Transactional(readOnly = true)
    public Optional<CycleWeek> weekOn(UUID userId, LocalDate day) {
        return Periodisation.weekOn(blockFor(userId), day);
    }

    /**
     * Apre un blocco verso una gara.
     *
     * <p>Comincia OGGI, nel fuso dell'atleta, e non il giorno in cui il modulo è stato spedito: sono
     * la stessa data quasi sempre e non lo sono per chi apre l'applicazione a mezzanotte da un altro
     * continente. È la stessa lettura d'orologio del resto della richiesta, presa da {@link
     * AthleteClock}.
     *
     * <p>Un blocco verso una gara alla volta: quello precedente si chiude, non si cancella. Due
     * preparazioni che scrivono tutte e due le sedute sono due risposte diverse alla domanda "cosa
     * faccio martedì". I piani senza gara restano aperti accanto (V128): non scrivono sedute in Java.
     * Dalla pagina dei piani ci si arriva solo dopo che l'atleta ha scelto «sostituisci»; la scelta
     * «collegali» non passa di qui ({@code PlanBookService.create}). Si chiude come
     * {@code FINISHED} se la sua gara è passata - il giorno stesso conta come corsa - e come
     * {@code ABANDONED} solo se era ancora davanti: prima era sempre abbandonato, e una gara corsa
     * restava scritta come un piano lasciato a metà (scan S-142).
     */
    @Transactional
    public Optional<app.hybrx.dto.CycleView> open(UUID userId, RaceGoal goal, LocalDate raceOn,
            Short daysPerWeek, Integer targetTimeSeconds,
            BigDecimal baselineKmPerWeek, Short baselinePaceSecPerKm, boolean fromNextWeek) {
        return openBlock(userId, goal, raceOn, daysPerWeek, targetTimeSeconds, baselineKmPerWeek,
                baselinePaceSecPerKm, fromNextWeek)
                .map(cycle -> ProgrammeService.viewOf(cycle, java.util.Locale.getDefault()));
    }

    /**
     * Come {@link #open}, e restituisce il blocco: {@code PlanBookService} gli scrive sopra gli scopi
     * e il nome e lo lega alla sua gara. Un servizio a un servizio - l'entita' non arriva a un
     * controller ({@code LayeredArchitectureTest}).
     */
    @Transactional
    public Optional<MacroCycle> openBlock(UUID userId, RaceGoal goal, LocalDate raceOn,
            Short daysPerWeek, Integer targetTimeSeconds,
            BigDecimal baselineKmPerWeek, Short baselinePaceSecPerKm, boolean fromNextWeek) {
        if (!enabled || userId == null || goal == null || raceOn == null) {
            return Optional.empty();
        }
        LocalDate today = clock.now(userId).today();
        if (raceOn.isBefore(today)) {
            return Optional.empty();
        }
        /*
          "Se programmo per una gara e ho gia' una settimana programmata deve chiedermi se partire
          dalla settimana gia' programmata o se far partire l'allenamento dalla fine di quella
          settimana."

          Partire da lunedi' prossimo vuol dire lasciare intatta la settimana in corso: il programma
          non la riscrive, e la sua prima settimana e' una settimana intera invece di un troncone di
          tre giorni. Il blocco si accorcia di una settimana, e va bene cosi': meglio undici
          settimane vere che dodici di cui la prima e' mezza.
        */
        LocalDate start = fromNextWeek
                ? today.with(java.time.DayOfWeek.MONDAY).plusWeeks(1)
                : today;
        if (start.isAfter(raceOn)) {
            start = today;
        }

        /*
          CHIUSO E SCRITTO PRIMA DI APRIRE L'ALTRO. La chiusura e' un UPDATE che resta in sospeso fino
          al flush, e il blocco nuovo un INSERT - e Hibernate esegue gli INSERT prima degli UPDATE:
          per un istante c'erano due blocchi ACTIVE, l'indice parziale (oggi uq_macro_cycles_one_active_race)
          rifiutava la transazione e la pagina era un 500. Ci si arrivava dal foglio «Fissa una gara
          o un evento» con un doppio tocco su «Costruisci il programma», con il tasto indietro dopo
          aver costruito, o da una seconda scheda (ASecondBlockClosesTheFirstIT).
        */
        cycles.findByUserIdAndStatusAndGoalIsNotNull(userId, CycleStatus.ACTIVE)
                .ifPresent(open -> {
                    open.close(open.getRaceOn().isAfter(today)
                            ? CycleStatus.ABANDONED : CycleStatus.FINISHED);
                    cycles.flush();
                });

        MacroCycle cycle = new MacroCycle(userId, goal, start, raceOn);
        cycle.startFrom(daysPerWeek, targetTimeSeconds, baselineKmPerWeek, baselinePaceSecPerKm);
        return Optional.of(cycles.save(cycle));
    }

    /**
     * Chiude il blocco aperto come lasciato a metà: l'atleta ha smesso di prepararsi.
     *
     * <p>{@code ABANDONED} e non {@code FINISHED}: una gara corsa e una preparazione lasciata a metà
     * sono due fatti diversi, e leggerli insieme direbbe al coach che l'atleta ha corso gare che non
     * ha corso. Un blocco finisce da solo quando se ne apre uno nuovo dopo la gara ({@link #open}).
     */
    @Transactional
    public boolean abandon(UUID userId) {
        if (userId == null) {
            return false;
        }
        return cycles.findByUserIdAndStatusAndGoalIsNotNull(userId, CycleStatus.ACTIVE)
                .map(cycle -> {
                    cycle.close(CycleStatus.ABANDONED);
                    return true;
                })
                .orElse(false);
    }
}
