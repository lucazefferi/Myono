package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.hybrx.dto.AthleteNow;
import app.hybrx.model.CycleStatus;
import app.hybrx.model.MacroCycle;
import app.hybrx.model.RaceGoal;
import app.hybrx.repository.MacroCycleRepository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La via di ritorno.
 *
 * <p><i>"Valuta dove e come implementare, sempre pronti a tornare alla versione base (che è
 * l'attuale)."</i>
 *
 * <p>Un tag in git è un punto di ritorno per chi scrive il codice, non per chi ha l'applicazione
 * aperta: rimette a posto il repository in un minuto e l'applicazione in sei, che è quanto ci mette
 * una build. La via di ritorno vera è {@code PLAN_GENERATOR_ENABLED=false}, e questo test è ciò che
 * la tiene vera — un interruttore che non viene provato è un interruttore che si scopre rotto nel
 * momento in cui serve.
 *
 * <p>Verifica anche che a interruttore spento il repository non venga nemmeno interrogato: non è
 * efficienza, è la definizione di "spento". Un generatore che legge le sue tabelle e poi butta via
 * il risultato è acceso con un filtro davanti, e un filtro si dimentica in un ramo.
 */
class TheWayBackTest {

    private final MacroCycleRepository cycles = mock(MacroCycleRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 14);

    private MacroCycleService service(boolean enabled) {
        return new MacroCycleService(cycles, clock, enabled);
    }

    /**
     * The blocks the service wrote, in order. The page reads the dates from the block, not from the
     * view that {@code open} returns, so the block is what these tests look at.
     */
    private java.util.List<MacroCycle> saved() {
        var written = org.mockito.ArgumentCaptor.forClass(MacroCycle.class);
        verify(cycles, org.mockito.Mockito.atLeastOnce()).save(written.capture());
        return written.getAllValues();
    }

