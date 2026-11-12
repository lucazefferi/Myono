package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.GymRecord;
import app.myono.dto.RecordRow;
import app.myono.model.AthleteRecord;
import app.myono.model.RecordArea;

/**
 * <b>Un record scritto a mano si accoppia con il suo esercizio, non con il suo nome</b> (05/10, lotto 6 del catalogo).
 * «Bench press» scritto a mano e la «Panca piana con bilanciere» spuntata in palestra sono lo stesso esercizio: una riga,
 * con il numero più alto. Il modulo del record ha il menu a tendina, che dà proprio un nome del catalogo; un nome libero
 * resta accoppiato per nome, come prima.
 */
class ARecordByHandMeetsItsExerciseTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final LocalDate DAY = LocalDate.of(2026, 10, 1);

    private static AthleteRecord byHand(String label, String kg) {
        return new AthleteRecord(ATHLETE, RecordArea.GYM, label, new BigDecimal(kg), DAY);
    }

    @Test
    @DisplayName("«Bench press» a mano e la panca spuntata sono una riga, con il numero più alto")
    void oneExerciseIsOneRow() {
        List<RecordRow> rows = HistoryAndRecordsService.gymRows(
                List.of(new GymRecord("Panca piana con bilanciere", new BigDecimal("80"), DAY, BENCH)),
                List.of(byHand("Bench press", "90")), ROME, CATALOG);

        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.isMine()).isTrue();
            assertThat(row.numberForOrder()).isEqualByComparingTo("90");
            assertThat(row.label()).isEqualTo("Panca piana con bilanciere");
        });
    }

    @Test
    @DisplayName("un nome libero si accoppia per nome, e due scritti a mano dello stesso esercizio restano due righe")
    void freeNamesAndTwinsStay() {
        List<RecordRow> rows = HistoryAndRecordsService.gymRows(
                List.of(new GymRecord("Il mio stacco", new BigDecimal("120"), DAY, null)),
                List.of(byHand("il mio stacco", "100"), byHand("Bench press", "90"),
                        byHand("Panca piana con bilanciere", "85")),
                ROME, CATALOG);

        assertThat(rows).hasSize(3);
        assertThat(rows).filteredOn(row -> "Il mio stacco".equals(row.label())).singleElement()
                .satisfies(row -> assertThat(row.hasMine()).isTrue());
    }
}
