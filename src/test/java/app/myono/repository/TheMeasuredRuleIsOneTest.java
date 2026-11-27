package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.service.ActivityService;

/**
 * «Calorie misurate da un dispositivo» è una regola sola, scritta in Java ({@code ActivityService.caloriesMeasured}, la pagina
 * dell'allenamento e «Cosa hai fatto») e ripetuta nella SQL dell'energia del giorno ({@code ActivityQueryRepository.DEVICE_KCAL}),
 * perché una query è una costante. Revisione indipendente del 27/11: la SQL contava anche la foto e la pagina no, e una seduta
 * unita a uno screen era «misurata» in un posto e «stima» nell'altro. Qui le due copie dicono le stesse fonti.
 */
class TheMeasuredRuleIsOneTest {

    @Test
    @DisplayName("la SQL dell'energia del giorno tiene fuori le stesse fonti della pagina, e chiede le calorie")
    void theSqlSaysTheSameSources() {
        String sql = ActivityQueryRepository.DEVICE_KCAL;
        String excluded = sql.substring(sql.indexOf("NOT IN"));
        for (String source : ActivityService.NOT_A_DEVICE) {
            assertThat(excluded).as("la fonte %s", source).contains("'" + source + "'");
        }
        assertThat(excluded.chars().filter(c -> c == '\'').count())
                .as("e nessun'altra").isEqualTo(2L * ActivityService.NOT_A_DEVICE.size());
        assertThat(sql).contains("s.calories IS NOT NULL").contains("s.user_id = a.user_id");
    }
}
