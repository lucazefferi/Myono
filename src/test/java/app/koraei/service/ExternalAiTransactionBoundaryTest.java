package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import app.koraei.model.PlanProposal;
import app.koraei.repository.PlanProposalRepository;

/**
 * External model calls wait on a network we do not control. They must not inherit a database
 * transaction from their public entry point, otherwise one slow provider response can reserve one
 * Hikari connection for seconds and turn AI latency into an application-wide database outage.
 *
 * <p>This does not remove rollback from the workflow. Durable database phases still run in short
 * transactions; only the network wait sits between them. In particular, finishing a workout commits
 * the workout before asking the provider, while caching the AI summary is a separate transaction.
 * The training planner follows the same rule: the provider call is outside a transaction, while
 * replacing the old proposal with the new one is still one atomic transactional operation.
 */
class ExternalAiTransactionBoundaryTest {

    @Test
    void chatAndGymProviderEntryPointsAreNotTransactional() throws Exception {
        assertNotTransactional(ChatService.class.getMethod(
                "ask", UUID.class, UUID.class, String.class));
        assertNotTransactional(ChatService.class.getMethod(
                "ask", UUID.class, UUID.class, String.class, List.class));
        assertNotTransactional(WorkoutSessionService.class.getMethod(
                "requestExerciseFeedback", UUID.class, UUID.class, UUID.class));
        assertNotTransactional(WorkoutSessionService.class.getMethod(
                "finish", UUID.class, UUID.class, String.class));
    }

    @Test
    void gymWorkflowKeepsExplicitShortTransactionsAroundTheNetworkBoundary() throws Exception {
        assertThat(WorkoutSessionService.class.getDeclaredField("transactions").getType())
                .as("gym DB phases keep rollback through an explicit short TransactionTemplate")
                .isEqualTo(TransactionTemplate.class);
    }

    @Test
    void trainingPlanProviderEntryPointsAreNotTransactional() throws Exception {
        assertNotTransactional(PlanProposalService.class.getMethod("propose", UUID.class));
        assertNotTransactional(PlanProposalService.class.getMethod(
                "propose", UUID.class, String.class));
    }

    @Test
    void trainingPlanReplacementKeepsDeleteAndSaveInOneTransaction() throws Exception {
        Method replace = PlanProposalRepository.class.getMethod(
                "replaceForUser", UUID.class, PlanProposal.class);
        assertThat(replace.isAnnotationPresent(Transactional.class))
                .as("replacing a proposal must roll back the old delete if the new save fails")
                .isTrue();
    }

    private static void assertNotTransactional(Method method) {
        assertThat(method.isAnnotationPresent(Transactional.class))
                .as("%s.%s must not keep a DB transaction open around an external AI call",
                        method.getDeclaringClass().getSimpleName(), method.getName())
                .isFalse();
    }
}
