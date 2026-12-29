package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import tools.jackson.databind.ObjectMapper;

import app.myono.event.UnreadExercisesSeen;
import app.myono.model.BodyArea;
import app.myono.model.CatalogLinkedBy;
import app.myono.model.ExerciseLoad;
import app.myono.model.TrainingPlan;
import app.myono.repository.TrainingPlanExerciseRepository;

/**
 * Quale scheda carica una zona che fa male (lotto 2, 06/10): vero, falso, o non si sa. Uno sconosciuto non è leggero,
 * e chi lo trova lo fa leggere.
 */
class GymPainTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final TrainingPlanExerciseRepository exercises = mock(TrainingPlanExerciseRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final app.myono.repository.PainReportRepository pains = mock(app.myono.repository.PainReportRepository.class);
    private final app.myono.repository.DomsRepository checkIns =
            mock(app.myono.repository.DomsRepository.class);
    private final app.myono.repository.AthleteInjuryRepository injuries =
            mock(app.myono.repository.AthleteInjuryRepository.class);
    private final app.myono.repository.RecentTrainingRepository recent =
            mock(app.myono.repository.RecentTrainingRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final DashboardService dashboard = mock(DashboardService.class);
    private final app.myono.dto.DashboardSummary summary = mock(app.myono.dto.DashboardSummary.class);
    private final ExerciseCatalog catalog = new ExerciseCatalog(app.myono.TestJson.mapper());
    private final GymPain gymPain = new GymPain(exercises, catalog, events, pains, messages(), checkIns, injuries,
            new RecentlyTrained(recent, catalog, clock, org.mockito.Mockito.mock(NamedSports.class)), dashboard, clock);

    @org.junit.jupiter.api.BeforeEach
    void rome() {
        when(clock.zoneOf(ATHLETE)).thenReturn(java.time.ZoneId.of("Europe/Rome"));
        when(dashboard.summaryFor(ATHLETE)).thenReturn(summary);
        when(summary.readiness()).thenReturn(60);
    }

    private final TrainingPlan legs = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Gambe");
    private final TrainingPlan chest = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Petto");
    private final TrainingPlan mystery = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Misteri");
    private final TrainingPlan empty = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Vuota");

    private Map<UUID, Boolean> verdict(BodyArea area) {
        return cards(area).loads();
    }

    private GymPain.Cards cards(BodyArea area) {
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
    @DisplayName("un nome letto «gambe pesanti» carica il ginocchio; letto «busto», senza zone, non si sa, e non si rilegge")
    void aCoarseReadingCountsOnlyWhenItIsSure() {
        var press = legs.addExercise(UUID.randomUUID(), "Pressa a modo mio", null);
        press.read("Pressa a modo mio", ExerciseLoad.HEAVY_LEGS, null, java.util.Set.of());
        var curl = chest.addExercise(UUID.randomUUID(), "Curl strano", null);
        // Letto, e il modello non ha saputo dire le zone (V200): non si richiede a ogni pagina.
        curl.read("Curl strano", ExerciseLoad.UPPER, null, java.util.Set.of());

        GymPain.Cards knee = cards(BodyArea.KNEE);

        assertThat(knee.loads().get(legs.getId())).isTrue();
        assertThat(knee.loads().get(chest.getId())).as("non si sa").isNull();
        assertThat(knee.unplaced().get(chest.getId())).as("e la frase lo nomina").containsExactly("Curl strano");
        assertThat(knee.unplaced()).as("una scheda che si sa non ha nomi da dire").doesNotContainKey(legs.getId());
        verify(events, never()).publishEvent(any());
    }

    /**
     * Luca, 03/11: «Forza, giovedì 05/11: non so cosa carica» su una sua scheda di dieci esercizi scritti a mano - «Dovrebbe
     * leggere la scheda e capire cosa tocca, analizza». Un nome libero che è il nome di un esercizio del catalogo ha le
     * zone del catalogo, come in {@link RecentlyTrained}: prima del 04/11 era «non so» finché non era collegato.
     */
    @Test
    @DisplayName("i nomi scritti a mano che il catalogo conosce si collocano: la scheda di petto non carica il ginocchio")
    void aWrittenNameTheCatalogueKnowsIsPlaced() {
        legs.addExercise(UUID.randomUUID(), "squat", null);
        chest.addExercise(UUID.randomUUID(), "Push up", null).read("Push up", ExerciseLoad.UPPER, null);
        chest.addExercise(UUID.randomUUID(), "Crunch", null).read("Crunch", ExerciseLoad.CORE, null);

        Map<UUID, Boolean> knee = verdict(BodyArea.KNEE);
        Map<UUID, Boolean> chestArea = verdict(BodyArea.CHEST);

        assertThat(knee.get(legs.getId())).isTrue();
        assertThat(knee.get(chest.getId())).as("si sa, e non la carica").isFalse();
        assertThat(chestArea.get(chest.getId())).isTrue();
    }

    /**
     * «Rematore» scritto da solo vuol dire nove rematori del catalogo: sul ginocchio sono tutti d'accordo (no), sulla
     * schiena alta anche (sì); sulla zona lombare no - quello col bilanciere la carica, quello al cavo no - e allora non si
     * sa, e la frase lo nomina.
     */
    @Test
    @DisplayName("un nome che vuol dire più esercizi del catalogo vale sulla zona su cui sono tutti d'accordo")
    void theMeaningsAgreeOrItIsNotKnown() {
        chest.addExercise(UUID.randomUUID(), "Rematore", null).read("Rematore", ExerciseLoad.UPPER, null);

        assertThat(verdict(BodyArea.KNEE).get(chest.getId())).as("nessun rematore carica il ginocchio").isFalse();
        assertThat(verdict(BodyArea.UPPER_BACK).get(chest.getId())).as("tutti la schiena alta").isTrue();
        GymPain.Cards back = cards(BodyArea.LOWER_BACK);
        assertThat(back.loads().get(chest.getId())).as("sulla lombare non sono d'accordo").isNull();
        assertThat(back.unplaced().get(chest.getId())).containsExactly("Rematore");
    }

    /** Il nome che Java non sa collocare: le zone le dice la lettura del nome (V200), per il nome di adesso. */
    @Test
    @DisplayName("le zone lette dal nome decidono, finché il nome non cambia")
    void theZonesReadFromTheNameDecide() {
        var curl = chest.addExercise(UUID.randomUUID(), "Curl strano", null);
        curl.read("Curl strano", ExerciseLoad.UPPER, null, java.util.EnumSet.of(BodyArea.BICEPS, BodyArea.ELBOW));

        assertThat(verdict(BodyArea.ELBOW).get(chest.getId())).isTrue();
        assertThat(verdict(BodyArea.KNEE).get(chest.getId())).as("letto: il ginocchio no").isFalse();

        curl.update("Curl ancora più strano", null);
        assertThat(verdict(BodyArea.KNEE).get(chest.getId())).as("rinominato: le zone erano dell'altro nome").isNull();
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
        when(pains.openFor(ATHLETE)).thenReturn(List.of(new app.myono.repository.PainReportRepository.PainReport(area,
                side, intensity, java.time.LocalDate.of(2026, 10, 5), NOW.minus(java.time.Duration.ofDays(daysAgo)))));
    }

    private static app.myono.dto.WorkoutSetLogView set(String planned, String now, boolean done) {
        return new app.myono.dto.WorkoutSetLogView(UUID.randomUUID(), "5", new java.math.BigDecimal(planned), (short) 120,
                "5", new java.math.BigDecimal(now), (short) 120, done);
    }

    private static app.myono.dto.WorkoutExerciseLogView exercise(String catalogId, Boolean painEased,
            app.myono.dto.WorkoutSetLogView... sets) {
        return new app.myono.dto.WorkoutExerciseLogView(UUID.randomUUID(), "Esercizio", null, false, null, false,
                List.of(sets), false, null, false, false, catalogId, null, painEased);
    }

    private GymPain.Advice adviceFor(app.myono.dto.WorkoutExerciseLogView exercise) {
        return gymPain.forWorkout(ATHLETE, List.of(exercise), NOW, java.util.Locale.ITALIAN).get(exercise.id());
    }

    /**
     * Dal 01/12 la proposta segue la fascia (Luca: <i>«Dolore forte sarebbe meglio togliere esercizi che caricano, dolore
     * medio sostituire dolore leggero alleggerite»</i>). Con un dolore medio la proposta è sostituirlo: la sostituzione è il
     * bottone pieno, e «Abbassa» resta come seconda strada.
     */
    @Test
    @DisplayName("ginocchio 4/10 e uno squat: sostituirlo è la proposta, «Abbassa» la seconda strada, la causa a parole")
    void aModeratePainOnASquat() {
        hurts(BodyArea.KNEE, BodyArea.Side.LEFT, 4, 1);
        GymPain.Advice advice = adviceFor(exercise("Barbell_Squat", null,
                set("62.5", "62.5", false), set("62.5", "62.5", false)));

        // Luca, 02/11: la regola è un segreto industriale; la causa si dice a parole.
        assertThat(advice.text()).isEqualTo("Questo esercizio carica una zona che ti fa male (ginocchio, lato sinistro): ti"
                + " consiglio di sostituirlo con uno che non carica quella zona. Lo sostituisco?");
        assertThat(advice.swapFirst()).as("la sostituzione è il bottone pieno").isTrue();
        assertThat(advice.buttons()).extracting(GymPain.Button::label).containsExactly("Abbassa", "Decido io");
        assertThat(advice.buttons()).extracting(GymPain.Button::primary).containsExactly(false, false);
        assertThat(advice.lighter()).as("senza alternativa nella scheda: il foglio «Sostituisci per oggi»").isNull();
        assertThat(advice.buttons()).extracting(GymPain.Button::action)
                .containsExactly(GymPain.Choice.EASE, GymPain.Choice.KEEP);
    }

    /** Con un dolore forte la proposta è toglierlo per oggi (01/12), detto ieri o cinque giorni fa. */
    @Test
    @DisplayName("7/10: «Toglilo per oggi» o «Decido io», con la sostituzione sotto; detto ieri o cinque giorni fa")
    void aSeverePainLeavesTheExerciseOut() {
        for (int daysAgo : new int[] {1, 5}) {
            hurts(BodyArea.KNEE, BodyArea.Side.RIGHT, 7, daysAgo);
            GymPain.Advice advice = adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false)));
            assertThat(advice.text()).isEqualTo("Questo esercizio carica una zona che ti fa male (ginocchio, lato destro):"
                    + " con un dolore forte ti consiglio di toglierlo per oggi, o di sostituirlo con uno che non carica quella"
                    + " zona. Lo tolgo?");
            assertThat(advice.buttons()).extracting(GymPain.Button::label).containsExactly("Toglilo per oggi", "Decido io");
            assertThat(advice.buttons()).extracting(GymPain.Button::action)
                    .containsExactly(GymPain.Choice.LEAVE_OUT, GymPain.Choice.KEEP);
            assertThat(advice.buttons().get(0).primary()).isTrue();
            assertThat(advice.swapFirst()).isFalse();
        }
    }

    /** Con un dolore lieve si alleggerisce (01/12): fino ad allora un dolore da 1 a 2 non avvisava. */
    @Test
    @DisplayName("2/10: alleggerirlo, il 10% in meno, con «Abbassa» o «Decido io»")
    void aMildPainLightensIt() {
        hurts(BodyArea.KNEE, BodyArea.Side.LEFT, 2, 1);
        GymPain.Advice advice = adviceFor(exercise("Barbell_Squat", null, set("60", "60", false)));
        assertThat(advice.text()).isEqualTo("Questo esercizio carica una zona che ti fa male (ginocchio, lato sinistro): ti"
                + " consiglio di abbassare il carico a 54\u00a0kg o di sostituirlo con uno più leggero. Applico le modifiche?");
        assertThat(advice.buttons()).extracting(GymPain.Button::action)
                .containsExactly(GymPain.Choice.EASE, GymPain.Choice.KEEP);
        assertThat(advice.swapFirst()).isFalse();
    }

    @Test
    @DisplayName("una panca non carica il ginocchio; un esercizio finito non avvisa")
    void noAdviceWhereItDoesNotBelong() {
        hurts(BodyArea.KNEE, BodyArea.Side.LEFT, 5, 1);
        assertThat(adviceFor(exercise("Barbell_Bench_Press_-_Medium_Grip", null, set("60", "60", false)))).isNull();
        assertThat(adviceFor(exercise("Barbell_Squat", null, set("60", "60", true)))).isNull();
    }

    /** Scelto, il riquadro non c'è più (06/11, Davide: «Una volta che utente decide non serve più mostrare questo»). */
    @Test
    @DisplayName("dopo «Abbassa» o «Decido io» l'avviso non c'è più")
    void aChoiceTakesTheAdviceAway() {
        hurts(BodyArea.KNEE, BodyArea.Side.LEFT, 4, 1);
        assertThat(adviceFor(exercise("Barbell_Squat", true, set("62.5", "50", false)))).isNull();
        assertThat(adviceFor(exercise("Barbell_Squat", false, set("62.5", "62.5", false)))).isNull();
        assertThat(adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false)))).isNotNull();
    }

    @Test
    @DisplayName("serie con carichi diversi: ognuno; un piegamento senza carico: a quante ripetizioni")
    void mixedLoadsAndNoLoad() {
        // Un infortunio alleggerisce del 20% come prima (01/12): è la strada su cui si provano i chili scritti.
        injured(BodyArea.WRIST, BodyArea.Side.NONE);
        GymPain.Advice mixed = adviceFor(exercise("Barbell_Bench_Press_-_Medium_Grip", null,
                set("60", "60", false), set("65", "65", false)));
        assertThat(mixed.buttons()).extracting(GymPain.Button::label).containsExactly("Abbassa", "Decido io");
        assertThat(mixed.text()).isEqualTo("Questo esercizio carica la zona di un infortunio aperto (polso): ti consiglio di"
                + " abbassare il carico a 48 e 52\u00a0kg o di sostituirlo con uno più leggero. Applico le modifiche?");

        // «Da 48 a 80 kg» si leggeva come una salita (06/11, la piramide del banco): i carichi uno per uno, nell'ordine delle
        // serie, e oltre tre carichi diversi il più basso e il più alto.
        assertThat(adviceFor(exercise("Barbell_Bench_Press_-_Medium_Grip", null, set("60", "60", false),
                set("80", "80", false), set("100", "100", false))).text()).contains("abbassare il carico a 48, 64 e 80\u00a0kg o");
        assertThat(adviceFor(exercise("Barbell_Bench_Press_-_Medium_Grip", null, set("60", "60", false),
                set("70", "70", false), set("80", "80", false), set("90", "90", false))).text())
                .contains("abbassare il carico fra 48 e 72\u00a0kg o");

        var pushUps = new app.myono.dto.WorkoutExerciseLogView(UUID.randomUUID(), "Piegamenti", null, false, null,
                false, List.of(new app.myono.dto.WorkoutSetLogView(UUID.randomUUID(), "15", null, (short) 60, "15",
                        null, (short) 60, false)), false, null, false, false, "Pushups", null, null);
        GymPain.Advice bodyweight = adviceFor(pushUps);
        // Dal 06/11 dice a quanto (Davide: «È meglio dire a che carico consigli»): a corpo libero, le ripetizioni.
        assertThat(bodyweight.text()).isEqualTo("Questo esercizio carica la zona di un infortunio aperto (polso): ti consiglio di"
                + " abbassare le ripetizioni a 12 o di sostituirlo con uno più leggero. Applico le modifiche?");
        assertThat(bodyweight.buttons()).extracting(GymPain.Button::label).containsExactly("Abbassa", "Decido io");
    }

    /**
     * La scheda senza chili - la scheda del test di forza, con il ginocchio a 3 (06/11, Davide: «Non mi ha detto come
     * alleggerire»): con un carico dell'ultima volta l'avviso dice a che carico scendere e quello di allora, dallo stesso
     * conto di «Abbassa»; senza, «il carico» e basta, senza percentuale (la regola resta dentro, Luca 02/11). Dopo una scelta
     * l'avviso non c'è più ({@code aChoiceTakesTheAdviceAway}).
     */
    @Test
    @DisplayName("uno squat senza chili nella scheda: a che carico dall'ultima volta, o «il carico»; «Abbassa» o «Decido io»")
    void aSquatWithoutLoadsSaysHowMuch() {
        injured(BodyArea.KNEE, BodyArea.Side.RIGHT);
        app.myono.dto.WorkoutSetLogView empty = new app.myono.dto.WorkoutSetLogView(UUID.randomUUID(), "5", null,
                (short) 180, "5", null, (short) 180, false);
        var squat = exercise("Barbell_Squat", null, empty, empty);
        GymPain.Advice fromLastTime = gymPain.forWorkout(ATHLETE, List.of(squat), NOW, java.util.Locale.ITALIAN,
                asked -> java.util.Map.of(squat.id(), new java.math.BigDecimal("60"))).get(squat.id());
        assertThat(fromLastTime.text()).isEqualTo("Questo esercizio carica la zona di un infortunio aperto (ginocchio, lato destro):"
                + " ti consiglio di abbassare il carico a 48\u00a0kg (l'ultima volta 60\u00a0kg) o di sostituirlo con uno più"
                + " leggero. Applico le modifiche?");

        GymPain.Advice advice = adviceFor(squat);
        assertThat(advice.text()).isEqualTo("Questo esercizio carica la zona di un infortunio aperto (ginocchio, lato destro): ti"
                + " consiglio di abbassare il carico o di sostituirlo con uno più leggero. Applico le modifiche?");
        assertThat(advice.buttons()).extracting(GymPain.Button::label).containsExactly("Abbassa", "Decido io");
        assertThat(advice.buttons().get(0).action()).isEqualTo(GymPain.Choice.EASE);

        assertThat(adviceFor(exercise("Barbell_Squat", true, empty))).as("scelto, niente avviso").isNull();
    }

    // ---------- la scheda, sulla home e sulla sua pagina ----------

    private static app.myono.repository.PainReportRepository.PainReport openPain(BodyArea area, BodyArea.Side side,
            int intensity) {
        return new app.myono.repository.PainReportRepository.PainReport(area, side, intensity,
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

    /** I DOMS detti (V267, 30/11): il livello e il giorno in cui è stato detto, {@code hoursAgo} ore fa. */
    private void sore(int level, int hoursAgo, app.myono.model.SorenessArea... areas) {
        java.time.LocalDate said = java.time.LocalDate.ofInstant(NOW.minus(java.time.Duration.ofHours(hoursAgo)),
                InjuryWindow.ROME);
        when(checkIns.openFor(ATHLETE)).thenReturn(java.util.Arrays.stream(areas)
                .map(area -> new app.myono.repository.DomsRepository.Doms(area, level, said)).toList());
    }

    /**
     * Luca, 05/10: <i>«oltre agli infortuni deve essere considerato anche il doms»</i>, dal check-up e dalla chat; il
     * 06/10 la finestra: 48 ore dal check-up. Nessuna riga in {@code pain_reports}: i DOMS passano da soli.
     */
    @Test
    @DisplayName("gambe 4/5 dette oggi: lo squat il 5% in meno, con la causa; a 5 il 10%; la panca niente")
    void domsFromTheCheckUp() {
        sore(4, 1, app.myono.model.SorenessArea.LEGS);
        GymPain.Advice squat = adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false)));

        assertThat(squat.text()).isEqualTo("Questo esercizio carica muscoli che mi hai detto indolenziti"
                + " (gambe): ti consiglio di abbassare il carico a 59\u00a0kg o di sostituirlo con uno più leggero. Applico le modifiche?");
        assertThat(adviceFor(exercise("Barbell_Bench_Press_-_Medium_Grip", null, set("60", "60", false)))).isNull();
        assertThat(gymPain.keepsNow(ATHLETE, "Barbell_Squat", null, NOW)).as("«Usa» ricalcola anche dai DOMS")
                .hasValueSatisfying(keeps -> assertThat(keeps).isEqualByComparingTo("0.95"));
        sore(5, 1, app.myono.model.SorenessArea.LEGS);
        assertThat(gymPain.keepsNow(ATHLETE, "Barbell_Squat", null, NOW))
                .hasValueSatisfying(keeps -> assertThat(keeps).isEqualByComparingTo("0.90"));
    }

    @Test
    @DisplayName("DOMS da 2, uno da 4 di tre giorni fa (oggi a 1), o nessuna zona: niente avviso")
    void domsBelowFourOrOlderSayNothing() {
        var squat = exercise("Barbell_Squat", null, set("62.5", "62.5", false));
        sore(2, 1, app.myono.model.SorenessArea.LEGS);
        assertThat(adviceFor(squat)).isNull();
        sore(4, 72, app.myono.model.SorenessArea.LEGS);
        assertThat(adviceFor(squat)).as("un punto in meno al giorno").isNull();
        sore(5, 20);
        assertThat(adviceFor(squat)).as("nessuna zona segnata").isNull();
    }

    @Test
    @DisplayName("un dolore sulla stessa zona vince sui DOMS")
    void aPainOnTheSameZoneWins() {
        sore(5, 20, app.myono.model.SorenessArea.LEGS);
        hurts(BodyArea.KNEE, BodyArea.Side.RIGHT, 4, 1);

        assertThat(adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false))).text())
                .contains("una zona che ti fa male (ginocchio, lato destro)").doesNotContain("indolenziti");
    }

    @Test
    @DisplayName("ogni zona del check-up copre solo muscoli: un indolenzimento non sta nell'articolazione")
    void theCheckUpAreasAreMuscles() {
        java.util.Set<BodyArea> joints = java.util.EnumSet.of(BodyArea.KNEE, BodyArea.ELBOW, BodyArea.WRIST,
                BodyArea.HIP, BodyArea.ANKLE_FOOT);
        for (app.myono.model.SorenessArea area : app.myono.model.SorenessArea.values()) {
            assertThat(area.parts()).as(area.name()).isNotEmpty().doesNotContainAnyElementsOf(joints);
        }
        assertThat(app.myono.model.SorenessArea.LEGS.parts()).containsExactlyInAnyOrder(BodyArea.QUADS,
                BodyArea.HAMSTRINGS);
    }

    // ---------- un infortunio con la sua zona (V145, lotto 3, 06/10) ----------

    private void injured(BodyArea area, BodyArea.Side side) {
        app.myono.model.AthleteInjury injury = new app.myono.model.AthleteInjury(ATHLETE, "Ginocchio",
                java.time.LocalDate.of(2026, 9, 29), null);
        injury.locate(area, side);
        when(injuries.findByUserIdAndResolvedOnIsNullOrderByStartedOnDesc(ATHLETE)).thenReturn(List.of(injury));
    }

    /** Luca, 06/10, L1: «zona e lato passano all'infortunio, e il consiglio in palestra continua». */
    @Test
    @DisplayName("un infortunio al ginocchio segnato da un dolore: lo squat il 20% in meno finché non è guarito")
    void anInjuryKeepsTheAdvice() {
        injured(BodyArea.KNEE, BodyArea.Side.RIGHT);

        assertThat(adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false))).text())
                .isEqualTo("Questo esercizio carica la zona di un infortunio aperto (ginocchio, lato destro): ti consiglio"
                        + " di abbassare il carico a 50\u00a0kg o di sostituirlo con uno più leggero. Applico le modifiche?");
        assertThat(adviceFor(exercise("Barbell_Bench_Press_-_Medium_Grip", null, set("60", "60", false)))).isNull();
    }

    @Test
    @DisplayName("sulla stessa zona: un dolore detto adesso vince sull'infortunio, l'infortunio sui DOMS")
    void whoWinsOnTheSameZone() {
        injured(BodyArea.KNEE, BodyArea.Side.RIGHT);
        sore(4, 20, app.myono.model.SorenessArea.LEGS);
        var squat = exercise("Barbell_Squat", null, set("62.5", "62.5", false));

        assertThat(adviceFor(squat).text()).contains("un infortunio aperto").doesNotContain("indolenziti");
        hurts(BodyArea.KNEE, BodyArea.Side.RIGHT, 4, 1);
        assertThat(adviceFor(squat).text()).contains("una zona che ti fa male");
    }

    // ---------- un infortunio scritto per nome (02/11) ----------

    /**
     * I tre nomi di «Dolori e infortuni» di Luca, 02/11: il ginocchio e la spalla erano scritti a parole, senza zona, e
     * Java non li vedeva - un infortunio al ginocchio aperto da 33 giorni non toglieva un chilo allo squat.
     */
    @Test
    @DisplayName("«dolore al ginocchio destro» è il ginocchio destro, «Lussazione acromion claveare dx» la spalla destra")
    void anInjuryNamedInWordsHasItsZone() {
        var knee = new app.myono.model.AthleteInjury(ATHLETE, "dolore al ginocchio destro",
                java.time.LocalDate.of(2026, 9, 30), null);
        var shoulder = new app.myono.model.AthleteInjury(ATHLETE, "Lussazione acromion claveare dx",
                java.time.LocalDate.of(2026, 7, 16), null);
        var nothing = new app.myono.model.AthleteInjury(ATHLETE, "Stanchezza generale",
                java.time.LocalDate.of(2026, 10, 1), null);

        assertThat(knee.zones()).containsExactly(BodyArea.KNEE);
        assertThat(knee.side()).isEqualTo(BodyArea.Side.RIGHT);
        assertThat(shoulder.zones()).containsExactly(BodyArea.SHOULDER);
        assertThat(shoulder.side()).isEqualTo(BodyArea.Side.RIGHT);
        assertThat(nothing.zones()).as("un nome che non dice una zona resta senza: non si indovina").isEmpty();
        assertThat(nothing.side()).isEqualTo(BodyArea.Side.NONE);
        assertThat(BodyArea.Side.namedIn("tendine sx")).isEqualTo(BodyArea.Side.LEFT);
        assertThat(BodyArea.Side.namedIn("tutte e due le ginocchia, destra e sinistra")).isEqualTo(BodyArea.Side.BOTH);
    }

    @Test
    @DisplayName("un infortunio aperto «dolore al ginocchio destro», senza zona: lo squat il 20% in meno, la panca niente")
    void anInjuryNamedInWordsEasesTheSquat() {
        when(injuries.findByUserIdAndResolvedOnIsNullOrderByStartedOnDesc(ATHLETE)).thenReturn(List.of(
                new app.myono.model.AthleteInjury(ATHLETE, "dolore al ginocchio destro",
                        java.time.LocalDate.of(2026, 9, 30), null)));

        assertThat(adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false))).text())
                .isEqualTo("Questo esercizio carica la zona di un infortunio aperto (ginocchio, lato destro): ti consiglio"
                        + " di abbassare il carico a 50\u00a0kg o di sostituirlo con uno più leggero. Applico le modifiche?");
        assertThat(adviceFor(exercise("Barbell_Bench_Press_-_Medium_Grip", null, set("60", "60", false)))).isNull();
    }

    // ---------- la stanchezza dei giorni prima (02/11) ----------

    private static final java.time.LocalDate YESTERDAY = java.time.LocalDate.of(2026, 10, 5);

    private void ranARace(java.time.LocalDate day) {
        when(recent.races(eq(ATHLETE), any(), any())).thenReturn(List.of(
                new app.myono.repository.RecentTrainingRepository.Race("RUNNING", day, "Corsa dei Santi")));
    }

    /**
     * Luca, 02/11, il giorno dopo una gara di 10 km, con l'Ipertrofia in programma: <i>«neanche una volta mi ha consigliato
     * di abbassare o sostituire un carico»</i>, e <i>«gli allenamenti pesanti e le gare dei giorni prima devono contare un
     * giorno dopo»</i>. La gara è segnata, il risultato scritto a mano: nessuna corsa dell'orologio.
     */
    @Test
    @DisplayName("ieri una gara: lo squat il 20% in meno con la causa a parole, la panca niente")
    void aRaceYesterdayEasesTheLegs() {
        ranARace(YESTERDAY);
        // Fra 35 e 49 un muscolo di ieri vale 5, il 20% in meno; da 50 in su vale 2 dal 02/12 (la tabella invertita).
        when(summary.readiness()).thenReturn(45);

        GymPain.Advice squat = adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false)));

        assertThat(squat.text()).isEqualTo("Ieri hai allenato gambe nella gara «Corsa dei Santi», e questo esercizio torna su quelle zone prima che abbiano"
                + " recuperato: ti consiglio di abbassare il carico a 50\u00a0kg o di sostituirlo con uno più leggero. Applico le modifiche?");
        assertThat(squat.buttons()).extracting(GymPain.Button::label).containsExactly("Abbassa", "Decido io");
        // La carta in cima alla seduta e quella della Home dicono la causa accanto alle zone (02/12, DA-FARE §118): con le
        // sole zone una stanchezza di ieri suonava come un dolore.
        assertThat(squat.zones()).singleElement().asString().endsWith(", che hai allenato ieri");
        assertThat(adviceFor(exercise("Barbell_Bench_Press_-_Medium_Grip", null, set("60", "60", false))))
                .as("la panca non carica le gambe").isNull();
        assertThat(gymPain.keepsNow(ATHLETE, "Barbell_Squat", null, NOW)).as("«Usa» ricalcola anche dalla stanchezza")
                .hasValueSatisfying(keeps -> assertThat(keeps).isEqualByComparingTo("0.8"));
    }

    @Test
    @DisplayName("ieri una seduta di gambe in palestra: lo squat di oggi il 20% in meno, e la causa la nomina")
    void aHeavyLegDayYesterdayEasesTheLegs() {
        // Fra 35 e 49 un muscolo di ieri vale 5, il 20% in meno; da 50 in su vale 2 dal 02/12 (la tabella invertita).
        when(summary.readiness()).thenReturn(45);
        when(recent.gymExercises(eq(ATHLETE), any(), any(), any())).thenReturn(List.of(
                new app.myono.repository.RecentTrainingRepository.Exercise("Barbell_Squat", "Squat", YESTERDAY)));

        assertThat(adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false))).text())
                .startsWith("Ieri hai allenato gambe con squat, e questo esercizio torna su quelle zone")
                .contains("abbassare il carico a 50\u00a0kg");
    }

    /**
     * Davide, 29/12, under a curl: <i>«il gomito non c'entra un cazzo con abductor e adductor machine»</i>. The zones came from the
     * whole day, and the words from its first two exercises.
     */
    @Test
    @DisplayName("ieri gambe e tirate: sotto un curl si nomina la tirata, non le macchine delle gambe né la corsa")
    void onlyWhatLoadedTheZoneIsNamed() {
        when(summary.readiness()).thenReturn(45);
        when(recent.workouts(eq(ATHLETE), any(), any(), any())).thenReturn(List.of(
                new app.myono.repository.RecentTrainingRepository.Done("RUNNING", YESTERDAY)));
        when(recent.gymExercises(eq(ATHLETE), any(), any(), any())).thenReturn(List.of(
                new app.myono.repository.RecentTrainingRepository.Exercise("hip-abduction", "Abductor machine", YESTERDAY),
                new app.myono.repository.RecentTrainingRepository.Exercise("hip-adduction", "Adductor machine", YESTERDAY),
                new app.myono.repository.RecentTrainingRepository.Exercise("Seated_Cable_Rows", "Pulley basso", YESTERDAY)));

        assertThat(adviceFor(exercise("Barbell_Curl", null, set("30", "30", false))).text())
                .startsWith("Ieri hai allenato bicipite e gomito con pulley basso, e questo esercizio torna su quelle zone");
        assertThat(adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false))).text())
                .startsWith("Ieri hai allenato gambe con abductor machine e adductor machine, e");
    }

    @Test
    @DisplayName("la gara dell'altro ieri con la condizione da 50 in su vale 1: niente; sotto 50 vale 3, il 20% in meno")
    void theDayBeforeCountsOnlyWhenTheConditionIsLow() {
        ranARace(YESTERDAY.minusDays(1));
        var squat = exercise("Barbell_Squat", null, set("62.5", "62.5", false));

        assertThat(adviceFor(squat)).as("un dolore equivalente da 1 non cambia niente").isNull();

        when(summary.readiness()).thenReturn(45);
        assertThat(adviceFor(squat).text()).contains("L'altro ieri hai allenato gambe nella gara «Corsa dei Santi», e con la condizione"
                + " di oggi quelle zone non hanno ancora recuperato");
    }

    @Test
    @DisplayName("ieri una gara e la condizione sotto 35: metà carico, o saltarlo")
    void aRaceYesterdayAndALowConditionHalvesTheLoad() {
        ranARace(YESTERDAY);
        when(summary.readiness()).thenReturn(30);

        GymPain.Advice squat = adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false)));

        assertThat(squat.text()).isEqualTo("Ieri hai allenato gambe nella gara «Corsa dei Santi», e questo esercizio torna su quelle zone prima che abbiano"
                + " recuperato: ti consiglio di abbassare il carico a 31\u00a0kg o di sostituirlo con uno più leggero. Applico le modifiche?" + " Se preferisci saltarlo, non spuntare"
                + " le serie.");
    }

    @Test
    @DisplayName("senza l'anello: come con la condizione da 50 in su, e dal 02/12 lì il giorno dopo non cambia niente")
    void withoutTheRingYesterdayIsAsWithAHighCondition() {
        ranARace(YESTERDAY);
        when(summary.readiness()).thenReturn(null);

        assertThat(adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false)))).isNull();
    }

    @Test
    @DisplayName("un dolore e la stanchezza sulla stessa zona: vince il più prudente, senza moltiplicare")
    void theMorePrudentWins() {
        ranARace(YESTERDAY);
        hurts(BodyArea.KNEE, BodyArea.Side.RIGHT, 7, 1);
        GymPain.Advice severe = adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false)));
        assertThat(severe.text()).as("il dolore da 7 decide: toglierlo (01/12)").contains("toglierlo per oggi");
        assertThat(severe.text()).contains("una zona che ti fa male").doesNotContain("allenato ieri");
        assertThat(gymPain.keepsNow(ATHLETE, "Barbell_Squat", null, NOW)).as("metà, non metà del 20% in meno")
                .contains(PainAdaptation.SEVERE_KEEPS);

        hurts(BodyArea.KNEE, BodyArea.Side.RIGHT, 4, 1);
        GymPain.Advice even = adviceFor(exercise("Barbell_Squat", null, set("62.5", "62.5", false)));
        assertThat(even.text()).as("a parità, il dolore detto dall'atleta: sostituirlo")
                .contains("una zona che ti fa male").contains("sostituirlo con uno che non carica quella zona");
    }

    @Test
    @DisplayName("all'inizio della seduta l'aumento del coach non va sullo squat il giorno dopo una gara")
    void noRaiseOnATiredZone() {
        ranARace(YESTERDAY);
        // Fra 35 e 49 un muscolo di ieri vale 5, il 20% in meno; da 50 in su vale 2 dal 02/12 (la tabella invertita).
        when(summary.readiness()).thenReturn(45);
        var squat = legs.addExercise(UUID.randomUUID(), "Squat", null);
        squat.linkToCatalog("Barbell_Squat", CatalogLinkedBy.CHOICE);
        var bench = legs.addExercise(UUID.randomUUID(), "Panca", null);
        bench.linkToCatalog("Barbell_Bench_Press_-_Medium_Grip", CatalogLinkedBy.CHOICE);

        assertThat(gymPain.linesUnderPain(ATHLETE, legs.getExercises(), NOW)).containsExactly(squat.getId());
    }

    /**
     * Il test di forza non si adatta (02/12, DA-FARE §118 B, Luca: «fa sparire o abbassare esercizi nel test di forza e non ha
     * senso, test devono essere standard per avere metro di paragone»): con una gara ieri lo squat di una scheda qualunque è
     * sotto la stanchezza, quello della scheda del test no, e la Home sul test non ha zone da cambiare.
     */
    @Test
    @DisplayName("la scheda del test di forza non si adatta: niente voci sotto la stanchezza, niente zone per la Home")
    void theStrengthTestIsNotAdapted() {
        // Fra 35 e 49 un muscolo di ieri vale 5: su una scheda qualunque lo squat sarebbe sotto la stanchezza.
        when(summary.readiness()).thenReturn(45);
        ranARace(YESTERDAY);
        TrainingPlan test = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Test di forza");
        test.markAsStrengthTest();
        var squat = test.addExercise(UUID.randomUUID(), "Squat", null);
        squat.linkToCatalog("Barbell_Squat", CatalogLinkedBy.CHOICE);
        when(exercises.inPlans(eq(ATHLETE), anyCollection())).thenReturn(List.of(squat));

        assertThat(gymPain.linesUnderPain(ATHLETE, test.getExercises(), NOW)).isEmpty();
        assertThat(gymPain.zonesFor(ATHLETE, test.getId(), NOW, Locale.ITALIAN)).isEmpty();
        assertThat(gymPain.zonesFor(ATHLETE, test.getId(), NOW, Locale.ITALIAN, true))
                .as("la Home lo chiede per dire di spostarlo").isNotEmpty();
    }

    /**
     * Revisione del 02/12: con la causa dentro alla frase, una frase per esercizio non si toglieva più i doppioni - lo squat
     * e la leg extension, tutti e due sulle gambe corse ieri, davano due frasi sulle stesse zone. Una causa, una frase, con
     * tutte le sue zone.
     */
    @Test
    @DisplayName("due esercizi sulle zone allenate ieri: la Home dice la causa una volta, con le zone di tutti e due")
    void oneCauseIsSaidOnce() {
        when(summary.readiness()).thenReturn(45);
        ranARace(YESTERDAY);
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Gambe");
        var squat = plan.addExercise(UUID.randomUUID(), "Squat", null);
        squat.linkToCatalog("Barbell_Squat", CatalogLinkedBy.CHOICE);
        var extension = plan.addExercise(UUID.randomUUID(), "Leg extension", null);
        extension.linkToCatalog("Leg_Extensions", CatalogLinkedBy.CHOICE);
        when(exercises.inPlans(eq(ATHLETE), anyCollection())).thenReturn(List.of(squat, extension));

        List<String> zones = gymPain.zonesFor(ATHLETE, plan.getId(), NOW, Locale.ITALIAN);
        assertThat(zones).as("una frase sola: " + zones).hasSize(1);
        assertThat(zones.get(0)).contains("che hai allenato ieri");
    }

    /**
     * Luca, 02/11: <i>«addirittura consigliava esercizi più leggeri con cui sostituire»</i>. L'alternativa è quella che la
     * lettura «gambe pesanti» ha scritto sulla voce della scheda; senza, non se ne inventa una.
     */
    @Test
    @DisplayName("la voce della scheda ha un'alternativa più leggera: l'avviso la porta; senza, niente")
    void theAdviceCarriesTheLighterAlternative() {
        ranARace(YESTERDAY);
        // Fra 35 e 49 un muscolo di ieri vale 5, il 20% in meno; da 50 in su vale 2 dal 02/12 (la tabella invertita).
        when(summary.readiness()).thenReturn(45);
        var line = legs.addExercise(UUID.randomUUID(), "Squat", null);
        line.linkToCatalog("Barbell_Squat", CatalogLinkedBy.CHOICE);
        line.read("Squat", ExerciseLoad.HEAVY_LEGS, "Goblet squat");
        when(exercises.findOwned(eq(ATHLETE), anyCollection())).thenReturn(List.of(line));
        var today = new app.myono.dto.WorkoutExerciseLogView(UUID.randomUUID(), "Squat", null, false, null, false,
                List.of(set("62.5", "62.5", false)), false, null, false, false, "Barbell_Squat", line.getId(), null);

        assertThat(adviceFor(today).lighter()).isEqualTo("Goblet squat");

        line.read("Squat", ExerciseLoad.HEAVY_LEGS, null);
        assertThat(adviceFor(today).lighter()).isNull();
    }
}
