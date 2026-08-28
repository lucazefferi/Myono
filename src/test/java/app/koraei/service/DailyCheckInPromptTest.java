package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.dto.DailyCheckInView;
import app.koraei.model.SorenessArea;

class DailyCheckInPromptTest {

    private final CoachPrompt prompt = new CoachPrompt();

    @Test
    @DisplayName("every scale states its direction and no composite readiness is invented")
    void keepsSubjectiveSignalsSeparate() {
        DailyCheckInView checkIn = new DailyCheckInView(
                LocalDate.of(2026, 8, 26), 4, 5, 3, 2, 4,
                Set.of(SorenessArea.LEGS, SorenessArea.CALVES),
                "  Le gambe sono pesanti.  ",
                Instant.parse("2026-08-26T06:00:00Z"),
                Instant.parse("2026-08-26T07:00:00Z"));

        String context = prompt.dailyCheckIn(checkIn);

        assertThat(context)
                .contains("subjective self-report; context, not diagnosis or load score")
                .contains("Sleep quality: 4/5 (higher is better)")
                .contains("General fatigue: 5/5 (higher is worse)")
                .contains("Muscle soreness / DOMS: 3/5 (higher is worse)")
                .contains("DOMS areas: calves, legs")
                .contains("Stress: 2/5 (higher is worse)")
                .contains("Motivation: 4/5 (higher is better)")
                .contains("Athlete feedback: Le gambe sono pesanti.")
                .doesNotContain("readiness score:");
    }

    @Test
    @DisplayName("an absent current-day check-up falls back to objective readiness")
    void saysWhenNoCurrentDayCheckUpExists() {
        assertThat(prompt.dailyCheckIn(null))
                .contains("No check-up for the current waking day was supplied")
                .contains("use standard objective readiness");
    }

    @Test
    @DisplayName("the system contract defines the exact safety thresholds and invisible source")
    void checkUpRulesAreExplicit() {
        String system = prompt.systemPrompt().replaceAll("\\s+", " ");

        assertThat(system)
                .contains("stress >= 4, fatigue >= 4")
                .contains("check_in_date matches the current athlete-local waking day")
                .contains("Never infer, reconstruct or carry a check-up into another waking day")
                .contains("Never say that you read a check-up")
                .contains("createdAgeDays is at least 56")
                .contains("By 84 days this question is mandatory")
                .contains("first call searchTrainingMemory in that same turn")
                .contains("delete_user_note only with the matching id");
    }
}
