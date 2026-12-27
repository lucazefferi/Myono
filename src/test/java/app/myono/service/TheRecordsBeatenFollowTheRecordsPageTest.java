package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.BeatenLift;
import app.myono.dto.BeatenRecord;
import app.myono.dto.BeatenRun;
import app.myono.dto.GymRecord;
import app.myono.dto.PersonalRecord;
import app.myono.dto.RecordRow;
import app.myono.model.AthleteRecord;
import app.myono.model.HiddenRecord;
import app.myono.model.RecordArea;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.ActivityRepository;
import app.myono.repository.AthleteInjuryRepository;
import app.myono.repository.AthleteRecordRepository;
import app.myono.repository.GymRecordRepository;
import app.myono.repository.HiddenRecordRepository;

/**
 * The records beaten in a year (27/12, «Il tuo 2026») are lines of the records page: what the athlete took away is not
 * told, a better hand-written number wins here too, and one written by hand never counts as beaten.
 */
class TheRecordsBeatenFollowTheRecordsPageTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate DAY = LocalDate.of(2026, 10, 4);
    private static final BeatenRun FIVE_K = new BeatenRun(
            new PersonalRecord("5k", 1392, DAY, PersonalRecord.DETECTED), 1450);
    private static final BeatenLift BENCH = lift("Panca piana", "100", null, "80");
    private static final BeatenLift SQUAT = lift("Squat", "140", null, "130");

    private final ActivityQueryRepository activities = mock(ActivityQueryRepository.class);
    private final GymRecordRepository lifts = mock(GymRecordRepository.class);
    private final AthleteRecordRepository declared = mock(AthleteRecordRepository.class);
    private final HiddenRecordRepository hidden = mock(HiddenRecordRepository.class);
    private final HistoryAndRecordsService service = new HistoryAndRecordsService(activities, lifts, declared,
            mock(AthleteInjuryRepository.class), hidden, CatalogLinks.EMPTY_CATALOG, event -> { },
            mock(ActivityRepository.class));

    private static BeatenLift lift(String exercise, String kg, String catalogId, String was) {
        return new BeatenLift(new GymRecord(exercise, new BigDecimal(kg), DAY, catalogId), new BigDecimal(was));
    }

    private static AthleteRecord byHand(RecordArea area, String label, String value) {
        return new AthleteRecord(ATHLETE, area, label, new BigDecimal(value), DAY);
    }

    private void beatenInTheYear(List<BeatenRun> runs, List<BeatenLift> loads) {
        LocalDate from = LocalDate.of(2026, 1, 1);
        LocalDate to = LocalDate.of(2027, 1, 1);
        when(activities.runsBeaten(ATHLETE, ROME, from, to)).thenReturn(runs);
        when(lifts.liftsBeaten(ATHLETE, ROME, TrainingPlanService.NEW_EXERCISE_NAME, from, to)).thenReturn(loads);
    }

    private List<BeatenRecord> told() {
        return service.recordsBeaten(ATHLETE, ROME, 2026);
    }

    @Test
    @DisplayName("dal guadagno più grande, ognuno con il numero che ha battuto")
    void theLargestGainFirst() {
        beatenInTheYear(List.of(FIVE_K), List.of(SQUAT, BENCH));

        List<BeatenRecord> told = told();

        assertThat(told).extracting(beaten -> beaten.row().name()).containsExactly("Panca piana", "Squat", "5k");
        assertThat(told).extracting(BeatenRecord::was)
                .containsExactly(new BigDecimal("80"), new BigDecimal("130"), new BigDecimal("1450"));
        assertThat(told.get(0).gain()).isCloseTo(0.25, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(told.get(2).gain()).as("58 secondi su 1450").isCloseTo(0.04, org.assertj.core.data.Offset.offset(1e-9));
    }

    @Test
    @DisplayName("ogni riga è quella della pagina dei record")
    void theRowsAreThePages() {
        beatenInTheYear(List.of(FIVE_K), List.of(BENCH));
        when(activities.records(ATHLETE, ROME)).thenReturn(List.of(FIVE_K.record()));
        when(lifts.bestLifts(ATHLETE, ROME, TrainingPlanService.NEW_EXERCISE_NAME)).thenReturn(List.of(BENCH.record()));

        List<RecordRow> page = service.records(ATHLETE, ROME).values().stream().flatMap(List::stream).toList();

        assertThat(told()).extracting(BeatenRecord::row).containsExactlyInAnyOrderElementsOf(page);
    }

    @Test
    @DisplayName("un record tolto dalla pagina non si racconta")
    void aHiddenLineIsNotTold() {
        beatenInTheYear(List.of(FIVE_K), List.of(BENCH, SQUAT));
        when(hidden.findByUserId(ATHLETE)).thenReturn(List.of(new HiddenRecord(ATHLETE, RecordArea.RUN, "5k"),
                new HiddenRecord(ATHLETE, RecordArea.GYM, "PANCA PIANA ")));

        assertThat(told()).extracting(beaten -> beaten.row().name()).containsExactly("Squat");
    }

    @Test
    @DisplayName("un numero scritto a mano e migliore toglie la riga, uno peggiore la lascia")
    void aBetterHandWrittenNumberWins() {
        beatenInTheYear(List.of(FIVE_K), List.of(BENCH, SQUAT));
        when(declared.findByUserIdOrderByAreaAscLabelAsc(ATHLETE)).thenReturn(List.of(
                byHand(RecordArea.RUN, "5k", "1300"), byHand(RecordArea.GYM, "panca piana", "110"),
                byHand(RecordArea.GYM, "squat", "120")));

        assertThat(told()).singleElement().satisfies(beaten -> {
            assertThat(beaten.row().name()).isEqualTo("Squat");
            assertThat(beaten.row().minePassed()).isTrue();
            assertThat(beaten.was()).as("quello battuto è il carico di prima, non quello scritto").isEqualByComparingTo("130");
        });
    }

    @Test
    @DisplayName("un record scritto a mano nell'anno non è un record battuto")
    void aHandWrittenRecordIsNotBeaten() {
        beatenInTheYear(List.of(), List.of());
        when(declared.findByUserIdOrderByAreaAscLabelAsc(ATHLETE)).thenReturn(List.of(
                byHand(RecordArea.RUN, "10k", "2400"), byHand(RecordArea.GYM, "Stacco", "180")));

        assertThat(told()).isEmpty();
    }

    @Test
    @DisplayName("pareggiare un record scritto a mano di un giorno prima non è batterlo; dello stesso giorno è lo stesso record")
    void aTieWithAnOlderHandWrittenRecordIsNotBeaten() {
        beatenInTheYear(List.of(FIVE_K), List.of(BENCH, SQUAT));
        when(declared.findByUserIdOrderByAreaAscLabelAsc(ATHLETE)).thenReturn(List.of(
                new AthleteRecord(ATHLETE, RecordArea.RUN, "5k", new BigDecimal("1392"), DAY.minusYears(2)),
                new AthleteRecord(ATHLETE, RecordArea.GYM, "Panca piana", new BigDecimal("100.00"), DAY.minusYears(2)),
                byHand(RecordArea.GYM, "Squat", "140")));

        assertThat(told()).extracting(beaten -> beaten.row().name()).containsExactly("Squat");
    }

    @Test
    @DisplayName("due esercizi con lo stesso nome tengono ognuno il carico che hanno battuto")
    void twoExercisesWithOneNameKeepTheirOwn() {
        beatenInTheYear(List.of(), List.of(lift("Panca", "100", "Barbell_Bench_Press_-_Medium_Grip", "80"),
                lift("Panca", "60", null, "50")));

        assertThat(told()).extracting(beaten -> beaten.row().value(), BeatenRecord::was).containsExactly(
                org.assertj.core.groups.Tuple.tuple("100 kg", new BigDecimal("80")),
                org.assertj.core.groups.Tuple.tuple("60 kg", new BigDecimal("50")));
    }
}
