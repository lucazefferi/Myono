package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogWorkout;
import app.myono.dto.CatalogWorkout.Format;
import app.myono.model.SportType;
import app.myono.service.PlanWriter.Workout;

/**
 * <b>Una seduta di Hyrox o di CrossFit di un piano è un allenamento del catalogo, scelto da Java</b> (24/11, DA-FARE §108,
 * lotto 4).
 *
 * <p>Il piano scriveva una riga generica - «Circuito · 25' a ritmo costante» - e sedici dei diciotto allenamenti di Hyrox
 * restavano nel file, dove l'atleta non li vedeva. Le regole che questa prova tiene, sul catalogo vero: ogni seduta che
 * viene dal catalogo ha più di un allenamento fra cui girare, lo stesso non torna la settimana dopo, una simulazione di
 * gara non arriva nella prima metà del piano, la stessa settimana riscritta dà lo stesso allenamento, e quello che il
 * catalogo non copre - la corsa, la palestra, il test, l'OCR - resta al generatore.
 */
class CatalogSessionsTest {

    private static final WorkoutCatalog CATALOG = new WorkoutCatalog(app.myono.TestJson.mapper(),
            new ExerciseCatalog(app.myono.TestJson.mapper()));
    private static final List<CatalogWorkout> ALL = CATALOG.all();

    /** Gli allenamenti di un piano di {@code weeks} settimane per questa seduta, una alla settimana, come li sceglie il piano. */
    private static List<CatalogWorkout> plan(SportType sport, Workout workout, int weeks) {
        List<CatalogWorkout> picked = new ArrayList<>();
        String last = null;
        for (int week = 1; week <= weeks; week++) {
            CatalogWorkout one = CatalogSessions.pick(ALL, sport, workout, week, weeks, last, false).orElseThrow();
            picked.add(one);
            last = one.id();
        }
        return picked;
    }

