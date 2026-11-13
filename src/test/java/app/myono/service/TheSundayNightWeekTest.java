package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.dto.WeekAtAGlance;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * Alle dieci di sera di domenica la settimana è finita, e il coach deve saperlo.
 *
 * <p><b>Il report, con l'ora sullo schermo.</b> Domenica 13 settembre, 22:09, nel riquadro
 * nutrizionale: <i>"ricordati che ci sono ancora un paio di sessioni da completare questa settimana,
 * quindi assicurati di mantenere un'adeguata assunzione di carboidrati per supportare il recupero e
 * l'energia necessaria per le tue prossime uscite."</i> Prossime uscite: ne restavano meno di due
 * ore, e poi la settimana chiudeva.
 *
 * <p><b>Non era un errore di ragionamento, era una contraddizione nel prompt.</b> Il modello leggeva
 * due frasi vere scritte da due blocchi diversi. {@code TrainingWeekPosition} diceva già <i>"è tardi,
 * quello che non è stato allenato oggi probabilmente non lo sarà"</i>. La tabella della settimana,
 * venti righe più sotto, marcava la domenica <b>STILL TO COME</b> e chiudeva con <i>"today is not
 * skipped either until the day is over"</i>. Fra le due ha scelto quella attaccata alla riga del
 * giorno, che è la scelta ragionevole: è più specifica.
 *
 * <p>La causa è che la tabella riceveva una <em>data</em> e non un <em>istante</em>. Una data non sa
 * che ore sono, quindi la domenica restava "ancora da venire" fino a mezzanotte. Adesso riceve
 * {@link AthleteNow} — lo stesso che ricevono tutti gli altri blocchi — e le due frasi parlano della
 * stessa ora perché leggono la stessa soglia.
 *
 * <p>Le prove sono due, e la seconda conta quanto la prima: a mezzogiorno <b>non</b> deve cambiare
 * niente. Una correzione che spegnesse "ancora da venire" a ogni ora del giorno riaprirebbe il
 * difetto opposto — quello per cui {@code TrainingWeekPosition} esiste — cioè un coach che alle
 * quattro del mattino rimprovera una seduta che nessuno ha ancora avuto modo di fare.
 */
class TheSundayNightWeekTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    /** Domenica 13 settembre 2026: l'ultimo giorno della settimana, come nel report. */
    private static final LocalDate SUNDAY = LocalDate.of(2026, 9, 13);
    private static final UUID ATHLETE = UUID.randomUUID();

    /** Una settimana in cui la domenica ha una corsa in programma e non fatta. */
    private static WeekAtAGlance weekWithSundayOutstanding() {
        LocalDate monday = SUNDAY.minusDays(6);
        List<WeekAtAGlance.Day> days = new java.util.ArrayList<>();
        for (int i = 0; i < 6; i++) {
            days.add(new WeekAtAGlance.Day(monday.plusDays(i), List.of(),
                    WeekAtAGlance.State.REST));
        }
        days.add(new WeekAtAGlance.Day(SUNDAY,
                List.of(new WeekAtAGlance.Sport("running", false, false)),
                WeekAtAGlance.State.AHEAD));
        return new WeekAtAGlance(days);
    }

    private static String planAt(LocalTime hour) {
        PlannedSessionService planned = mock(PlannedSessionService.class, RETURNS_DEEP_STUBS);
        when(planned.thisWeek(ATHLETE)).thenReturn(weekWithSundayOutstanding());
        when(planned.weekAhead(ATHLETE))
                .thenReturn(new app.myono.dto.OpenSessions(List.of(), List.of()));
        when(planned.missed(ATHLETE)).thenReturn(List.of());
        when(planned.plannedFor(any(UUID.class), any())).thenReturn(List.of());

        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(any(UUID.class))).thenReturn(SUNDAY);
        when(clock.zoneOf(any(UUID.class))).thenReturn(ROME);

        DashboardCommentService service = new DashboardCommentService(
                mock(DashboardCommentRepository.class), mock(OneShotCoach.class),
                mock(DashboardService.class, RETURNS_DEEP_STUBS),
                mock(NutritionService.class, RETURNS_DEEP_STUBS),
                mock(DailyEnergyService.class, RETURNS_DEEP_STUBS),
                mock(TrainingPlanService.class, RETURNS_DEEP_STUBS),
                mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(UserGoalRepository.class), mock(MemoryService.class), clock,
                mock(UserService.class, RETURNS_DEEP_STUBS),
                mock(TrainingHistoryService.class, RETURNS_DEEP_STUBS),
                mock(NextWorkoutService.class, RETURNS_DEEP_STUBS), planned,
                mock(WeightLogService.class, RETURNS_DEEP_STUBS),
                mock(HealthSleepService.class),
                mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS), new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new LifestyleHours(new app.myono.service.WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))));

        StringBuilder text = new StringBuilder();
        service.appendPlannedAhead(text, ATHLETE, new AthleteNow(ROME, SUNDAY, hour), java.util.List.of());
        return text.toString();
    }

    @Test
    @DisplayName("alle 22:09 di domenica la settimana chiude stasera, e il coach non promette sedute")
    void theWeekClosesTonight() {
        String plan = planAt(LocalTime.of(22, 9));

        assertThat(plan)
                .as("la riga del giorno porta l'ora con sé: a quest'ora non è \"ancora da venire\"")
                .contains("TODAY, AND THE DAY IS ALL BUT OVER")
                .doesNotContain("-> STILL TO COME");
        assertThat(plan)
                .as("e il divieto è scritto dove il modello stava leggendo quando ha promesso"
                        + " all'atleta delle sedute che non aveva più il tempo di fare")
                .contains("THE WEEK CLOSES TONIGHT")
                .contains("do NOT tell them they have sessions left to complete this week");
    }

    @Test
    @DisplayName("ma a mezzogiorno la domenica è ancora da venire, e nessuno la rimprovera")
    void atNoonTheDayIsStillOpen() {
        String plan = planAt(LocalTime.NOON);

        assertThat(plan)
                .as("il difetto opposto - rimproverare una seduta che ha ancora tutto il giorno per"
                        + " succedere - è quello per cui TrainingWeekPosition esiste")
                .contains("-> STILL TO COME")
                .doesNotContain("THE WEEK CLOSES TONIGHT");
        assertThat(plan)
                .as("e non è mai saltata: il giorno non è finito")
                .doesNotContain("-> SKIPPED");
    }

    /**
     * La soglia è una sola, e le due frasi che la usano devono restare d'accordo.
     *
     * <p>Erano due 19 in due classi diverse. Il giorno in cui qualcuno ne avesse spostato uno, il
     * prompt sarebbe tornato a dire "è tardi" in un blocco e "ancora da venire" nell'altro — che è
     * esattamente il difetto riferito, ricreato da una modifica che sembrava innocua.
     */
    @Test
    @DisplayName("l'ora in cui la giornata finisce è dichiarata una volta sola")
    void oneThresholdForBothSentences() {
        String late = planAt(LocalTime.of(TrainingWeekPosition.EVENING_BEGINS, 0));
        String justBefore = planAt(LocalTime.of(TrainingWeekPosition.EVENING_BEGINS - 1, 59));

        assertThat(late).contains("TODAY, AND THE DAY IS ALL BUT OVER");
        assertThat(justBefore).contains("-> STILL TO COME");
    }
}
