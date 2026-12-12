package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutBlockLogView;
import app.myono.dto.WorkoutBlockRepView;
import app.myono.dto.WorkoutSessionView;
import app.myono.model.HyroxStation;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;

/**
 * «Esegui scheda» per gli sport a blocchi (09/10, Luca: <i>«Crea i tracker mock esegui scheda per tutti gli altri sport,
 * fallo sulla falsa riga di palestra»</i>, poi <i>«Sì, così»</i> sui mock e <i>«Subito»</i>).
 *
 * <p>La pagina resa davvero, dal controller vero: una carta per blocco con le classi della carta dell'esercizio, una riga
 * per ripetuta con le caselle che il blocco decide e la spunta, il piano piccolo sopra, il passo calcolato e non scritto;
 * «+ Aggiungi un blocco» al posto di «Aggiungi un esercizio»; il contatore in «parti». E la risposta a un salvataggio
 * come quella della palestra: la carta con il contatore fuori banda, o un 422 senza corpo.
 */
class ABlockWorkoutIsTrackedLikeTheGymTest {

    private static WorkoutBlockRepView rep(int n, Integer timeS, boolean done) {
        return new WorkoutBlockRepView(UUID.randomUUID(), n, timeS, null, done ? 90 : null, done, false);
    }

    private static WorkoutBlockLogView repeats(SportType sport) {
        return new WorkoutBlockLogView(UUID.randomUUID(), 2, Kind.WORK, 1000, null, "4:30/km", 90, null, null, false,
                sport, List.of(rep(1, 267, true), rep(2, 271, true), rep(3, null, false)));
    }

    private static WorkoutSessionView running(WorkoutBlockLogView... blocks) {
        return new WorkoutSessionView(UUID.randomUUID(), "Ripetute 6×1000", Instant.now().minusSeconds(1200), null,
                null, null, List.of(), null, SportType.RUNNING, List.of(blocks));
    }

    private static WorkoutBlockLogView cooldown() {
        return new WorkoutBlockLogView(UUID.randomUUID(), 3, Kind.COOLDOWN, null, 600, null, null, null, null, false,
                SportType.RUNNING, List.of(new WorkoutBlockRepView(UUID.randomUUID(), 1, 600, 1600, null, true, false)));
    }

    @Test
    @DisplayName("la carta del blocco: le caselle, il piano sopra, il passo calcolato e la spunta di ogni ripetuta")
    void theCardOfABlock() {
        WorkoutBlockLogView block = repeats(SportType.RUNNING);
        WorkoutBlockLogView cooldown = cooldown();
        WorkoutSessionView workout = running(block, cooldown);
        String page = new TrackerPages().with(workout).open(workout.id()).page();

        assertThat(page).contains("id=\"session-block-" + block.id() + "\"")
                .contains("Ripetute · 3 × 1000 m").contains("2/3")
                .contains(">Tempo<").contains(">Passo<").contains(">Rec<");
        // Il piano: 4:30/km su un chilometro sono 4:30, e il passo del bersaglio.
        assertThat(page).contains("<span class=\"session-plan\" aria-hidden=\"true\">4:30</span>");
        // Il tempo scritto, e il passo che ne viene: 4:27 su mille metri.
        assertThat(page).contains("name=\"time-" + block.reps().get(0).id() + "\"").contains("value=\"4:27\"");
        assertThat(page).as("il passo non si scrive: nessun nome, sola lettura")
                .doesNotContain("name=\"pace-").containsPattern("readonly[^>]*value=\"4:27\"|value=\"4:27\"[^>]*readonly");
        // La spunta di ogni ripetuta, e il recupero della scheda per il timer.
        assertThat(page).contains("name=\"toggle\" value=\"" + block.reps().get(2).id() + "\"")
                .contains("data-rest-plan=\"90\"");
        assertThat(page).contains("Aggiungi ripetuta").contains("Aggiungi un blocco")
                .doesNotContain("Aggiungi un esercizio");
        assertThat(page).as("il contatore in parti, come le serie").contains(">parti<");
        // Un blocco a tempo chiede la distanza fatta, in chilometri e con la virgola: la pagina si rende intera.
        assertThat(page).contains("name=\"dist-" + cooldown.reps().get(0).id() + "\"").contains("value=\"1,6\"")
                .contains(">Km<").contains("Defaticamento · 10:00").contains("</main>");
    }

