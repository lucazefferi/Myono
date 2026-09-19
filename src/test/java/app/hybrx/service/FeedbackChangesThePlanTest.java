package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.dto.AthleteNow;
import app.hybrx.model.CycleStatus;
import app.hybrx.model.MacroCycle;
import app.hybrx.model.ProgrammeAdjustment;
import app.hybrx.model.ProgrammeFeedback;
import app.hybrx.model.RaceGoal;
import app.hybrx.repository.MacroCycleRepository;
import app.hybrx.repository.ProgrammeFeedbackRepository;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Il feedback deve cambiare il piano, non finire in una nota.
 *
 * <p><i>"Chiedere feedback all'utente per poter fare modifiche."</i>
 *
 * <p>È la metà della richiesta che si può sbagliare in silenzio: un modulo che raccoglie un parere,
 * lo salva e mostra "grazie" sembra funzionare e non fa niente. Un feedback così l'atleta lo scrive
 * una volta sola, perché la seconda ha già visto che non cambia nulla — quindi quello che si verifica
 * qui non è che il parere venga registrato, è che <b>i numeri si muovano</b>.
 */
class FeedbackChangesThePlanTest {

    private final MacroCycleRepository repository = mock(MacroCycleRepository.class);
    private final ProgrammeFeedbackRepository notes = mock(ProgrammeFeedbackRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final app.hybrx.repository.PlannedSessionRepository agenda =
            mock(app.hybrx.repository.PlannedSessionRepository.class);
    private final org.springframework.context.MessageSource words =
            mock(org.springframework.context.MessageSource.class);

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 14);

