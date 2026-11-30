package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.repository.WeekAvailabilityRepository;

/**
 * La settimana di sette giorni (Luca, 29/10; docs/lavoro/SETTIMANA-ADATTIVA.md §4): quale settimana si riorganizza e quando la
 * home la chiede. Fino al 13/11 qui c'era anche il foglio di un giorno di «Stile di vita e orari», con le ore: la pagina non c'è
 * più, e un giorno è sì o no ({@code TheRestDaysAreThePlansDaysOffTest}; fino al 30/11 un tocco in «Riorganizza»).
 */
class TheWeekIsSevenDaysTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Giovedì 29 ottobre 2026. */
    private static final LocalDate THURSDAY = LocalDate.of(2026, 10, 29);
    private static final LocalDate THIS_MONDAY = LocalDate.of(2026, 10, 26);

    @Test
    @DisplayName("la domenica si sistema la settimana dopo, gli altri giorni questa; si toccano solo questa e la prossima")
    void whichWeek() {
        assertThat(WeekAvailabilityService.weekToSet(LocalDate.of(2026, 11, 1))).isEqualTo(LocalDate.of(2026, 11, 2));
        assertThat(WeekAvailabilityService.weekToSet(LocalDate.of(2026, 11, 2))).isEqualTo(LocalDate.of(2026, 11, 2));
        assertThat(WeekAvailabilityService.weekToSet(THURSDAY)).isEqualTo(THIS_MONDAY);
        assertThat(WeekAvailabilityService.settable(THIS_MONDAY.minusWeeks(1), THURSDAY)).isFalse();
        assertThat(WeekAvailabilityService.settable(THIS_MONDAY, THURSDAY)).isTrue();
        assertThat(WeekAvailabilityService.settable(THIS_MONDAY.plusWeeks(1), THURSDAY)).isTrue();
        assertThat(WeekAvailabilityService.settable(THIS_MONDAY.plusWeeks(2), THURSDAY))
                .as("le due settimane del foglio, non il mese degli orari").isFalse();
        assertThat(WeekAvailabilityService.settable(THIS_MONDAY.plusDays(1), THURSDAY)).isFalse();
    }

    @Test
    @DisplayName("la home chiede la settimana la domenica e il lunedì, finché non è sistemata in «Riorganizza»")
    void theHomeAsksOnSundayAndMonday() {
        WeekAvailabilityRepository repository = mock(WeekAvailabilityRepository.class);
        WeekAvailabilityService service = new WeekAvailabilityService(repository);

        assertThat(service.toAskOnTheHome(ATHLETE, LocalDate.of(2026, 11, 1))).contains(LocalDate.of(2026, 11, 2));
        assertThat(service.toAskOnTheHome(ATHLETE, LocalDate.of(2026, 11, 2))).isPresent();
        assertThat(service.toAskOnTheHome(ATHLETE, THURSDAY)).isEmpty();

        when(repository.read(ATHLETE, LocalDate.of(2026, 11, 2)))
                .thenReturn(Optional.of(new WeekAvailabilityRepository.Stored(false, Map.of())));
        assertThat(service.toAskOnTheHome(ATHLETE, LocalDate.of(2026, 11, 1))).as("toccata e non sistemata: si chiede")
                .isPresent();
        when(repository.read(ATHLETE, LocalDate.of(2026, 11, 2)))
                .thenReturn(Optional.of(new WeekAvailabilityRepository.Stored(true, Map.of())));
        assertThat(service.toAskOnTheHome(ATHLETE, LocalDate.of(2026, 11, 1))).as("sistemata: niente carta").isEmpty();
    }
}
