package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;

/**
 * «Il piano non torna» dice i km solo se mancano (02/11). Con i km della seduta chiave ripresi tutti sui lenti, il riquadro
 * scriveva «senza, arrivi a 28,5 km, e il piano ne chiede 28,5»: visto nel browser con la settimana dello screenshot di Luca.
 */
class TheConflictSaysKilometresOnlyWhenTheyAreMissingTest {

    private static String why(String asks, String without) {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        WeekRearranger.Session key = new WeekRearranger.Session(UUID.randomUUID(), SportType.RUNNING, SessionKind.QUALITY,
                LocalDate.of(2026, 11, 3), new BigDecimal("8"), true);
        return PlanReconciliation.conflict(key, new BigDecimal(asks), new BigDecimal(without),
                List.of(new PlanReconciliation.Solution(PlanReconciliation.Kind.ACCEPT, null, null, null, null)), messages,
                Locale.ITALIAN).why();
    }

    @Test
    @DisplayName("i km mancano: si dicono; ripresi tutti: la frase senza numeri")
    void onlyWhenTheyAreMissing() {
        assertThat(why("28.5", "20.5")).contains("arrivi a 20,5 km, e il piano ne chiede 28,5");
        assertThat(why("28.5", "28.5")).doesNotContain("km").contains("la settimana resta più leggera");
    }
}
