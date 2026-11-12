package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.CatalogLinkedBy;
import app.myono.model.ExerciseLoad;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.service.SessionLoads.Intensity;
import app.myono.service.SessionLoads.Region;

/**
 * Cosa carica una seduta (31/10, Luca: «il coach deve sempre leggere tutte le voci incluse nelle schede e identificare i
 * distretti colpiti, anche con esercizi inseriti a mano»): dai muscoli del catalogo, da quello che la lettura del nome ha
 * scritto per un esercizio scritto a mano, e dal tipo per una seduta senza scheda; con le soglie della classe.
 */
class WhatASessionLoadsTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());

    private final TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "Scheda");

    private TrainingPlanExercise exercise(String name, String catalogId, ExerciseLoad read, int sets, String reps) {
        TrainingPlanExercise exercise = plan.addExercise(UUID.randomUUID(), name, null);
        for (int i = 0; i < sets; i++) {
            exercise.addSet(UUID.randomUUID(), reps, new BigDecimal("60"), (short) 90);
        }
        if (catalogId != null) {
            exercise.linkToCatalog(catalogId, CatalogLinkedBy.CHOICE);
        }
        if (read != null) {
            exercise.read(name, read, null);
        }
        return exercise;
    }

    private SessionLoads.Load load() {
        return SessionLoads.ofExercises(plan.getExercises(), CATALOG);
    }

    @Test
    @DisplayName("squat 3x5 dal catalogo: gambe pesanti per le serie basse, e i muscoli con le loro serie")
    void lowRepSquatsAreHeavy() {
        exercise("Squat con bilanciere", "Barbell_Squat", ExerciseLoad.HEAVY_LEGS, 3, "5");
        SessionLoads.Load load = load();
        assertThat(load.of(Region.LOWER)).isEqualTo(Intensity.HEAVY);
        assertThat(load.muscleSets()).containsEntry(app.myono.dto.CatalogExercise.Muscle.QUADRICEPS, 3.0)
                .containsEntry(app.myono.dto.CatalogExercise.Muscle.GLUTES, 1.5);
        assertThat(load.of(Region.CORE)).as("la zona lombare come secondaria").isEqualTo(Intensity.LIGHT);
    }

    @Test
    @DisplayName("un esercizio scritto a mano, letto dal nome: conta per il suo distretto anche senza catalogo")
    void aHandTypedExerciseCounts() {
        exercise("Affondi bulgari col mio manubrio", null, ExerciseLoad.HEAVY_LEGS, 3, "10");
        exercise("Pressa a 45 gradi", null, ExerciseLoad.HEAVY_LEGS, 3, "12");
        assertThat(load().of(Region.LOWER)).as("sei serie di gambe").isEqualTo(Intensity.HEAVY);
        assertThat(load().muscleSets()).as("senza catalogo i muscoli non si inventano").isEmpty();
    }

    @Test
    @DisplayName("panca 3x10 e curl: busto medio, non pesante; due serie di gambe sono leggere")
    void theThresholdsHold() {
        exercise("Panca piana con bilanciere", "Barbell_Bench_Press_-_Medium_Grip", ExerciseLoad.UPPER, 3, "10");
        exercise("Curl con manubri", "Dumbbell_Bicep_Curl", ExerciseLoad.UPPER, 2, "12");
        exercise("Leg extension", null, ExerciseLoad.LIGHT_LEGS, 2, "15");
        SessionLoads.Load load = load();
        assertThat(load.of(Region.UPPER)).isEqualTo(Intensity.MODERATE);
        assertThat(load.of(Region.LOWER)).isEqualTo(Intensity.LIGHT);
        assertThat(load.heavyOrUnknown(Region.LOWER)).isFalse();
    }

    @Test
    @DisplayName("un esercizio non ancora letto si nomina, e il distretto è «non si sa»")
    void anUnreadExerciseIsNamed() {
        exercise("Trazioni", "Pullups", ExerciseLoad.UPPER, 3, "6");
        exercise("Pistol squat al bosu", null, null, 3, "8");
        SessionLoads.Load load = load();
        assertThat(load.notYetRead()).containsExactly("Pistol squat al bosu");
        assertThat(load.heavyOrUnknown(Region.LOWER)).isNull();
        assertThat(SessionLoads.describe(load)).contains("not read yet").contains("Pistol squat al bosu");
    }

    @Test
    @DisplayName("senza scheda dal tipo: le ripetute caricano le gambe, il nuoto veloce il busto, Hyrox tutti e due")
    void aSessionWithoutASchedule() {
        assertThat(SessionLoads.ofSession(SportType.RUNNING, SessionKind.QUALITY).of(Region.LOWER))
                .isEqualTo(Intensity.HEAVY);
        assertThat(SessionLoads.ofSession(SportType.RUNNING, SessionKind.EASY_RUN).of(Region.LOWER))
                .isEqualTo(Intensity.LIGHT);
        assertThat(SessionLoads.ofSession(SportType.SWIMMING, SessionKind.QUALITY).of(Region.UPPER))
                .isEqualTo(Intensity.MODERATE);
        assertThat(SessionLoads.ofSession(SportType.HYROX, SessionKind.COMPROMISED).of(Region.LOWER))
                .isEqualTo(Intensity.HEAVY);
        assertThat(SessionLoads.ofSession(SportType.STRENGTH, SessionKind.STRENGTH).known()).isFalse();

        assertThat(SessionLoads.wantsFresh(SportType.RUNNING, SessionKind.QUALITY, null)).containsExactly(Region.LOWER);
        assertThat(SessionLoads.wantsFresh(SportType.SWIMMING, SessionKind.QUALITY, null)).containsExactly(Region.UPPER);
        assertThat(SessionLoads.wantsFresh(SportType.RUNNING, SessionKind.EASY_RUN, null)).isEmpty();
    }

    @Test
    @DisplayName("le ripetizioni come si scrivono: «5», «3-5», «8/10»; «30″» non sono ripetizioni")
    void repsAreRead() {
        assertThat(SessionLoads.repsOf("5")).isEqualTo(5);
        assertThat(SessionLoads.repsOf("3-5")).isEqualTo(3);
        assertThat(SessionLoads.repsOf("8/10")).isEqualTo(8);
        assertThat(SessionLoads.repsOf("30″")).isNull();
        assertThat(SessionLoads.repsOf(List.of().toString())).isNull();
    }
}