    private MacroCycle open(RaceGoal goal) {
        MacroCycle cycle = new MacroCycle(ATHLETE, goal, TODAY, TODAY.plusWeeks(11).plusDays(6));
        cycle.startFrom((short) 5, null, new BigDecimal("40"), (short) 285);
        when(repository.findByUserIdAndStatus(ATHLETE, CycleStatus.ACTIVE))
                .thenReturn(Optional.of(cycle));
        when(clock.now(ATHLETE)).thenReturn(
                new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        return cycle;
    }

    private ProgrammeService service() {
        return new ProgrammeService(new MacroCycleService(repository, clock, true), repository,
                notes, agenda, mock(PlannedSessionService.class), clock, words);
    }

    @Test
    @DisplayName("«troppo» abbassa i chilometri di tutte e dodici le settimane")
    void tooMuchLowersEveryWeek() {
        open(RaceGoal.MARATHON);
        ProgrammeService service = service();
        var before = service.programme(ATHLETE).stream().map(week -> week.totalKm()).toList();

        assertThat(service.applyFeedback(ATHLETE, 4, ProgrammeAdjustment.LESS_VOLUME, null))
                .as("qualcosa si è mosso")
                .isTrue();

        var after = service.programme(ATHLETE).stream().map(week -> week.totalKm()).toList();
        assertThat(after).hasSameSizeAs(before);
        for (int i = 0; i < before.size() - 1; i++) {
            assertThat(after.get(i))
                    .as("settimana " + (i + 1))
                    .isLessThanOrEqualTo(before.get(i));
        }
        assertThat(after).as("e non solo quella che si stava guardando").isNotEqualTo(before);
    }

    @Test
    @DisplayName("«un giorno in meno» toglie una seduta, non dei chilometri a caso")
    void oneDayFewerRemovesASession() {
        open(RaceGoal.HYROX);
        ProgrammeService service = service();
        long before = service.week(ATHLETE, 4).orElseThrow().sessions();

        assertThat(service.applyFeedback(ATHLETE, 4, ProgrammeAdjustment.FEWER_DAYS, null)).isTrue();

        assertThat(service.week(ATHLETE, 4).orElseThrow().sessions()).isEqualTo(before - 1);
    }

    /**
     * Una nota da sola non può muovere il programma. Chi scrive <i>"il giovedì ho il turno di
     * notte"</i> non ha chiesto meno volume, e cambiargli il piano per una frase sarebbe il modo più
     * rapido di insegnargli a non scrivere più niente.
     */
    @Test
    @DisplayName("una nota da sola non tocca i numeri, ma viene salvata")
    void aNoteAloneChangesNothingAndIsStillKept() {
        open(RaceGoal.MARATHON);
        ProgrammeService service = service();
        var before = service.programme(ATHLETE).stream().map(week -> week.totalKm()).toList();

        assertThat(service.applyFeedback(ATHLETE, 7, ProgrammeAdjustment.NOTE_ONLY,
                "il giovedì ho il turno di notte")).isFalse();

        assertThat(service.programme(ATHLETE).stream().map(week -> week.totalKm()).toList())
                .isEqualTo(before);

        ArgumentCaptor<ProgrammeFeedback> saved = ArgumentCaptor.forClass(ProgrammeFeedback.class);
        verify(notes).save(saved.capture());
        assertThat(saved.getValue().getNote()).isEqualTo("il giovedì ho il turno di notte");
        assertThat(saved.getValue().getWeekNumber()).isEqualTo((short) 7);
    }

    /**
     * «Ho premuto troppo tre volte» è esattamente l'informazione che dice che il programma è
     * sbagliato dall'inizio, e si vede solo se tutte e tre le pressioni sono registrate — anche
     * quella che non ha potuto muovere niente perché era già al bordo.
     */
    @Test
    @DisplayName("al bordo il programma si ferma, ma la pressione resta registrata")
    void atTheEdgeTheNoteIsStillKept() {
        MacroCycle cycle = open(RaceGoal.MARATHON);
        ProgrammeService service = service();
        for (int i = 0; i < 5; i++) {
            service.applyFeedback(ATHLETE, 1, ProgrammeAdjustment.LESS_VOLUME, null);
        }

        assertThat(cycle.getVolumeFactor())
                .as("mezzo e mezzo è la forbice: oltre non è una correzione, è un altro programma")
                .isEqualByComparingTo(new BigDecimal("0.50"));
        assertThat(service.applyFeedback(ATHLETE, 1, ProgrammeAdjustment.LESS_VOLUME, "ancora troppo"))
                .as("la sesta non muove niente")
                .isFalse();
        verify(notes, org.mockito.Mockito.times(6)).save(any());
    }

    @Test
    @DisplayName("i giorni occupati riscrivono il programma e non cancellano sedute")
    void unavailableDaysRewriteTheProgramme() {
        open(RaceGoal.MARATHON);
        ProgrammeService service = service();
        long before = service.week(ATHLETE, 4).orElseThrow().sessions();

        service.setUnavailable(ATHLETE, Set.of(DayOfWeek.SUNDAY, DayOfWeek.MONDAY));

        var week = service.week(ATHLETE, 4).orElseThrow();
        assertThat(week.days().stream().filter(day -> !day.isRest()).map(day -> day.weekday()))
                .as("nessuna seduta cade in un giorno occupato")
                .doesNotContain(DayOfWeek.SUNDAY, DayOfWeek.MONDAY);
        assertThat(week.sessions())
                .as("e sono ancora tutte lì: si spostano, non spariscono")
                .isEqualTo(before);
    }

    @Test
    @DisplayName("senza un blocco aperto il feedback non ha niente da correggere")
    void withoutACycleThereIsNothingToCorrect() {
        when(repository.findByUserIdAndStatus(ATHLETE, CycleStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThat(service().applyFeedback(ATHLETE, 1, ProgrammeAdjustment.LESS_VOLUME, "x"))
                .isFalse();
        verify(notes, never()).save(any());
    }

    @Test
    @DisplayName("a generatore spento non c'è nemmeno un programma")
    void offMeansNoProgramme() {
        open(RaceGoal.MARATHON);
        var off = new ProgrammeService(new MacroCycleService(repository, clock, false), repository,
                notes, agenda, mock(PlannedSessionService.class), clock, words);

        assertThat(off.isAvailable()).isFalse();
        assertThat(off.programme(ATHLETE)).isEmpty();
        assertThat(off.week(ATHLETE, 4)).isEmpty();
        assertThat(off.applyFeedback(ATHLETE, 4, ProgrammeAdjustment.LESS_VOLUME, "x")).isFalse();
    }

    /** Sfogliare oltre la dodicesima non è un errore: è una freccia premuta una volta di troppo. */
    @Test
    @DisplayName("una settimana fuori intervallo dà la prima o l'ultima")
    void outOfRangeGivesTheFirstOrTheLast() {
        open(RaceGoal.HYROX);
        ProgrammeService service = service();

        assertThat(service.week(ATHLETE, 0).orElseThrow().week().number()).isEqualTo(1);
        assertThat(service.week(ATHLETE, -4).orElseThrow().week().number()).isEqualTo(1);
        assertThat(service.week(ATHLETE, 99).orElseThrow().week().number()).isEqualTo(12);
    }

    @Test
    @DisplayName("i giorni si leggono e si riscrivono senza perdersi")
    void daysSurviveTheRoundTrip() {
        assertThat(ProgrammeService.readDays(null)).isEmpty();
        assertThat(ProgrammeService.readDays("")).isEmpty();
        assertThat(ProgrammeService.readDays("SATURDAY,SUNDAY"))
                .containsExactlyInAnyOrder(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
        assertThat(ProgrammeService.readDays("SATURDAY, ,NOTADAY,SUNDAY"))
                .as("un valore illeggibile vale come non dichiarato: la pagina si disegna comunque")
                .containsExactlyInAnyOrder(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
    }
}
