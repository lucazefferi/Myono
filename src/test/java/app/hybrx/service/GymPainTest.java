package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import tools.jackson.databind.ObjectMapper;

import app.hybrx.event.UnreadExercisesSeen;
import app.hybrx.model.BodyArea;
import app.hybrx.model.CatalogLinkedBy;
import app.hybrx.model.ExerciseLoad;
import app.hybrx.model.TrainingPlan;
import app.hybrx.repository.TrainingPlanExerciseRepository;

/**
 * Quale scheda carica una zona che fa male (lotto 2, 06/10): vero, falso, o non si sa. Uno sconosciuto non è leggero,
 * e chi lo trova lo fa leggere.
 */
class GymPainTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final TrainingPlanExerciseRepository exercises = mock(TrainingPlanExerciseRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final app.hybrx.repository.PainReportRepository pains = mock(app.hybrx.repository.PainReportRepository.class);
    private final app.hybrx.repository.DailyCheckInRepository checkIns =
            mock(app.hybrx.repository.DailyCheckInRepository.class);
    private final app.hybrx.repository.AthleteInjuryRepository injuries =
            mock(app.hybrx.repository.AthleteInjuryRepository.class);
    private final GymPain gymPain = new GymPain(exercises, new ExerciseCatalog(app.hybrx.TestJson.mapper()), events, pains,
            messages(), checkIns, injuries);

    private final TrainingPlan legs = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Gambe");
    private final TrainingPlan chest = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Petto");
    private final TrainingPlan mystery = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Misteri");
    private final TrainingPlan empty = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Vuota");

    private Map<UUID, Boolean> verdict(BodyArea area) {
        when(exercises.inPlans(eq(ATHLETE), anyCollection())).thenReturn(java.util.stream.Stream
                .of(legs, chest, mystery).flatMap(plan -> plan.getExercises().stream()).toList());
        return gymPain.plansLoading(ATHLETE, List.of(legs.getId(), chest.getId(), mystery.getId(), empty.getId()),
                area);
    }

    @Test
    @DisplayName("il ginocchio: lo squat sì, la panca no, un nome mai letto non si sa, una scheda vuota no")
    void eachPlanSaysWhetherItLoadsTheKnee() {
        legs.addExercise(UUID.randomUUID(), "Squat", null).linkToCatalog("Barbell_Squat", CatalogLinkedBy.CHOICE);
        chest.addExercise(UUID.randomUUID(), "Panca", null)
                .linkToCatalog("Barbell_Bench_Press_-_Medium_Grip", CatalogLinkedBy.CHOICE);
        chest.addExercise(UUID.randomUUID(), "Plank", null).linkToCatalog("Plank", CatalogLinkedBy.CHOICE);
        mystery.addExercise(UUID.randomUUID(), "Il giro della morte", null);

        Map<UUID, Boolean> knee = verdict(BodyArea.KNEE);

        assertThat(knee.get(legs.getId())).isTrue();
        assertThat(knee.get(chest.getId())).isFalse();
        assertThat(knee.get(mystery.getId())).as("non si sa: assente, come in HeavyLegs").isNull();
        assertThat(knee.get(empty.getId())).isFalse();
        verify(events).publishEvent(any(UnreadExercisesSeen.class));
    }

    @Test
    @DisplayName("un nome letto «gambe pesanti» carica il ginocchio; letto «busto» non si sa, e non si rilegge")
    void aCoarseReadingCountsOnlyWhenItIsSure() {
        var press = legs.addExercise(UUID.randomUUID(), "Pressa a modo mio", null);
        press.read("Pressa a modo mio", ExerciseLoad.HEAVY_LEGS, null);
        var curl = chest.addExercise(UUID.randomUUID(), "Curl strano", null);
        curl.read("Curl strano", ExerciseLoad.UPPER, null);

        Map<UUID, Boolean> knee = verdict(BodyArea.KNEE);

        assertThat(knee.get(legs.getId())).isTrue();
        assertThat(knee.get(chest.getId())).as("non si sa").isNull();
        verify(events, never()).publishEvent(any());
    }

    // ---------- l'allenamento ----------

    private static final java.time.Instant NOW = java.time.Instant.parse("2026-10-06T08:00:00Z");

    private static org.springframework.context.support.ResourceBundleMessageSource messages() {
        var messages = new org.springframework.context.support.ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        return messages;
    }

    private void hurts(BodyArea area, BodyArea.Side side, int intensity, int daysAgo) {
        when(pains.openFor(ATHLETE)).thenReturn(List.of(new app.hybrx.repository.PainReportRepository.PainReport(area,
                side, intensity, java.time.LocalDate.of(2026, 10, 5), NOW.minus(java.time.Duration.ofDays(daysAgo)))));
    }

    private static app.hybrx.dto.WorkoutSetLogView set(String planned, String now, boolean done) {
        return new app.hybrx.dto.WorkoutSetLogView(UUID.randomUUID(), "5", new java.math.BigDecimal(planned), (short) 120,
                "5", new java.math.BigDecimal(now), (short) 120, done);
    }

    private static app.hybrx.dto.WorkoutExerciseLogView exercise(String catalogId, Boolean painEased,
            app.hybrx.dto.WorkoutSetLogView... sets) {
        return new app.hybrx.dto.WorkoutExerciseLogView(UUID.randomUUID(), "Esercizio", null, null, false, null, false,
                List.of(sets), false, null, false, false, catalogId, null, painEased);
    }

    private GymPain.Advice adviceFor(app.hybrx.dto.WorkoutExerciseLogView exercise) {
        return gymPain.forWorkout(ATHLETE, List.of(exercise), NOW, java.util.Locale.ITALIAN).get(exercise.id());
    }

    @Test
    @DisplayName("ginocchio 4/10 e uno squat da 62,5: «Usa 50 kg» o «Tieni 62,5 kg», con il perché")
    void aModeratePainOnASquat() {
        hurts(BodyArea.KNEE, BodyArea.Side.LEFT, 4, 1);
        GymPain.Advice advice = adviceFor(exercise("Barbell_Squat", null,
                set("62.5", "62.5", false), set("62.5", "62.5", false)));

        assertThat(advice.text()).isEqualTo("Hybrx consiglia 50 kg invece di 62,5. Perché: questo esercizio carica"
                + " una zona che ti fa male (ginocchio, lato sinistro, 4 su 10), e con un dolore da 3 a 5 su 10 ci si"
                + " allena, con il 20% in meno.");
        assertThat(advice.buttons()).extracting(GymPain.Button::label).containsExactly("Usa 50 kg", "Tieni 62,5 kg");
        assertThat(advice.buttons()).extracting(GymPain.Button::action)
                .containsExactly(GymPain.Choice.EASE, GymPain.Choice.KEEP);
    }

    @Test
    @DisplayName("7/10 detto ieri: metà carico, o saltarlo; detto cinque giorni fa: il 20% in meno")
    void aSeverePainHalvesTheLoadForThreeDays() {
        hurts(BodyArea.KNEE, BodyArea.Side.RIGHT, 7, 1);
        GymPain.Advice early = adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false)));
        assertThat(early.buttons().get(0).label()).isEqualTo("Usa 31 kg");
        assertThat(early.text()).contains("puoi saltarlo non spuntando le serie, o farlo con metà carico");

        hurts(BodyArea.KNEE, BodyArea.Side.RIGHT, 7, 5);
        assertThat(adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false))).buttons().get(0).label())
                .isEqualTo("Usa 50 kg");
    }

    @Test
    @DisplayName("una panca non carica il ginocchio; un dolore da 1 a 2 non avvisa; un esercizio finito nemmeno")
    void noAdviceWhereItDoesNotBelong() {
        hurts(BodyArea.KNEE, BodyArea.Side.LEFT, 5, 1);
        assertThat(adviceFor(exercise("Barbell_Bench_Press_-_Medium_Grip", null, set("60", "60", false)))).isNull();
        assertThat(adviceFor(exercise("Barbell_Squat", null, set("60", "60", true)))).isNull();

        hurts(BodyArea.KNEE, BodyArea.Side.LEFT, 2, 1);
        assertThat(adviceFor(exercise("Barbell_Squat", null, set("60", "60", false)))).isNull();
    }

    @Test
    @DisplayName("dopo «Usa»: «Oggi 50 kg invece di 62,5» e «Rimetti 62,5 kg»; dopo «Tieni», una riga e «Usa»")
    void theStateDecidesTheButtons() {
        hurts(BodyArea.KNEE, BodyArea.Side.LEFT, 4, 1);
        GymPain.Advice eased = adviceFor(exercise("Barbell_Squat", true, set("62.5", "50", false)));
        assertThat(eased.text()).startsWith("Oggi 50 kg invece di 62,5");
        assertThat(eased.buttons()).extracting(GymPain.Button::label).containsExactly("Rimetti 62,5 kg");

        GymPain.Advice kept = adviceFor(exercise("Barbell_Squat", false, set("62.5", "62.5", false)));
        assertThat(kept.text()).startsWith("Hai tenuto 62,5 kg");
        assertThat(kept.buttons()).extracting(GymPain.Button::label).containsExactly("Usa 50 kg");
    }

    @Test
    @DisplayName("serie con carichi diversi: il 20% in meno; un piegamento senza carico: la frase senza bottoni")
    void mixedLoadsAndNoLoad() {
        hurts(BodyArea.WRIST, BodyArea.Side.NONE, 4, 1);
        GymPain.Advice mixed = adviceFor(exercise("Barbell_Bench_Press_-_Medium_Grip", null,
                set("60", "60", false), set("65", "65", false)));
        assertThat(mixed.buttons()).extracting(GymPain.Button::label)
                .containsExactly("Usa il 20% in meno", "Tieni i tuoi carichi");

        var pushUps = new app.hybrx.dto.WorkoutExerciseLogView(UUID.randomUUID(), "Piegamenti", null, null, false, null,
                false, List.of(new app.hybrx.dto.WorkoutSetLogView(UUID.randomUUID(), "15", null, (short) 60, "15",
                        null, (short) 60, false)), false, null, false, false, "Pushups", null, null);
        GymPain.Advice bodyweight = adviceFor(pushUps);
        assertThat(bodyweight.buttons()).isEmpty();
        assertThat(bodyweight.text()).startsWith("Questo esercizio carica una zona che ti fa male (polso, 4 su 10)");
    }

    // ---------- la scheda, sulla home e sulla sua pagina ----------

    private static app.hybrx.repository.PainReportRepository.PainReport openPain(BodyArea area, BodyArea.Side side,
            int intensity) {
        return new app.hybrx.repository.PainReportRepository.PainReport(area, side, intensity,
                java.time.LocalDate.of(2026, 10, 5), NOW);
    }

    /**
     * Il passo 4 del lotto 2 (DA-FARE §36): la riga della home nel giorno di palestra e quella della pagina della scheda
     * dicono dove fa male e quali esercizi lo caricano, nell'ordine della scheda.
     */
    @Test
    @DisplayName("ginocchio 5 e spalla 4: lo squat e la panca li caricano, il curl no; un dolore da 2 non conta")
    void aPlanSaysWhichExercisesLoadWhereItHurts() {
        legs.addExercise(UUID.randomUUID(), "Squat", null).linkToCatalog("Barbell_Squat", CatalogLinkedBy.CHOICE);
        legs.addExercise(UUID.randomUUID(), "Curl", null).linkToCatalog("Barbell_Curl", CatalogLinkedBy.CHOICE);
        legs.addExercise(UUID.randomUUID(), "Panca", null)
                .linkToCatalog("Barbell_Bench_Press_-_Medium_Grip", CatalogLinkedBy.CHOICE);
        when(exercises.inPlans(ATHLETE, List.of(legs.getId()))).thenReturn(legs.getExercises());
        when(pains.openFor(ATHLETE)).thenReturn(List.of(openPain(BodyArea.KNEE, BodyArea.Side.RIGHT, 5),
                openPain(BodyArea.WRIST, BodyArea.Side.LEFT, 2), openPain(BodyArea.SHOULDER, BodyArea.Side.NONE, 4),
                openPain(BodyArea.CALF, BodyArea.Side.LEFT, 6)));

        GymPain.PlanUnderPain pain = gymPain.forPlan(ATHLETE, legs.getId(), java.util.Locale.ITALIAN).orElseThrow();

        assertThat(pain.exercises()).containsExactly("Squat", "Panca");
        assertThat(pain.where()).as("solo i dolori che la scheda carica: non il polso da 2, non il polpaccio")
                .isEqualTo("ginocchio, lato destro, 5 su 10; spalla, 4 su 10");
    }

    @Test
    @DisplayName("senza un dolore da 3 in su la scheda non si legge nemmeno; una scheda che non carica la zona non dice niente")
    void noPainNoReading() {
        legs.addExercise(UUID.randomUUID(), "Curl", null).linkToCatalog("Barbell_Curl", CatalogLinkedBy.CHOICE);
        when(exercises.inPlans(ATHLETE, List.of(legs.getId()))).thenReturn(legs.getExercises());
        when(pains.openFor(ATHLETE)).thenReturn(List.of(openPain(BodyArea.KNEE, BodyArea.Side.RIGHT, 2)));

        assertThat(gymPain.forPlan(ATHLETE, legs.getId(), java.util.Locale.ITALIAN)).isEmpty();
        verify(exercises, never()).inPlans(any(), anyCollection());

        when(pains.openFor(ATHLETE)).thenReturn(List.of(openPain(BodyArea.KNEE, BodyArea.Side.RIGHT, 5)));
        assertThat(gymPain.forPlan(ATHLETE, legs.getId(), java.util.Locale.ITALIAN)).isEmpty();
    }

    @Test
    @DisplayName("con i dolori già letti dalla home la scheda non li rilegge, e un dolore da 2 resta fuori anche lì")
    void theHomeHandsOverWhatItRead() {
        legs.addExercise(UUID.randomUUID(), "Squat", null).linkToCatalog("Barbell_Squat", CatalogLinkedBy.CHOICE);
        when(exercises.inPlans(ATHLETE, List.of(legs.getId()))).thenReturn(legs.getExercises());

        GymPain.PlanUnderPain pain = gymPain.forPlan(ATHLETE, legs.getId(),
                List.of(openPain(BodyArea.KNEE, BodyArea.Side.RIGHT, 5), openPain(BodyArea.HIP, BodyArea.Side.LEFT, 2)),
                java.util.Locale.ITALIAN).orElseThrow();

        assertThat(pain.where()).isEqualTo("ginocchio, lato destro, 5 su 10");
        verify(pains, never()).openFor(any());
    }

    @Test
    @DisplayName("sulla home i primi tre nomi e «…»: il resto lo mostra la scheda")
    void theHomeNamesTheFirstThree() {
        assertThat(new GymPain.PlanUnderPain("ginocchio, 5 su 10", List.of("Squat", "Affondi", "Leg press", "Stacco"))
                .fewNames()).isEqualTo("Squat, Affondi, Leg press…");
        assertThat(new GymPain.PlanUnderPain("ginocchio, 5 su 10", List.of("Squat")).fewNames()).isEqualTo("Squat");
    }

    // ---------- i DOMS del check-up (lotto 3, 06/10) ----------

    private void sore(int level, int hoursAgo, app.hybrx.model.SorenessArea... areas) {
        app.hybrx.model.DailyCheckIn checkIn = mock(app.hybrx.model.DailyCheckIn.class);
        when(checkIn.getSorenessLevel()).thenReturn(level);
        when(checkIn.getSorenessAreasMask()).thenReturn(app.hybrx.model.SorenessArea.maskOf(java.util.Set.of(areas)));
        when(checkIn.getUpdatedAt()).thenReturn(NOW.minus(java.time.Duration.ofHours(hoursAgo)));
        when(checkIns.findLatestByUserId(ATHLETE)).thenReturn(java.util.Optional.of(checkIn));
    }

    /**
     * Luca, 05/10: <i>«oltre agli infortuni deve essere considerato anche il doms»</i>, dal check-up e dalla chat; il
     * 06/10 la finestra: 48 ore dal check-up. Nessuna riga in {@code pain_reports}: i DOMS passano da soli.
     */
    @Test
    @DisplayName("gambe 4/5 nel check-up di ieri: lo squat il 20% in meno, con il perché; la panca niente")
    void domsFromTheCheckUp() {
        sore(4, 20, app.hybrx.model.SorenessArea.LEGS);
        GymPain.Advice squat = adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false)));

        assertThat(squat.text()).isEqualTo("Hybrx consiglia 50 kg invece di 62,5. Perché: questo esercizio carica"
                + " muscoli indolenziti nel check-up (gambe, DOMS 4 su 5), e con i DOMS da 4 su 5 si carica il 20% in"
                + " meno, per 48 ore dal check-up.");
        assertThat(adviceFor(exercise("Barbell_Bench_Press_-_Medium_Grip", null, set("60", "60", false)))).isNull();
        assertThat(gymPain.keepsNow(ATHLETE, "Barbell_Squat", null, NOW)).as("«Usa» ricalcola anche dai DOMS")
                .hasValueSatisfying(keeps -> assertThat(keeps).isEqualByComparingTo("0.8"));
    }

    @Test
    @DisplayName("DOMS da 3, un check-up di tre giorni fa, o nessuna zona: niente avviso")
    void domsBelowFourOrOlderSayNothing() {
        var squat = exercise("Barbell_Squat", null, set("62.5", "62.5", false));
        sore(3, 20, app.hybrx.model.SorenessArea.LEGS);
        assertThat(adviceFor(squat)).isNull();
        sore(5, 49, app.hybrx.model.SorenessArea.LEGS);
        assertThat(adviceFor(squat)).as("oltre le 48 ore").isNull();
        sore(5, 20);
        assertThat(adviceFor(squat)).as("nessuna zona segnata").isNull();
    }

    @Test
    @DisplayName("un dolore sulla stessa zona vince sui DOMS")
    void aPainOnTheSameZoneWins() {
        sore(5, 20, app.hybrx.model.SorenessArea.LEGS);
        hurts(BodyArea.KNEE, BodyArea.Side.RIGHT, 4, 1);

        assertThat(adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false))).text())
                .contains("una zona che ti fa male (ginocchio, lato destro, 4 su 10)").doesNotContain("DOMS");
    }

    @Test
    @DisplayName("ogni zona del check-up copre solo muscoli: un indolenzimento non sta nell'articolazione")
    void theCheckUpAreasAreMuscles() {
        java.util.Set<BodyArea> joints = java.util.EnumSet.of(BodyArea.KNEE, BodyArea.ELBOW, BodyArea.WRIST,
                BodyArea.HIP, BodyArea.ANKLE_FOOT);
        for (app.hybrx.model.SorenessArea area : app.hybrx.model.SorenessArea.values()) {
            assertThat(area.parts()).as(area.name()).isNotEmpty().doesNotContainAnyElementsOf(joints);
        }
        assertThat(app.hybrx.model.SorenessArea.LEGS.parts()).containsExactlyInAnyOrder(BodyArea.QUADS,
                BodyArea.HAMSTRINGS);
    }

    // ---------- un infortunio con la sua zona (V145, lotto 3, 06/10) ----------

    private void injured(BodyArea area, BodyArea.Side side) {
        app.hybrx.model.AthleteInjury injury = new app.hybrx.model.AthleteInjury(ATHLETE, "Ginocchio",
                java.time.LocalDate.of(2026, 9, 29), null);
        injury.locate(area, side);
        when(injuries.findByUserIdAndResolvedOnIsNullAndBodyAreaIsNotNull(ATHLETE)).thenReturn(List.of(injury));
    }

    /** Luca, 06/10, L1: «zona e lato passano all'infortunio, e il consiglio in palestra continua». */
    @Test
    @DisplayName("un infortunio al ginocchio segnato da un dolore: lo squat il 20% in meno finché non è guarito")
    void anInjuryKeepsTheAdvice() {
        injured(BodyArea.KNEE, BodyArea.Side.RIGHT);

        assertThat(adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false))).text())
                .isEqualTo("Hybrx consiglia 50 kg invece di 62,5. Perché: questo esercizio carica un infortunio aperto"
                        + " (ginocchio, lato destro), e con un infortunio aperto si carica il 20% in meno, finché non"
                        + " lo segni guarito.");
        assertThat(adviceFor(exercise("Barbell_Bench_Press_-_Medium_Grip", null, set("60", "60", false)))).isNull();
    }

    @Test
    @DisplayName("sulla stessa zona: un dolore detto adesso vince sull'infortunio, l'infortunio sui DOMS")
    void whoWinsOnTheSameZone() {
        injured(BodyArea.KNEE, BodyArea.Side.RIGHT);
        sore(4, 20, app.hybrx.model.SorenessArea.LEGS);
        var squat = exercise("Barbell_Squat", null, set("62.5", "62.5", false));

        assertThat(adviceFor(squat).text()).contains("un infortunio aperto").doesNotContain("DOMS");
        hurts(BodyArea.KNEE, BodyArea.Side.RIGHT, 4, 1);
        assertThat(adviceFor(squat).text()).contains("una zona che ti fa male");
    }
}
