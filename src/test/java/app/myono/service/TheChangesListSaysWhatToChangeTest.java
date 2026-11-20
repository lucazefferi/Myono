package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutExerciseLogView;
import app.myono.service.WorkoutSessionService.ChangesBrief;
import app.myono.service.WorkoutSessionService.HeavyLegsBrief;

/**
 * L'elenco «Cosa ti consiglio di cambiare» in cima alla scheda (Davide, 20/11): le gambe pesanti e gli avvisi del dolore in una
 * lista sola, nell'ordine della scheda, con le zone che caricano e per ogni esercizio «prima → dopo» o la parola.
 */
class TheChangesListSaysWhatToChangeTest {

    private static final UUID SQUAT = UUID.randomUUID();
    private static final UUID STACCO = UUID.randomUUID();
    private static final UUID SPINTA = UUID.randomUUID();
    private static final UUID CURL = UUID.randomUUID();

    private static WorkoutExerciseLogView exercise(UUID id, String name) {
        return new WorkoutExerciseLogView(id, name, null, false, null, false, List.of(), false, null);
    }

    private static GymPain.Advice pain(String lighter, String zone) {
        return new GymPain.Advice("Abbassa?", List.of(), lighter, zone);
    }

    @Test
    @DisplayName("gambe pesanti e dolore insieme: zone senza doppioni, alternativa o parola, nell'ordine della scheda")
    void oneListForBothReasons() {
        List<WorkoutExerciseLogView> exercises = List.of(exercise(SQUAT, "Split squat bulgaro"), exercise(CURL, "Curl"),
                exercise(STACCO, "Stacco"), exercise(SPINTA, "Military press"));
        HeavyLegsBrief legs = new HeavyLegsBrief("tomorrow.long_run", List.of(
                new HeavyLegsBrief.Row(SQUAT, "Split squat bulgaro", "Goblet squat", false, null),
                new HeavyLegsBrief.Row(STACCO, "Stacco", null, false, null)), List.of());
        Map<UUID, GymPain.Advice> advice = Map.of(
                SPINTA, pain(null, "spalla sinistra"),
                SQUAT, pain("Goblet squat", "ginocchio destro"));

        ChangesBrief brief = ChangesBrief.of(exercises, legs, advice, "le gambe").orElseThrow();

        assertThat(brief.zones()).containsExactly("le gambe", "ginocchio destro", "spalla sinistra");
        assertThat(brief.zonesText()).isEqualTo("le gambe, ginocchio destro, spalla sinistra");
        assertThat(brief.rows()).extracting(ChangesBrief.Row::name).as("nell'ordine della scheda, senza il curl")
                .containsExactly("Split squat bulgaro", "Stacco", "Military press");
        ChangesBrief.Row squat = brief.rows().get(0);
        assertThat(squat.before()).as("il nome è già a sinistra").isNull();
        assertThat(squat.after()).isEqualTo("Goblet squat");
        assertThat(squat.wordKey()).isEqualTo("session.changes.word.swap");
        assertThat(squat.zone()).isEqualTo("le gambe, ginocchio destro");
        assertThat(brief.rows().get(1).wordKey()).as("gambe pesanti senza alternativa: evita")
                .isEqualTo("session.changes.word.avoid");
        assertThat(brief.rows().get(2).wordKey()).as("dolore senza alternativa: alleggerisci")
                .isEqualTo("session.changes.word.lighten");
    }

    @Test
    @DisplayName("tolto o sostituito si dice com'è adesso; senza niente da consigliare, niente elenco")
    void statesAndNothing() {
        List<WorkoutExerciseLogView> exercises = List.of(exercise(SQUAT, "Squat"), exercise(STACCO, "Leg extension"));
        HeavyLegsBrief legs = new HeavyLegsBrief("today.quality", List.of(
                new HeavyLegsBrief.Row(SQUAT, "Squat", "Goblet squat", true, null),
                new HeavyLegsBrief.Row(STACCO, "Leg extension", "Leg extension", false, "Leg press")), List.of());

        ChangesBrief brief = ChangesBrief.of(exercises, legs, Map.of(), "le gambe").orElseThrow();
        assertThat(brief.rows().get(0).wordKey()).isEqualTo("session.changes.word.leftOut");
        assertThat(brief.rows().get(1).before()).isEqualTo("Leg press");
        assertThat(brief.rows().get(1).after()).isEqualTo("Leg extension");
        assertThat(brief.rows().get(1).wordKey()).isEqualTo("session.changes.word.replaced");

        assertThat(ChangesBrief.of(exercises, null, Map.of(), "le gambe")).isEmpty();
        assertThat(ChangesBrief.of(exercises, new HeavyLegsBrief(null, List.of(), List.of(
                new HeavyLegsBrief.Row(SQUAT, "Squat", null, false, "Chest"))), null, "le gambe"))
                .as("un cambio dell'atleta non è un consiglio del coach").isEmpty();
    }

    @Test
    @DisplayName("l'elenco resta finché non si dice «Ho capito»: lasciato com'è, abbassato e tolto restano come righe con il loro stato")
    void theListStaysAfterTheChoices() {
        UUID eased = UUID.randomUUID();
        UUID keptPain = UUID.randomUUID();
        List<WorkoutExerciseLogView> exercises = List.of(exercise(SQUAT, "Squat"),
                new WorkoutExerciseLogView(eased, "Military press", null, false, null, false, List.of(), false, null, false,
                        false, null, null, Boolean.TRUE),
                new WorkoutExerciseLogView(keptPain, "Panca", null, false, null, false, List.of(), false, null, false,
                        false, null, null, Boolean.FALSE));
        HeavyLegsBrief legs = new HeavyLegsBrief("tomorrow.long_run", List.of(
                new HeavyLegsBrief.Row(SQUAT, "Squat", "Goblet squat", false, null, true)), List.of());

        ChangesBrief brief = ChangesBrief.of(exercises, legs, Map.of(), "le gambe").orElseThrow();

        assertThat(brief.rows()).extracting(ChangesBrief.Row::wordKey).containsExactly("session.changes.word.kept",
                "session.changes.word.eased", "session.changes.word.kept");
        assertThat(brief.zones()).as("le decise non hanno più la zona: la frase dice quelle di adesso")
                .containsExactly("le gambe");
    }
}
