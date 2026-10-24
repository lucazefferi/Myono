package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.SportType;

/**
 * Le pastiglie dello storico (24/10, Luca: «deve essere come la pagina schede, quindi pillole in alto per filtrare»):
 * quali, in che ordine, quale e' accesa e quante righe ha l'elenco.
 */
class HistoryFilterTest {

    private static final Map<SportType, Long> COUNTS = Map.of(SportType.OTHER, 1L, SportType.RUNNING, 12L,
            SportType.STRENGTH, 30L, SportType.SWIMMING, 2L);

    @Test
    @DisplayName("le discipline che lo storico ha, nell'ordine di «Scegli la scheda», «Altro» in fondo")
    void theOrderOfTheChoice() {
        HistoryFilter filter = HistoryFilter.of(COUNTS, null);
        assertThat(filter.chips()).extracting(HistoryFilter.Chip::sport)
                .containsExactly(SportType.STRENGTH, SportType.RUNNING, SportType.SWIMMING, SportType.OTHER);
        assertThat(filter.chips()).extracting(HistoryFilter.Chip::count).containsExactly(30L, 12L, 2L, 1L);
        assertThat(filter.shown()).isTrue();
        assertThat(filter.chosen()).as("«Tutti»").isNull();
        assertThat(filter.all()).isEqualTo(45);
        assertThat(filter.total()).isEqualTo(45);
    }

    @Test
    @DisplayName("una disciplina chiesta accende la sua pastiglia, e l'elenco ha le sue righe")
    void oneDiscipline() {
        HistoryFilter filter = HistoryFilter.of(COUNTS, "RUNNING");
        assertThat(filter.chosen()).isEqualTo(SportType.RUNNING);
        assertThat(filter.chosenId()).isEqualTo("RUNNING");
        assertThat(filter.total()).isEqualTo(12);
        assertThat(filter.all()).as("«Tutti» conta sempre tutto").isEqualTo(45);
    }

    @Test
    @DisplayName("una disciplina che non ha pastiglia e' «Tutti», non una pagina vuota")
    void anUnknownDisciplineIsAll() {
        assertThat(HistoryFilter.of(COUNTS, "CYCLING").chosen()).as("nessuna bici nello storico").isNull();
        assertThat(HistoryFilter.of(COUNTS, "running").chosen()).isNull();
        assertThat(HistoryFilter.of(COUNTS, "x' OR 1=1").chosen()).isNull();
        assertThat(HistoryFilter.of(COUNTS, "").chosenId()).isNull();
    }

    @Test
    @DisplayName("con una disciplina sola, o nessuna, la fila non si disegna")
    void oneDisciplineHasNoRow() {
        assertThat(HistoryFilter.of(Map.of(SportType.STRENGTH, 7L), null).shown()).isFalse();
        assertThat(HistoryFilter.of(Map.of(), null).shown()).isFalse();
        assertThat(HistoryFilter.of(Map.of(), null).total()).isZero();
    }
}
