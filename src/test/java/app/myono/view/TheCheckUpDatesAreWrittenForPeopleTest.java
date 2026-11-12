package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DailyCheckInTrendView;
import app.myono.dto.DailyCheckInView;
import app.myono.model.SorenessArea;

/**
 * Le date del check-up sono scritte per le persone (taglio 7, D11, 26/09).
 *
 * <p><b>Prima.</b> Sotto ogni grafico «2026-08-28 2026-09-11 2026-09-26», e nel riquadro del punto scelto
 * «2026-09-24 4/5»: {@code DailyCheckInTrendView} passa {@code LocalDate} e la pagina le stampava con
 * {@code toString()}. Anche la tabella per chi legge con lo screen reader.
 *
 * <p><b>Ora.</b> {@code when.formatDate}, nella lingua della richiesta: «28 ago», «24 set».
 */
class TheCheckUpDatesAreWrittenForPeopleTest {

    @Test
    @DisplayName("nessuna data scritta da macchina nella pagina, e le date corte in italiano")
    void theDatesReadLikeDates() {
        CoachPages.CheckUp page = new CoachPages.CheckUp();
        LocalDate end = LocalDate.of(2026, 9, 26);
        List<DailyCheckInView> rows = List.of(
                new DailyCheckInView(LocalDate.of(2026, 9, 24), 4, 2, 3, 2, 4, Set.of(SorenessArea.LEGS), null,
                        Instant.parse("2026-09-24T07:00:00Z")),
                new DailyCheckInView(LocalDate.of(2026, 9, 26), 3, 3, 2, 3, 3, Set.of(), null,
                        Instant.parse("2026-09-26T07:00:00Z")));
        when(page.checkIns.history(eq(CoachPages.ATHLETE), anyInt()))
                .thenReturn(DailyCheckInTrendView.of(30, end, rows));

        String main = CoachPages.render(page.get(Map.of()));

        assertThat(main).doesNotContainPattern("\\d{4}-\\d{2}-\\d{2}");
        assertThat(main).contains("28 ago").contains("26 set").contains("24 set");
    }
}