    @Test
    @DisplayName("ogni seduta dal catalogo gira fra più allenamenti della sua disciplina, e mai lo stesso due settimane di fila")
    void theSessionsRotate() {
        record Asked(SportType sport, Workout workout) {
        }
        for (Asked asked : List.of(new Asked(SportType.HYROX, Workout.HYB_COMPROMISED),
                new Asked(SportType.HYROX, Workout.HYB_METCON), new Asked(SportType.CROSSFIT, Workout.HYB_WOD),
                new Asked(SportType.CROSSFIT, Workout.HYB_METCON), new Asked(SportType.CROSSFIT, Workout.HYB_AEROBIC))) {
            for (int weeks : List.of(4, 8, 12, 16)) {
                List<CatalogWorkout> picked = plan(asked.sport(), asked.workout(), weeks);
                String where = asked + " in " + weeks + " settimane";
                assertThat(picked).as(where).allSatisfy(one -> {
                    assertThat(one.sports()).contains(asked.sport());
                    assertThat(CatalogSessions.stimuliOf(asked.sport(), asked.workout())).contains(one.stimulus());
                });
                long different = picked.stream().map(CatalogWorkout::id).distinct().count();
                if (asked.workout() != Workout.HYB_AEROBIC) {
                    assertThat(different).as(where + ": più di un allenamento").isGreaterThan(1);
                    for (int week = 1; week < weeks; week++) {
                        assertThat(picked.get(week).id()).as(where + ", settimana " + (week + 1))
                                .isNotEqualTo(picked.get(week - 1).id());
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("si gira fra tutti gli allenamenti che vanno bene, non fra i primi due")
    void everyFittingWorkoutHasItsTurn() {
        long fitting = ALL.stream().filter(one -> one.sports().contains(SportType.HYROX)
                && CatalogSessions.stimuliOf(SportType.HYROX, Workout.HYB_METCON).contains(one.stimulus())
                && one.format() != Format.SIMULATION && !one.standIn()).count();
        assertThat(fitting).isGreaterThan(3);
        assertThat(plan(SportType.HYROX, Workout.HYB_METCON, (int) fitting * 2).stream().map(CatalogWorkout::id).distinct())
                .as("in due giri passano tutti").hasSize((int) fitting);
    }

    /**
     * Dove si allena l'atleta (25/11): fuori dalla palestra completa solo gli allenamenti che vi si fanno, e per l'Hyrox
     * quelli al posto delle stazioni che mancano - che a chi ha la palestra completa, o non l'ha detto, non arrivano mai.
     * Ogni seduta di Hyrox ha il suo allenamento anche a casa con i manubri e a corpo libero, in ogni settimana.
     */
    @Test
    @DisplayName("il luogo dell'atleta decide gli allenamenti: senza palestra completa quelli al posto delle stazioni")
    void wherePicks() {
        for (app.myono.model.GymPlace place : app.myono.model.GymPlace.values()) {
            CatalogSessions.Where where = CatalogSessions.Where.at(place, CATALOG);
            for (Workout asked : List.of(Workout.HYB_COMPROMISED, Workout.HYB_METCON)) {
                String last = null;
                for (int week = 1; week <= 12; week++) {
                    CatalogWorkout one = CatalogSessions.pick(ALL, SportType.HYROX, asked, week, 12, last, false, where)
                            .orElseThrow(() -> new AssertionError(place + " " + asked + ": nessun allenamento"));
                    // il calisthenics fa gli allenamenti a corpo libero (12/12): non sta sulla scala del catalogo
                    app.myono.model.GymPlace rung = place == app.myono.model.GymPlace.CALISTHENICS
                            ? app.myono.model.GymPlace.BODYWEIGHT : place;
                    assertThat(CATALOG.placeOf(one).ordinal()).as(place + " " + asked + " " + one.id())
                            .isGreaterThanOrEqualTo(rung.ordinal());
                    assertThat(one.standIn()).as(place + ": gli allenamenti al posto delle stazioni")
                            .isEqualTo(one.standIn() && place != app.myono.model.GymPlace.FULL_GYM);
                    last = one.id();
                }
            }
        }
        assertThat(CatalogSessions.Where.at(null, CATALOG)).as("chi non l'ha detto").isSameAs(CatalogSessions.Where.EVERYTHING);
        assertThat(ALL).filteredOn(CatalogWorkout::standIn).isNotEmpty().allSatisfy(one -> assertThat(
                CatalogSessions.Where.EVERYTHING.standIns() || !one.standIn()).isFalse());
        assertThat(java.util.stream.IntStream.rangeClosed(1, 12).mapToObj(week -> CatalogSessions.pick(ALL, SportType.HYROX,
                Workout.HYB_METCON, week, 12, null, false, CatalogSessions.Where.at(app.myono.model.GymPlace.HOME_DUMBBELLS,
                        CATALOG)).orElseThrow()).filter(CatalogWorkout::standIn))
                .as("a casa con i manubri, gli allenamenti al posto delle stazioni ci sono").isNotEmpty();
    }

    @Test
    @DisplayName("una simulazione di gara sta solo nella seconda metà del piano")
    void aSimulationWaitsForTheSecondHalf() {
        List<CatalogWorkout> picked = plan(SportType.HYROX, Workout.HYB_COMPROMISED, 12);
        assertThat(picked.subList(0, 6)).as("le prime sei settimane").noneMatch(one -> one.format() == Format.SIMULATION);
        assertThat(picked.subList(6, 12)).as("le ultime sei").anyMatch(one -> one.format() == Format.SIMULATION);

        // In una settimana di scarico o di avvicinamento il giro continua, ma una simulazione di gara non c'è mai.
        for (int week = 1; week <= 12; week++) {
            assertThat(CatalogSessions.pick(ALL, SportType.HYROX, Workout.HYB_COMPROMISED, week, 12, null, true))
                    .as("scarico, settimana " + week).isPresent()
                    .hasValueSatisfying(one -> assertThat(one.format()).isNotEqualTo(Format.SIMULATION));
        }
        assertThat(CatalogSessions.ofTheBlock(app.myono.model.SessionKind.COMPROMISED)).isEqualTo(Workout.HYB_COMPROMISED);
        assertThat(CatalogSessions.ofTheBlock(app.myono.model.SessionKind.METCON)).isEqualTo(Workout.HYB_METCON);
        assertThat(CatalogSessions.ofTheBlock(app.myono.model.SessionKind.LONG_RUN)).as("il lungo resta del blocco").isNull();
        assertThat(CatalogSessions.pick(ALL, SportType.HYROX, null, 3, 12, null, false)).isEmpty();
    }

    @Test
    @DisplayName("riscrivere il piano da metà ridà gli stessi allenamenti, e l'ultimo scelto non torna subito")
    void aRewrittenWeekKeepsItsWorkout() {
        // Il piano intero, e lo stesso piano riscritto dalla settimana 5: chi riscrive non sa che cosa c'era prima.
        List<CatalogWorkout> whole = plan(SportType.CROSSFIT, Workout.HYB_WOD, 12);
        String last = null;
        for (int week = 5; week <= 12; week++) {
            CatalogWorkout again = CatalogSessions.pick(ALL, SportType.CROSSFIT, Workout.HYB_WOD, week, 12, last, false)
                    .orElseThrow();
            assertThat(again.id()).as("settimana " + week).isEqualTo(whole.get(week - 1).id());
            last = again.id();
        }
        Optional<CatalogWorkout> first = CatalogSessions.pick(ALL, SportType.CROSSFIT, Workout.HYB_WOD, 5, 12, null, false);
        assertThat(CatalogSessions.pick(ALL, SportType.CROSSFIT, Workout.HYB_WOD, 5, 12, first.orElseThrow().id(), false))
                .as("lo stesso della settimana prima: si prende il successivo").isPresent().isNotEqualTo(first);
    }

    @Test
    @DisplayName("la corsa, la palestra, il test e l'OCR restano al generatore")
    void whatTheCatalogueDoesNotCover() {
        assertThat(CatalogSessions.pick(ALL, SportType.HYROX, Workout.RUN_LONG, 3, 12, null, false)).isEmpty();
        assertThat(CatalogSessions.pick(ALL, SportType.HYROX, Workout.HYB_STRENGTH, 3, 12, null, false)).isEmpty();
        assertThat(CatalogSessions.pick(ALL, SportType.HYROX, Workout.HYB_TEST, 3, 12, null, false)).isEmpty();
        assertThat(CatalogSessions.pick(ALL, SportType.CROSSFIT, Workout.HYB_COMPROMISED, 3, 12, null, false)).isEmpty();
        assertThat(CatalogSessions.pick(ALL, SportType.OCR, Workout.HYB_METCON, 3, 12, null, false))
                .as("l'OCR non è ancora nel catalogo (lotto 3)").isEmpty();
        assertThat(CatalogSessions.pick(ALL, SportType.RUNNING, Workout.RUN_THRESHOLD, 3, 12, null, false)).isEmpty();
        assertThat(CatalogSessions.pick(List.of(), SportType.HYROX, Workout.HYB_METCON, 3, 12, null, false))
                .as("un catalogo vuoto non rompe il piano").isEmpty();
    }
}
