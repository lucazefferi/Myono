package app.myono.service;

import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AthleteProfile;
import app.myono.dto.InstantEnergy;

/**
 * «Energia istantanea» for who is not drawing the food card: {@link Condition}, which takes points off when it is low. The
 * same sum as the card of the Home ({@link InstantEnergy#of}), so the two never say different things.
 */
@Component
public class EnergyNow {

    private final NutritionService meals;
    private final DailyEnergyService burned;
    private final UserService users;
    private final AthleteClock clock;

    public EnergyNow(NutritionService meals, DailyEnergyService burned, UserService users, AthleteClock clock) {
        this.meals = meals;
        this.burned = burned;
        this.users = users;
        this.clock = clock;
    }

    /** The state now, or null when there is nothing to set the meals against, or the account is gone. */
    @Transactional(readOnly = true)
    public InstantEnergy.State of(UUID userId) {
        AthleteProfile profile = users.findProfile(userId).orElse(null);
        if (profile == null) {
            return null;
        }
        NutritionService.TwoDays eaten = meals.lastTwoDays(userId, profile);
        InstantEnergy energy = InstantEnergy.of(eaten.today(), eaten.before(), burned.today(userId, profile),
                burned.yesterday(userId, profile), profile, clock.now(profile).moment());
        return energy == null ? null : energy.state();
    }
}
