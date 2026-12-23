package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import app.myono.dto.CatalogExercise.Muscle;
import app.myono.model.BodyArea;
import app.myono.model.BodyArea.Side;
import app.myono.model.BodyPlace;

/**
 * Where the silhouette draws what it says (22/12): a pain and an injury on their own side of the body, seen from the front and
 * from behind, and only on the drawing where that place is seen.
 */
class RecoveryFigureTest {

    private static RecoveryFigure hurting(RecoveryFigure.Sore... sores) {
        return new RecoveryFigure(false, List.of(), List.of(sores));
    }

    @Test
    @DisplayName("la destra dell'atleta è a sinistra del disegno di fronte e a destra di quello da dietro")
    void theRightShoulderIsOnTheRightSide() {
        RecoveryFigure figure = hurting(new RecoveryFigure.Sore(BodyPlace.SHOULDER, Side.RIGHT, 3, false));

        assertThat(figure.spots("front")).hasSize(1).allMatch(spot -> spot.x() < figure.width("front") / 2);
        assertThat(figure.spots("back")).hasSize(1).allMatch(spot -> spot.x() > figure.width("back") / 2);
    }

    @Test
    @DisplayName("senza un lato detto, un posto doppio si segna da tutte e due le parti e la schiena una volta, in mezzo")
    void withoutASide() {
        assertThat(hurting(new RecoveryFigure.Sore(BodyPlace.KNEE, Side.NONE, 2, false)).spots("front")).hasSize(2);
        RecoveryFigure back = hurting(new RecoveryFigure.Sore(BodyPlace.LOWER_BACK, Side.NONE, 2, false));
        assertThat(back.spots("back")).extracting(RecoveryFigure.Spot::x).containsExactly(back.width("back") / 2);
        assertThat(back.spots("front")).as("da davanti la schiena non si vede").isEmpty();
    }

    @Test
    @DisplayName("un dolore e un infortunio colorano a righe i muscoli del loro lato e basta, di fronte e da dietro")
    void whatHurtsHatchesItsSide() {
        for (boolean injury : new boolean[] {true, false}) {
            RecoveryFigure left = hurting(new RecoveryFigure.Sore(BodyPlace.CALF, Side.LEFT, injury ? 0 : 4, injury));
            RecoveryFigure both = hurting(new RecoveryFigure.Sore(BodyPlace.CALF, Side.BOTH, injury ? 0 : 4, injury));

            assertThat(left.hurting("back")).hasSize(1);
            List<Double> starts = java.util.regex.Pattern.compile("M\\s*([\\d.]+)").matcher(left.hurting("back").get(0)).results()
                    .map(piece -> Double.valueOf(piece.group(1))).toList();
            assertThat(starts).as("da dietro la sinistra è a sinistra").isNotEmpty().allMatch(x -> x < left.width("back") / 2.0);
            assertThat(both.hurting("back").get(0).length()).isGreaterThan(left.hurting("back").get(0).length());
            assertThat(both.hurting("front")).as("il polpaccio si vede anche di fronte").hasSize(1);
        }
    }

    @Test
    @DisplayName("un muscolo si colora una volta sola anche se dolore e infortunio sono lì, e un ginocchio resta un pallino")
    void aMuscleIsHatchedOnce() {
        RecoveryFigure figure = hurting(new RecoveryFigure.Sore(BodyPlace.CALF, Side.LEFT, 0, true),
                new RecoveryFigure.Sore(BodyPlace.CALF, Side.BOTH, 4, false));
        assertThat(figure.hurting("back")).isEqualTo(
                hurting(new RecoveryFigure.Sore(BodyPlace.CALF, Side.BOTH, 4, false)).hurting("back")).hasSize(1);
        // The outer band of the leg is of the calves and of the tibialis, the muscle of an ankle.
        RecoveryFigure.Sore ankle = new RecoveryFigure.Sore(BodyPlace.ANKLE_FOOT, Side.LEFT, 0, true);
        RecoveryFigure.Sore calf = new RecoveryFigure.Sore(BodyPlace.CALF, Side.LEFT, 4, false);
        assertThat(hurting(ankle, calf).hurting("front")).isEqualTo(hurting(calf).hurting("front")).hasSize(1);
        assertThat(hurting(ankle).hurting("front")).hasSize(1);

        // The acromioclavicular dislocation of 23/12: Luca put the dot on the collarbone, and wants the deltoid clean.
        RecoveryFigure collarbone = hurting(new RecoveryFigure.Sore(BodyPlace.COLLARBONE, Side.RIGHT, 0, true));
        RecoveryFigure shoulder = hurting(new RecoveryFigure.Sore(BodyPlace.SHOULDER, Side.RIGHT, 0, true));
        for (String view : List.of("front", "back")) {
            int middle = collarbone.width(view) / 2;
            assertThat(collarbone.hurting(view)).as("niente righe sul deltoide, " + view).isEmpty();
            assertThat(collarbone.spots(view)).singleElement().satisfies(dot -> {
                assertThat(Math.abs(dot.x() - middle)).isLessThan(Math.abs(shoulder.spots(view).get(0).x() - middle));
                assertThat(dot.y()).isLessThan(shoulder.spots(view).get(0).y());
                assertThat(dot.x() > middle).isEqualTo("back".equals(view));
            });
        }

        RecoveryFigure knee = hurting(new RecoveryFigure.Sore(BodyPlace.KNEE, Side.RIGHT, 4, false));
        assertThat(knee.hurting("front")).isEmpty();
        assertThat(knee.spots("front")).hasSize(1);
    }

