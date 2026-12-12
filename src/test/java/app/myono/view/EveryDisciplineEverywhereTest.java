package app.myono.view;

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

import app.myono.model.SportType;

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
        assertThat(SportType.SWIMMING.closes()).containsExactly(SportType.SWIMMING);
        assertThat(SportType.normalize("Crossfit")).as("il nome di una fonte esterna").isEqualTo(SportType.CROSSFIT);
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
        assertThat(sheet).as("le tessere offrono le dichiarabili")
                .contains("th:with=\"declarable=${T(app.myono.model.SportType).declarable()}\"")
                .contains("fragments/sport-tiles :: tiles(${declarable},");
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

    /**
     * Ogni elenco di sagome scritto per caso ({@code th:case="'running'"}) ha tutte le discipline che si scelgono. Luca, 05/10,
     * con la settimana della home che scriveva «Cros sFit» a lettere spezzate dove c'era una seduta di CrossFit: la settimana e
     * l'agenda avevano i loro elenchi, fermi a corsa, camminata, palestra, nuoto, trekking e bici.
     */
    @Test
    @DisplayName("ogni elenco di sagome per disciplina ha tutte le discipline che si scelgono")
    void everyIconSwitchHasEveryDiscipline() throws Exception {
        Pattern sw = Pattern.compile("(?s)th:switch=\\\"[^\\\"]*\\\">(.*?)th:case=\\\"\\*\\\"");
        int switches = 0;
        for (String file : new String[] {"training/planned.html", "fragments/week-strip.html"}) {
            String page = Files.readString(Path.of("src/main/resources/templates", file));
            Matcher m = sw.matcher(page);
            while (m.find()) {
                String cases = m.group(1);
                if (!cases.contains("th:case=\"'running'\"")) {
                    continue;
                }
                switches++;
                for (SportType sport : SportType.declarable()) {
                    String suffix = sport.name().toLowerCase(java.util.Locale.ROOT);
                    assertThat(cases).as("%s, un elenco di sagome senza %s", file, sport)
                            .contains("th:case=\"'" + suffix + "'\"");
                }
            }
        }
        assertThat(switches).as("gli elenchi trovati").isGreaterThanOrEqualTo(9);
    }

    /**
     * I record hanno un'area per ogni disciplina che si sceglie, più «Altro», e la distanza più lunga per corsa, trail,
     * camminata, trekking e nuoto (Luca, 05/10: <i>«In tutti i campi di selezione di discipline deve apparire questa
     * lista, anche nei record»</i>, <i>«Devo poter inserire anche record di distanza massima per corsa camminata trekking
     * trail running e nuoto»</i>).
     */
    @Test
    @DisplayName("una tendina dei record con tutte le discipline, e la distanza più lunga dove serve")
    void theRecordsHaveEveryDiscipline() {
        assertThat(app.myono.model.RecordArea.values()).as("una per disciplina, più il nuoto di prima e «Altro»")
                .hasSize(SportType.declarable().size() + 2);
        assertThat(app.myono.model.RecordChoice.all().stream()
                        .filter(app.myono.model.RecordChoice::longest)
                        .map(choice -> choice.area().name()).toList())
                .as("il nuoto non si offre più (12/12)").containsExactly("RUN", "TRAIL", "WALK", "HIKE");
        app.myono.model.RecordChoice longest = app.myono.model.RecordChoice.from("run-longest");
        assertThat(longest.measure()).isEqualTo(app.myono.model.RecordMeasure.DISTANCE);
        assertThat(longest.labels()).isEqualTo("none");
        assertThat(app.myono.model.RecordChoice.from("gym-longest").longest())
                .as("la palestra non ha una distanza").isFalse();
    }
}
