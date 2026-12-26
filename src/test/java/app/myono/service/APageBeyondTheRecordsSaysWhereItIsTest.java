package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import app.myono.dto.PersonalRecord;
import app.myono.model.RecordArea;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.AthleteInjuryRepository;
import app.myono.repository.AthleteRecordRepository;
import app.myono.repository.GymRecordRepository;
import app.myono.repository.HiddenRecordRepository;

/**
 * Una pagina dei record oltre l'ultima mostra la prima, e dice di essere la prima (scan, giro 5).
 *
 * <p>Tornava alle prime righe ma portava il numero chiesto: il pager diceva «pagina 10.000», offriva
 * «Precedenti» verso la 9.999 e non «Successivi», e dalla prima pagina non si arrivava alla seconda
 * senza toccare l'indirizzo.
 */
class APageBeyondTheRecordsSaysWhereItIsTest {

    @Test
    void theFirstPageIsCalledTheFirst() {
        ActivityQueryRepository activities = mock(ActivityQueryRepository.class);
        LocalDate day = LocalDate.of(2026, 9, 1);
        when(activities.records(any(), any())).thenReturn(List.of(
                new PersonalRecord("5k", 1300, day, PersonalRecord.DETECTED),
                new PersonalRecord("10k", 2700, day, PersonalRecord.DETECTED)));
        HistoryAndRecordsService records = new HistoryAndRecordsService(activities,
                mock(GymRecordRepository.class), mock(AthleteRecordRepository.class),
                mock(AthleteInjuryRepository.class), mock(HiddenRecordRepository.class),
                CatalogLinks.EMPTY_CATALOG, event -> { }, mock(app.myono.repository.ActivityRepository.class));

        var screen = records.recordsPage(UUID.randomUUID(), ZoneId.of("Europe/Rome"), "run", 10_000);

        assertThat(screen.rows().get(RecordArea.RUN)).hasSize(2);
        assertThat(screen.page()).isZero();
    }
}
