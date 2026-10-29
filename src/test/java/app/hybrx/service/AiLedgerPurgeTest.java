package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.repository.AiCallRepository;
import app.hybrx.repository.UserActivitySummaryRepository;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The AI ledger is pruned, in slices, with a ceiling on the work per night.
 *
 * <p>Why this job exists at all: every billed call writes a row, and before every billed call the
 * budget guard counts the rows the whole platform wrote in the last 24 hours. Nothing ever removed
 * them, so that count read a table that only grew — the admission check on the hot path got slower
 * for the life of the deployment, and fastest exactly as the user base grew.
 *
 * <p>The three properties worth pinning are the ones that keep the cure from being worse than the
 * disease: it deletes in bounded slices rather than one long transaction, it stops as soon as a
 * slice comes back short, and it has a hard ceiling so a months-old backlog cannot turn one night's
 * housekeeping into hours of it.
 */
class AiLedgerPurgeTest {

    private AiCallRepository aiCalls;
    private NightlyJobs jobs;

    @BeforeEach
    void setUp() {
        aiCalls = mock(AiCallRepository.class);
        jobs = new NightlyJobs(
                mock(UserActivitySummaryRepository.class), mock(DashboardService.class),
                mock(PlannedSessionService.class), mock(WeightLogService.class),
                mock(DailyCheckInService.class), mock(NutritionService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(MemoryService.class),
                mock(CoachClient.class), mock(ChatCompactionService.class),
                mock(AthleteLanguage.class), mock(HabitSentences.class), mock(AiMetrics.class),
                mock(TrainingHistoryService.class), mock(AthleteClock.class), aiCalls,
                mock(app.hybrx.repository.RememberedDeviceRepository.class), mock(app.hybrx.repository.MorningCheckRepository.class), 30);
    }

    @Test
    @DisplayName("a short slice ends the run: nothing left to remove, no more statements")
    void itStopsWhenTheBacklogIsGone() {
        when(aiCalls.deleteOlderThan(any(Instant.class), anyInt())).thenReturn(3);

        jobs.purgeOldAiCalls();

        verify(aiCalls, times(1)).deleteOlderThan(any(Instant.class), anyInt());
    }

    @Test
    @DisplayName("nothing to remove costs exactly one statement")
    void anEmptyBacklogIsOneStatement() {
        when(aiCalls.deleteOlderThan(any(Instant.class), anyInt())).thenReturn(0);

        jobs.purgeOldAiCalls();

        verify(aiCalls, times(1)).deleteOlderThan(any(Instant.class), anyInt());
    }

    @Test
    @DisplayName("a backlog that never ends is still bounded per night")
    void aLongBacklogIsCapped() {
        // Every slice comes back full, which is what a months-old backlog looks like.
        ArgumentCaptor<Integer> slice = ArgumentCaptor.forClass(Integer.class);
        when(aiCalls.deleteOlderThan(any(Instant.class), anyInt()))
                .thenAnswer(call -> call.getArgument(1));

        jobs.purgeOldAiCalls();

        verify(aiCalls, atLeastOnce()).deleteOlderThan(any(Instant.class), slice.capture());
        assertThat(slice.getAllValues())
                .as("bounded number of statements, so the job cannot run all night")
                .hasSizeLessThanOrEqualTo(app.hybrx.util.SlicedPurge.MAX_PASSES);
        assertThat(slice.getValue())
                .as("and each statement deletes a bounded number of rows")
                .isPositive()
                .isLessThanOrEqualTo(50_000);
    }

    /**
     * Scan S-044: four slices of 5,000 were the whole night, and past about a thousand active
     * athletes a day's rows outgrew them - the ninety days stopped being true without anything but a
     * fixed "Purged 20000" to say so. A backlog of a few days now goes in one night.
     */
    @Test
    @DisplayName("a backlog bigger than four slices is cleared in one night")
    void aBacklogBeyondTheOldCeilingIsCleared() {
        java.util.concurrent.atomic.AtomicInteger left = new java.util.concurrent.atomic.AtomicInteger(62_000);
        when(aiCalls.deleteOlderThan(any(Instant.class), anyInt())).thenAnswer(call -> {
            int slice = call.getArgument(1);
            int gone = Math.min(slice, left.get());
            left.addAndGet(-gone);
            return gone;
        });

        jobs.purgeOldAiCalls();

        assertThat(left.get()).isZero();
    }

    @Test
    @DisplayName("the cut-off is in the past, never now")
    void theCutOffIsHistoric() {
        when(aiCalls.deleteOlderThan(any(Instant.class), anyInt())).thenReturn(0);
        ArgumentCaptor<Instant> before = ArgumentCaptor.forClass(Instant.class);

        jobs.purgeOldAiCalls();

        verify(aiCalls).deleteOlderThan(before.capture(), anyInt());
        assertThat(before.getValue())
                .as("a cut-off at or after now would delete the ledger the caps are counted from")
                .isBefore(Instant.now().minusSeconds(60L * 60 * 24 * 30));
    }

    @Test
    @DisplayName("purging touches no model and spends no budget")
    void itIsHousekeepingOnly() {
        when(aiCalls.deleteOlderThan(any(Instant.class), anyInt())).thenReturn(0);

        jobs.purgeOldAiCalls();

        verify(aiCalls, never()).save(any());
    }
}
