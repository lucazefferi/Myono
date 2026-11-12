package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.DashboardSummary;
import app.myono.dto.SleepAverage;
import app.myono.model.SportType;
import app.myono.model.SupportedLanguage;
import app.myono.repository.AiCallRepository;
import app.myono.repository.HealthStepsRepository.StepsAverage;
import app.myono.repository.RememberedDeviceRepository;
import app.myono.repository.UserActivitySummaryRepository;
import app.myono.service.PlannedSessionService.Adherence;

/**
 * <b>Lo stile di vita diventa abitudini: il sonno medio, i passi medi, le sedute spostate spesso.</b>
 *
 * <p>Luca, 22/10: le osservazioni <i>«devono includere considerazioni sullo stile di vita generali da allocare poi ai
 * consigli e modifiche degli allenamenti, tipo media del sonno, media passi, se sposta spesso delle sedute»</i>, e sulle
 * soglie <i>«proponi tu e io correggo»</i>. Qui le soglie proposte, una per lato, e la notte che le scrive davvero.
 */
class TheLifestyleBecomesHabitsTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static List<String> keys(List<HabitFact> facts) {
        return facts.stream().map(HabitFact::key).toList();
    }

    @Test
    @DisplayName("sotto le sette ore di media, con almeno sette notti lette, dorme poco")
    void shortSleep() {
        assertThat(keys(PhoneEvidence.of(new SleepAverage(6 * 60 + 40, 20), null))).containsExactly("sleep.short");
        assertThat(PhoneEvidence.of(new SleepAverage(7 * 60, 20), null)).as("sette ore giuste bastano").isEmpty();
        assertThat(PhoneEvidence.of(new SleepAverage(5 * 60, 6), null)).as("sei notti sono una settimana storta")
                .isEmpty();
        HabitFact fact = PhoneEvidence.of(new SleepAverage(6 * 60 + 40, 20), null).get(0);
        assertThat(fact.detailArgs()).as("i numeri nel dettaglio, non nella frase").containsExactly(6, 40, 20, 4);
    }

    @Test
    @DisplayName("sotto i cinquemila passi si muove poco, dai diecimila molto, in mezzo niente")
    void steps() {
        assertThat(keys(PhoneEvidence.of(null, new StepsAverage(4_999, 10)))).containsExactly("steps.few");
        assertThat(keys(PhoneEvidence.of(null, new StepsAverage(10_000, 10)))).containsExactly("steps.many");
        assertThat(PhoneEvidence.of(null, new StepsAverage(7_500, 28))).isEmpty();
        assertThat(PhoneEvidence.of(null, new StepsAverage(2_000, 6))).isEmpty();
        assertThat(PhoneEvidence.of(null, null)).isEmpty();
    }

    @Test
    @DisplayName("almeno tre sedute spostate e tre su dieci di quelle in agenda: sposta spesso")
    void movedOften() {
        assertThat(keys(HabitEvidence.of(Map.of(SportType.STRENGTH, new Adherence(10, 0, 3)), List.of()).facts()))
                .contains("adherence.strength.moved");
        assertThat(keys(HabitEvidence.of(Map.of(SportType.STRENGTH, new Adherence(12, 0, 3)), List.of()).facts()))
                .as("tre su dodici e' un atleta che si organizza").doesNotContain("adherence.strength.moved");
        assertThat(keys(HabitEvidence.of(Map.of(SportType.RUNNING, new Adherence(6, 0, 2)), List.of()).facts()))
                .as("due in un mese sono un imprevisto").doesNotContain("adherence.running.moved");
        assertThat(keys(HabitEvidence.of(Map.of(SportType.RUNNING, new Adherence(4, 0, 4)), List.of()).facts()))
                .as("con meno di sei sedute in agenda la disciplina non dice niente").isEmpty();
    }

    @Test
    @DisplayName("la notte legge sonno e passi e li scrive come le altre abitudini")
    void theNightWritesThem() {
        UserActivitySummaryRepository active = mock(UserActivitySummaryRepository.class);
        when(active.findEngagedSince(any(), any())).thenReturn(List.of(ATHLETE));
        DashboardService dashboard = mock(DashboardService.class);
        DashboardSummary summary = mock(DashboardSummary.class);
        when(dashboard.summaryFor(ATHLETE)).thenReturn(summary);
        AthleteClock clock = mock(AthleteClock.class);
        LocalDate today = LocalDate.of(2026, 10, 22);
        when(clock.today(ATHLETE)).thenReturn(today);
        when(clock.zoneOf(ATHLETE)).thenReturn(java.time.ZoneId.of("Europe/Rome"));
        HealthSleepService sleep = mock(HealthSleepService.class);
        when(sleep.forTheHabits(ATHLETE, today)).thenReturn(Optional.of(new SleepAverage(380, 25)));
        HealthStepsService steps = mock(HealthStepsService.class);
        when(steps.forTheHabits(ATHLETE, today)).thenReturn(Optional.of(new StepsAverage(12_000, 25)));
        MemoryService memory = mock(MemoryService.class);
        when(memory.replaceHabits(eq(ATHLETE), any())).thenReturn(new MemoryService.HabitsWritten(2, 0));
        AthleteLanguage language = mock(AthleteLanguage.class);
        when(language.of(ATHLETE)).thenReturn(SupportedLanguage.ITALIAN);
        HabitSentences sentences = mock(HabitSentences.class);
        when(sentences.of(any(), any())).thenAnswer(call -> ((HabitFact) call.getArgument(0)).key());

        new NightlyJobs(active, dashboard, mock(PlannedSessionService.class), mock(WeightLogService.class),
                mock(DailyCheckInService.class), mock(NutritionService.class), sleep, steps, memory,
                mock(CoachClient.class), mock(ChatCompactionService.class), language, sentences, mock(AiMetrics.class),
                mock(TrainingHistoryService.class), clock, mock(AiCallRepository.class),
                mock(RememberedDeviceRepository.class), mock(app.myono.repository.MorningCheckRepository.class), 30).generateHabitInsights();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, MemoryService.HabitText>> habits = ArgumentCaptor.forClass(Map.class);
        verify(memory).replaceHabits(eq(ATHLETE), habits.capture());
        assertThat(habits.getValue()).containsOnlyKeys("sleep.short", "steps.many");
    }
}
