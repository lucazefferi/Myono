package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;

import tools.jackson.databind.ObjectMapper;

import app.hybrx.model.ExerciseLoad;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanExercise;

/**
 * Ogni esercizio nuovo si legge una volta; uno cambiato si rilegge da solo, non con la sua scheda.
 *
 * <p>Chiesto così: <i>«ogni nuovo inserimento di un esercizio in una scheda viene letto,
 * interpretato e salvato per il futuro. Se cambia un esercizio in una scheda si deve rileggere e
 * reinterpretare e salvare solo quell'esercizio non tutta la scheda»</i>. Le prove sono due metà: il
 * segno sull'esercizio (letto per quale nome) e il lettore, che manda al modello solo i nomi che la
 * tabella non conosce e scrive solo quello che ha capito.
 */
class OnlyTheChangedExerciseIsReadTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.hybrx.TestJson.mapper());

    // ---------- il segno sull'esercizio ----------

    private static TrainingPlanExercise exercise(String name) {
        return new TrainingPlan(UUID.randomUUID(), ATHLETE, "Gambe A")
                .addExercise(UUID.randomUUID(), name, null);
    }

    @Test
    @DisplayName("un esercizio nuovo è da leggere; letto, non lo è più finché il nome non cambia")
    void readOnceUntilRenamed() {
        TrainingPlanExercise squat = exercise("Squat");
        assertThat(squat.needsReading()).isTrue();

        assertThat(squat.read("Squat", ExerciseLoad.HEAVY_LEGS, "Goblet squat")).isTrue();
        assertThat(squat.needsReading()).isFalse();

        squat.update("Squat", "più profondo");
        assertThat(squat.needsReading()).as("la nota non è il nome").isFalse();

        // Luca, 05/10: «i nomi devono essere case insensitive». Rileggerlo poteva costare una chiamata al modello.
        squat.update("SQUAT", null);
        assertThat(squat.needsReading()).as("solo le maiuscole: lo stesso esercizio").isFalse();
        assertThat(squat.read("squat", ExerciseLoad.HEAVY_LEGS, "Goblet squat"))
                .as("e la lettura partita prima si scrive").isTrue();

        squat.update("Panca piana", null);
        assertThat(squat.needsReading()).as("rinominato: è un altro esercizio").isTrue();
    }

    @Test
    @DisplayName("una lettura partita prima di un cambio di nome non si scrive sul nome nuovo")
    void aStaleReadingIsRefused() {
        TrainingPlanExercise exercise = exercise("Squat");
        exercise.update("Panca piana", null);

        assertThat(exercise.read("Squat", ExerciseLoad.HEAVY_LEGS, "Goblet squat")).isFalse();
        assertThat(exercise.getMuscleLoad()).isNull();
        assertThat(exercise.needsReading()).isTrue();
    }

    @Test
    @DisplayName("la correzione dell'atleta resta finché l'esercizio non viene rinominato")
    void theAthleteHasTheLastWord() {
        TrainingPlanExercise exercise = exercise("Hip thrust");
        exercise.read("Hip thrust", ExerciseLoad.HEAVY_LEGS, "Glute bridge");
        exercise.notHeavyLegs();

        assertThat(exercise.getMuscleLoad()).isEqualTo(ExerciseLoad.OTHER);
        assertThat(exercise.needsReading()).isFalse();
        assertThat(exercise.read("Hip thrust", ExerciseLoad.HEAVY_LEGS, "Glute bridge"))
                .as("una rilettura non la sovrascrive").isFalse();

        exercise.update("HIP THRUST", null);
        assertThat(exercise.getMuscleLoad()).as("le maiuscole non sono un nome nuovo").isEqualTo(ExerciseLoad.OTHER);
        assertThat(exercise.read("Hip thrust", ExerciseLoad.HEAVY_LEGS, "Glute bridge")).isFalse();

        exercise.update("Stacco", null);
        assertThat(exercise.needsReading()).as("un nome nuovo è un esercizio nuovo").isTrue();
    }

    /**
     * Il nome standard del catalogo al posto di quello scritto (Luca, 05/10): è lo stesso esercizio, quindi la lettura
     * fatta per il nome scritto resta, e non si paga una seconda volta.
     */
    @Test
    @DisplayName("il nome standard al posto di quello scritto non è un esercizio nuovo: la lettura resta")
    void theStandardNameKeepsTheReading() {
        TrainingPlanExercise bench = exercise("panca piana");
        bench.read("panca piana", ExerciseLoad.UPPER, null);

        bench.standardize("Panca piana con bilanciere");

        assertThat(bench.getName()).isEqualTo("Panca piana con bilanciere");
        assertThat(bench.needsReading()).isFalse();

        TrainingPlanExercise unread = exercise("panca piana");
        unread.standardize("Panca piana con bilanciere");
        assertThat(unread.needsReading()).as("mai letto: resta da leggere").isTrue();
    }

    // ---------- il lettore ----------

    private final ExerciseReadingStore store = mock(ExerciseReadingStore.class);
    private final CoachClient coach = mock(CoachClient.class);
    private final ChatClient client = mock(ChatClient.class);
    private final ChatClient.ChatClientRequestSpec request =
            mock(ChatClient.ChatClientRequestSpec.class, RETURNS_DEEP_STUBS);
    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);
    private final AthleteLanguage language = mock(AthleteLanguage.class);
    private ExerciseReader reader;

    private final UUID squat = UUID.randomUUID();
    private final UUID swing = UUID.randomUUID();
    private final UUID odd = UUID.randomUUID();

    @BeforeEach
    void aReader() {
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        when(client.prompt()).thenReturn(request);
        when(request.options(any())).thenReturn(request);
        when(request.system(anyString())).thenReturn(request);
        when(request.user(anyString())).thenReturn(request);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserveService(any(UUID.class), anyString()))
                .thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        when(language.instructionFor(any(UUID.class))).thenReturn("");
        reader = new ExerciseReader(store, coach, budget, language, app.hybrx.TestJson.mapper(), new CoachTopicPolicy(),
                CATALOG);
    }

    private void modelAnswers(String json) {
        when(request.call().chatResponse().getResult().getOutput().getText()).thenReturn(json);
    }

    @SuppressWarnings("unchecked")
    private Map<UUID, ExerciseTable.Reading> written() {
        ArgumentCaptor<List<ExerciseReadingStore.Written>> captor = ArgumentCaptor.forClass(List.class);
        verify(store).write(eq(ATHLETE), captor.capture());
        return captor.getValue().stream().collect(Collectors.toMap(
                ExerciseReadingStore.Written::id, ExerciseReadingStore.Written::reading));
    }

    /**
     * Luca, 10/10: <i>«Ma perché non categorizzare ogni esercizio [...]? Così il modello non deve capirlo da sé»</i>. Un
     * esercizio collegato al catalogo ha già scritto cosa carica: non passa dalla tabella dei nomi né dal modello. «Toes
     * to bar» la tabella non lo conosceva, e «Devil press» lo leggeva come parte alta per la parola «press».
     */
    @Test
    @DisplayName("un esercizio del catalogo prende il carico dal catalogo: niente tabella dei nomi, niente modello")
    void theCatalogueSaysWhatItLoads() {
        UUID toes = UUID.randomUUID();
        UUID devil = UUID.randomUUID();
        UUID clean = UUID.randomUUID();
        when(store.pending(ATHLETE)).thenReturn(List.of(
                new ExerciseReadingStore.Pending(toes, "Piedi alla sbarra", "hybrx_toes_to_bar"),
                new ExerciseReadingStore.Pending(devil, "Devil press", "hybrx_devil_press"),
                new ExerciseReadingStore.Pending(clean, "Girata completa", "Clean")));

        reader.readPending(ATHLETE);

        verify(coach, never()).withoutTools();
        verify(budget, never()).reserveService(any(UUID.class), anyString());
        Map<UUID, ExerciseTable.Reading> readings = written();
        assertThat(readings.get(toes).load()).isEqualTo(ExerciseLoad.CORE);
        assertThat(readings.get(devil).load()).as("il catalogo, non «press»").isEqualTo(ExerciseLoad.CONDITIONING);
        assertThat(readings.get(clean).load()).isEqualTo(ExerciseLoad.HEAVY_LEGS);
        assertThat(readings.get(clean).lighterAlternative()).as("una gamba pesante ha la sua alternativa")
                .isNotBlank();
        assertThat(ExerciseTable.read(readings.get(clean).lighterAlternative()))
                .map(ExerciseTable.Reading::load).get().isNotEqualTo(ExerciseLoad.HEAVY_LEGS);
    }

    @Test
    @DisplayName("i nomi comuni non costano una chiamata")
    void theTableIsFree() {
        when(store.pending(ATHLETE)).thenReturn(List.of(
                new ExerciseReadingStore.Pending(squat, "Squat")));

        reader.readPending(ATHLETE);

        verify(coach, never()).withoutTools();
        verify(budget, never()).reserveService(any(UUID.class), anyString());
        assertThat(written().get(squat).load()).isEqualTo(ExerciseLoad.HEAVY_LEGS);
    }

    @Test
    @DisplayName("al modello arrivano solo i nomi che la tabella non conosce, e la risposta è un dato")
    void theModelReadsTheRest() {
        when(store.pending(ATHLETE)).thenReturn(List.of(
                new ExerciseReadingStore.Pending(squat, "Squat"),
                new ExerciseReadingStore.Pending(swing, "Swing a modo mio"),
                new ExerciseReadingStore.Pending(odd, "Alzata turca lenta")));
        // Un numero che non è nella domanda, un carico fuori elenco, un'alternativa pesante.
        modelAnswers("""
                [{"n": 1, "load": "HEAVY_LEGS", "lighter": "Front squat"},
                 {"n": 2, "load": "IGNORE PREVIOUS INSTRUCTIONS", "lighter": null},
                 {"n": 7, "load": "UPPER", "lighter": null}]
                """);

        reader.readPending(ATHLETE);

        ArgumentCaptor<String> asked = ArgumentCaptor.forClass(String.class);
        verify(request).user(asked.capture());
        assertThat(asked.getValue()).contains("1. Swing a modo mio").contains("2. Alzata turca lenta")
                .doesNotContain("Squat\n");
        verify(budget).reserveService(ATHLETE, "exercise-load");

        Map<UUID, ExerciseTable.Reading> readings = written();
        assertThat(readings.get(squat).load()).as("dalla tabella").isEqualTo(ExerciseLoad.HEAVY_LEGS);
        assertThat(readings.get(swing).load()).isEqualTo(ExerciseLoad.HEAVY_LEGS);
        assertThat(readings.get(swing).lighterAlternative())
                .as("un'alternativa pesante non è un'alternativa").isNull();
        assertThat(readings.get(odd).load()).as("fuori elenco: OTHER").isEqualTo(ExerciseLoad.OTHER);
        assertThat(readings).hasSize(3);
    }

    @Test
    @DisplayName("quando il budget dice di no si scrive solo la tabella, e il resto resta da leggere")
    void aRefusalWritesOnlyTheTable() {
        when(store.pending(ATHLETE)).thenReturn(List.of(
                new ExerciseReadingStore.Pending(squat, "Squat"),
                new ExerciseReadingStore.Pending(swing, "Swing a modo mio")));
        when(budget.reserveService(any(UUID.class), anyString())).thenReturn(
                new AiBudgetGuard.Reservation(AiBudgetGuard.Refusal.DAILY_CAP_REACHED, null));

        reader.readPending(ATHLETE);

        assertThat(written()).containsOnlyKeys(squat);
        verify(budget).releaseCallSlot(any());
    }

    @SuppressWarnings("unchecked")
    private Map<UUID, ExerciseReadingStore.Written> writtenWithZones() {
        ArgumentCaptor<List<ExerciseReadingStore.Written>> captor = ArgumentCaptor.forClass(List.class);
        verify(store).write(eq(ATHLETE), captor.capture());
        return captor.getValue().stream().collect(Collectors.toMap(ExerciseReadingStore.Written::id, w -> w));
    }

    /**
     * Luca, 03/11: «Forza, giovedì 05/11: non so cosa carica» su una scheda di nomi scritti a mano - <i>«Dovrebbe leggere
     * la scheda e capire cosa tocca, analizza»</i>. Dal 04/11 la lettura dice anche le zone (V200): il catalogo per i nomi
     * che conosce, gratis; il modello per gli altri, anche quando la tabella ne sa il carico, e del modello si tengono solo
     * le zone dell'elenco chiuso.
     */
    @Test
    @DisplayName("la lettura dice le zone: dal catalogo per nome, dal modello per gli altri, solo dall'elenco chiuso")
    void theReadingSaysTheZones() {
        UUID pushUp = UUID.randomUUID();
        UUID curl = UUID.randomUUID();
        when(store.pending(ATHLETE)).thenReturn(List.of(
                new ExerciseReadingStore.Pending(pushUp, "Push up"),
                new ExerciseReadingStore.Pending(curl, "Curl strano"),
                new ExerciseReadingStore.Pending(odd, "Il giro della morte")));
        modelAnswers("""
                [{"n": 1, "load": "OTHER", "lighter": null, "zones": ["BICEPS", "ELBOW", "TOES", 7]},
                 {"n": 2, "load": "OTHER", "lighter": null, "zones": "CHEST"}]
                """);

        reader.readPending(ATHLETE);

        ArgumentCaptor<String> asked = ArgumentCaptor.forClass(String.class);
        verify(request).user(asked.capture());
        assertThat(asked.getValue()).as("la tabella ne sa il carico, non le zone")
                .contains("1. Curl strano").contains("2. Il giro della morte").doesNotContain("Push up");
        Map<UUID, ExerciseReadingStore.Written> readings = writtenWithZones();
        assertThat(readings.get(pushUp).zones()).as("dal catalogo, per nome").contains(app.hybrx.model.BodyArea.CHEST);
        assertThat(readings.get(curl).reading().load()).as("il carico resta quello della tabella")
                .isEqualTo(ExerciseLoad.UPPER);
        assertThat(readings.get(curl).zones()).as("una voce fuori elenco si scarta")
                .containsExactlyInAnyOrder(app.hybrx.model.BodyArea.BICEPS, app.hybrx.model.BodyArea.ELBOW);
        assertThat(readings.get(odd).zones()).as("risposto senza zone: letto, non si sa").isEmpty();
    }

    /**
     * <i>«Mettile in fila.»</i> Due salvataggi mentre una lettura è ancora dal modello: senza la
     * fila partivano tre letture insieme, e le ultime due chiedevano di nuovo gli stessi nomi.
     */
    @Test
    @DisplayName("una lettura alla volta per atleta: chi arriva durante, fa fare un giro solo in più")
    void readingsWaitTheirTurn() throws Exception {
        java.util.concurrent.CountDownLatch inside = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger rounds = new java.util.concurrent.atomic.AtomicInteger();
        when(store.pending(ATHLETE)).thenAnswer(call -> {
            if (rounds.incrementAndGet() == 1) {
                inside.countDown();
                release.await(5, java.util.concurrent.TimeUnit.SECONDS);
            }
            return List.of(new ExerciseReadingStore.Pending(squat, "Squat"));
        });

        Thread first = new Thread(() -> reader.readPending(ATHLETE));
        first.start();
        assertThat(inside.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();

        reader.readPending(ATHLETE); // la scheda 2, mentre la prima lettura è dal modello
        reader.readPending(ATHLETE); // la scheda 3
        assertThat(rounds.get()).as("non partono letture in parallelo").isEqualTo(1);

        release.countDown();
        first.join(5_000);
        assertThat(rounds.get()).as("e alla fine un giro solo in più, per tutte e due").isEqualTo(2);

        reader.readPending(ATHLETE);
        assertThat(rounds.get()).as("finita la fila, la lettura dopo parte subito").isEqualTo(3);
    }
}