    @Test
    @DisplayName("dove fa male ci sono le righe e non i puntini dei DOMS, che restano sull'altro lato")
    void theHatchWinsOverTheDots() {
        RecoveryFigure.Load calves = new RecoveryFigure.Load(Muscle.CALVES, 1, Instant.parse("2026-12-24T07:00:00Z"), true);
        String quiet = dots(calves);
        String left = dots(calves, new RecoveryFigure.Sore(BodyPlace.CALF, Side.LEFT, 4, false));

        assertThat(quiet).isEqualTo(hurting(new RecoveryFigure.Sore(BodyPlace.CALF, Side.BOTH, 4, false)).hurting("back").get(0));
        assertThat(left).isEqualTo(hurting(new RecoveryFigure.Sore(BodyPlace.CALF, Side.RIGHT, 4, false)).hurting("back").get(0));
        assertThat(dots(calves, new RecoveryFigure.Sore(BodyPlace.CALF, Side.BOTH, 4, false))).isEmpty();
        assertThat(dots(new RecoveryFigure.Load(Muscle.CALVES, 1, calves.ready(), false))).as("senza DOMS").isEmpty();
    }

    private static String dots(RecoveryFigure.Load load, RecoveryFigure.Sore... sores) {
        return new RecoveryFigure(false, List.of(load), List.of(sores)).shapes("back").get(0).dots();
    }

    @Test
    @DisplayName("un infortunio si disegna sopra a un dolore, mai sotto")
    void theInjuriesAreOnTop() {
        assertThat(hurting(new RecoveryFigure.Sore(BodyPlace.ANKLE_FOOT, Side.LEFT, 0, true),
                new RecoveryFigure.Sore(BodyPlace.SHOULDER, Side.RIGHT, 3, false)).spots("front"))
                .extracting(RecoveryFigure.Spot::injury).containsExactly(false, true);
    }

    @Test
    @DisplayName("la scala va dal dettaglio all'accento contro il gruppo più carico, mai contro meno di mezzo carico")
    void theScaleOfTheLoad() {
        Instant ready = Instant.parse("2026-12-24T07:00:00Z");
        RecoveryFigure.Load shoulders = new RecoveryFigure.Load(Muscle.SHOULDERS, .8, ready, false);
        RecoveryFigure.Load chest = new RecoveryFigure.Load(Muscle.CHEST, .4, ready, false);
        RecoveryFigure.Load calves = new RecoveryFigure.Load(Muscle.CALVES, .02, ready, false);
        RecoveryFigure fresh = new RecoveryFigure(false, List.of(shoulders, chest, calves), List.of());

        assertThat(fresh.step(shoulders)).as("il più carico è l'accento, anche sotto il pieno").isEqualTo(RecoveryFigure.STEPS);
        assertThat(fresh.step(chest)).isEqualTo(5);
        assertThat(fresh.step(calves)).as("il meno carico è il dettaglio").isZero();
        assertThat(fresh.shapes("front")).extracting(RecoveryFigure.Shape::step).containsExactly(10, 5, 0);

        RecoveryFigure.Load almost = new RecoveryFigure.Load(Muscle.CHEST, .1, ready, false);
        assertThat(new RecoveryFigure(false, List.of(almost), List.of()).step(almost))
                .as("quasi recuperato: verso il dettaglio, non l'accento pieno").isEqualTo(2);
        assertThat(new RecoveryFigure.Load(Muscle.CHEST, .456, ready, false).percent()).isEqualTo(46);
    }

    @Test
    @DisplayName("l'elenco dice i più carichi, e il titolo la zona del primo; tutto recuperato non ha una zona")
    void theListAndItsHeadline() {
        Instant ready = Instant.parse("2026-12-24T07:00:00Z");
        RecoveryFigure figure = new RecoveryFigure(false, List.of(new RecoveryFigure.Load(Muscle.QUADRICEPS, .9, ready, false),
                new RecoveryFigure.Load(Muscle.CHEST, .4, ready, false)), List.of());
        assertThat(figure.top(1)).extracting(RecoveryFigure.Load::muscle).containsExactly(Muscle.QUADRICEPS);
        assertThat(figure.top(3)).hasSize(2);
        assertThat(figure.zone()).isEqualTo(CatalogExercise.Zone.LEGS);
        assertThat(hurting().zone()).isNull();
    }

