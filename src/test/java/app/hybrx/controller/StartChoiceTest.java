package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.dto.TrainingPlanView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;
import app.hybrx.view.GymPages;

/**
 * «Scegli la scheda» (23/10, la soluzione A del mock di Luca): cosa e' gia' scelto, perche' INIZIA sia un tocco solo, e in
 * che ordine stanno le discipline. Luca: <i>«Questa pagina e le pagine intermedie che ottieni cliccando le varie voci in
 * questa pagina devono sparire, in home deve rimanere il bottone che apriva questa pagina ma ora deve portare al flusso
 * nuovo definito nella soluzione A»</i>.
 */
class StartChoiceTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 23);
    private static final AthleteNow NOW = new AthleteNow(ROME, TODAY, LocalTime.of(18, 0));

    private static TrainingPlanView gym(String name) {
        TrainingPlanView shape = GymPages.forzaA();
        return new TrainingPlanView(UUID.randomUUID(), name, null, shape.exercises(), shape.totalSets());
    }

    private static TrainingPlanView run(String name) {
        return new TrainingPlanView(UUID.randomUUID(), name, null, List.of(), 0, SportType.RUNNING,
                List.of(app.hybrx.dto.UniformBlocks.view(UUID.randomUUID(), app.hybrx.model.TrainingPlanBlock.Kind.WORK, 6,
                        1000, null, "4:38/km", 90, null)));
    }

    /** Alle 20 di quel giorno, ora di Roma: una data e un'ora fisse, mai l'orologio vero. */
    private static Instant on(LocalDate day) {
        return ZonedDateTime.of(day, LocalTime.of(20, 0), ROME).toInstant();
    }

    private static PlannedSessionView today(SportType sport, UUID plan) {
        return new PlannedSessionView(UUID.randomUUID(), sport, TODAY, null, new BigDecimal("8.0"), (short) 75, plan,
                plan == null ? null : "Spinta", null, PlannedStatus.PLANNED, null, null,
                sport == SportType.RUNNING ? SessionKind.EASY_RUN : null);
    }

    private static StartChoice.Discipline of(StartChoice choice, SportType sport) {
        return choice.disciplines().stream().filter(one -> one.sport() == sport).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("tocca a lei: la scheda fatta meno di recente e' gia' scelta, e mai fatta viene prima di tutte")
    void theLeastRecentIsDue() {
        TrainingPlanView legs = gym("Gambe"), push = gym("Spinta"), arms = gym("Braccia");
        Map<UUID, Instant> lastDone = Map.of(legs.id(), on(TODAY.minusDays(8)), push.id(), on(TODAY.minusDays(1)),
                arms.id(), on(TODAY.minusDays(4)));

        StartChoice choice = StartChoice.of(List.of(push, legs, arms), lastDone, NOW, null, null);
        StartChoice.Discipline gymCard = of(choice, SportType.STRENGTH);
        assertThat(choice.open()).as("la prima disciplina che ha schede").isEqualTo(SportType.STRENGTH);
        assertThat(gymCard.chosen()).isEqualTo(legs.id().toString());
        assertThat(gymCard.plans()).extracting(StartChoice.Option::daysAgo).containsExactly(1, 8, 4);
        assertThat(gymCard.plans()).filteredOn(StartChoice.Option::isDue).extracting(o -> o.plan().name())
                .containsExactly("Gambe");
        assertThat(choice.chosenPlan()).map(o -> o.plan().name()).contains("Gambe");

        TrainingPlanView fresh = gym("Nuova");
        StartChoice withANewOne = StartChoice.of(List.of(push, legs, fresh), lastDone, NOW, null, null);
        assertThat(of(withANewOne, SportType.STRENGTH).chosen()).as("mai fatta: prima di tutte")
                .isEqualTo(fresh.id().toString());
        assertThat(of(withANewOne, SportType.STRENGTH).plans().get(2).daysAgo()).isNull();

        StartChoice alone = StartChoice.of(List.of(legs), lastDone, NOW, null, null);
        assertThat(of(alone, SportType.STRENGTH).chosen()).as("una scheda sola e' la scelta")
                .isEqualTo(legs.id().toString());
        assertThat(of(alone, SportType.STRENGTH).plans()).as("ma con una sola non tocca a nessuna")
                .noneMatch(StartChoice.Option::isDue);
    }

    @Test
    @DisplayName("a pari merito la prima della libreria; una scheda vuota non e' mai la scelta")
    void tiesAndEmptyPlans() {
        TrainingPlanView first = gym("Prima"), second = gym("Seconda");
        StartChoice tie = StartChoice.of(List.of(first, second), Map.of(), NOW, null, null);
        assertThat(of(tie, SportType.STRENGTH).chosen()).isEqualTo(first.id().toString());

        TrainingPlanView empty = new TrainingPlanView(UUID.randomUUID(), "Vuota", null, List.of(), 0);
        StartChoice withEmpty = StartChoice.of(List.of(empty, first), Map.of(first.id(), on(TODAY.minusDays(2))), NOW,
                null, null);
        assertThat(of(withEmpty, SportType.STRENGTH).chosen()).as("«Esegui» la rimanderebbe a se' stessa")
                .isEqualTo(first.id().toString());
    }

    @Test
    @DisplayName("la scheda della seduta di oggi e' gia' scelta, col segno «Oggi», e la sua disciplina e' aperta")
    void todaysPlanIsChosen() {
        TrainingPlanView legs = gym("Gambe"), push = gym("Spinta");
        TrainingPlanView intervals = run("Ripetute 6×1000");
        StartChoice choice = StartChoice.of(List.of(legs, push, intervals), Map.of(), NOW,
                today(SportType.RUNNING, intervals.id()), null);

        assertThat(choice.open()).isEqualTo(SportType.RUNNING);
        assertThat(choice.disciplines().get(0).sport()).as("aperta e prima, in vista").isEqualTo(SportType.RUNNING);
        assertThat(of(choice, SportType.RUNNING).chosen()).as("la scheda di oggi, non la corsa libera")
                .isEqualTo(intervals.id().toString());
        assertThat(of(choice, SportType.RUNNING).plans().get(0).isToday()).isTrue();
        assertThat(choice.chosenIsFree()).isFalse();
    }

    @Test
    @DisplayName("in una disciplina col GPS la scelta e' l'attivita' libera; la bici c'e' anche senza schede")
    void aGpsDisciplineStartsFree() {
        TrainingPlanView intervals = run("Ripetute 6×1000");
        StartChoice choice = StartChoice.of(List.of(gym("Gambe"), intervals), Map.of(), NOW,
                today(SportType.RUNNING, null), null);

        assertThat(choice.open()).as("la disciplina della seduta di oggi").isEqualTo(SportType.RUNNING);
        StartChoice.Discipline running = of(choice, SportType.RUNNING);
        assertThat(running.gps()).isTrue();
        assertThat(running.chosen()).isEqualTo("gps:RUNNING").isEqualTo(running.freeValue());
        assertThat(running.plans()).noneMatch(StartChoice.Option::isDue);
        assertThat(choice.chosenIsFree()).isTrue();
        assertThat(choice.chosenPlan()).isEmpty();

        StartChoice.Discipline ride = of(choice, SportType.CYCLING);
        assertThat(ride.gps()).isTrue();
        assertThat(ride.schedulable()).as("la bici non ha schede: niente «+ Nuova scheda»").isFalse();
        assertThat(ride.isEmpty()).isFalse();
        assertThat(of(choice, SportType.SWIMMING).isEmpty()).as("il nuoto senza schede: solo «+ Nuova scheda»").isTrue();
        assertThat(of(choice, SportType.SWIMMING).chosen()).isNull();
    }

    @Test
    @DisplayName("le pastiglie: l'aperta, poi quelle con schede, poi le altre, nell'ordine della libreria")
    void theChipsOrder() {
        TrainingPlanView hyrox = new TrainingPlanView(UUID.randomUUID(), "Simulazione", null, List.of(), 0,
                SportType.HYROX, List.of());
        StartChoice choice = StartChoice.of(List.of(gym("Gambe"), hyrox), Map.of(), NOW, null, "CROSSFIT");

        assertThat(choice.open()).as("la disciplina chiesta dall'indirizzo").isEqualTo(SportType.CROSSFIT);
        assertThat(choice.disciplines()).extracting(StartChoice.Discipline::sport).containsExactly(SportType.CROSSFIT,
                SportType.STRENGTH, SportType.HYROX, SportType.RUNNING, SportType.SWIMMING, SportType.TRAIL,
                SportType.CYCLING, SportType.WALKING, SportType.HIKING, SportType.OCR);
        assertThat(StartChoice.of(List.of(), Map.of(), NOW, null, "garbage").open()).as("niente schede, niente oggi")
                .isEqualTo(SportType.RUNNING);
        assertThat(StartChoice.of(List.of(), Map.of(), NOW, today(SportType.TRAINING, null), null).open())
                .as("un circuito di oggi apre la palestra").isEqualTo(SportType.STRENGTH);
    }

    @Test
    @DisplayName("«quanti giorni fa» e' nel calendario dell'atleta: le 23:30 di ieri a Roma sono ieri, non oggi")
    void daysAgoIsTheAthletesCalendar() {
        Instant lateYesterday = ZonedDateTime.of(TODAY.minusDays(1), LocalTime.of(23, 30), ROME).toInstant();
        assertThat(StartChoice.daysAgo(lateYesterday, NOW)).isEqualTo(1);
        assertThat(StartChoice.daysAgo(on(TODAY), NOW)).isZero();
        assertThat(StartChoice.daysAgo(null, NOW)).isNull();
    }
}
