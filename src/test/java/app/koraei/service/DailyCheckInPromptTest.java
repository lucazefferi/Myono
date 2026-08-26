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
                Set.of(SorenessArea.LEGS, SorenessArea.CALVES), Instant.EPOCH);

        String context = prompt.dailyCheckIn(checkIn);

        assertThat(context)
                .contains("subjective self-report; context, not diagnosis or load score")
                .contains("Sleep quality: 4/5 (higher is better)")
                .contains("General fatigue: 5/5 (higher is worse)")
                .contains("Muscle soreness / DOMS: 3/5 (higher is worse)")
                .contains("DOMS areas: calves, legs")
                .contains("Stress: 2/5 (higher is worse)")
                .contains("Motivation: 4/5 (higher is better)")
                .doesNotContain("readiness score:");
    }

    @Test
    @DisplayName("an absent check-in is named instead of guessed")
    void saysWhenTodayWasNotCompleted() {
        assertThat(prompt.dailyCheckIn(null))
                .contains("Not completed for the athlete's current waking day");
    }
}
