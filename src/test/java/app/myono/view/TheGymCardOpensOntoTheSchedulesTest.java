package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DayPlan;
import app.myono.dto.PlannedSessionView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;

/**
 * <b>Una carta sola per la palestra di oggi, e aperta porta alle schede.</b>
 *
 * <p>Luca, 29/09: <i>«non deve essere così con due schede duplicate una sopra l'altra, ma bisogna lasciare solo la
 * card "In programma · oggi · Palestra", e quando la espando deve esserci il collegamento alle tue schede»</i>. La
 * carta «Schede palestra» compariva sotto a quella della seduta solo nei giorni di palestra: adesso e' la piega di
 * quella carta, e la home non la disegna piu' da sola.
 */
class TheGymCardOpensOntoTheSchedulesTest {

    private static final LocalDate OGGI = LocalDate.of(2026, 9, 29);

    private static PlannedSessionView session(SportType sport, LocalDate day) {
        return new PlannedSessionView(UUID.randomUUID(), sport, day, null, null, (short) 60, null, null, null,
                PlannedStatus.PLANNED, null, null);
    }

    private static String plans(LocalDate day, boolean showPlan, PlannedSessionView... sessions) {
        Map<String, Object> model = new HashMap<>();
        model.put("today", OGGI);
        model.put("weekPlans", List.of(new DayPlan(day, List.of(sessions))));
        model.put("openDay", day);
        model.put("showPlan", showPlan);
        model.put("plans", List.of(new TrainingPlanView(UUID.randomUUID(), "Spinta", null, List.of(), 0)));
        return TemplatePages.view("fragments/week-strip :: plans", model);
    }

    @Test
    @DisplayName("la palestra di oggi porta le schede dentro la sua piega")
    void todaysGymOpensOntoTheSchedules() {
        String html = plans(OGGI, true, session(SportType.STRENGTH, OGGI));
        String fold = TemplatePages.element(html, "<details class=\"next-planned-more\"");

        // Dal 06/10 una tessera, «Le tue schede» (oggi la seduta non ne ha una), e non l'elenco: TheDayCardIsTheSessionPanelTest.
        assertThat(fold).contains("class=\"plan-links\"").contains(">Le tue schede<").contains("href=\"/allenamento\"")
                .doesNotContain(">Spinta<");
    }

    @Test
    @DisplayName("una corsa, o la palestra di un altro giorno, no")
    void onlyTodaysGym() {
        assertThat(plans(OGGI, true, session(SportType.RUNNING, OGGI))).doesNotContain("plan-links");
        LocalDate domani = OGGI.plusDays(1);
        assertThat(plans(domani, true, session(SportType.STRENGTH, domani))).doesNotContain("plan-links");
        assertThat(plans(OGGI, false, session(SportType.STRENGTH, OGGI))).doesNotContain("plan-links");
    }

    @Test
    @DisplayName("e la home non disegna piu' la carta «Schede palestra» da sola")
    void theHomeHasNoSeparateCard() throws java.io.IOException {
        String home = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/templates/dashboard/index.html"))
                .replaceAll("(?s)<!--.*?-->", "");
        assertThat(home).doesNotContain("plan-card ::");
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/templates/fragments/plan-card.html")))
                .doesNotContain("th:fragment=\"planCard\"");
    }
}
