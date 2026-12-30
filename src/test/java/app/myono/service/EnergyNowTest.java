package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.dto.AthleteProfile;
import app.myono.dto.DailyEnergy;
import app.myono.dto.InstantEnergy.State;
import app.myono.dto.NutritionDay;
import app.myono.dto.NutritionHistoryDay;
import app.myono.model.LookStyle;

/** The condition reads the same «Energia istantanea» the Home draws (30/12). */
class EnergyNowTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate DAY = LocalDate.of(2026, 12, 30);

    private final NutritionService meals = mock(NutritionService.class);
    private final DailyEnergyService burned = mock(DailyEnergyService.class);
    private final UserService users = mock(UserService.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final EnergyNow energy = new EnergyNow(meals, burned, users, clock);

    private State after(int eatenYesterday) {
        AthleteProfile profile = new AthleteProfile("Tester", "tester@example.com", LocalDate.of(1990, 1, 1), new BigDecimal("80"),
                new BigDecimal("180"), null, null, null, null, null, null, null, null, null, null, null, LookStyle.BENTO, false);
        when(users.findProfile(ATHLETE)).thenReturn(Optional.of(profile));
        when(clock.now(any(AthleteProfile.class))).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), DAY, LocalTime.of(8, 0)));
        when(burned.today(eq(ATHLETE), any())).thenReturn(new DailyEnergy(0, true, 300, DailyEnergy.Scope.DAY, false));
        when(burned.yesterday(eq(ATHLETE), any())).thenReturn(new DailyEnergy(400, true, 2000, DailyEnergy.Scope.DAY, false));
        when(meals.lastTwoDays(ATHLETE, profile)).thenReturn(new NutritionService.TwoDays(
                new NutritionDay(DAY, List.of(), new NutritionDay.Targets(null, null, null, null, false, false)),
                new NutritionHistoryDay(DAY.minusDays(1), eatenYesterday, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 3)));
        return energy.of(ATHLETE);
    }

    @Test
    @DisplayName("yesterday's meals against yesterday's burning: enough, and far too little")
    void theSameSum() {
        assertThat(after(2800)).isEqualTo(State.READY);
        assertThat(after(1200)).isEqualTo(State.EMPTY);
    }

    @Test
    @DisplayName("an account that is gone has no energy")
    void noAccount() {
        when(users.findProfile(ATHLETE)).thenReturn(Optional.empty());
        assertThat(energy.of(ATHLETE)).isNull();
    }
}
