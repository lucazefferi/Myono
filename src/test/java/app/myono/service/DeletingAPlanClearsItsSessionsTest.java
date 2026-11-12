package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.myono.dto.AthleteNow;
import app.myono.dto.PlanSessionCount;
import app.myono.model.CycleStatus;
import app.myono.model.MacroCycle;
import app.myono.model.PlannedSession;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.ProgrammeFeedbackRepository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Si elimina un piano, e gli allenamenti che aveva scritto se ne vanno con lui.
 *
 * <p><b>Segnalato così:</b> <i>"Attualmente non esiste possibilità di cancellare un piano di
 * allenamento prolungato, e più piani di allenamento generano più allenamenti che si sovrappongono
 * agli altri. Devo poter eliminare un piano di allenamento e conseguentemente tutti gli allenamenti
 * programmati in quel piano devono sparire ovunque."</i>
 *
 * <p>Il difetto veniva da una scelta giusta applicata a un caso che non era il suo. Aprire un piano
 * nuovo <b>abbandona</b> quello di prima — un blocco aperto alla volta, per non avere due risposte
 * alla domanda «cosa faccio martedì» — ma le sedute che il primo aveva già scritto restano in
 * agenda, deliberatamente: la migrazione V84 dice che un blocco che finisce non può cancellare
 * dall'agenda le sedute che l'atleta ha già davanti. Quella frase parla del piano che <i>finisce</i>.
 * Il piano che si <i>sostituisce</i> lascia dietro di sé un programma intero, e i due si sommano
 * sullo stesso mese.
 *
 * <p>Le due proprietà che questa classe tiene ferme sono quelle che si possono perdere in silenzio:
 * <b>sparisce tutto quello del piano</b> — non solo quello che si vedeva sulla pagina da cui è
 * partita la richiesta — e <b>non sparisce nient'altro</b>, in particolare né le sedute scritte a
 * mano né quelle di un altro piano, che sono il caso in cui questa funzione fa un danno vero.
 */
class DeletingAPlanClearsItsSessionsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 18);

    private final MacroCycleRepository cycles = mock(MacroCycleRepository.class);
    private final ProgrammeFeedbackRepository notes = mock(ProgrammeFeedbackRepository.class);
    private final PlannedSessionRepository agenda = mock(PlannedSessionRepository.class);
    private final PlannedSessionService sessions = mock(PlannedSessionService.class);
    private final AthleteClock clock = mock(AthleteClock.class);

    private ProgrammeService service() {
        when(clock.now(ATHLETE)).thenReturn(
                new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        return new ProgrammeService(new MacroCycleService(cycles, clock, true), cycles, notes,
                agenda, sessions, clock, new WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class)));
    }

    private MacroCycle plan(CycleStatus status) {
        MacroCycle cycle = new MacroCycle(ATHLETE, RaceGoal.MARATHON, TODAY.minusWeeks(4),
                TODAY.plusWeeks(8));
        if (status != CycleStatus.ACTIVE) {
            cycle.close(status);
        }
        when(cycles.findByIdAndUserId(cycle.getId(), ATHLETE)).thenReturn(Optional.of(cycle));
        return cycle;
    }

    private PlannedSession session(UUID cycleId, LocalDate day) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(SportType.RUNNING, day, null, null, null, null, null);
        session.writtenBy(cycleId);
        return session;
    }

    @Test
    @DisplayName("toglie dall'agenda le sedute di quel piano, passate comprese, e cancella il piano")
    void itRemovesThePlanAndItsSessions() {
        MacroCycle cycle = plan(CycleStatus.ABANDONED);
        PlannedSession ahead = session(cycle.getId(), TODAY.plusDays(3));
        PlannedSession behind = session(cycle.getId(), TODAY.minusDays(9));
        when(agenda.findByUserIdAndMacroCycleId(ATHLETE, cycle.getId()))
                .thenReturn(List.of(ahead, behind));

        int removed = service().deletePlan(ATHLETE, cycle.getId());

        assertThat(removed).isEqualTo(2);
        verify(agenda).delete(ahead);
        /*
          E anche quella dietro. E' la riga che una lettura distratta lascerebbe: la funzione che
          risalva un programma prende solo da oggi in avanti - il passato non si riscrive - e
          riusare quella qui sembra coerente. Non lo e': una seduta di tre settimane fa mai fatta e
          mai saltata resta in cima alla pagina delle attivita' programmate, che e' fatta apposta per
          mostrare quello che e' rimasto in sospeso. Il piano eliminato la lascerebbe li' per sempre,
          e senza piu' niente a cui ricondurla.
        */
        verify(agenda).delete(behind);
        verify(cycles).delete(cycle);
    }

    @Test
    @DisplayName("ma non quelle già eseguite: restano, e perdono solo il legame col piano")
    void aDoneSessionSurvivesThePlanThatPlannedIt() {
        MacroCycle cycle = plan(CycleStatus.ABANDONED);
        PlannedSession done = session(cycle.getId(), TODAY.minusDays(2));
        done.fulfilledBy(UUID.randomUUID());
        when(agenda.findByUserIdAndMacroCycleId(ATHLETE, cycle.getId()))
                .thenReturn(List.of(done));

        int removed = service().deletePlan(ATHLETE, cycle.getId());

        assertThat(removed).as("non e' stata tolta").isZero();
        verify(agenda, never()).delete(done);
        assertThat(done.getMacroCycleId())
                .as("un allenamento fatto e' un fatto: cancellare il piano non lo disfa,"
                        + " e la riga smette solo di appartenere a qualcosa che non c'e' piu'")
                .isNull();
        verify(cycles).delete(cycle);
    }

    /**
     * L'unica lettura dell'agenda che questa funzione fa nomina <b>l'atleta e il piano</b>, come le
     * altre quarantatré query di quel pacchetto. È la riga che tiene separate le sedute scritte a
     * mano e quelle di un altro piano: non vengono risparmiate da un controllo, non vengono proprio
     * lette.
     */
    @Test
    @DisplayName("nient'altro viene toccato: legge solo le sedute di quel piano e di quell'atleta")
    void nothingElseIsRead() {
        MacroCycle cycle = plan(CycleStatus.ABANDONED);
        when(agenda.findByUserIdAndMacroCycleId(ATHLETE, cycle.getId())).thenReturn(List.of());

        service().deletePlan(ATHLETE, cycle.getId());

        verify(agenda).findByUserIdAndMacroCycleId(ATHLETE, cycle.getId());
        verify(agenda, never()).findAll();
        verify(agenda, never()).between(any(), any(), any());
    }

    @Test
    @DisplayName("un piano che non è suo non si cancella, e non cancella niente")
    void someoneElsesPlanIsNotThere() {
        UUID notTheirs = UUID.randomUUID();
        when(cycles.findByIdAndUserId(notTheirs, ATHLETE)).thenReturn(Optional.empty());

        assertThat(service().deletePlan(ATHLETE, notTheirs)).isEqualTo(-1);
        verify(agenda, never()).delete(any(PlannedSession.class));
        verify(cycles, never()).delete(any(MacroCycle.class));
    }

    /**
     * Sessanta righe tolte in un colpo sono un cambiamento dell'allenamento come una scritta a mano.
     * La regola su cosa comporta sta in {@code PlannedSessionService}, che possiede l'agenda: qui si
     * verifica solo che venga detto, perché è il genere di cosa che non si vede mancare.
     */
    @Test
    @DisplayName("e l'agenda avvisa che è cambiata")
    void theDashboardIsToldTheAgendaMoved() {
        MacroCycle cycle = plan(CycleStatus.ACTIVE);
        when(agenda.findByUserIdAndMacroCycleId(ATHLETE, cycle.getId())).thenReturn(List.of());

        service().deletePlan(ATHLETE, cycle.getId());

        verify(sessions).agendaChanged(ATHLETE);
    }

    /**
     * L'elenco esiste perché i piani abbandonati non comparivano da nessuna parte: il calendario
     * pieno sembrava una cosa che l'atleta si era fatto da sé.
     */
    @Test
    @DisplayName("l'elenco mostra i piani abbandonati che tengono ancora righe, con i loro numeri")
    void anAbandonedPlanStillHoldingSessionsIsListed() {
        MacroCycle old = new MacroCycle(ATHLETE, RaceGoal.HYROX, TODAY.minusWeeks(20),
                TODAY.minusWeeks(2));
        old.close(CycleStatus.ABANDONED);
        MacroCycle spent = new MacroCycle(ATHLETE, RaceGoal.HALF_MARATHON, TODAY.minusWeeks(40),
                TODAY.minusWeeks(30));
        spent.close(CycleStatus.ABANDONED);
        when(cycles.findByUserIdOrderByRaceOnDesc(ATHLETE)).thenReturn(List.of(old, spent));
        when(agenda.countByCycle(ATHLETE, TODAY))
                .thenReturn(List.of(new PlanSessionCount(old.getId(), 12, 7, 5)));

        var listed = service().plans(ATHLETE, Locale.ITALIAN);

        assertThat(listed).hasSize(1);
        assertThat(listed.get(0).id()).isEqualTo(old.getId());
        assertThat(listed.get(0).upcoming())
                .as("il numero che fa riconoscere il piano di troppo")
                .isEqualTo(7);
        assertThat(listed.get(0).done()).isEqualTo(5);
        assertThat(listed.get(0).active()).isFalse();
    }

    @Test
    @DisplayName("il piano in corso c'è comunque, anche se in agenda non ha ancora niente")
    void theCurrentPlanIsListedEvenWhenItHasWrittenNothing() {
        MacroCycle now = plan(CycleStatus.ACTIVE);
        when(cycles.findByUserIdOrderByRaceOnDesc(ATHLETE)).thenReturn(List.of(now));
        when(agenda.countByCycle(ATHLETE, TODAY)).thenReturn(List.of());

        var listed = service().plans(ATHLETE, Locale.ITALIAN);

        assertThat(listed).hasSize(1);
        assertThat(listed.get(0).active()).isTrue();
        assertThat(listed.get(0).upcoming()).isZero();
    }

    /**
     * L'interruttore del generatore spegne le pagine che disegnano un programma, e non deve spegnere
     * la pulizia: le sedute in agenda restano scritte anche a generatore spento, e un atleta che si
     * ritrova il calendario pieno non può dipendere da una funzione accesa per svuotarlo.
     */
    @Test
    @DisplayName("a generatore spento l'elenco e l'eliminazione funzionano lo stesso")
    void cleaningUpDoesNotDependOnTheSwitch() {
        MacroCycle cycle = plan(CycleStatus.ABANDONED);
        when(clock.now(ATHLETE)).thenReturn(
                new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(cycles.findByUserIdOrderByRaceOnDesc(ATHLETE)).thenReturn(List.of(cycle));
        when(agenda.countByCycle(ATHLETE, TODAY))
                .thenReturn(List.of(new PlanSessionCount(cycle.getId(), 4, 4, 0)));
        when(agenda.findByUserIdAndMacroCycleId(ATHLETE, cycle.getId())).thenReturn(List.of());
        var off = new ProgrammeService(new MacroCycleService(cycles, clock, false), cycles, notes,
                agenda, sessions, clock, new WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class)));

        assertThat(off.plans(ATHLETE, Locale.ITALIAN)).hasSize(1);
        assertThat(off.deletePlan(ATHLETE, cycle.getId())).isZero();
        verify(cycles).delete(cycle);
    }
}