    @Test
    @DisplayName("ogni posto del corpo che un dolore o un infortunio può avere è su almeno un disegno, tutti e due i corpi")
    void everyPlaceIsSomewhere() {
        for (BodyPlace place : BodyPlace.values()) {
            for (boolean female : new boolean[] {true, false}) {
                RecoveryFigure figure = new RecoveryFigure(female, List.of(),
                        List.of(new RecoveryFigure.Sore(place, Side.NONE, 2, false)));
                int spots = figure.spots("front").size() + figure.spots("back").size();
                if (place == BodyPlace.NOWHERE) {
                    assertThat(spots).as("quello che non è un posto non si disegna").isZero();
                    continue;
                }
                assertThat(spots).as(place + " " + female).isPositive();
                for (String view : List.of("front", "back")) {
                    assertThat(figure.spots(view)).allMatch(spot -> spot.x() > 0 && spot.x() < figure.width(view)
                            && spot.y() > 0 && spot.y() < figure.height(view));
                }
            }
        }
        assertThat(RecoveryFigure.of(Set.of(BodyArea.QUADS))).containsExactly(Muscle.QUADRICEPS);
    }

    @Test
    @DisplayName("tre costole rotte a destra sono un pallino sulle costole di destra, di fronte e da dietro, senza righe")
    void theRibsOnTheRight() {
        // 23/12: a fracture of the ribs was on no drawing, because no closed word names the ribs.
        RecoveryFigure ribs = hurting(new RecoveryFigure.Sore(BodyPlace.RIBS, Side.RIGHT, 0, true));
        RecoveryFigure chest = hurting(new RecoveryFigure.Sore(BodyPlace.CHEST, Side.NONE, 3, false));
        RecoveryFigure core = hurting(new RecoveryFigure.Sore(BodyPlace.CORE, Side.NONE, 3, false));
        for (String view : List.of("front", "back")) {
            int middle = ribs.width(view) / 2;
            assertThat(ribs.hurting(view)).as("un osso non ha righe, " + view).isEmpty();
            assertThat(ribs.spots(view)).singleElement().satisfies(dot -> {
                assertThat(dot.injury()).isTrue();
                assertThat(dot.x() > middle).as("la destra dell'atleta, " + view).isEqualTo("back".equals(view));
            });
        }
        assertThat(ribs.spots("front").get(0).y()).as("sotto il petto, sopra la pancia")
                .isGreaterThan(chest.spots("front").get(0).y()).isLessThan(core.spots("front").get(0).y());
        assertThat(hurting(new RecoveryFigure.Sore(BodyPlace.RIBS, Side.NONE, 0, true)).spots("front")).hasSize(2);
    }

    @Test
    @DisplayName("un posto in mezzo al corpo è un pallino solo, e i posti fini con un muscolo lo colorano a righe")
    void theFinerPlaces() {
        for (BodyPlace middle : List.of(BodyPlace.HEAD, BodyPlace.STERNUM, BodyPlace.TAILBONE)) {
            RecoveryFigure figure = hurting(new RecoveryFigure.Sore(middle, Side.RIGHT, 0, true));
            String view = middle == BodyPlace.TAILBONE ? "back" : "front";
            assertThat(figure.spots(view)).as(middle.name()).extracting(RecoveryFigure.Spot::x)
                    .containsExactly(figure.width(view) / 2);
        }
        assertThat(hurting(new RecoveryFigure.Sore(BodyPlace.STERNUM, Side.NONE, 0, true)).spots("back")).isEmpty();
        assertThat(hurting(new RecoveryFigure.Sore(BodyPlace.SHOULDER_BLADE, Side.LEFT, 0, true)).spots("front")).isEmpty();
        for (BodyPlace muscle : List.of(BodyPlace.FOREARM, BodyPlace.GROIN, BodyPlace.SHIN)) {
            assertThat(hurting(new RecoveryFigure.Sore(muscle, Side.LEFT, 0, true)).hurting("front")).as(muscle.name()).hasSize(1);
        }
        for (BodyPlace bone : List.of(BodyPlace.UPPER_ARM, BodyPlace.THIGH, BodyPlace.HAND, BodyPlace.FOOT, BodyPlace.HEAD,
                BodyPlace.ACHILLES)) {
            RecoveryFigure figure = hurting(new RecoveryFigure.Sore(bone, Side.LEFT, 0, true));
            assertThat(figure.hurting("front")).as(bone.name()).isEmpty();
            assertThat(figure.hurting("back")).as(bone.name()).isEmpty();
        }
    }
}
