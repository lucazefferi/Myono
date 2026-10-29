package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

import app.hybrx.dto.ActivitySummary;
import app.hybrx.dto.DashboardSummary;
import app.hybrx.repository.ActivityQueryRepository.SportPeriod;
import app.hybrx.repository.WorkoutSessionRepository;

/**
 * «Sedute negli ultimi sette giorni» sono quelle degli ultimi sette giorni.
 *
 * <p>Giro 3 dello scan (C-4). Lo strumento con cui il coach pianifica la settimana rispondeva con la
 * lunghezza dell'elenco della home: le cinque attività più recenti, di qualunque data. Un atleta
 * fermo da due mesi aveva «5 sedute negli ultimi 7 giorni», e uno che ne aveva fatte nove ne aveva
 * cinque. Il numero lo calcola Java apposta perché il modello non lo derivi: calcolato sbagliato è
 * un fatto falso.
 */
class TheLastSevenDaysAreSevenDaysTest {

    @Test
    @DisplayName("nove allenamenti nella settimana sono nove, e l'elenco della home ne mostra cinque")
    void theWeekIsCountedNotTheList() {
        UUID athlete = UUID.randomUUID();
        ActivityQueryService activities = mock(ActivityQueryService.class);
        when(activities.periodBySport(eq(athlete), any(Instant.class), any(Instant.class)))
                .thenAnswer(call -> {
                    Instant from = call.getArgument(1);
                    Instant to = call.getArgument(2);
                    assertThat(Duration.between(from, to)).isEqualTo(Duration.ofDays(7));
                    return List.of(new SportPeriod("RUNNING", 6, 48_000, 320.0, 150, null, null, null, null, null, null),
                            new SportPeriod("STRENGTH", 3, 0, null, null, null, null, null, null, null, null));
                });
        DashboardService dashboard = mock(DashboardService.class);
        List<ActivitySummary> fiveOld = java.util.Collections.nCopies(5, mock(ActivitySummary.class));
        when(dashboard.summaryFor(athlete)).thenReturn(new DashboardSummary(0, null, List.of(),
                fiveOld, List.of(),
                DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none()));

        Map<String, Object> context = new CoachTools(activities, dashboard, mock(MemoryService.class),
                mock(WorkoutSessionRepository.class), mock(AthleteClock.class))
                .getWeeklyPlanContext(new ToolContext(Map.of(CoachTools.USER_ID_KEY, athlete)));

        assertThat(context.get("sessionsLast7Days")).isEqualTo(9);
    }
}
