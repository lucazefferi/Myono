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

    /** L'elenco a parole, come lo scrive GymPain.inWords in italiano. */
    private static final java.util.function.Function<List<String>, String> WORDS = items -> items.size() < 2
            ? String.join("", items)
            : String.join(", ", items.subList(0, items.size() - 1)) + " e " + items.get(items.size() - 1);

    private static WorkoutExerciseLogView exercise(UUID id, String name) {
        return new WorkoutExerciseLogView(id, name, null, false, null, false, List.of(), false, null);
    }

    private static GymPain.Advice pain(String lighter, String zone) {
        return new GymPain.Advice("Abbassa?", List.of(), lighter, List.of(zone));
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
                SPINTA, pain(null, "la spalla sinistra"),
                SQUAT, pain("Goblet squat", "il ginocchio destro"));

        ChangesBrief brief = ChangesBrief.of(exercises, legs, advice, "le gambe", WORDS).orElseThrow();

        assertThat(brief.zones()).containsExactly("le gambe", "il ginocchio destro", "la spalla sinistra");
        assertThat(brief.zonesText()).isEqualTo("le gambe, il ginocchio destro e la spalla sinistra");
        assertThat(brief.rows()).extracting(ChangesBrief.Row::name).as("nell'ordine della scheda, senza il curl")
                .containsExactly("Split squat bulgaro", "Stacco", "Military press");
        ChangesBrief.Row squat = brief.rows().get(0);
        assertThat(squat.before()).as("il nome è già a sinistra").isNull();
        assertThat(squat.after()).isEqualTo("Goblet squat");
        assertThat(squat.wordKey()).isEqualTo("session.changes.word.swap");
        assertThat(squat.zone()).isEqualTo("le gambe e il ginocchio destro");
        assertThat(brief.rows().get(1).wordKey()).as("gambe pesanti senza alternativa: evita")
                .isEqualTo("session.changes.word.avoid");
        assertThat(brief.rows().get(2).wordKey()).as("dolore senza alternativa: alleggerisci")
                .isEqualTo("session.changes.word.lighten");
    }

    /** La parola segue la proposta del dolore (01/12): forte «evita», medio «sostituisci», lieve «alleggerisci». */
    @Test
    @DisplayName("la parola segue la fascia del dolore: evita, sostituisci, alleggerisci")
    void theWordFollowsThePain() {
        List<WorkoutExerciseLogView> exercises = List.of(exercise(SQUAT, "Squat"), exercise(STACCO, "Stacco"),
                exercise(SPINTA, "Military press"));
        GymPain.Advice strong = new GymPain.Advice("Lo tolgo?", List.of(new GymPain.Button(GymPain.Choice.LEAVE_OUT,
                "Toglilo per oggi", true)), null, List.of("il polpaccio destro"));
        GymPain.Advice moderate = new GymPain.Advice("Lo sostituisco?", List.of(), null, List.of("il ginocchio"), true);
        Map<UUID, GymPain.Advice> advice = Map.of(SQUAT, strong, STACCO, moderate, SPINTA, pain(null, "la spalla"));

        ChangesBrief brief = ChangesBrief.of(exercises, null, advice, "le gambe", WORDS).orElseThrow();

        assertThat(brief.rows()).extracting(ChangesBrief.Row::wordKey).containsExactly("session.changes.word.avoid",
                "session.changes.word.swap", "session.changes.word.lighten");
    }

    @Test
    @DisplayName("tolto o sostituito si dice com'è adesso; senza niente da consigliare, niente elenco")
    void statesAndNothing() {
        List<WorkoutExerciseLogView> exercises = List.of(exercise(SQUAT, "Squat"), exercise(STACCO, "Leg extension"));
        HeavyLegsBrief legs = new HeavyLegsBrief("today.quality", List.of(
                new HeavyLegsBrief.Row(SQUAT, "Squat", "Goblet squat", true, null),
                new HeavyLegsBrief.Row(STACCO, "Leg extension", "Leg extension", false, "Leg press")), List.of());

        ChangesBrief brief = ChangesBrief.of(exercises, legs, Map.of(), "le gambe", WORDS).orElseThrow();
        assertThat(brief.rows().get(0).wordKey()).isEqualTo("session.changes.word.leftOut");
        assertThat(brief.rows().get(1).before()).isEqualTo("Leg press");
        assertThat(brief.rows().get(1).after()).isEqualTo("Leg extension");
        assertThat(brief.rows().get(1).wordKey()).isEqualTo("session.changes.word.replaced");

        assertThat(ChangesBrief.of(exercises, null, Map.of(), "le gambe", WORDS)).isEmpty();
        assertThat(ChangesBrief.of(exercises, new HeavyLegsBrief(null, List.of(), List.of(
                new HeavyLegsBrief.Row(SQUAT, "Squat", null, false, "Chest"))), null, "le gambe", WORDS))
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

        ChangesBrief brief = ChangesBrief.of(exercises, legs, Map.of(), "le gambe", WORDS).orElseThrow();

        assertThat(brief.rows()).extracting(ChangesBrief.Row::wordKey).containsExactly("session.changes.word.kept",
                "session.changes.word.eased", "session.changes.word.kept");
        assertThat(brief.zones()).as("le decise non hanno più la zona: la frase dice quelle di adesso")
                .containsExactly("le gambe");
    }

    /**
     * Davide, 20/11: <i>«che italiano è "carica le gambe, spalla sinistra"? Se metti un articolo poi lo metti sempre»</i>. Ogni zona
     * ha il suo articolo e il suo lato accordato, e l'elenco è «A», «A e B», «A, B e C».
     */
    @Test
    @DisplayName("le zone hanno sempre l'articolo e il lato accordato, e l'elenco ha la «e» prima dell'ultima")
    void theZonesAreGoodItalian() {
        org.springframework.context.support.ResourceBundleMessageSource messages = new org.springframework.context.support.ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        java.util.Locale it = java.util.Locale.ITALIAN;

        assertThat(PainAdaptation.zonePhrase(messages, app.myono.model.BodyArea.SHOULDER, app.myono.model.BodyArea.Side.LEFT, it))
                .isEqualTo("la spalla sinistra");
        assertThat(PainAdaptation.zonePhrase(messages, app.myono.model.BodyArea.ELBOW, app.myono.model.BodyArea.Side.RIGHT, it))
                .isEqualTo("il gomito destro");
        assertThat(PainAdaptation.zonePhrase(messages, app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT, it))
                .isEqualTo("il ginocchio destro");
        assertThat(PainAdaptation.zonePhrase(messages, app.myono.model.BodyArea.HIP, app.myono.model.BodyArea.Side.LEFT, it))
                .isEqualTo("l'anca sinistra");
        assertThat(PainAdaptation.zonePhrase(messages, app.myono.model.BodyArea.SHOULDER, app.myono.model.BodyArea.Side.BOTH, it))
                .isEqualTo("entrambe le spalle");
        assertThat(PainAdaptation.zonePhrase(messages, app.myono.model.BodyArea.LOWER_BACK, app.myono.model.BodyArea.Side.NONE, it))
                .isEqualTo("la zona lombare");
        assertThat(WORDS.apply(List.of("le gambe", "la spalla sinistra", "il gomito destro")))
                .isEqualTo("le gambe, la spalla sinistra e il gomito destro");
        assertThat(WORDS.apply(List.of("le gambe", "la spalla sinistra"))).isEqualTo("le gambe e la spalla sinistra");
        // E ogni zona e ogni lato ha la sua frase, in italiano e in inglese: una chiave mancante qui è una frase in inglese
        // dentro all'italiano.
        for (app.myono.model.BodyArea area : app.myono.model.BodyArea.values()) {
            for (app.myono.model.BodyArea.Side side : app.myono.model.BodyArea.Side.values()) {
                assertThat(PainAdaptation.zonePhrase(messages, area, side, it)).isNotBlank();
                assertThat(PainAdaptation.zonePhrase(messages, area, side, java.util.Locale.ENGLISH)).isNotBlank();
            }
        }
        for (app.myono.model.SorenessArea sore : app.myono.model.SorenessArea.values()) {
            assertThat(messages.getMessage("session.zone.sore." + sore.name().toLowerCase(java.util.Locale.ROOT), null, it)).isNotBlank();
        }
    }
}