    /**
     * Un blocco che nomina un esercizio del catalogo (V251, DA-FARE §108 lotto 2) lo dice nel titolo della sua carta, come
     * una stazione di Hyrox dice la sua: «Thruster con bilanciere», non «Lavoro». Il nome viene dal catalogo, nella lingua
     * della pagina; un id che il catalogo non ha lascia il titolo di prima, il tipo, invece di rompere la pagina.
     */
    @Test
    @DisplayName("nel tracker il titolo di un blocco che nomina un esercizio è il movimento")
    void aNamedBlockSaysItsExercise() {
        java.util.function.Function<String, WorkoutBlockLogView> block = id -> new WorkoutBlockLogView(UUID.randomUUID(),
                1, Kind.WORK, null, null, "21 × 43 kg", null, null, null, false, SportType.CROSSFIT,
                List.of(rep(1, null, false)), null, null, id);
        WorkoutBlockLogView thruster = block.apply("own_thruster");
        WorkoutBlockLogView gone = block.apply("un_id_che_non_c_e");
        WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "21-15-9", Instant.now().minusSeconds(600),
                null, null, null, List.of(), null, SportType.CROSSFIT, List.of(thruster, gone));
        String page = new TrackerPages().with(workout).open(workout.id()).page();

        assertThat(app.myono.view.TemplatePages.element(page, "id=\"session-block-" + thruster.id() + "\""))
                .as("un movimento che si conta dice ripetizioni e carico al posto della misura, anche a carta chiusa")
                .contains(">Thruster con bilanciere · 21 × 43 kg<");
        assertThat(app.myono.view.TemplatePages.element(page, "id=\"session-block-" + gone.id() + "\""))
                .contains(">Lavoro<").doesNotContain("un_id_che_non_c_e").doesNotContain("Lavoro · 21");
        assertThat(page).contains("</main>");

