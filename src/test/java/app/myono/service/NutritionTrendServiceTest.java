package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.NutritionTrendView;
import app.myono.dto.NutritionTrendView.Figure;
import app.myono.dto.PhoneHistoryView.Range;
import app.myono.dto.PhoneHistoryView.Unit;
import app.myono.repository.NutritionHistoryRepository;

/**
 * Le finestre dello storico dell'alimentazione: le stesse del telefono, con oggi fuori perché è in corso (30/10).
 */
class NutritionTrendServiceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Venerdì 30 ottobre. */
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 30);

    private final NutritionHistoryRepository history = mock(NutritionHistoryRepository.class);
    private final NutritionTrendService trends = new NutritionTrendService(history, org.mockito.Mockito.mock(app.myono.repository.NutritionDayBalances.class));

    @Test
    @DisplayName("S: da venerdì scorso a ieri, un punto al giorno; oggi resta fuori")
    void theWeek() {
        NutritionTrendView week = trends.of(ATHLETE, TODAY, Figure.MACRO, Range.WEEK);

        verify(history).points(ATHLETE, TODAY.minusDays(7), TODAY, Unit.DAY);
        assertThat(week.slotFrom()).isEqualTo(TODAY.minusDays(7));
        assertThat(week.slotTo()).isEqualTo(TODAY.minusDays(1));
    }

    @Test
    @DisplayName("M: le quattro settimane da lunedì, questa compresa, a settimane")
    void theMonth() {
        NutritionTrendView month = trends.of(ATHLETE, TODAY, Figure.KCAL, Range.MONTH);

        verify(history).points(ATHLETE, LocalDate.of(2026, 10, 5), TODAY, Unit.WEEK);
        assertThat(month.slotTo()).isEqualTo(LocalDate.of(2026, 10, 26));
        assertThat(month.figure()).isEqualTo(Figure.KCAL);
    }

    @Test
    @DisplayName("All: dal primo pasto, a settimane fino a sei mesi e a mesi oltre; senza pasti, vuoto")
    void everything() {
        LocalDate longAgo = TODAY.minusMonths(9);
        when(history.firstDay(ATHLETE, TODAY)).thenReturn(Optional.of(longAgo));
        when(history.points(eq(ATHLETE), any(), eq(TODAY), any())).thenReturn(List.of(
                new NutritionTrendView.Point(longAgo.withDayOfMonth(1), 12, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE,
                        BigDecimal.ONE)));

        assertThat(trends.of(ATHLETE, TODAY, Figure.MACRO, Range.ALL).unit()).isEqualTo(Unit.MONTH);
        verify(history).points(ATHLETE, longAgo, TODAY, Unit.MONTH);

        when(history.firstDay(ATHLETE, TODAY)).thenReturn(Optional.of(TODAY.minusWeeks(5)));
        assertThat(trends.of(ATHLETE, TODAY, Figure.MACRO, Range.ALL).unit()).isEqualTo(Unit.WEEK);

        when(history.firstDay(ATHLETE, TODAY)).thenReturn(Optional.empty());
        assertThat(trends.of(ATHLETE, TODAY, Figure.MACRO, Range.ALL).hasData()).isFalse();
    }
}
