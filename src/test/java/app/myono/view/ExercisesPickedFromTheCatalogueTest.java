package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.GymBrief;
import app.myono.dto.GymBriefForm;

/**
 * Luca, 04/12: «Scelta esercizi catalogo ok ora». Nella creazione guidata gli esercizi si scelgono dal foglio del catalogo:
 * ognuno diventa una riga con il suo id, ci sono per forza nella scheda, e con «Solo questi esercizi» sono tutta la scheda.
 */
class ExercisesPickedFromTheCatalogueTest {

    private static GymBriefForm form(List<String> ids, List<String> names, boolean only) {
        GymBriefForm form = new GymBriefForm();
        form.setGymTimes("1");
        form.setGymPicked(ids);
        form.setGymPickedNames(names);
        form.setGymOnlyPicked(only);
        return form;
    }

    @Test
    @DisplayName("il brief tiene gli id validi, una volta ciascuno; «Solo questi» senza scelte non vale")
    void theBriefKeepsThePicks() {
        GymBrief brief = form(List.of("Barbell_Curl", "../etc", "Barbell_Curl", "Plank"), List.of(), true).read().brief();
        assertThat(brief.picked()).containsExactly("Barbell_Curl", "Plank");
        assertThat(brief.onlyPicked()).isTrue();
        assertThat(form(List.of(), List.of(), true).read().brief().onlyPicked()).isFalse();
        assertThat(brief.withMoreWords("più gambe").picked()).as("una revisione le tiene").containsExactly("Barbell_Curl", "Plank");
    }

    @Test
    @DisplayName("la pagina: il bottone del catalogo, lo stampo della riga, e dopo un rifiuto le scelte con «Solo questi esercizi»")
    void thePageShowsThePicks() {
        GymPages.Server server = new GymPages.Server();
        Map<String, Object> empty = server.newPlan("coach");
        String page = GymPages.newPage(empty);
        assertThat(page).contains("data-catalog-picks").contains("Scegli dal catalogo")
                .contains("data-catalog-picked-row").contains("data-catalog-picked-only hidden=\"hidden\"");

        Map<String, Object> back = server.newPlan("coach");
        back.put("gymForm", form(List.of("Barbell_Curl"), List.of("Curl con bilanciere"), true));
        String refused = GymPages.newPage(back);
        assertThat(refused).contains("value=\"Barbell_Curl\"").contains(">Curl con bilanciere<")
                .contains("Solo questi esercizi").doesNotContain("data-catalog-picked-only hidden=\"hidden\"");
    }
}
