package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.GymNeeds;
import app.myono.model.GymExperience;
import app.myono.model.GymFocus;
import app.myono.model.GymPlace;
import app.myono.model.GymSplit;
import app.myono.service.GymSkeleton.Kind;
import app.myono.service.SessionLoads.Shape;

/**
 * <b>Le schede che mancano a un piano completano quelle dell'atleta</b> (Luca, 03/11: <i>«Myono che scrive le schede
 * mancanti deve guardare che tipo di schede hai già (hai Gambe → scrive una parte alta)»</i>).
 *
 * <p>Fino al 03/11 lo scheletro sceglieva le sedute dal loro numero, come nel builder, e accanto a una scheda di gambe
 * spuntata poteva scrivere un total body, o altre gambe (DECISIONI 2026-11-02 (41), «Non fatto»). Le prove guardano lo
 * scheletro ({@link GymSkeleton#of}), che è anche il ripiego senza modello: il modello sceglie gli esercizi dentro le sedute
 * che lo scheletro ha deciso.
 */
class TheMissingCardsCompleteTheAthletesTest {

    private static final List<DayOfWeek> THREE = List.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY);

    private static GymNeeds needs(int count, GymSplit split, Shape... alongside) {
        return new GymNeeds(THREE.subList(0, count), false, split, 60, GymFocus.COACH_DECIDES,
                GymExperience.UNDER_TWO_YEARS, GymPlace.FULL_GYM, Map.of(), null, false, Set.of(), false, false, Set.of(),
                false, Set.of(), Set.of()).alongside(List.of(alongside));
    }

    private static List<Kind> written(int count, Shape... alongside) {
        return GymSkeleton.of(needs(count, GymSplit.COACH_DECIDES, alongside)).stream().map(GymSkeleton.Card::kind)
                .toList();
    }

    @Test
    @DisplayName("ha Gambe: ne manca una → una parte alta; ne mancano due → spinta e tirata; mai altre gambe")
    void besideLegsComesTheUpperBody() {
        assertThat(written(1, Shape.LEGS)).containsExactly(Kind.UPPER);
        assertThat(written(2, Shape.LEGS)).containsExactly(Kind.PUSH, Kind.PULL);
        assertThat(written(3, Shape.LEGS)).as("la terza ricomincia dalla spinta, non dalle gambe")
                .containsExactly(Kind.PUSH, Kind.PULL, Kind.PUSH);
    }

    @Test
    @DisplayName("ha Spinta e Tirata → le gambe; ha Spinta → tirata e gambe")
    void besidePushAndPullComeTheLegs() {
        assertThat(written(1, Shape.PUSH, Shape.PULL)).containsExactly(Kind.LEGS);
        assertThat(written(2, Shape.PUSH)).containsExactly(Kind.PULL, Kind.LEGS);
    }

    @Test
    @DisplayName("ha una parte alta → la parte bassa; ha un total body → le altre varianti del total body")
    void theFamilyOfTheAthletesCards() {
        assertThat(written(1, Shape.UPPER)).containsExactly(Kind.LOWER);
        assertThat(written(2, Shape.UPPER, Shape.LEGS)).containsExactly(Kind.UPPER, Kind.LOWER);
        assertThat(written(2, Shape.FULL)).containsExactly(Kind.FULL_B, Kind.FULL_C);
        assertThat(written(1, Shape.FULL, Shape.LEGS)).as("con un total body, total body").containsExactly(Kind.FULL_B);
    }

    @Test
    @DisplayName("senza schede accanto, o con la divisione scelta dall'atleta, lo scheletro sceglie come prima")
    void withoutCardsNothingChanges() {
        assertThat(written(2)).containsExactly(Kind.FULL_A, Kind.FULL_B);
        assertThat(GymSkeleton.of(needs(2, GymSplit.UPPER_LOWER, Shape.LEGS)).stream().map(GymSkeleton.Card::kind))
                .containsExactly(Kind.UPPER, Kind.LOWER);
    }
}
