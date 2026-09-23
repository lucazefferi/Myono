package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.WeightEntry;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.repository.WeightEntryRepository;

/**
 * «In 7 giorni» vuol dire contro una pesata di una o due settimane fa, non di sette.
 *
 * <p><b>Scan S-077.</b> Il confronto prendeva la prima pesata prima del settimo giorno, in una
 * lettura di sessanta: chi si era pesato l'ultima volta sette settimane fa si sentiva dire, sulla
 * pagina e dal coach, cosa aveva fatto «negli ultimi 7 giorni».
 */
class AWeekIsAWeekTest {

    private final UUID athlete = UUID.randomUUID();
    private final LocalDate today = LocalDate.of(2026, 9, 23);

    private WeightLogService serviceWith(WeightEntry... newestFirst) {
        WeightEntryRepository entries = mock(WeightEntryRepository.class);
        when(entries.findByKeyUserIdAndKeyWeighedOnGreaterThanEqualOrderByKeyWeighedOnDesc(eq(athlete), any()))
                .thenReturn(List.of(newestFirst));
        UserAccountRepository users = mock(UserAccountRepository.class);
        when(users.findById(athlete)).thenReturn(Optional.empty());
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(athlete)).thenReturn(today);
        return new WeightLogService(entries, users, clock);
    }

    private WeightEntry on(int daysAgo, String kg) {
        return new WeightEntry(athlete, today.minusDays(daysAgo), new BigDecimal(kg));
    }

    @Test
    @DisplayName("una pesata di cinquanta giorni fa non è la settimana, ed è ancora il mese")
    void anOldReadingIsNotTheWeek() {
        var trend = serviceWith(on(0, "80.0"), on(50, "83.0")).trendFor(athlete);

        assertThat(trend.overWeek()).as("nessuna pesata fra 7 e 14 giorni fa").isNull();
        assertThat(trend.overMonth()).isEqualByComparingTo("-3.0");
    }

    @Test
    @DisplayName("una pesata di dieci giorni fa è la settimana")
    void aReadingTenDaysAgoIsTheWeek() {
        var trend = serviceWith(on(0, "80.0"), on(10, "80.6")).trendFor(athlete);

        assertThat(trend.overWeek()).isEqualByComparingTo("-0.6");
    }
}
