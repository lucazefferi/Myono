package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DayPlan;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;

/**
 * <b>Piu' di due sedute nello stesso giorno scorrono di lato</b> (Luca, 30/09: <i>«se ci sono piu' di due sessioni nello stesso
 * giorno, invece di impilarle verticalmente creando uno scroll infinito, mettile in uno slider a scorrimento orizzontale»</i>). Una o
 * due restano una sopra l'altra. Visto in Chromium sulla home intera, a 390: le tre carte in fila, la seconda che si affaccia.
 */
class ThreeSessionsSlideSidewaysTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 30);

    private static String plans(int sessions) {
        List<PlannedSessionView> day = new ArrayList<>();
        SportType[] sports = {SportType.WALKING, SportType.STRENGTH, SportType.RUNNING};
        for (int i = 0; i < sessions; i++) {
            day.add(new PlannedSessionView(UUID.randomUUID(), sports[i], TODAY, LocalTime.of(8 + i * 5, 0), null,
                    (short) 45, null, null, null, PlannedStatus.PLANNED, null, null));
        }
        Map<String, Object> model = new HashMap<>();
        model.put("weekPlans", List.of(new DayPlan(TODAY, day)));
        model.put("openDay", TODAY);
        model.put("today", TODAY);
        return TemplatePages.view("fragments/week-strip :: plans", model);
    }

    @Test
    @DisplayName("tre sedute: il giorno e' un carosello; due o una: una sopra l'altra")
    void moreThanTwoSlide() {
        assertThat(plans(3)).contains("class=\"week-plan-day is-slider\"");
        assertThat(plans(2)).contains("class=\"week-plan-day\"").doesNotContain("is-slider");
        assertThat(plans(1)).doesNotContain("is-slider");
    }

    @Test
    @DisplayName("il carosello va di lato, a scatti, con la carta dopo che si affaccia")
    void theSliderScrollsSideways() throws Exception {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        String rule = css.substring(css.indexOf(".week-plan-toggle:checked + .week-plan-day.is-slider {"));
        rule = rule.substring(0, rule.indexOf('}'));
        assertThat(rule).contains("flex-direction: row;").contains("overflow-x: auto;").contains("scroll-snap-type: x mandatory;");
        assertThat(css).contains(".week-plan-day.is-slider > .card { flex: 0 0 85%; scroll-snap-align: start; }");
    }
}
