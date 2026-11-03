package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.PlanWeekView;
import app.hybrx.model.MacroCycle;
import app.hybrx.model.PlanPurpose;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SportType;
import app.hybrx.repository.MacroCycleRepository;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.repository.UserDisciplineRepository;

/**
 * Le sedute scritte a mano contano come piano (02/11, Luca: *«se l'utente crea un piano di allenamento deve integrare quelle
 * sedute se sono della stessa disciplina del piano»*; `docs/lavoro/DA-FARE.md` §65, passo 2): {@link PlanCalendar} le legge,
 * ne scrive di meno, non le tocca, e la pagina del piano le mostra «Scritta da te».
 */
class AHandWrittenSessionCountsInThePlanTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Lunedì 2 novembre. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private final MacroCycleRepository plans = mock(MacroCycleRepository.class);
    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final org.springframework.context.MessageSource words = mock(org.springframework.context.MessageSource.class);
    private final PlannedSessionService agenda = mock(PlannedSessionService.class);
    private final PlanCalendar calendar = new PlanCalendar(plans, new MacroCycleService(plans, clock, true), sessions,
            agenda, mock(UserDisciplineRepository.class),
            mock(app.hybrx.repository.MacroCycleDayRepository.class), mock(TrainingPlanService.class),
            new WeekAvailabilityService(mock(app.hybrx.repository.WeekAvailabilityRepository.class)), clock, words,
            mock(SessionLoads.class), mock(app.hybrx.repository.UserAccountRepository.class),
                mock(app.hybrx.repository.MacroCycleCardRepository.class), mock(PlanTests.class));

    private MacroCycle running() {
        return running(MONDAY);
    }

    /** Un piano di corsa da tre a settimana, quattro settimane, creato il giorno {@code today}. */
    private MacroCycle running(LocalDate today) {
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), today, LocalTime.of(9, 0)));
        when(words.getMessage(any(String.class), any(), any(String.class), any(Locale.class)))
                .thenAnswer(call -> call.getArgument(0));
        MacroCycle plan = new MacroCycle(ATHLETE, null, today, MONDAY.plusWeeks(4).minusDays(1));
        plan.startFrom((short) 3, null, new BigDecimal("25"), (short) 300);
        plan.describe(Set.of(PlanPurpose.IMPROVE_SPORT), null, SportType.RUNNING, null);
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
        return plan;
    }

    private static PlannedSession handWritten(LocalDate day, SportType sport) {
        PlannedSession mine = new PlannedSession(ATHLETE);
        mine.describe(sport, day, null, new BigDecimal("6"), null, null, "Corsa al parco");
        return mine;
    }

    @SuppressWarnings("unchecked")
    private List<PlannedSession> written() {
        ArgumentCaptor<Iterable<PlannedSession>> saved = ArgumentCaptor.forClass(Iterable.class);
        verify(sessions).saveAll(saved.capture());
        List<PlannedSession> all = new ArrayList<>();
        saved.getValue().forEach(all::add);
        return all;
    }

    @Test
    @DisplayName("una corsa scritta a mano il sabato: il piano di corsa la conta, quella settimana ne scrive una in meno e non la tocca")
    void theRunCountsAndStays() {
        MacroCycle plan = running();
        LocalDate saturday = MONDAY.plusDays(5);
        PlannedSession mine = handWritten(saturday, SportType.RUNNING);
        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(List.of(mine));
        when(sessions.handWrittenBetween(eq(ATHLETE), eq(MONDAY), eq(plan.getRaceOn()), anyCollection()))
                .thenReturn(List.of(mine));

        PlanCalendar.Written result = calendar.write(ATHLETE, plan.getId(), Locale.ITALIAN);

        assertThat(result.counted()).isEqualTo(1);
        assertThat(result.dropped()).as("contata, non rimasta fuori").isZero();
        List<PlannedSession> rows = written();
        assertThat(rows).filteredOn(one -> !one.getPlannedOn().isAfter(MONDAY.plusDays(6))).hasSize(2)
                .noneMatch(one -> one.getPlannedOn().equals(saturday));
        assertThat(rows).hasSize(2 + 3 * 3);
        assertThat(mine.getMacroCycleId()).as("non la adotta").isNull();
        verify(sessions, never()).delete(mine);
    }

    /**
     * Luca, 03/11, con un piano di tre palestre a settimana creato martedì e la palestra di lunedì già fatta: *«ha inserito tre
     * palestre per un totale di 4, no se ci sono attività già completate devono contare nel conteggio del piano per quella
     * settimana»*. Un allenamento fatto nei giorni della settimana prima del piano (registrato: l'app, un dispositivo, a mano)
     * conta come una seduta scritta a mano: quella settimana ne scrive una in meno.
     */
    @Test
    @DisplayName("una corsa già fatta lunedì, piano creato martedì: la conta, e quella settimana scrive due corse e non tre")
    void aRunAlreadyDoneCounts() {
        LocalDate tuesday = MONDAY.plusDays(1);
        MacroCycle plan = running(tuesday);
        when(agenda.doneSportsBetween(ATHLETE, MONDAY, tuesday))
                .thenReturn(java.util.Map.of(MONDAY, Set.of(SportType.RUNNING)));

        PlanCalendar.Written result = calendar.write(ATHLETE, plan.getId(), Locale.ITALIAN);

        assertThat(result.counted()).isEqualTo(1);
        assertThat(written()).filteredOn(one -> !one.getPlannedOn().isAfter(MONDAY.plusDays(6)))
                .as("tre a settimana, una già fatta").hasSize(2)
                .allMatch(one -> one.getPlannedOn().isAfter(MONDAY));
    }

    @Test
    @DisplayName("una palestra già fatta non conta per un piano di corsa")
    void aGymDoneDoesNotCountForARun() {
        LocalDate tuesday = MONDAY.plusDays(1);
        MacroCycle plan = running(tuesday);
        when(agenda.doneSportsBetween(ATHLETE, MONDAY, tuesday))
                .thenReturn(java.util.Map.of(MONDAY, Set.of(SportType.STRENGTH)));

        PlanCalendar.Written result = calendar.write(ATHLETE, plan.getId(), Locale.ITALIAN);

        assertThat(result.counted()).isZero();
        assertThat(written()).filteredOn(one -> !one.getPlannedOn().isAfter(MONDAY.plusDays(6))).hasSize(3);
    }

    @Test
    @DisplayName("la palestra scritta a mano non è della corsa: il piano non la conta")
    void anotherDisciplineDoesNotCount() {
        MacroCycle plan = running();
        when(sessions.handWrittenBetween(eq(ATHLETE), any(), any(), eq(List.of(SportType.RUNNING)))).thenReturn(List.of());

        PlanCalendar.Written result = calendar.write(ATHLETE, plan.getId(), Locale.ITALIAN);

        assertThat(result.counted()).isZero();
        assertThat(result.written()).isEqualTo(12);
    }

    @Test
    @DisplayName("la settimana del piano: le sue sedute e quelle scritte a mano nella sua disciplina, «Scritta da te»; la palestra no")
    void theWeekShowsThemAsYours() {
        MacroCycle plan = running();
        PlannedSession ours = new PlannedSession(ATHLETE);
        ours.describe(SportType.RUNNING, MONDAY.plusDays(1), null, new BigDecimal("8"), null, null, "Soglia · 3×8'");
        ours.writtenBy(plan.getId());
        when(sessions.between(ATHLETE, MONDAY, MONDAY.plusDays(6))).thenReturn(List.of(ours,
                handWritten(MONDAY.plusDays(5), SportType.RUNNING), handWritten(MONDAY.plusDays(3), SportType.STRENGTH)));

        PlanWeekView week = calendar.week(ATHLETE, plan.getId(), 1, Locale.ITALIAN).orElseThrow();

        assertThat(week.rows()).extracting(PlanWeekView.Row::title).containsExactly("Soglia", "Corsa al parco");
        assertThat(week.rows()).extracting(PlanWeekView.Row::tag).containsExactly(null, "trainingPlan.weeks.byYou");
        assertThat(week.rows().get(1).how()).isEqualTo("trainingPlan.weeks.byYou.how");
    }
}
