package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PlanSetView;
import app.hybrx.dto.ScannedSchedule.ScannedSet;
import app.hybrx.dto.SetFields;
import app.hybrx.dto.WorkoutSetLogView;

/**
 * Il recupero di una scheda può essere un intervallo (01/11, un tester dopo la scheda letta dalle foto: <i>«sui recuperi
 * che si segnano in modo automatico, sembra non ci stia il recupero segnato tipo così "90/120"»</i>). Si scrive «90/120» o
 * «90-120», il timer parte dal più corto, la seduta dice «90-120» sopra la scatola, e la foto lo legge.
 */
class ARestCanBeARangeTest {

    @Test
    @DisplayName("«90/120», «90-120» e «90 / 120» sono 90 fino a 120; «90» è un recupero solo; vuoto non è niente")
    void aRangeIsRead() {
        for (String typed : new String[] {"90/120", "90-120", " 90 / 120 "}) {
            assertThat(SetFields.planRest(typed)).as(typed).isEqualTo(new SetFields.Rest((short) 90, (short) 120));
        }
        assertThat(SetFields.planRest("90")).isEqualTo(new SetFields.Rest((short) 90, null));
        assertThat(SetFields.planRest("90/90")).as("lo stesso due volte").isEqualTo(new SetFields.Rest((short) 90, null));
        assertThat(SetFields.planRest("")).isEqualTo(SetFields.Rest.NONE);
        assertThat(SetFields.unreadablePlanRest("")).isFalse();
    }

    @Test
    @DisplayName("al rovescio, oltre l'ora, una parola o un decimale: non si legge, e la scheda rifiuta")
    void whatIsNotARestIsRefused() {
        for (String typed : new String[] {"120/90", "90/5000", "4000", "un minuto", "1,5", "90/", "/120", "90//120"}) {
            assertThat(SetFields.unreadablePlanRest(typed)).as(typed).isTrue();
        }
    }

    @Test
    @DisplayName("la forma della pagina e quella del server sono la stessa, e la seduta resta a un numero solo")
    void thePageAndTheServerAgree() {
        Pattern page = Pattern.compile(SetFields.PLAN_REST_PATTERN);
        assertThat(page.matcher("90/120").matches()).isTrue();
        assertThat(page.matcher("90-120").matches()).isTrue();
        assertThat(page.matcher("90 / 120").matches()).isTrue();
        assertThat(SetFields.PLAN_REST_PATTERN).as("niente / dentro le parentesi quadre: con il flag v non vale")
                .doesNotContainPattern("\\[[^\\]]*/[^\\]]*\\]");
        assertThat(Pattern.compile(SetFields.REST_PATTERN).matcher("90/120").matches())
                .as("il recupero preso in seduta è uno").isFalse();
    }

    @Test
    @DisplayName("nella scatola si riscrive «90/120», sopra la scatola della seduta si legge «90-120»")
    void itIsWrittenBack() {
        assertThat(new PlanSetView(null, (short) 1, "8", null, (short) 90, (short) 120).restForInput()).isEqualTo("90/120");
        assertThat(new PlanSetView(null, (short) 1, "8", null, (short) 90).restForInput()).isEqualTo("90");
        assertThat(new ScannedSet("8", null, (short) 90, (short) 120).restForInput()).isEqualTo("90/120");
        assertThat(new WorkoutSetLogView(null, "8", null, (short) 90, "8", null, (short) 90, false, false, (short) 120)
                .plannedRestLabel()).isEqualTo("90-120");
        assertThat(new WorkoutSetLogView(null, "8", null, (short) 90, "8", null, (short) 90, false).plannedRestLabel())
                .isEqualTo("90");
    }

    @Test
    @DisplayName("dalla foto: «restUpToSeconds» sopra al recupero si tiene, sotto o senza recupero no")
    void thePhotoReadsIt() {
        var json = app.hybrx.TestJson.mapper().readTree("""
                {"exercises":[{"name":"Panca","sets":[
                  {"reps":"8","restSeconds":90,"restUpToSeconds":120},
                  {"reps":"8","restSeconds":90,"restUpToSeconds":60},
                  {"reps":"8","restUpToSeconds":120},
                  {"reps":"8","restSeconds":90}]}]}""");
        var sets = GymExercisesJson.read(json.path("exercises")).get(0).sets();
        assertThat(sets).extracting(ScannedSet::restUpToSeconds).containsExactly((short) 120, null, null, null);
        assertThat(sets).extracting(ScannedSet::restSeconds).containsExactly((short) 90, (short) 90, null, (short) 90);
    }

    @Test
    @DisplayName("un carico riportato sulla scheda tiene l'intervallo; un recupero nuovo scritto da solo lo toglie")
    void aLoadWrittenBackKeepsIt() {
        var plan = new app.hybrx.model.TrainingPlan(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), "Scheda");
        var set = plan.addExercise(java.util.UUID.randomUUID(), "Panca", null)
                .addSet(java.util.UUID.randomUUID(), "8", null, (short) 90, (short) 120);
        set.update("8", new java.math.BigDecimal("62.5"), (short) 90);
        assertThat(set.getRestUpToSeconds()).as("la fine di una seduta, la scala di un carico").isEqualTo((short) 120);
        set.update("8", new java.math.BigDecimal("62.5"), (short) 150);
        assertThat(set.getRestUpToSeconds()).isNull();
        set.update("8", null, (short) 90, (short) 60);
        assertThat(set.getRestUpToSeconds()).as("più corto del recupero: la colonna non lo vuole").isNull();
    }
}
