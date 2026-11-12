package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AvailableWeek;
import app.myono.dto.DayAvailability;
import app.myono.model.SportType;
import app.myono.repository.WeekAvailabilityRepository;

/**
 * «Stile di vita e orari» a sette giorni (Luca, 29/10; docs/lavoro/SETTIMANA-ADATTIVA.md §4): il foglio di un giorno letto dal
 * server, la settimana copiata, e quale settimana si imposta e quando la home lo chiede.
 */
class TheWeekIsSevenDaysTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Giovedì 29 ottobre 2026. */
    private static final LocalDate THURSDAY = LocalDate.of(2026, 10, 29);
    private static final LocalDate THIS_MONDAY = LocalDate.of(2026, 10, 26);

    @Test
    @DisplayName("2 ore con la palestra: salvate; senza ore è un riposo")
    void aDayIsRead() {
        assertThat(DayAvailability.read(DayOfWeek.WEDNESDAY, "120", "STRENGTH"))
                .contains(new DayAvailability(DayOfWeek.WEDNESDAY, 120,
                        SportType.STRENGTH));
        assertThat(DayAvailability.read(DayOfWeek.WEDNESDAY, "", "RUNNING"))
                .contains(DayAvailability.rest(DayOfWeek.WEDNESDAY));
        assertThat(DayAvailability.read(DayOfWeek.WEDNESDAY, "360", ""))
                .get().extracting(DayAvailability::sport).isNull();
    }

    @Test
    @DisplayName("30 minuti, 90, 420, una disciplina che non esiste: rifiutati")
    void theServerRefuses() {
        assertThat(DayAvailability.read(DayOfWeek.MONDAY, "30", null)).isEmpty();
        assertThat(DayAvailability.read(DayOfWeek.MONDAY, "90", null)).as("solo ore intere").isEmpty();
        assertThat(DayAvailability.read(DayOfWeek.MONDAY, "420", null)).as("al più 6 ore").isEmpty();
        assertThat(DayAvailability.read(DayOfWeek.MONDAY, "60", "OTHER")).isEmpty();
        assertThat(DayAvailability.read(DayOfWeek.MONDAY, "un'ora", null)).isEmpty();
    }

    @Test
    @DisplayName("le ore sono intere, da 1 a 6 (Luca, 30/10: «ore solo intere»)")
    void theHours() {
        assertThat(DayAvailability.choices()).containsExactly(60, 120, 180, 240, 300, 360);
    }

    @Test
    @DisplayName("la domenica si imposta la settimana dopo, gli altri giorni questa; mai una passata, al più un mese avanti")
    void whichWeek() {
        assertThat(WeekAvailabilityService.weekToSet(LocalDate.of(2026, 11, 1))).isEqualTo(LocalDate.of(2026, 11, 2));
        assertThat(WeekAvailabilityService.weekToSet(LocalDate.of(2026, 11, 2))).isEqualTo(LocalDate.of(2026, 11, 2));
        assertThat(WeekAvailabilityService.weekToSet(THURSDAY)).isEqualTo(THIS_MONDAY);
        assertThat(WeekAvailabilityService.settable(THIS_MONDAY.minusWeeks(1), THURSDAY)).isFalse();
        assertThat(WeekAvailabilityService.settable(THIS_MONDAY.plusWeeks(4), THURSDAY)).isTrue();
        assertThat(WeekAvailabilityService.settable(THIS_MONDAY.plusWeeks(5), THURSDAY)).isFalse();
        assertThat(WeekAvailabilityService.settable(THIS_MONDAY.plusDays(1), THURSDAY)).isFalse();
    }

    @Test
    @DisplayName("una settimana scritta prima vale come copiata; mai scritta non limita niente")
    void copiedAndNeverSet() {
        WeekAvailabilityRepository repository = mock(WeekAvailabilityRepository.class);
        List<DayAvailability> days = java.util.Arrays.stream(DayOfWeek.values())
                .map(day -> new DayAvailability(day, 60, null)).toList();
        when(repository.inForce(any(), any())).thenReturn(Optional.empty());
        when(repository.inForce(ATHLETE, THIS_MONDAY.plusWeeks(1)))
                .thenReturn(Optional.of(new WeekAvailabilityRepository.Stored(THIS_MONDAY, true, days)));
        WeekAvailabilityService service = new WeekAvailabilityService(repository);

        AvailableWeek next = service.week(ATHLETE, THIS_MONDAY.plusWeeks(1));
        assertThat(next.state()).isEqualTo(AvailableWeek.State.COPIED);
        assertThat(next.copiedFromLastWeek()).isTrue();
        assertThat(next.minutesOn(THIS_MONDAY.plusWeeks(1))).isEqualTo(60);

        AvailableWeek never = service.week(ATHLETE, THIS_MONDAY);
        assertThat(never.state()).isEqualTo(AvailableWeek.State.NEVER_SET);
        assertThat(never.minutesOn(THIS_MONDAY)).as("mai impostata: nessun limite").isNull();
    }

    @Test
    @DisplayName("la home chiede la settimana la domenica e il lunedì, finché non è confermata")
    void theHomeAsksOnSundayAndMonday() {
        WeekAvailabilityRepository repository = mock(WeekAvailabilityRepository.class);
        when(repository.inForce(any(), any())).thenReturn(Optional.empty());
        WeekAvailabilityService service = new WeekAvailabilityService(repository);

        assertThat(service.toAskOnTheHome(ATHLETE, LocalDate.of(2026, 11, 1))).get()
                .extracting(AvailableWeek::monday).isEqualTo(LocalDate.of(2026, 11, 2));
        assertThat(service.toAskOnTheHome(ATHLETE, LocalDate.of(2026, 11, 2))).isPresent();
        assertThat(service.toAskOnTheHome(ATHLETE, THURSDAY)).isEmpty();

        when(repository.inForce(ATHLETE, LocalDate.of(2026, 11, 2))).thenReturn(Optional.of(
                new WeekAvailabilityRepository.Stored(LocalDate.of(2026, 11, 2), true, AvailableWeek.neverSet(
                        LocalDate.of(2026, 11, 2)).days())));
        assertThat(service.toAskOnTheHome(ATHLETE, LocalDate.of(2026, 11, 1))).as("confermata: niente carta").isEmpty();
    }
}
