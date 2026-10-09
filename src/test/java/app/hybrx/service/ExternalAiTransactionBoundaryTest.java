package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.dto.GymBrief;
import app.hybrx.dto.GymNeeds;
import app.hybrx.model.GymFocus;
import app.hybrx.model.GymSplit;

/**
 * External model calls wait on a network we do not control. They must not inherit a database
 * transaction from their public entry point, otherwise one slow provider response can reserve one
 * Hikari connection for seconds and turn AI latency into an application-wide database outage.
 *
 * <p>This does not remove rollback from the workflow. Durable database phases still run in short
 * transactions; only the network wait sits between them. In particular, finishing a workout commits
 * the workout before asking the provider, while caching the AI summary is a separate transaction.
 * The gym schedule writers follow the same rule. (Until 09/10 the coach's proposed week did too, and its
 * replacement of the old proposal was the atomic phase: it left with the proposed week, L7.)
 */
class ExternalAiTransactionBoundaryTest {

    @Test
    void chatAndGymProviderEntryPointsAreNotTransactional() throws Exception {
        assertNotTransactional(ChatService.class.getMethod(
                "ask", UUID.class, UUID.class, String.class, List.class, String.class));
        assertNotTransactional(WorkoutSessionService.class.getMethod(
                "requestExerciseFeedback", UUID.class, UUID.class, UUID.class));
        assertNotTransactional(WorkoutSessionService.class.getMethod(
                "finish", UUID.class, UUID.class));
    }

    @Test
    void gymWorkflowKeepsExplicitShortTransactionsAroundTheNetworkBoundary() throws Exception {
        assertThat(WorkoutSessionService.class.getDeclaredField("transactions").getType())
                .as("gym DB phases keep rollback through an explicit short TransactionTemplate")
                .isEqualTo(TransactionTemplate.class);
    }

    @Test
    void gymScheduleProviderEntryPointsAreNotTransactional() throws Exception {
        assertNotTransactional(GymPlanWriter.class.getMethod(
                "write", UUID.class, UUID.class, int.class, GymSplit.class, GymFocus.class));
        assertNotTransactional(GymPlanWriter.class.getMethod(
                "draft", UUID.class, int.class, GymSplit.class, GymFocus.class));
        assertNotTransactional(GymPlanFromCatalog.class.getMethod(
                "draft", UUID.class, GymBrief.class, GymNeeds.class, List.class));
    }

    private static void assertNotTransactional(Method method) {
        assertThat(method.isAnnotationPresent(Transactional.class))
                .as("%s.%s must not keep a DB transaction open around an external AI call",
                        method.getDeclaringClass().getSimpleName(), method.getName())
                .isFalse();
    }
}
