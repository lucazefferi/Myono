package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;

/**
 * Il fuso di un atleta si legge dal database una volta al minuto, non una volta per riquadro.
 *
 * <p><b>Scan S-042.</b> Una resa della home chiedeva il fuso alla riga {@code users} una ventina di
 * volte - uno per riquadro, per coach, per striscia - su 60-90 query in tutto. E quando il browser
 * riporta un fuso nuovo, quello vecchio si dimentica subito.
 */
class TheZoneIsReadOncePerMinuteTest {

    @Test
    @DisplayName("venti richieste del fuso sono una lettura; un fuso nuovo si rilegge")
    void theZoneIsReadOnceAndForgottenWhenItChanges() {
        UUID athlete = UUID.randomUUID();
        UserAccount account = new UserAccount(athlete, "a@b.c", "x", "A", Instant.now());
        account.setTimeZone("Europe/Rome");
        UserAccountRepository users = mock(UserAccountRepository.class);
        when(users.findById(athlete)).thenReturn(Optional.of(account));
        AthleteClock clock = new AthleteClock(users, "Europe/Rome");

        for (int box = 0; box < 20; box++) {
            clock.today(athlete);
        }
        verify(users, times(1)).findById(athlete);

        clock.rememberZone(athlete, "America/New_York");

        assertThat(clock.zoneOf(athlete)).isEqualTo(ZoneId.of("America/New_York"));
    }
}
