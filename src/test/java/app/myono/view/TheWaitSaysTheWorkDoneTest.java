package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.service.GymProgress;

/**
 * Luca, 18/12: <i>«"leggo il tuo profilo" "verifico i tuoi infortuni" "leggo le tue indicazioni" ecc [...] così fa capire
 * all'utente che c'è lavoro dietro e l'attesa è motivata»</i>. The line above the bar says what the designer said it is doing;
 * the card being written keeps its own words, and so does the plan's last step.
 */
class TheWaitSaysTheWorkDoneTest {

    private static String line(GymProgress.Shown shown, boolean planFinal) {
        Map<String, Object> model = new HashMap<>();
        model.put("planWait", true);
        model.put("draftProgress", shown);
        if (planFinal) {
            model.put("planFinal", true);
        }
        String page = TemplatePages.view("fragments/proposal-wait :: progress(oob=false)", model);
        return TemplatePages.element(page, "class=\"proposal-wait-step-label\"");
    }

    @Test
    @DisplayName("la riga dice il lavoro vero, con le zone dei dolori nella lingua della pagina")
    void theLineSaysTheWork() {
        assertThat(line(new GymProgress.Shown(GymProgress.Step.PROFILE, 5, 0, 1,
                new GymProgress.Said("plan.wait.say.minding", List.of("knee", "calf"))), false))
                .contains("Tengo conto di dolori e infortuni: ginocchio, polpaccio");
        assertThat(line(new GymProgress.Shown(GymProgress.Step.CHECK, 80, 0, 1,
                new GymProgress.Said("plan.wait.say.repair", List.of())), false))
                .contains("Sostituisco un esercizio che non puoi fare");
    }

    @Test
    @DisplayName("mentre scrive una scheda e alla fine del piano le parole restano quelle del passo")
    void theCardAndThePlanKeepTheirWords() {
        GymProgress.Said said = new GymProgress.Said("plan.wait.say.week", List.of());
        assertThat(line(new GymProgress.Shown(GymProgress.Step.WRITE, 40, 0, 2, said), false)).contains("Scrivo la scheda 1")
                .doesNotContain("Imposto la settimana");
        assertThat(line(new GymProgress.Shown(GymProgress.Step.CHECK, 90, 0, 2, said), true)).doesNotContain("Imposto");
        assertThat(line(new GymProgress.Shown(GymProgress.Step.PLAN, 20, 0, 2, null), false)).as("nothing said, the step")
                .isNotBlank();
    }
}
