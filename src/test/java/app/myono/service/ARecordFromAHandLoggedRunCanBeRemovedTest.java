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
import app.myono.model.HiddenRecord;
import app.myono.model.RecordArea;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.AthleteInjuryRepository;
import app.myono.repository.AthleteRecordRepository;
import app.myono.repository.GymRecordRepository;
import app.myono.repository.HiddenRecordRepository;

/**
 * Un record che viene da una corsa scritta a mano si toglie come uno rilevato (scan, giro 4).
 *
 * <p>Il lotto 19 gli ha dato la provenienza «hand» perché la pagina non dicesse «Rilevato» (S-170);
 * ma «hand» è anche quello con cui la riga dice «l'ho scritto io, fra i miei record»: il nascondiglio
 * la saltava, e la X, dopo la conferma, non toglieva niente. Una corsa scritta a mano è un
 * allenamento, con una provenienza sua, e il nascondiglio vale per lei come per ogni numero calcolato.
 */
class ARecordFromAHandLoggedRunCanBeRemovedTest {

    @Test
    void aHiddenRecordFromAManualRunIsGone() {
        UUID athlete = UUID.randomUUID();
        ActivityQueryRepository activities = mock(ActivityQueryRepository.class);
        when(activities.records(any(), any())).thenReturn(List.of(
                new PersonalRecord("10k", 2400, LocalDate.of(2026, 9, 1), PersonalRecord.MANUAL)));
        HiddenRecordRepository hidden = mock(HiddenRecordRepository.class);
        when(hidden.findByUserId(athlete)).thenReturn(List.of(new HiddenRecord(athlete, RecordArea.RUN, "10k")));
        HistoryAndRecordsService records = new HistoryAndRecordsService(activities,
                mock(GymRecordRepository.class), mock(AthleteRecordRepository.class),
                mock(AthleteInjuryRepository.class), hidden, CatalogLinks.EMPTY_CATALOG, event -> { }, mock(app.myono.repository.ActivityRepository.class));

        assertThat(records.records(athlete, ZoneId.of("Europe/Rome")).get(RecordArea.RUN)).isNull();
    }
}
