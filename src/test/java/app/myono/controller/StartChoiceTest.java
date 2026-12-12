package app.myono.controller;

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

import app.myono.dto.AthleteNow;
import app.myono.dto.PlannedSessionView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.view.GymPages;

/**
 * «Scegli la scheda» (23/10, la soluzione A del mock di Luca): quale scheda tocca a lei, quale e' quella di oggi, e in che
 * ordine stanno le discipline. Dal 26/10 niente e' gia' scelto: la carta apre la scheda, e INIZIA non c'e' piu'. Luca: <i>«Questa pagina e le pagine intermedie che ottieni cliccando le varie voci in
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
                List.of(app.myono.dto.UniformBlocks.view(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WORK, 6,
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

    /** Il nome della scheda che tocca a lei, in palestra. */
    private static String due(StartChoice choice) {
        return of(choice, SportType.STRENGTH).plans().stream().filter(StartChoice.Option::isDue)
                .map(option -> option.plan().name()).findFirst().orElse(null);
    }

    @Test
    @DisplayName("tocca a lei: la scheda fatta meno di recente, e mai fatta viene prima di tutte")
    void theLeastRecentIsDue() {
        TrainingPlanView legs = gym("Gambe"), push = gym("Spinta"), arms = gym("Braccia");
        Map<UUID, Instant> lastDone = Map.of(legs.id(), on(TODAY.minusDays(8)), push.id(), on(TODAY.minusDays(1)),
                arms.id(), on(TODAY.minusDays(4)));

        StartChoice choice = StartChoice.of(List.of(push, legs, arms), lastDone, NOW, null, null);
        StartChoice.Discipline gymCard = of(choice, SportType.STRENGTH);
        assertThat(choice.open()).as("la prima disciplina che ha schede").isEqualTo(SportType.STRENGTH);
        assertThat(gymCard.plans()).extracting(StartChoice.Option::daysAgo).containsExactly(1, 8, 4);
        assertThat(gymCard.plans()).filteredOn(StartChoice.Option::isDue).extracting(o -> o.plan().name())
                .containsExactly("Gambe");

        TrainingPlanView fresh = gym("Nuova");
        StartChoice withANewOne = StartChoice.of(List.of(push, legs, fresh), lastDone, NOW, null, null);
        assertThat(due(withANewOne)).as("mai fatta: prima di tutte").isEqualTo("Nuova");
        assertThat(of(withANewOne, SportType.STRENGTH).plans().get(2).daysAgo()).isNull();

        StartChoice alone = StartChoice.of(List.of(legs), lastDone, NOW, null, null);
        assertThat(of(alone, SportType.STRENGTH).plans()).as("con una sola non tocca a nessuna")
                .noneMatch(StartChoice.Option::isDue);
    }

    @Test
    @DisplayName("a pari merito tocca alla prima della libreria; a una scheda vuota mai")
    void tiesAndEmptyPlans() {
        TrainingPlanView first = gym("Prima"), second = gym("Seconda");
        StartChoice tie = StartChoice.of(List.of(first, second), Map.of(), NOW, null, null);
        assertThat(due(tie)).isEqualTo("Prima");

        TrainingPlanView empty = new TrainingPlanView(UUID.randomUUID(), "Vuota", null, List.of(), 0);
        StartChoice withEmpty = StartChoice.of(List.of(empty, first), Map.of(first.id(), on(TODAY.minusDays(2))), NOW,
                null, null);
        assertThat(due(withEmpty)).as("«Esegui» la rimanderebbe a se' stessa").isEqualTo("Prima");
    }

    @Test
    @DisplayName("la scheda della seduta di oggi ha il segno «Oggi», e la sua disciplina e' aperta")
    void todaysPlanIsChosen() {
        TrainingPlanView legs = gym("Gambe"), push = gym("Spinta");
        TrainingPlanView intervals = run("Ripetute 6×1000");
        StartChoice choice = StartChoice.of(List.of(legs, push, intervals), Map.of(), NOW,
                today(SportType.RUNNING, intervals.id()), null);

        assertThat(choice.open()).isEqualTo(SportType.RUNNING);
        assertThat(choice.disciplines().get(0).sport()).as("aperta e prima, in vista").isEqualTo(SportType.RUNNING);
        assertThat(of(choice, SportType.RUNNING).plans().get(0).isToday()).isTrue();
    }

    @Test
    @DisplayName("in una disciplina col GPS la prima carta e' l'attivita' libera; nuoto e bici non ci sono piu' (12/12)")
    void aGpsDisciplineStartsFree() {
        TrainingPlanView intervals = run("Ripetute 6×1000");
        StartChoice choice = StartChoice.of(List.of(gym("Gambe"), intervals), Map.of(), NOW,
                today(SportType.RUNNING, null), null);

        assertThat(choice.open()).as("la disciplina della seduta di oggi").isEqualTo(SportType.RUNNING);
        StartChoice.Discipline running = of(choice, SportType.RUNNING);
        assertThat(running.gps()).isTrue();
        assertThat(running.plans()).noneMatch(StartChoice.Option::isDue);

        StartChoice.Discipline walk = of(choice, SportType.WALKING);
        assertThat(walk.gps()).isTrue();
        assertThat(walk.isEmpty()).as("senza schede c'e' l'attivita' libera").isFalse();
        assertThat(of(choice, SportType.CROSSFIT).isEmpty()).as("il CrossFit senza schede: solo «+ Nuova scheda»").isTrue();
        assertThat(choice.disciplines()).extracting(StartChoice.Discipline::sport)
                .doesNotContain(SportType.SWIMMING, SportType.CYCLING);
    }

    /**
     * Il nuoto è uscito dalle scelte il 12/12, ma una scheda di nuoto già salvata si apre, si sposta e si cancella: la sua
     * pastiglia resta finché l'atleta ne ha, senza «+ Nuova scheda». Trovato dalla revisione del ramo: le schede sparivano.
     */
    @Test
    @DisplayName("una scheda di nuoto già salvata resta in «Scegli la scheda», senza «+ Nuova scheda»; senza schede il nuoto non c'è")
    void aSavedSwimCardStays() {
        TrainingPlanView swim = new TrainingPlanView(UUID.randomUUID(), "Tecnica", null, List.of(), 0,
                SportType.SWIMMING, List.of());
        StartChoice choice = StartChoice.of(List.of(gym("Gambe"), swim), Map.of(), NOW, null, null);

        StartChoice.Discipline swimming = of(choice, SportType.SWIMMING);
        assertThat(swimming.plans()).extracting(option -> option.plan().name()).containsExactly("Tecnica");
        assertThat(swimming.schedulable()).as("niente schede nuove di nuoto").isFalse();
        assertThat(StartChoice.of(List.of(gym("Gambe")), Map.of(), NOW, null, null).disciplines())
                .extracting(StartChoice.Discipline::sport).doesNotContain(SportType.SWIMMING);
        assertThat(StartChoice.of(List.of(swim), Map.of(), NOW, null, null, StartChoice.Scope.GYM).disciplines())
                .as("non fra le schede di palestra").extracting(StartChoice.Discipline::sport)
                .doesNotContain(SportType.SWIMMING);
    }

    @Test
    @DisplayName("le pastiglie: l'aperta, poi quelle con schede, poi le altre, nell'ordine della libreria, e «Altro sport» in fondo")
    void theChipsOrder() {
        TrainingPlanView hyrox = new TrainingPlanView(UUID.randomUUID(), "Simulazione", null, List.of(), 0,
                SportType.HYROX, List.of());
        StartChoice choice = StartChoice.of(List.of(gym("Gambe"), hyrox), Map.of(), NOW, null, "CROSSFIT");

        assertThat(choice.open()).as("la disciplina chiesta dall'indirizzo").isEqualTo(SportType.CROSSFIT);
        assertThat(choice.disciplines()).extracting(StartChoice.Discipline::sport).containsExactly(SportType.CROSSFIT,
                SportType.STRENGTH, SportType.HYROX, SportType.RUNNING, SportType.TRAIL, SportType.WALKING,
                SportType.HIKING, SportType.OCR, SportType.OTHER);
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

    /**
     * «Schede palestra» e «Altre discipline» del menu (06/11, Davide: «Schede palestra: dedicato solo alla palestra / Altre
     * discipline: tutte le altre schede»): la palestra sola, senza pastiglie; le altre senza la palestra, aperte su una di
     * loro anche quando la seduta di oggi è di palestra; senza voce, tutte.
     */
    @Test
    @org.junit.jupiter.api.DisplayName("la palestra sola, o tutte le altre; senza voce, tutte")
    void theMenuSplitsGymFromTheRest() {
        StartChoice gymOnly = StartChoice.of(List.of(), Map.of(), NOW, null, null, StartChoice.Scope.of("palestra"));
        assertThat(gymOnly.disciplines()).extracting(StartChoice.Discipline::sport).containsExactly(SportType.STRENGTH);
        assertThat(gymOnly.single()).isTrue();
        assertThat(gymOnly.open()).isEqualTo(SportType.STRENGTH);

        StartChoice others = StartChoice.of(List.of(), Map.of(), NOW, null, "STRENGTH", StartChoice.Scope.of("altre"));
        assertThat(others.disciplines()).extracting(StartChoice.Discipline::sport).doesNotContain(SportType.STRENGTH)
                .contains(SportType.RUNNING, SportType.TRAIL);
        assertThat(others.open()).as("la palestra chiesta non c'è: una delle altre").isNotEqualTo(SportType.STRENGTH);
        assertThat(others.single()).isFalse();

        assertThat(StartChoice.of(List.of(), Map.of(), NOW, null, null, StartChoice.Scope.of(null)).disciplines())
                .extracting(StartChoice.Discipline::sport).contains(SportType.STRENGTH, SportType.RUNNING);
        assertThat(StartChoice.Scope.of("qualunque")).isEqualTo(StartChoice.Scope.ALL);
        assertThat(StartChoice.Scope.GYM.showsToday(SportType.TRAINING)).isTrue();
        assertThat(StartChoice.Scope.GYM.showsToday(SportType.RUNNING)).isFalse();
    }

    /**
     * Luca, 06/12: <i>«suddivisione "creata da te" "creata da myono" "importata"»</i>. Una scheda letta da una foto non sta
     * più fra quelle dell'atleta; una di Myono resta di Myono.
     */
    @Test
    @DisplayName("le schede si dividono in create dall'atleta, da Myono e importate")
    void threeOrigins() {
        TrainingPlanView shape = GymPages.forzaA();
        TrainingPlanView mine = gym("Spinta");
        TrainingPlanView myono = new TrainingPlanView(UUID.randomUUID(), "Di Myono", null, shape.exercises(),
                shape.totalSets(), SportType.STRENGTH, List.of(), true, false, null);
        TrainingPlanView photo = new TrainingPlanView(UUID.randomUUID(), "Dalla foto", null, shape.exercises(),
                shape.totalSets(), SportType.STRENGTH, List.of(), false, true, null);

        StartChoice.Discipline gym = of(StartChoice.of(List.of(photo, myono, mine), Map.of(), NOW, null, null),
                SportType.STRENGTH);

        assertThat(gym.mine()).extracting(option -> option.plan().name()).containsExactly("Spinta");
        assertThat(gym.fromMyono()).extracting(option -> option.plan().name()).containsExactly("Di Myono");
        assertThat(gym.imported()).extracting(option -> option.plan().name()).containsExactly("Dalla foto");
    }
}
