package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.GymPlace;

/**
 * Il luogo che arriva dal foglio «Dove ti alleni» (V253, 25/11): uno dei quattro per id, e tutto il resto è «non l'ha
 * detto» - mai {@code GymPlace.fromId}, che per un valore sconosciuto risponde «palestra completa», cioè un luogo che
 * l'atleta non ha scelto, scritto sulla sua riga.
 */
class ThePlaceIsReadFromTheSheetTest {

    @Test
    @DisplayName("un luogo dell'elenco si legge; vuoto, sconosciuto o nullo è «non l'ha detto»")
    void onlyTheFourAreRead() {
        for (GymPlace place : GymPlace.values()) {
            assertThat(UserService.placeOf(place.id())).isEqualTo(place);
            assertThat(UserService.placeOf(" " + place.id() + " ")).isEqualTo(place);
        }
        assertThat(UserService.placeOf("")).isNull();
        assertThat(UserService.placeOf("palestra di casa mia")).isNull();
        assertThat(UserService.placeOf(null)).isNull();
        assertThat(GymPlace.fromId("palestra di casa mia")).as("la ragione per non usarlo").isEqualTo(GymPlace.FULL_GYM);
    }
}
