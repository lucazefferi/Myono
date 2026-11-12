package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DashboardSummary.DayBand;
import app.myono.dto.DashboardSummary.DayEntry;
import app.myono.dto.DashboardSummary.DayPoint;

/**
 * La colonna di un giorno, negli ultimi sette della home, ha il colore delle discipline fatte: una fascia per disciplina,
 * alta quanto il suo sforzo del giorno.
 *
 * <p>Luca, 06/10, con la cattura della home: <i>«Le colonne devono prendere il colore della disciplina»</i>. I km sotto
 * ogni colonna e la legenda erano gia' nel colore della disciplina, la colonna era l'accento per tutti.
 */
class TheColumnWearsTheDisciplineTest {

    private static DayPoint day(DayEntry... entries) {
        return new DayPoint(LocalDate.of(2026, 10, 5), 100, List.of(entries));
    }

    @Test
    @DisplayName("un giorno di sola corsa e' una fascia sola, nel colore della corsa, e piena")
    void oneDisciplineIsTheWholeColumn() {
        assertThat(day(new DayEntry("running", "5,0 km", 1, 300)).bands())
                .containsExactly(new DayBand("vol-c1", "line-100"));
    }

    @Test
    @DisplayName("corsa e palestra sono due fasce, dal fondo nell'ordine in cui sono state fatte, alte quanto il loro sforzo")
    void twoDisciplinesShareTheColumnByEffort() {
        List<DayBand> bands = day(new DayEntry("running", "5,0 km", 1, 300),
                new DayEntry("strength", "45 min", 3, 100)).bands();

        assertThat(bands).containsExactly(new DayBand("vol-c1", "line-75"), new DayBand("vol-c3", "line-25"));
    }

    @Test
    @DisplayName("due corse nello stesso giorno sono una fascia: il colore dice lo sport, non la seduta")
    void theSameDisciplineIsOneBand() {
        List<DayBand> bands = day(new DayEntry("running", "5,0 km", 1, 200),
                new DayEntry("walking", "3,0 km", 0, 200), new DayEntry("running", "3,0 km", 1, 100)).bands();

        assertThat(bands).containsExactly(new DayBand("vol-c1", "line-60"), new DayBand("vol-walking", "line-40"));
    }

    @Test
    @DisplayName("senza sforzo da dividere - un allenamento senza durata - le fasce sono uguali")
    void withoutEffortTheBandsAreEqual() {
        assertThat(day(new DayEntry("running", "5,0 km", 1, 0), new DayEntry("strength", "", 3, 0)).bands())
                .containsExactly(new DayBand("vol-c1", "line-50"), new DayBand("vol-c3", "line-50"));
    }

    @Test
    @DisplayName("un giorno di riposo non ha fasce")
    void aRestDayHasNoBands() {
        assertThat(day().bands()).isEmpty();
    }
}