        // Un blocco di Hyrox che nomina un esercizio (25/11): il tempo e il recupero, come la slitta - non un passo al
        // chilometro su cinquanta metri di affondi.
        WorkoutBlockLogView lunges = new WorkoutBlockLogView(UUID.randomUUID(), 1, Kind.WORK, 50, null, "12 kg", null,
                null, null, false, SportType.HYROX, List.of(rep(1, null, false)), null, null, "Dumbbell_Lunges");
        assertThat(lunges.columns()).containsExactly(WorkoutBlockLogView.Column.TIME, WorkoutBlockLogView.Column.RECOVERY);
    }

    @Test
    @DisplayName("nel tracker un blocco detto a parole («Altro», 12/12) dice il suo titolo e, sotto, come si fa")
    void aToldBlockSaysItsWords() {
        WorkoutBlockLogView told = new WorkoutBlockLogView(UUID.randomUUID(), 1, Kind.WORK, null, 180, null, 60, null,
                null, false, SportType.OTHER, List.of(rep(1, null, false)), null, null, null, "Shadow boxing",
                "Jab, diretto, gancio.");
        WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "MMA · 60′", Instant.now().minusSeconds(600),
                null, null, null, List.of(), null, SportType.OTHER, List.of(told));
        String card = app.myono.view.TemplatePages.element(new TrackerPages().with(workout).open(workout.id()).page(),
                "id=\"session-block-" + told.id() + "\"");
        assertThat(card).contains(">Shadow boxing · 3:00<").doesNotContain(">Lavoro")
                .contains(">Jab, diretto, gancio.</p>");
    }

    @Test
    @DisplayName("le caselle per sport: il nuoto per cento metri, gli ergometri per cinquecento, CrossFit tempo e recupero")
    void theColumnsFollowTheSport() {
        WorkoutBlockLogView swim = new WorkoutBlockLogView(UUID.randomUUID(), 1, Kind.WORK, 100, null, "1:45/100m", 20,
                null, null, false, SportType.SWIMMING, List.of(rep(1, 103, true)));
        assertThat(swim.columns()).containsExactly(WorkoutBlockLogView.Column.TIME, WorkoutBlockLogView.Column.PACE,
                WorkoutBlockLogView.Column.RECOVERY);
        assertThat(swim.rows().get(0).cells().get(0).plan()).isEqualTo("1:45");
        assertThat(swim.rows().get(0).cells().get(1).value()).isEqualTo("1:43");

        WorkoutBlockLogView ski = new WorkoutBlockLogView(UUID.randomUUID(), 2, Kind.WORK, 1000, null, null, null,
                HyroxStation.SKI_ERG, null, false, SportType.HYROX, List.of(rep(1, 252, true)));
        assertThat(ski.paceMetres()).isEqualTo(500);
        assertThat(ski.rows().get(0).cells().get(1).value()).as("4:12 su mille metri sono 2:06 ai cinquecento")
                .isEqualTo("2:06");

        WorkoutBlockLogView sled = new WorkoutBlockLogView(UUID.randomUUID(), 3, Kind.WORK, 50, null, null, 60,
                HyroxStation.SLED_PUSH, null, false, SportType.HYROX, List.of(rep(1, null, false)));
        assertThat(sled.twoColumns()).as("una stazione si fa a tempo").isTrue();

        WorkoutBlockLogView metcon = new WorkoutBlockLogView(UUID.randomUUID(), 1, Kind.WORK, null, 360, "AMRAP", 120,
                null, null, false, SportType.CROSSFIT, List.of(rep(1, null, false)));
        assertThat(metcon.columns()).containsExactly(WorkoutBlockLogView.Column.TIME,
                WorkoutBlockLogView.Column.RECOVERY);

        WorkoutBlockLogView cooldown = new WorkoutBlockLogView(UUID.randomUUID(), 3, Kind.COOLDOWN, null, 600, null,
                null, null, null, false, SportType.RUNNING, List.of(rep(1, null, false)));
        assertThat(cooldown.columns()).as("un blocco a tempo chiede la distanza fatta")
                .containsExactly(WorkoutBlockLogView.Column.TIME, WorkoutBlockLogView.Column.DISTANCE,
                        WorkoutBlockLogView.Column.RECOVERY);
        assertThat(cooldown.measure()).isEqualTo("10:00");
        assertThat(cooldown.rows().get(0).cells().get(0).plan()).isEqualTo("10:00");
    }

    @Test
    @DisplayName("un salvataggio risponde la carta con il contatore fuori banda; un valore illeggibile e' un 422")
    void aSaveAnswersLikeTheGym() {
        WorkoutBlockLogView block = repeats(SportType.RUNNING);
        WorkoutSessionView workout = running(block);
        TrackerPages pages = new TrackerPages().with(workout);
        when(pages.sessions.saveBlock(eq(TrackerPages.ATHLETE), eq(workout.id()), eq(block.id()), any(), any(),
                anyBoolean())).thenReturn(Optional.of(""));

        TrackerPages.Answer saved = pages.saveBlock(workout.id(), block.id(), block.reps().get(2).id(), false,
                Map.of(), true);
        assertThat(saved.view()).isEqualTo("fragments/workout-blocks :: blockCard");
        assertThat(saved.html()).contains("id=\"session-block-" + block.id() + "\"")
                .contains("id=\"session-sets-done\"").contains("hx-swap-oob=\"true\"");

        when(pages.sessions.saveBlock(eq(TrackerPages.ATHLETE), eq(workout.id()), eq(block.id()), any(), any(),
                anyBoolean())).thenReturn(Optional.of("plan.blocks.error.duration"));
        TrackerPages.Answer refused = pages.saveBlock(workout.id(), block.id(), null, false,
                Map.of("time-" + block.reps().get(2).id(), "quattro"), true);
        assertThat(refused.response().getStatus()).isEqualTo(422);
        assertThat(refused.view()).isNull();

        TrackerPages.Answer withoutScript = pages.saveBlock(workout.id(), block.id(), null, false,
                Map.of("time-" + block.reps().get(2).id(), "quattro"), false);
        assertThat(withoutScript.view()).isEqualTo("redirect:/sessions/" + workout.id() + "#session-block-" + block.id());
        assertThat(withoutScript.flash()).containsEntry("errorBlockId", block.id())
                .containsEntry("gymError", "plan.blocks.error.duration");
    }

    @Test
    @DisplayName("a seduta finita le carte restano da leggere: niente da scrivere, niente da spuntare, niente da aggiungere")
    void aFinishedBlockWorkoutReads() {
        WorkoutBlockLogView block = repeats(SportType.RUNNING);
        WorkoutSessionView finished = new WorkoutSessionView(UUID.randomUUID(), "Ripetute", Instant.now().minusSeconds(3600),
                Instant.now(), null, null, List.of(), null, SportType.RUNNING, List.of(block));
        String page = new TrackerPages().with(finished).open(finished.id()).page();
        assertThat(page).contains("id=\"session-block-" + block.id() + "\"")
                .doesNotContain("Aggiungi ripetuta").doesNotContain("Aggiungi un blocco")
                .doesNotContain("Cosa hai fatto");
        assertThat(page).containsPattern("name=\"toggle\"[^>]*disabled|disabled[^>]*name=\"toggle\"");
    }
}
