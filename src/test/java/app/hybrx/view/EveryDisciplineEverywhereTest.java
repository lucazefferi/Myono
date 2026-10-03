package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.SportType;

/**
 * <b>Ogni disciplina dappertutto</b> (Luca, 03/10, dopo un controllo che mostrava tre elenchi diversi: <i>«aggiungi le
 * discipline»</i>, <i>«rendile tutte discipline»</i>). Hyrox, OCR e CrossFit sono discipline; l'agenda, gli obiettivi,
 * la gara e l'allenamento a mano offrono lo stesso elenco; e il loro obiettivo sta nella tendina della disciplina.
 */
class EveryDisciplineEverywhereTest {

    @Test
    @DisplayName("palestra, Hyrox, OCR e CrossFit si chiudono a vicenda e chiudono il METCON; il generico chiude solo se' stesso")
    void theGymFamilyClosesItself() {
        for (SportType sport : new SportType[] {SportType.STRENGTH, SportType.HYROX, SportType.OCR, SportType.CROSSFIT}) {
            assertThat(sport.closes().get(0)).as("%s per prima", sport).isEqualTo(sport);
            assertThat(sport.closes()).as(sport.name()).contains(SportType.STRENGTH, SportType.TRAINING,
                    SportType.HYROX, SportType.OCR, SportType.CROSSFIT);
        }
        assertThat(SportType.TRAINING.closes()).containsExactly(SportType.TRAINING);
        assertThat(SportType.RUNNING.closes()).containsExactly(SportType.RUNNING);
        assertThat(SportType.normalize("Crossfit")).as("Strava").isEqualTo(SportType.CROSSFIT);
    }

    @Test
    @DisplayName("l'allenamento a mano chiede la distanza esattamente alle discipline a distanza che offre")
    void theManualFormAsksTheDistanceWhereTheServerWantsIt() throws Exception {
        String sheet = Files.readString(Path.of("src/main/resources/templates/fragments/manual-activity.html"));
        Matcher m = Pattern.compile("<div class=\"manual-field\" data-manual-for=\"([A-Z ]+)\">\\s*<p class=\"manual-field-label\""
                + " th:text=\"#\\{manual\\.field\\.km}\"").matcher(sheet);
        assertThat(m.find()).as("il campo della distanza").isTrue();
        Set<String> asked = new TreeSet<>(Arrays.asList(m.group(1).split(" ")));
        Set<String> distance = new TreeSet<>();
        SportType.declarable().stream().filter(SportType::isDistanceBased).forEach(s -> distance.add(s.name()));
        assertThat(asked).as("il server rifiuta una disciplina a distanza senza distanza").isEqualTo(distance);
        assertThat(sheet).contains("th:each=\"choice : ${T(app.hybrx.model.SportType).declarable()}\"");
    }

    @Test
    @DisplayName("sulla pagina degli obiettivi Hyrox, OCR e CrossFit sono discipline, e il loro obiettivo sta nella loro tendina")
    void theRaceGoalsFoldUnderTheirDiscipline() {
        String page = BodyPages.render("user/goals", new BodyPages.Goals().get().model());
        String disciplines = TemplatePages.element(page, "id=\"disciplines\"");
        assertThat(disciplines).doesNotContain("discipline-race");
        for (String sport : new String[] {"HYROX", "OCR", "CROSSFIT"}) {
            int row = disciplines.indexOf("value=\"" + sport + "\"");
            assertThat(row).as("la riga della disciplina %s", sport).isPositive();
            String rest = disciplines.substring(row);
            int next = rest.indexOf("<li class=\"discipline\"", 1);
            String own = next < 0 ? rest : rest.substring(0, next);
            assertThat(own).as("la tendina di %s ha il suo obiettivo", sport)
                    .contains("class=\"goal-fold\"").contains("id=\"goal-" + sport.toLowerCase() + "\"");
        }
    }
}
