package app.myono.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.ZoneId;
import java.util.Optional;

import app.myono.dto.AthleteProfile;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AiBudgetGuard;
import app.myono.service.AthleteClock;

/**
 * Il {@link LayoutModel} vero, con gli advice veri e i loro collaboratori finti: per le prove che montano
 * {@code GlobalMvcExceptionHandler} a mano (taglio 9, D1, 27/09).
 */
public final class LayoutModels {

    private LayoutModels() {
    }

    /** Nessuno ha fatto l'accesso: i valori di partenza. */
    public static LayoutModel anonymous() {
        return of((AthleteProfile) null, null);
    }

    /**
     * Un'atleta con questo profilo e questo nome nel principal; il profilo può essere {@code null}
     * (non si legge) e il principal pure.
     */
    public static LayoutModel of(AthleteProfile profile, CurrentUser principal) {
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.profile()).thenReturn(Optional.ofNullable(profile));
        return of(athlete, principal);
    }

    /** Lo stesso, con un {@link CurrentAthlete} già istruito (per esempio uno che lancia). */
    public static LayoutModel of(CurrentAthlete athlete, CurrentUser principal) {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(any(AthleteProfile.class))).thenReturn(ZoneId.of("Europe/Rome"));
        when(clock.zoneOf((AthleteProfile) null)).thenReturn(ZoneId.of("Europe/Rome"));
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.find()).thenReturn(Optional.ofNullable(principal));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        return new LayoutModel(new ThemeAdvice(athlete, clock),
                new ProfileSetupAdvice(athlete, messages()), new AiAllowanceAdvice(current, budget,
                        mock(app.myono.service.AiSpendMeter.class), athlete, app.myono.security.AdminAccounts.none()),
                new NativeAppAdvice(""), new SupportContactAdvice("", "info@myono.it"), current,
                new AdminPagesAdvice(current, app.myono.security.AdminAccounts.none()));
    }

    /** I due pacchetti veri, come li legge l'applicazione. */
    private static org.springframework.context.MessageSource messages() {
        var messages = new org.springframework.context.support.ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        return messages;
    }
}
