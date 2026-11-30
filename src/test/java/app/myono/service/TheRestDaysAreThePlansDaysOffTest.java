package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.repository.WeekAvailabilityRepository;

/**
 * I riposi di una settimana: i giorni «no» dei piani in corso, e sopra di loro un giorno di quella settimana scritto prima.
 * Fino al 30/11 lo scriveva un tocco nel foglio «Riorganizza la settimana» (ADayIsSetInOneTapTest); il tocco non c'è più
 * (Luca: <i>«I tuoi giorni toglilo»</i>), e un giorno scritto prima vale ancora per la sua settimana.
 */
class TheRestDaysAreThePlansDaysOffTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate THIS_MONDAY = LocalDate.of(2026, 10, 26);
    private static final LocalDate NEXT_MONDAY = LocalDate.of(2026, 11, 2);
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 30);

    private final WeekAvailabilityRepository repository = mock(WeekAvailabilityRepository.class);
    private final WeekAvailabilityService service = new WeekAvailabilityService(repository);

    @Test
    @DisplayName("i giorni «no» del piano sono i riposi; un giorno toccato prima del 30/11 non conta più")
    void thePlanAloneSaysTheRestDays() {
        when(repository.planDaysOff(ATHLETE, THIS_MONDAY)).thenReturn(List.of("SATURDAY,SUNDAY", "WEDNESDAY"));
        assertThat(service.week(ATHLETE, THIS_MONDAY).restDays())
                .as("i giorni «no» di tutti i piani in corso").containsExactlyInAnyOrder(DayOfWeek.WEDNESDAY,
                        DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);

        when(repository.read(ATHLETE, THIS_MONDAY)).thenReturn(Optional.of(new WeekAvailabilityRepository.Stored(false,
                Map.of(DayOfWeek.SUNDAY, true, DayOfWeek.MONDAY, false))));
        var week = service.week(ATHLETE, THIS_MONDAY);
        // Revisione del 30/11: i bottoni dei giorni non ci sono più, e un giorno tolto prima non si riapriva con niente.
        assertThat(week.restDays()).as("i giorni toccati non si leggono: decidono i piani")
                .containsExactlyInAnyOrder(DayOfWeek.WEDNESDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
        assertThat(service.week(ATHLETE, NEXT_MONDAY).restDays()).as("la settimana dopo non la vede").isEmpty();
    }

    @Test
    @DisplayName("«Applica» sistema solo questa settimana e la prossima")
    void onlyTheTwoWeeksOfTheSheet() {
        assertThat(WeekAvailabilityService.settable(THIS_MONDAY, TODAY)).isTrue();
        assertThat(WeekAvailabilityService.settable(NEXT_MONDAY, TODAY)).isTrue();
        assertThat(WeekAvailabilityService.settable(THIS_MONDAY.minusWeeks(1), TODAY)).isFalse();
        assertThat(WeekAvailabilityService.settable(NEXT_MONDAY.plusWeeks(1), TODAY)).isFalse();
    }
}
