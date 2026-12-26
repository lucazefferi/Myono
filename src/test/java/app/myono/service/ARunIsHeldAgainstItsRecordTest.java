package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PersonalRecord;
import app.myono.model.Activity;
import app.myono.model.RunDistance;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.ActivityRepository;
import app.myono.repository.AthleteInjuryRepository;
import app.myono.repository.AthleteRecordRepository;
import app.myono.repository.GymRecordRepository;
import app.myono.repository.HiddenRecordRepository;

/**
 * A run against the record on its distance (26/12, a 5 km test in 25:12 judged without the 23:12 of September:
 * <i>«dovrebbe vedere che sono calato, dovrebbe dirmelo»</i>). The record is the one the records page shows, and the run's
 * time is its total time, the measure of that page.
 */
class ARunIsHeldAgainstItsRecordTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Test
    @DisplayName("un 5 km in 25:12 contro il record di 23:12 del 27 settembre")
    void aFiveKIsHeldAgainstTheFiveKRecord() {
        Activity test = run("RUNNING", 5000, 1512);

        assertThat(service(test).againstTheRecord(ATHLETE, ROME, test.getId())).contains(
                new HistoryAndRecordsService.AgainstTheRecord(RunDistance.FIVE_K, 1512, 1392, LocalDate.of(2026, 9, 27)));
    }

    @Test
    @DisplayName("una corsa di 7 km non ha un record con cui confrontarsi, e un trail nemmeno")
    void offTheDistancesThereIsNone() {
        Activity seven = run("RUNNING", 7000, 2100);
        Activity trail = run("TRAIL", 5000, 1900);

        assertThat(service(seven).againstTheRecord(ATHLETE, ROME, seven.getId())).isEmpty();
        assertThat(service(trail).againstTheRecord(ATHLETE, ROME, trail.getId())).isEmpty();
    }

    @Test
    @DisplayName("le fasce di metri sono quelle della query dei record")
    void theRangesAreTheQuerys() {
        assertThat(RunDistance.ofMetres(4950)).isEqualTo(RunDistance.FIVE_K);
        assertThat(RunDistance.ofMetres(5500)).isEqualTo(RunDistance.FIVE_K);
        assertThat(RunDistance.ofMetres(5501)).isNull();
        assertThat(RunDistance.ofMetres(21097)).isEqualTo(RunDistance.HALF);
    }

    private static Activity run(String sport, int metres, int seconds) {
        Activity run = new Activity(UUID.randomUUID(), ATHLETE, Instant.parse("2026-12-26T15:53:00Z"), sport);
        run.setDistanceMeters(BigDecimal.valueOf(metres));
        run.setDurationSeconds(seconds);
        return run;
    }

    private static HistoryAndRecordsService service(Activity run) {
        ActivityQueryRepository activities = mock(ActivityQueryRepository.class);
        when(activities.records(any(), any())).thenReturn(List.of(
                new PersonalRecord("1k", 253, LocalDate.of(2026, 9, 27), PersonalRecord.DETECTED),
                new PersonalRecord("5k", 1392, LocalDate.of(2026, 9, 27), PersonalRecord.DETECTED)));
        ActivityRepository rows = mock(ActivityRepository.class);
        when(rows.findByIdAndUserId(run.getId(), ATHLETE)).thenReturn(Optional.of(run));
        HistoryAndRecordsService records = new HistoryAndRecordsService(activities, mock(GymRecordRepository.class),
                mock(AthleteRecordRepository.class), mock(AthleteInjuryRepository.class),
                mock(HiddenRecordRepository.class), CatalogLinks.EMPTY_CATALOG, event -> { }, rows);
        return records;
    }
}
