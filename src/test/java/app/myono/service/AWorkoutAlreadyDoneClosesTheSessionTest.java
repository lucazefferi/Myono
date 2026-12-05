package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.Activity;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * Una seduta scritta dopo l'allenamento, per lo stesso giorno, nasce fatta.
 *
 * <p><b>Scan S-079.</b> La chiusura avveniva solo all'arrivo di un allenamento. Pianificata dopo -
 * la corsa del mattino segnata la sera, trascinata su oggi dopo averla corsa, o riscritta da un
 * programma salvato all'ora di pranzo - la seduta restava aperta, e la home e il coach la dicevano
 * saltata in un giorno in cui l'atleta si era allenato.
 */
class AWorkoutAlreadyDoneClosesTheSessionTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 23);

    @Test
    @DisplayName("la corsa di stamattina chiude la corsa scritta stasera per oggi")
    void theMorningRunClosesTheSessionWrittenInTheEvening() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        ActivityRepository activities = mock(ActivityRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        Activity morningRun = new Activity(UUID.randomUUID(), ATHLETE,
                Instant.parse("2026-09-23T05:30:00Z"), "RUNNING");
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(eq(ATHLETE), any(), any()))
                .thenReturn(List.of(morningRun));
        PlannedSession written = new PlannedSession(ATHLETE);
        written.describe(SportType.RUNNING, TODAY, null, null, (short) 45, null, null);
        when(sessions.findByUserIdAndPlannedOnAndSportAndStatus(ATHLETE, TODAY, SportType.RUNNING,
                PlannedStatus.PLANNED)).thenReturn(List.of(written));
        PlannedSessionService planned = new PlannedSessionService(sessions, activities,
                mock(TrainingPlanService.class), clock, mock(DashboardService.class),
                mock(MemoryService.class));

        planned.closeIfAlreadyDone(ATHLETE, TODAY);

        assertThat(written.getStatus()).isEqualTo(PlannedStatus.DONE);
    }

    @Test
    @DisplayName("una seduta di corsa spostata su un giorno con la corsa gia' fatta si chiude, anche se la corsa ne ha chiusa un'altra")
    void aRunClosesEveryRunOfTheDay() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        ActivityRepository activities = mock(ActivityRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        Activity run = new Activity(UUID.randomUUID(), ATHLETE, Instant.parse("2026-09-23T05:30:00Z"),
                "RUNNING");
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(eq(ATHLETE), any(), any()))
                .thenReturn(List.of(run));
        when(sessions.findByUserIdAndDoneActivityId(ATHLETE, run.getId()))
                .thenReturn(List.of(new PlannedSession(ATHLETE)));
        PlannedSession second = new PlannedSession(ATHLETE);
        second.describe(SportType.RUNNING, TODAY, null, null, (short) 45, null, null);
        when(sessions.findByUserIdAndPlannedOnAndSportAndStatus(ATHLETE, TODAY, SportType.RUNNING,
                PlannedStatus.PLANNED)).thenReturn(List.of(second));

        new PlannedSessionService(sessions, activities, mock(TrainingPlanService.class), clock,
                mock(DashboardService.class), mock(MemoryService.class))
                .closeIfAlreadyDone(ATHLETE, TODAY);

        // Dal 05/12 (Luca: «Corsa normale chiude qualsiasi seduta di corsa»): fino ad allora restava da fare, e la Home diceva
        // «Oggi la corsa - Ripetute» sopra a una corsa fatta.
        assertThat(second.getStatus()).isEqualTo(PlannedStatus.DONE);
    }

    /**
     * La quarta strada, che la correzione di S-079 aveva lasciato fuori: il modulo che modifica una
     * seduta la sposta di giorno come il trascinamento, e la seduta di domani portata su oggi, dopo
     * la corsa di stamattina, restava aperta. Trovata al giro 2 (S-129) dall'elenco dei chiamanti.
     */
    @Test
    @DisplayName("spostata dal modulo su un giorno già corso, la seduta si chiude")
    void aSessionMovedByTheFormOntoADoneDayCloses() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        ActivityRepository activities = mock(ActivityRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        Activity morningRun = new Activity(UUID.randomUUID(), ATHLETE,
                Instant.parse("2026-09-23T05:30:00Z"), "RUNNING");
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(eq(ATHLETE), any(), any()))
                .thenReturn(List.of(morningRun));
        PlannedSession tomorrows = new PlannedSession(ATHLETE);
        tomorrows.describe(SportType.RUNNING, TODAY.plusDays(1), null, null, (short) 45, null, null);
        UUID id = UUID.randomUUID();
        when(sessions.findByIdAndUserId(id, ATHLETE)).thenReturn(java.util.Optional.of(tomorrows));
        // Il database, dopo lo spostamento, la troverebbe su oggi.
        when(sessions.findByUserIdAndPlannedOnAndSportAndStatus(ATHLETE, TODAY, SportType.RUNNING,
                PlannedStatus.PLANNED)).thenReturn(List.of(tomorrows));
        PlannedSessionService planned = new PlannedSessionService(sessions, activities,
                mock(TrainingPlanService.class), clock, mock(DashboardService.class),
                mock(MemoryService.class));

        String error = planned.update(ATHLETE, id, new app.myono.dto.PlannedSessionForm(
                TODAY.toString(), "", "RUNNING", "", "45", "", ""));

        assertThat(error).isNull();
        assertThat(tomorrows.getStatus()).isEqualTo(PlannedStatus.DONE);
    }

    /**
     * Una prova per ingresso, e non per il metodo (S-128): le prove qui sopra chiamano
     * {@code closeIfAlreadyDone} da sé, e perdere la sua chiamata in uno dei punti che scrivono o
     * spostano una seduta le lasciava verdi. Qui ogni ingresso passa dal servizio vero, con un
     * database finto che trova le sedute come la query vera: il giorno, lo sport, lo stato.
     */
    private static final class Morning {
        final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        final ActivityRepository activities = mock(ActivityRepository.class);
        final AthleteClock clock = mock(AthleteClock.class);
        final List<PlannedSession> table = new java.util.ArrayList<>();
        final PlannedSessionService service;

        Morning() {
            when(clock.today(ATHLETE)).thenReturn(TODAY);
            when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
            when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(eq(ATHLETE), any(), any()))
                    .thenReturn(List.of(new Activity(UUID.randomUUID(), ATHLETE,
                            Instant.parse("2026-09-23T05:30:00Z"), "RUNNING")));
            when(sessions.save(any())).thenAnswer(call -> {
                table.add(call.getArgument(0));
                return call.getArgument(0);
            });
            when(sessions.findByIdAndUserId(any(), eq(ATHLETE))).thenAnswer(call -> table.stream()
                    .filter(one -> one.getId().equals(call.getArgument(0))).findFirst());
            when(sessions.findByUserIdAndPlannedOnAndSportAndStatus(eq(ATHLETE), any(), any(), any()))
                    .thenAnswer(call -> table.stream()
                            .filter(one -> one.getPlannedOn().equals(call.getArgument(1))
                                    && one.getSport() == call.getArgument(2)
                                    && one.getStatus() == call.getArgument(3))
                            .toList());
            service = new PlannedSessionService(sessions, activities, mock(TrainingPlanService.class),
                    clock, mock(DashboardService.class), mock(MemoryService.class));
        }

        PlannedSession tomorrowsRun() {
            PlannedSession run = new PlannedSession(ATHLETE);
            run.describe(SportType.RUNNING, TODAY.plusDays(1), null, null, (short) 45, null, null);
            table.add(run);
            return run;
        }

        PlannedSession only() {
            assertThat(table).hasSize(1);
            return table.get(0);
        }
    }

    @Test
    @DisplayName("ingresso: scritta a mano per oggi, dopo la corsa")
    void writtenByHand() {
        Morning morning = new Morning();

        morning.service.schedule(ATHLETE, new app.myono.dto.PlannedSessionForm(
                TODAY.toString(), "", "RUNNING", "", "45", "", ""));

        assertThat(morning.only().getStatus()).isEqualTo(PlannedStatus.DONE);
    }

    @Test
    @DisplayName("ingresso: accettata da una proposta del coach")
    void adoptedFromAProposal() {
        Morning morning = new Morning();

        morning.service.adopt(ATHLETE, SportType.RUNNING, TODAY, null, null, (short) 45, null);

        assertThat(morning.only().getStatus()).isEqualTo(PlannedStatus.DONE);
    }

    @Test
    @DisplayName("ingresso: trascinata su oggi")
    void draggedOntoToday() {
        Morning morning = new Morning();
        PlannedSession run = morning.tomorrowsRun();

        morning.service.moveTo(ATHLETE, run.getId(), TODAY);

        assertThat(run.getStatus()).isEqualTo(PlannedStatus.DONE);
    }

    @Test
    @DisplayName("ingresso: «l'ho spostata» su oggi, dal perché di una seduta saltata")
    void movedWhenExplainingASkip() {
        Morning morning = new Morning();
        PlannedSession run = morning.tomorrowsRun();

        morning.service.explainSkip(ATHLETE, run.getId(), app.myono.model.SkipReason.MOVED, null, TODAY);

        assertThat(run.getStatus()).isEqualTo(PlannedStatus.DONE);
    }

    @Test
    @DisplayName("ingresso: il modulo che la modifica, sul servizio con il database finto")
    void editedByTheForm() {
        Morning morning = new Morning();
        PlannedSession run = morning.tomorrowsRun();

        morning.service.update(ATHLETE, run.getId(), new app.myono.dto.PlannedSessionForm(
                TODAY.toString(), "", "RUNNING", "", "45", "", ""));

        assertThat(run.getStatus()).isEqualTo(PlannedStatus.DONE);
    }
}
