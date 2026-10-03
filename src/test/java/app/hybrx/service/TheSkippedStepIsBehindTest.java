package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.OnboardingStep;
import app.hybrx.model.UserAccount;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.repository.UserDisciplineRepository;
import app.hybrx.repository.UserGoalRepository;
import app.hybrx.service.strava.StravaProperties;
import app.hybrx.service.strava.StravaSyncService;

/**
 * «Saltato» detto dal servizio vero (verifica delle prove del taglio 10, O6). Le pagine delle prove ricopiavano la
 * regola ({@code !essentials && step.ordinal() < current.ordinal()}), quindi le prove delle barre provavano la
 * copia, e una mutazione del servizio - anche la schermata corrente «saltata» - restava verde su tutta la suite.
 * Ora la regola sta in {@link OnboardingService.StepState#on}, che le pagine chiedono, e qui la si guarda da
 * {@link OnboardingService#progress}: un'atleta appena iscritta, sulla schermata degli sport.
 */
class TheSkippedStepIsBehindTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    @Test
    @DisplayName("saltato: prima della schermata e senza risposta; la schermata corrente e le successive no")
    void skippedIsBehindTheCurrentScreen() {
        UserAccountRepository users = mock(UserAccountRepository.class);
        UserDisciplineRepository disciplines = mock(UserDisciplineRepository.class);
        when(disciplines.findFor(any())).thenReturn(List.of());
        UserGoalRepository goals = mock(UserGoalRepository.class);
        when(goals.findFor(any())).thenReturn(List.of());
        MemoryService memory = mock(MemoryService.class);
        when(memory.listAll(any())).thenReturn(List.of());
        PlannedSessionService planned = mock(PlannedSessionService.class);
        when(planned.weekAhead(any())).thenReturn(app.hybrx.dto.OpenSessions.none());
        PlanProposalService proposals = mock(PlanProposalService.class);
        when(proposals.current(any())).thenReturn(Optional.empty());
        OnboardingService onboarding = new OnboardingService(users, disciplines, goals,
                mock(TrainingHistoryService.class), mock(TrainingPlanService.class), mock(ProfilePhotoService.class),
                mock(StravaSyncService.class), new StravaProperties(null, null, null, null, null), proposals,
                planned, memory);
        when(users.findById(ATHLETE)).thenReturn(Optional.of(
                new UserAccount(ATHLETE, "a@example.com", "hash", "Giulia", Instant.now())));

        Map<OnboardingStep, Boolean> skipped = onboarding.progress(ATHLETE, OnboardingStep.SPORTS).stream()
                .collect(Collectors.toMap(OnboardingService.StepState::step, OnboardingService.StepState::skipped));
        assertThat(skipped.get(OnboardingStep.BODY)).isTrue();
        assertThat(skipped.get(OnboardingStep.SHAPE)).isTrue();
        assertThat(skipped.get(OnboardingStep.SPORTS)).as("la schermata corrente non è saltata").isFalse();
        assertThat(skipped.get(OnboardingStep.GOALS)).as("una che viene dopo non è saltata").isFalse();
    }
}
