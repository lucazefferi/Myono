package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Equipment;
import app.myono.dto.CatalogExercise.Kind;
import app.myono.dto.CatalogExercise.Zone;

/**
 * <b>Il catalogo si filtra per zona, attrezzo e tipo</b> (25/11, Luca sulla proposta delle tendine: «Filtri adesso», e
 * per i macchinari «come tua proposta»). Le tre voci di ogni esercizio le dice il catalogo ({@link CatalogExercise#zones},
 * {@link CatalogExercise#tool}, {@link CatalogExercise#kind}); qui si guarda che reggano su tutte le righe, quelle di oggi
 * e quelle che arriveranno: ogni esercizio sta in una zona, un attrezzo con un nome non resta in «Altro», e i macchinari
 * isolanti e non isolanti escono da Attrezzo e Tipo insieme.
 */
class TheCatalogFiltersTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());

    /**
     * Le parole di un attrezzo che dal 25/11 ha la sua voce, nel nome italiano: anelli, slitta, sandbag, corda (la fune, le
     * battle rope, il double under) ed elastico. Un esercizio che le dice e sta in «Altro» non si trova cercando il suo
     * attrezzo.
     */
    private static final Pattern NAMES_ITS_KIT = Pattern.compile(
            "\\b(?:anell[io]|slitta|sandbag|corda|fune|battle rope|double under|elastic[oi])\\b");

    @Test
    @DisplayName("ogni esercizio sta in almeno una zona del filtro, e il collo da solo non basta")
    void everyExerciseHasAZone() {
        for (CatalogExercise exercise : CATALOG.all()) {
            assertThat(exercise.zones()).as(exercise.id()).isNotEmpty().isNotEqualTo(java.util.Set.of(Zone.NECK));
        }
    }

    @Test
    @DisplayName("un esercizio che nel nome dice anelli, slitta, sandbag, corda o elastico non sta in «Altro»")
    void anExerciseNamedByItsKitIsNotOther() {
        List<String> misplaced = CATALOG.all().stream()
                .filter(exercise -> !exercise.retired() && exercise.tool() == Equipment.OTHER)
                .filter(exercise -> NAMES_ITS_KIT.matcher(exercise.nameIt().toLowerCase(Locale.ITALIAN)).find())
                .map(exercise -> exercise.id() + " (" + exercise.nameIt() + ")")
                .toList();
        assertThat(misplaced).isEmpty();
        assertThat(CATALOG.find("Ring_Dips")).map(CatalogExercise::tool).contains(Equipment.RINGS);
        assertThat(CATALOG.find("Sled_Push")).map(CatalogExercise::tool).contains(Equipment.SLED);
        assertThat(CATALOG.find("Rope_Climb")).map(CatalogExercise::tool).contains(Equipment.ROPE);
        assertThat(CATALOG.find("Battling_Ropes")).map(CatalogExercise::tool).contains(Equipment.ROPE);
        assertThat(CATALOG.find("Sandbag_Load")).map(CatalogExercise::tool).contains(Equipment.SANDBAG);
        assertThat(CATALOG.find("Band_Assisted_Pull-Up")).map(CatalogExercise::tool).contains(Equipment.BANDS);
    }

    @Test
    @DisplayName("la guardia del nome vede ogni attrezzo che promette, e lascia stare quello che non ha un nome suo")
    void theKitWordsSeeEverySpelling() {
        for (String said : List.of("dip agli anelli", "sospensione all'anello", "spinta della slitta",
                "affondi con sandbag", "salto della corda", "salita alla fune", "double slam con le battle rope",
                "double under", "trazioni assistite con elastico", "tirate con gli elastici")) {
            assertThat(NAMES_ITS_KIT.matcher(said).find()).as(said).isTrue();
        }
        for (String other : List.of("farmer's walk", "stacco con trap bar", "ruota addominale", "leg curl al trx",
                "cordata", "fontanella")) {
            assertThat(NAMES_ITS_KIT.matcher(other).find()).as(other).isFalse();
        }
    }

    @Test
    @DisplayName("il bilanciere EZ si cerca col bilanciere, e «nessun attrezzo» col corpo libero")
    void twoEquipmentsShareAnEntry() {
        assertThat(Equipment.EZ_BAR.tool()).isEqualTo(Equipment.BARBELL);
        assertThat(Equipment.NONE.tool()).isEqualTo(Equipment.BODY_ONLY);
        assertThat(Equipment.KETTLEBELL.tool()).isEqualTo(Equipment.KETTLEBELL);
    }

    @Test
    @DisplayName("Macchine con Isolamento sono i macchinari isolanti, con Multiarticolari gli altri: la pressa, il multipower")
    void theMachinesSplitByKind() {
        List<String> isolating = machinesOf(Kind.ISOLATION);
        List<String> compound = machinesOf(Kind.COMPOUND);
        assertThat(isolating).contains("Leg_Extensions", "Lying_Leg_Curls", "Seated_Leg_Curl", "Butterfly")
                .doesNotContain("Leg_Press", "Smith_Machine_Squat", "Machine_Bench_Press");
        assertThat(compound).contains("Leg_Press", "Hack_Squat", "Smith_Machine_Squat", "Machine_Bench_Press")
                .doesNotContain("Leg_Extensions", "Butterfly");
        assertThat(CATALOG.find("Barbell_Bench_Press_-_Medium_Grip"))
                .as("la panca piana è Bilanciere con Multiarticolari")
                .hasValueSatisfying(bench -> {
                    assertThat(bench.tool()).isEqualTo(Equipment.BARBELL);
                    assertThat(bench.kind()).isEqualTo(Kind.COMPOUND);
                });
    }

    private static List<String> machinesOf(Kind kind) {
        return CATALOG.all().stream()
                .filter(exercise -> !exercise.retired() && exercise.tool() == Equipment.MACHINE && exercise.kind() == kind)
                .map(CatalogExercise::id)
                .toList();
    }
}
