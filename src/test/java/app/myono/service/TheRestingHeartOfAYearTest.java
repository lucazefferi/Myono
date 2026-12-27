package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PhoneHistoryView.Point;
import app.myono.dto.PhoneHistoryView.Unit;
import app.myono.model.PhoneFigure;
import app.myono.repository.HealthHeartRepository;
import app.myono.repository.HealthSleepRepository;
import app.myono.repository.PhoneHistoryRepository;

/** The resting heart rate of «Il tuo 2026» (27/12): the months of that year alone, and nothing while the reading is off. */
class TheRestingHeartOfAYearTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final PhoneHistoryRepository repository = mock(PhoneHistoryRepository.class);

    private PhoneHistoryService service(boolean enabled) {
        return new PhoneHistoryService(repository, mock(HealthHeartRepository.class), mock(HealthSleepRepository.class),
                enabled);
    }

    @Test
    @DisplayName("i mesi dal primo gennaio al primo gennaio dopo, escluso")
    void theMonthsOfThatYear() {
        List<Point> months = List.of(new Point(LocalDate.of(2027, 2, 1), 20, new BigDecimal("58"), null),
                new Point(LocalDate.of(2027, 3, 1), 31, new BigDecimal("55"), null));
        when(repository.points(ATHLETE, PhoneFigure.RESTING, LocalDate.of(2027, 1, 1), LocalDate.of(2028, 1, 1),
                Unit.MONTH)).thenReturn(months);

        assertThat(service(true).restingByMonth(ATHLETE, 2027)).isEqualTo(months);
    }

    @Test
    @DisplayName("con la lettura dal telefono spenta non si legge e non si dice niente")
    void nothingWhileTheReadingIsOff() {
        assertThat(service(false).restingByMonth(ATHLETE, 2027)).isEmpty();
        verifyNoInteractions(repository);
    }
}
