package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import app.myono.dto.PlanBlocksForm;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.TrainingPlanRepository;

/**
 * Luca, 04/12, con «Oggi · Corsa · Ripetute» che portava a «Scegli la scheda»: <i>«ogni tipo di allenamento che mette a piani
 * deve avere una controparte eseguibile live, se non c'è la crea per l'occasione»</i>. Il testo della seduta è il messaggio
 * {@code planWorkout.*} con i numeri del piano: da lì si torna alla seduta e ai suoi numeri, e se ne fanno i blocchi.
 */
class APlannedSessionGetsItsCardTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static ReloadableResourceBundleMessageSource bundle() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("classpath:messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private static final ReloadableResourceBundleMessageSource MESSAGES = bundle();

    private final TrainingPlanService cards = mock(TrainingPlanService.class);
    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final PlannedSessionCards reader = new PlannedSessionCards(MESSAGES, cards, plans, sessions,
            new ExerciseCatalog(app.myono.TestJson.mapper()));

    /** Il testo come lo scrive il piano ({@code PlanCalendar.note}): il messaggio con i numeri, nella lingua dell'atleta. */
    private static String note(PlanWriter.Workout workout, Locale locale, Object... args) {
        return MESSAGES.getMessage("planWorkout." + workout.messageSuffix(), args, locale);
    }

    /** I numeri come li passa il generatore ({@code PlanWriter.session}), per ogni seduta che diventa blocchi. */
    private static final Map<PlanWriter.Workout, Object[]> WRITTEN = Map.ofEntries(
            Map.entry(PlanWriter.Workout.RUN_THRESHOLD, new Object[] {3, 8, "4:38", 60}),
            Map.entry(PlanWriter.Workout.RUN_INTERVALS, new Object[] {5, "1.000", "4:10", 150}),
            Map.entry(PlanWriter.Workout.RUN_PROGRESSIVE, new Object[] {new BigDecimal("8.5"), "5:40", "4:50"}),
            Map.entry(PlanWriter.Workout.RUN_WALK, new Object[] {8, 2, 1}),
            Map.entry(PlanWriter.Workout.RUN_TEST, new Object[] {5}),
            Map.entry(PlanWriter.Workout.RUN_FARTLEK, new Object[] {10, "4:25"}),
            Map.entry(PlanWriter.Workout.RUN_HILLS, new Object[] {8}),
            Map.entry(PlanWriter.Workout.RUN_STRIDES, new Object[] {new BigDecimal("7.5"), "5:55", 6}),
            Map.entry(PlanWriter.Workout.RUN_LONG_FINISH, new Object[] {new BigDecimal("24"), "6:10", 8, "5:25"}),
            Map.entry(PlanWriter.Workout.RUN_LONG_BUILD, new Object[] {new BigDecimal("12"), "6:55", 3, "6:25"}),
            Map.entry(PlanWriter.Workout.SWIM_EASY, new Object[] {"1.500", "2:05"}),
            Map.entry(PlanWriter.Workout.SWIM_LONG, new Object[] {"2.000", "2:10"}),
            Map.entry(PlanWriter.Workout.SWIM_TECHNIQUE, new Object[] {"1.200"}),
            Map.entry(PlanWriter.Workout.SWIM_PACE, new Object[] {10, 15, "1:55"}),
            Map.entry(PlanWriter.Workout.SWIM_SPEED, new Object[] {8, "0:48"}),
            Map.entry(PlanWriter.Workout.SWIM_TEST, new Object[] {400}),
            Map.entry(PlanWriter.Workout.WALK_BRISK, new Object[] {5}),
            Map.entry(PlanWriter.Workout.WALK_TEST, new Object[] {}),
            Map.entry(PlanWriter.Workout.HIKE_HILLS, new Object[] {7}),
            Map.entry(PlanWriter.Workout.HIKE_TEST, new Object[] {}));

    private static SportType sportOf(PlanWriter.Workout workout) {
        String name = workout.name();
        return name.startsWith("SWIM") ? SportType.SWIMMING : name.startsWith("WALK") ? SportType.WALKING
                : name.startsWith("HIKE") ? SportType.HIKING : SportType.RUNNING;
    }

    @Test
    @DisplayName("ogni seduta a blocchi del piano si riconosce dal suo testo, nelle due lingue, e diventa blocchi")
    void everyPlannedWorkoutBecomesBlocks() {
        for (Map.Entry<PlanWriter.Workout, Object[]> one : WRITTEN.entrySet()) {
            for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
                String written = note(one.getKey(), locale, one.getValue());
                Optional<PlannedSessionCards.Read> read = reader.read(written);
                assertThat(read).as(one.getKey() + " in " + locale + ": " + written).isPresent();
                assertThat(read.get().workout()).isEqualTo(one.getKey());
                assertThat(reader.rows(read.get(), sportOf(one.getKey()), locale)).as(one.getKey() + " ha i suoi blocchi")
                        .isNotEmpty();
            }
        }
    }

    /**
     * 16/12: the test of a beginner is 2,5 km (PlanWriter.runTestKm), written with the comma in Italian and read back; and the
     * card is the test alone (Luca: «riscaldamento libero [...] con avvio attività solo sui 5k senza registrare
     * riscaldamento»), with a mark of its own so a card born with the warm-up is not reused.
     */
    @Test
    @DisplayName("il test da 2,5 km è un blocco solo di 2500 metri tutti fuori, nelle due lingue, senza riscaldamento")
    void theShortTestIsTwoAndAHalf() {
        for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
            PlannedSessionCards.Read read = reader.read(note(PlanWriter.Workout.RUN_TEST, locale, new BigDecimal("2.5")))
                    .orElseThrow();
            List<PlanBlocksForm.BlockRow> rows = reader.rows(read, SportType.RUNNING, locale);
            assertThat(rows).as(locale.toString()).singleElement()
                    .satisfies(row -> assertThat(row.getSets()).singleElement()
                            .satisfies(set -> assertThat(set.getAmount()).isEqualTo("2500")));
            assertThat(PlannedSessionCards.isRunTest(read.mark())).isTrue();
        }
        assertThat(PlannedSessionCards.isRunTest("plan:run_test:5")).as("la scheda di prima, con il riscaldamento")
                .isFalse();
    }

    /** A note written before 16/12, with the warm-up in its words, still becomes the test alone. */
    @Test
    @DisplayName("la nota di un test scritta prima del 16/12 diventa lo stesso il test da solo")
    void anOldNoteBecomesTheTestAlone() {
        String before = "Test · 5 km cronometrati · Riscaldamento: 15′ lenti, poi 3 allunghi da 20″ (veloci ma sciolti) e 2′"
                + " di pausa. Prova: avvia il cronometro e corri 5 km in piano al ritmo più alto che tieni uguale fino in fondo;"
                + " fermalo ai 5 km. Poi 10′ lenti. Scrivi solo il tempo dei 5 km.";
        PlannedSessionCards.Read read = reader.read(before).orElseThrow();
        assertThat(read.workout()).isEqualTo(PlanWriter.Workout.RUN_TEST);
        assertThat(reader.rows(read, SportType.RUNNING, Locale.ITALIAN)).singleElement();
    }

    /** Davide, 28/12, on seven weeks of proposal: <i>«Tutte le settimane sono identiche»</i>. The row says the number. */
    @Test
    @DisplayName("la riga di una settimana dice il numero della seduta: 9 km, 3 × 5′, 7 × 400 m")
    void theRowSaysTheNumber() {
        for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
            assertThat(PlannedSessionCards.amount(MESSAGES, note(PlanWriter.Workout.RUN_LONG, locale, new BigDecimal("9"), "6:10")))
                    .contains("9 km");
            assertThat(PlannedSessionCards.amount(MESSAGES, note(PlanWriter.Workout.RUN_LONG_BUILD, locale, new BigDecimal("12"),
                    "6:10", new BigDecimal("3"), "5:30"))).contains("12 km");
            assertThat(PlannedSessionCards.amount(MESSAGES, note(PlanWriter.Workout.RUN_THRESHOLD, locale, 3, 5, "5:00", 90)))
                    .contains("3 × 5′");
            assertThat(PlannedSessionCards.amount(MESSAGES, note(PlanWriter.Workout.RUN_INTERVALS, locale, 7, "400", "4:40", 90)))
                    .contains("7 × 400 m");
            assertThat(PlannedSessionCards.amount(MESSAGES, note(PlanWriter.Workout.RUN_HILLS, locale, 9))).contains("9 × 60″");
            assertThat(PlannedSessionCards.amount(MESSAGES, note(PlanWriter.Workout.GYM_HEAVY, locale, 60, 4)))
                    .as("una palestra ha la sua scheda").isEmpty();
        }
        assertThat(PlannedSessionCards.amount(MESSAGES, "Lungo con gli amici")).as("parole dell'atleta").isEmpty();
        assertThat(PlannedSessionCards.amount(MESSAGES, null)).isEmpty();
    }

    @Test
    @DisplayName("la soglia: 15' facili, 3×8' a 4:38/km con 60\" di corsa lenta, 10' di defaticamento")
    void theThresholdIsWhatItSays() {
        PlannedSessionCards.Read read = reader.read(note(PlanWriter.Workout.RUN_THRESHOLD, Locale.ITALIAN, 3, 8, "4:38", 60))
                .orElseThrow();
        assertThat(read.args()).containsExactly("3", "8", "4:38", "60");
        List<PlanBlocksForm.BlockRow> rows = reader.rows(read, SportType.RUNNING, Locale.ITALIAN);
        assertThat(rows).extracting(PlanBlocksForm.BlockRow::getKind).containsExactly("WARMUP", "WORK", "COOLDOWN");
        assertThat(rows.get(0).getSets()).singleElement().satisfies(set -> assertThat(set.getAmount()).isEqualTo("15:00"));
        assertThat(rows.get(1).getSets()).hasSize(3).allSatisfy(set -> {
            assertThat(set.getAmount()).isEqualTo("8:00");
            assertThat(set.getTarget()).isEqualTo("4:38/km");
            assertThat(set.getRecoveryMode()).isEqualTo("JOGGING");
        });
        assertThat(rows.get(1).getSets().get(0).getRecovery()).isEqualTo("1:00");
        assertThat(rows.get(2).getSets()).singleElement().satisfies(set -> assertThat(set.getAmount()).isEqualTo("10:00"));
    }

    /** 20/12: the long run with a race-pace finish is its two parts, and a recovery or medium-long run starts live. */
    @Test
    @DisplayName("il lungo con finale: 16 km al passo del lungo, poi 8 al passo gara")
    void theLongRunWithAFinishIsTwoParts() {
        PlannedSessionCards.Read read = reader.read(note(PlanWriter.Workout.RUN_LONG_FINISH, Locale.ITALIAN,
                new BigDecimal("24"), "6:10", 8, "5:25")).orElseThrow();
        assertThat(read.workout()).isEqualTo(PlanWriter.Workout.RUN_LONG_FINISH);
        List<PlanBlocksForm.BlockRow> rows = reader.rows(read, SportType.RUNNING, Locale.ITALIAN);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).getSets()).singleElement().satisfies(set -> assertThat(set.getTarget()).isEqualTo("6:10/km"));
        assertThat(rows.get(1).getSets()).singleElement().satisfies(set -> assertThat(set.getTarget()).isEqualTo("5:25/km"));
        for (PlanWriter.Workout easy : List.of(PlanWriter.Workout.RUN_RECOVERY, PlanWriter.Workout.RUN_MEDIUM)) {
            PlannedSessionCards.Read run = reader.read(note(easy, Locale.ITALIAN, new BigDecimal("8"), "6:25")).orElseThrow();
            assertThat(run.workout()).isEqualTo(easy);
            assertThat(reader.rows(run, SportType.RUNNING, Locale.ITALIAN)).isEmpty();
        }
    }

    @Test
    @DisplayName("un testo cambiato a mano, la corsa facile e la palestra non diventano una scheda")
    void notEverythingBecomesACard() {
        assertThat(reader.read("Corsa con gli amici al parco")).isEmpty();
        assertThat(reader.read(note(PlanWriter.Workout.RUN_THRESHOLD, Locale.ITALIAN, 3, 8, "4:38", 60)
                .replace("Soglia", "Soglietta"))).isEmpty();
        PlannedSessionCards.Read easy = reader.read(note(PlanWriter.Workout.RUN_EASY, Locale.ITALIAN, new BigDecimal("6"),
                "6:10")).orElseThrow();
        assertThat(reader.rows(easy, SportType.RUNNING, Locale.ITALIAN)).as("la corsa facile parte già dal vivo").isEmpty();
        PlannedSessionCards.Read gym = reader.read(note(PlanWriter.Workout.GYM_VOLUME, Locale.ITALIAN, 55, 3)).orElseThrow();
        assertThat(reader.rows(gym, SportType.STRENGTH, Locale.ITALIAN)).as("la palestra ha le schede di Myono").isEmpty();
    }

    @Test
    @DisplayName("la scheda si scrive una volta, si attacca alla seduta, e la stessa seduta della settimana dopo la ritrova")
    void theCardIsWrittenOnceAndAttached() {
        PlannedSession today = new PlannedSession(ATHLETE);
        today.describe(SportType.RUNNING, LocalDate.of(2026, 12, 4), null, new BigDecimal("9"), null, null,
                note(PlanWriter.Workout.RUN_THRESHOLD, Locale.ITALIAN, 3, 8, "4:38", 60));
        when(sessions.findByIdAndUserId(today.getId(), ATHLETE)).thenReturn(Optional.of(today));
        UUID born = UUID.randomUUID();
        TrainingPlan card = new TrainingPlan(born, ATHLETE, "Soglia", SportType.RUNNING);
        when(cards.createFromTheCatalogue(any(), any())).thenReturn(new TrainingPlanService.BlocksCreated(born, null));
        when(plans.findByIdAndUserId(born, ATHLETE)).thenReturn(Optional.of(card));
        when(plans.save(card)).thenReturn(card);

        assertThat(reader.writeFor(ATHLETE, today.getId(), Locale.ITALIAN)).contains(born);
        assertThat(today.getPlanId()).as("attaccata alla seduta").isEqualTo(born);
        assertThat(card.getFromWorkout()).isEqualTo("plan:run_threshold:3|8|4:38|60");

        PlannedSession nextWeek = new PlannedSession(ATHLETE);
        nextWeek.describe(SportType.RUNNING, LocalDate.of(2026, 12, 11), null, new BigDecimal("9"), null, null,
                note(PlanWriter.Workout.RUN_THRESHOLD, Locale.ITALIAN, 3, 8, "4:38", 60));
        when(sessions.findByIdAndUserId(nextWeek.getId(), ATHLETE)).thenReturn(Optional.of(nextWeek));
        when(plans.findByUserIdAndFromWorkoutIsNotNullOrderByCreatedAtAsc(ATHLETE)).thenReturn(List.of(card));
        org.mockito.Mockito.clearInvocations(cards);
        assertThat(reader.writeFor(ATHLETE, nextWeek.getId(), Locale.ITALIAN)).contains(born);
        verify(cards, never()).createFromTheCatalogue(any(), any());

        assertThat(reader.writeFor(ATHLETE, today.getId(), Locale.ITALIAN)).as("una seduta con la sua scheda non ne scrive altre")
                .isEmpty();
    }

    @Test
    @DisplayName("i circuiti dei piani di Hyrox, CrossFit e OCR: la finestra a tempo, la corsa sotto fatica con la stazione")
    void theHybridSessionsBecomeBlocks() {
        PlannedSessionCards.Read metcon = reader.read(note(PlanWriter.Workout.HYB_METCON, Locale.ITALIAN, 25)).orElseThrow();
        List<PlanBlocksForm.BlockRow> circuit = reader.rows(metcon, SportType.HYROX, Locale.ITALIAN);
        assertThat(circuit).extracting(PlanBlocksForm.BlockRow::getTiming).containsExactly(null, "AMRAP", null);
        assertThat(circuit.get(1).getSets().get(0).getAmount()).isEqualTo("25:00");

        String compromised = MESSAGES.getMessage("planWorkout.hyb_compromised", new Object[] {4, "4:55",
                MESSAGES.getMessage("planWorkout.station.any", null, Locale.ITALIAN)}, Locale.ITALIAN);
        PlannedSessionCards.Read read = reader.read(compromised).orElseThrow();
        List<PlanBlocksForm.BlockRow> hyrox = reader.rows(read, SportType.HYROX, Locale.ITALIAN);
        assertThat(hyrox).hasSize(10);
        assertThat(hyrox.get(1).getSets().get(0).getAmount()).isEqualTo("1000");
        assertThat(hyrox.get(1).getSets().get(0).getTarget()).isEqualTo("4:55/km");
        assertThat(hyrox.get(2).getStation()).isEqualTo("WALL_BALLS");
        assertThat(hyrox.get(2).getSets().get(0).getReps()).isEqualTo("20");
        assertThat(reader.rows(read, SportType.CROSSFIT, Locale.ITALIAN).get(2).photoId())
                .as("nel CrossFit la stazione è l'esercizio").isEqualTo("own_wall_ball");
        assertThat(reader.rows(read, SportType.RUNNING, Locale.ITALIAN)).as("solo nei piani di Hyrox, CrossFit e OCR").isEmpty();

        PlannedSessionCards.Read test = reader.read(note(PlanWriter.Workout.HYB_TEST, Locale.ENGLISH)).orElseThrow();
        assertThat(reader.rows(test, SportType.CROSSFIT, Locale.ENGLISH)).hasSize(5);
    }
}