    private void clockSaysToday() {
        when(clock.now(ATHLETE)).thenReturn(
                new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
    }

    @Test
    @DisplayName("spento: nessun blocco, nessuna lettura, la pagina di sempre")
    void offMeansOff() {
        MacroCycleService off = service(false);

        assertThat(off.isAvailable()).isFalse();
        assertThat(off.current(ATHLETE)).isEmpty();
        assertThat(off.blockFor(ATHLETE))
                .as("la striscia disegna i sette giorni e nessuna etichetta")
                .isEmpty();
        assertThat(off.weekOn(ATHLETE, TODAY)).isEmpty();
        assertThat(off.open(ATHLETE, RaceGoal.MARATHON, TODAY.plusWeeks(12),
                (short) 5, null, null, null, false)).isEmpty();

        verifyNoInteractions(cycles);
    }

    @Test
    @DisplayName("acceso: il blocco c'è e le settimane si contano")
    void onMeansTheBlockIsThere() {
        clockSaysToday();
        MacroCycle cycle = new MacroCycle(ATHLETE, RaceGoal.HYROX, TODAY, TODAY.plusWeeks(11));
        when(cycles.findByUserIdAndStatusAndGoalIsNotNull(ATHLETE, CycleStatus.ACTIVE))
                .thenReturn(Optional.of(cycle));

        MacroCycleService on = service(true);

        assertThat(on.isAvailable()).isTrue();
        assertThat(on.blockFor(ATHLETE)).hasSize(12);
        assertThat(on.weekOn(ATHLETE, TODAY)).isPresent()
                .get()
                .satisfies(week -> {
                    assertThat(week.number()).isEqualTo(1);
                    assertThat(week.total()).isEqualTo(12);
                });
    }

    /**
     * Spegnere non cancella. Le righe restano dove sono e tornano visibili riaccendendo: è la
     * differenza fra una prova che si può interrompere e una che si può solo subire.
     */
    @Test
    @DisplayName("spegnere non cancella niente")
    void offDoesNotDelete() {
        service(false).abandon(ATHLETE);
        verify(cycles, never()).delete(any());
        verify(cycles, never()).deleteAll();
    }

    @Test
    @DisplayName("un blocco alla volta: aprirne uno chiude il precedente, non lo cancella")
    void onlyOneBlockAtATime() {
        clockSaysToday();
        MacroCycle running = new MacroCycle(ATHLETE, RaceGoal.MARATHON, TODAY.minusWeeks(4),
                TODAY.plusWeeks(2));
        when(cycles.findByUserIdAndStatusAndGoalIsNotNull(ATHLETE, CycleStatus.ACTIVE))
                .thenReturn(Optional.of(running));
        when(cycles.save(any(MacroCycle.class))).thenAnswer(call -> call.getArgument(0));

        var opened = service(true).open(ATHLETE, RaceGoal.HYROX, TODAY.plusWeeks(12),
                (short) 4, null, null, null, false).orElseThrow();

        assertThat(running.getStatus())
                .as("abbandonato, che e' uno storico, non una gara corsa")
                .isEqualTo(CycleStatus.ABANDONED);
        assertThat(opened.goal()).isEqualTo(RaceGoal.HYROX);
        assertThat(saved().get(0).getStartedOn())
                .as("comincia oggi nel fuso dell'atleta, non il giorno del server")
                .isEqualTo(TODAY);
        verify(cycles, never()).delete(any());
    }

    /**
     * <i>"Se programmo per una gara e ho già una settimana programmata deve chiedermi se partire da
     * quella o dalla fine di quella settimana."</i>
     *
     * <p>Partire da lunedì prossimo vuol dire lasciare intatta la settimana in corso: il programma
     * non la riscrive, e la sua prima settimana è una settimana intera invece di un troncone di tre
     * giorni. Il blocco si accorcia, e va bene così — meglio undici settimane vere che dodici di cui
     * la prima è mezza.
     */
    @Test
    @DisplayName("«parti da lunedì» lascia stare la settimana in corso")
    void startingNextWeekLeavesThisOneAlone() {
        clockSaysToday();
        when(cycles.save(any(MacroCycle.class))).thenAnswer(call -> call.getArgument(0));
        when(cycles.findByUserIdAndStatusAndGoalIsNotNull(ATHLETE, CycleStatus.ACTIVE)).thenReturn(Optional.empty());

        service(true).open(ATHLETE, RaceGoal.MARATHON, TODAY.plusWeeks(12),
                (short) 4, null, null, null, true).orElseThrow();
        service(true).open(ATHLETE, RaceGoal.MARATHON, TODAY.plusWeeks(12),
                (short) 4, null, null, null, false).orElseThrow();
        MacroCycle fromMonday = saved().get(0);
        MacroCycle fromToday = saved().get(1);

        assertThat(fromToday.getStartedOn()).isEqualTo(TODAY);
        assertThat(fromMonday.getStartedOn())
                .as("il lunedì dopo quello della settimana in corso")
                .isEqualTo(TODAY.with(java.time.DayOfWeek.MONDAY).plusWeeks(1))
                .isAfter(TODAY);
    }

    /** Una gara la settimana prossima non può far cominciare il blocco dopo la gara. */
    @Test
    @DisplayName("e non salta mai oltre la gara")
    void itNeverStartsAfterTheRace() {
        clockSaysToday();
        when(cycles.save(any(MacroCycle.class))).thenAnswer(call -> call.getArgument(0));
        when(cycles.findByUserIdAndStatusAndGoalIsNotNull(ATHLETE, CycleStatus.ACTIVE)).thenReturn(Optional.empty());

        service(true).open(ATHLETE, RaceGoal.MARATHON, TODAY.plusDays(3),
                (short) 4, null, null, null, true).orElseThrow();
        MacroCycle tight = saved().get(0);

        assertThat(tight.getStartedOn()).isEqualTo(TODAY);
        assertThat(tight.getStartedOn()).isBeforeOrEqualTo(tight.getRaceOn());
    }

    @Test
    @DisplayName("una gara già passata non apre niente")
    void aRaceInThePastOpensNothing() {
        clockSaysToday();
        assertThat(service(true).open(ATHLETE, RaceGoal.MARATHON, TODAY.minusDays(1),
                (short) 5, null, null, null, false)).isEmpty();
        verify(cycles, never()).save(any());
    }
}
