package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteEventView;
import app.myono.dto.DayPlan;
import app.myono.dto.PlannedSessionView;
import app.myono.model.EventKind;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;

/**
 * <b>Un test ha la sua carta in «In programma»</b> (Luca, 03/11: *«Per le giornate in cui sono presenti test, crea una card
 * apposita in "in programma" con triangolo giallo con stessa foto della disciplina del test e trattalo come fosse una
 * gara»*). Come la gara: da sette giorni prima, con il giorno a sinistra; con la foto della disciplina e non le medaglie, il
 * cronometro e «Test». La seduta di test di quel giorno non ha una carta sua: la carta del test è lei.
 */
class TheTestHasItsCardTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 3);

    private static AthleteEventView event(EventKind kind, int daysAway, SportType sport) {
        return new AthleteEventView(UUID.randomUUID(), TODAY.plusDays(daysAway), kind, "Test dei 5 km",
                "Test · 5 km cronometrati", sport, daysAway, null, (short) 40, null, false);
    }

    @Test
    @DisplayName("la carta c'è da sette giorni prima fino al giorno stesso, e solo per un test")
    void fromSevenDaysBefore() {
        assertThat(AthleteEventView.testCardsOf(List.of(event(EventKind.TEST, 0, SportType.RUNNING)))).isNotEmpty();
        assertThat(AthleteEventView.testCardsOf(List.of(event(EventKind.TEST, 7, SportType.RUNNING)))).isNotEmpty();
        assertThat(AthleteEventView.testCardsOf(List.of(event(EventKind.TEST, 8, SportType.RUNNING)))).isEmpty();
        assertThat(AthleteEventView.testCardsOf(List.of(event(EventKind.RACE, 1, SportType.RUNNING)))).isEmpty();
    }

    @Test
    @DisplayName("la foto della disciplina del test: corsa, nuoto, palestra")
    void thePhotoOfItsDiscipline() {
        assertThat(event(EventKind.TEST, 0, SportType.RUNNING).cardPhoto()).isEqualTo("run");
        assertThat(event(EventKind.TEST, 0, SportType.SWIMMING).cardPhoto()).isEqualTo("swim");
        assertThat(event(EventKind.TEST, 0, SportType.STRENGTH).cardPhoto()).isEqualTo("gym");
        assertThat(event(EventKind.RACE, 0, SportType.RUNNING).cardPhoto()).as("la gara resta com'è").isEqualTo("race-run");
    }

    @Test
    @DisplayName("la carta: «Test · oggi», il cronometro, il nome, la disciplina e nella piega cosa fare")
    void theCardSaysIt() {
        Map<String, Object> model = new HashMap<>();
        model.put("testCard", event(EventKind.TEST, 0, SportType.RUNNING));
        String card = TemplatePages.view("fragments/week-strip :: testCard", model);

        assertThat(card).containsPattern("class=\"card next-planned week-plan race-card test-card\"\\s+data-photo=\"run\"")
                .containsPattern("class=\"next-planned-title is-big\"><span class=\"race-card-day\" aria-hidden=\"true\"><b>3</b><span>NOV</span></span><span>Test corsa</span></h3>")
                .contains(">Test<").contains("oggi")
                .as("la disciplina grande, il nome del test sotto (09/11)")
                .contains("<span class=\"race-card-name\">Test dei 5 km</span>")
                .contains("Test · 5 km cronometrati");

        model.put("testCard", null);
        assertThat(TemplatePages.view("fragments/week-strip :: testCard", model)).doesNotContain("test-card");
    }

    @Test
    @DisplayName("la seduta di test non ha una carta sua in «In programma»: le altre sedute del giorno sì")
    void theTestSessionGivesWay() {
        PlannedSessionView run = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null,
                new BigDecimal("9"), null, null, null, "Test · 5 km cronometrati", PlannedStatus.PLANNED, null, null);
        PlannedSessionView gym = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, TODAY, null, null,
                (short) 60, null, null, "Forza", PlannedStatus.PLANNED, null, null);
        DayPlan day = new DayPlan(TODAY, List.of(run, gym));

        DayPlan shown = day.withoutTests(List.of(event(EventKind.TEST, 0, SportType.RUNNING)));

        assertThat(shown.sessions()).containsExactly(gym);
        assertThat(day.withoutTests(List.of(event(EventKind.RACE, 0, SportType.RUNNING))).sessions())
                .as("una gara non toglie la corsa").containsExactly(run, gym);
    }
    /**
     * Un test annullato con la sua seduta non ha più la carta (10/11, Luca: «Test corsa è stato annullato ma rimane la card in
     * programma»). La data resta in calendario: rimessa la seduta, il test torna.
     */
    @Test
    @DisplayName("la corsa del giorno del test saltata, e nessun'altra da fare: il test è annullato; la palestra non conta")
    void aTestCalledOffWithItsSession() {
        AthleteEventView runTest = event(EventKind.TEST, 0, SportType.RUNNING);
        PlannedSessionView skippedRun = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null,
                new BigDecimal("5"), null, null, null, null, PlannedStatus.SKIPPED, null, null);
        PlannedSessionView gymDone = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, TODAY, null, null,
                (short) 60, null, null, null, PlannedStatus.DONE, null, null);
        PlannedSessionView openRun = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null,
                new BigDecimal("5"), null, null, null, null, PlannedStatus.PLANNED, null, null);

        assertThat(DayPlan.testCalledOff(Map.of(TODAY, List.of(skippedRun, gymDone)), runTest)).isTrue();
        assertThat(DayPlan.testCalledOff(Map.of(TODAY, List.of(openRun, gymDone)), runTest))
                .as("rimessa in programma: il test torna").isFalse();
        assertThat(DayPlan.testCalledOff(Map.of(TODAY, List.of(gymDone)), runTest))
                .as("senza una corsa quel giorno il test resta: non c'è niente di annullato").isFalse();
        assertThat(DayPlan.testCalledOff(Map.of(TODAY, List.of(skippedRun, openRun)), runTest))
                .as("un'altra corsa da fare quel giorno: il test c'è ancora").isFalse();
    }

    /** Un test fatto non ha più la carta (26/12: «Porcodio l'ho fatto il test!!», sotto «Inizia il test» del test di oggi). */
    @Test
    @DisplayName("la corsa del giorno del test fatta, e nessun'altra da fare: il test è fatto, e la carta non c'è più")
    void aTestDoneLeavesItsCard() {
        AthleteEventView runTest = event(EventKind.TEST, 0, SportType.RUNNING);
        PlannedSessionView doneRun = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null,
                new BigDecimal("5"), null, null, null, null, PlannedStatus.DONE, null, null);
        PlannedSessionView gymDone = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, TODAY, null, null,
                (short) 60, null, null, null, PlannedStatus.DONE, null, null);
        PlannedSessionView openRun = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null,
                new BigDecimal("5"), null, null, null, null, PlannedStatus.PLANNED, null, null);

        assertThat(DayPlan.testDone(Map.of(TODAY, List.of(doneRun, gymDone)), runTest)).isTrue();
        assertThat(DayPlan.testDone(Map.of(TODAY, List.of(gymDone)), runTest))
                .as("fatta la palestra, non la corsa: il test è ancora da fare").isFalse();
        assertThat(DayPlan.testDone(Map.of(TODAY, List.of(doneRun, openRun)), runTest))
                .as("un'altra corsa da fare quel giorno: il test resta").isFalse();
    }
}
