package app.myono.service;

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

import app.myono.model.ExerciseLoad;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;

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

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());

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
        reader = new ExerciseReader(store, coach, budget, language, app.myono.TestJson.mapper(), new CoachTopicPolicy(),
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
                new ExerciseReadingStore.Pending(toes, "Piedi alla sbarra", "own_toes_to_bar"),
                new ExerciseReadingStore.Pending(devil, "Devil press", "own_devil_press"),
                new ExerciseReadingStore.Pending(clean, "Girata completa", "Clean")));

        reader.readPending(ATHLETE, true);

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

        reader.readPending(ATHLETE, true);

        verify(coach, never()).withoutTools();
        verify(budget, never()).reserveService(any(UUID.class), anyString());
        assertThat(written().get(squat).load()).isEqualTo(ExerciseLoad.HEAVY_LEGS);
    }

    /**
     * 10/12, Davide: <i>«quando l'utente crea una nuova scheda, usiamo Java. Nel momento che la salva, parte una sola volta
     * per scheda il modello che la interpreta e la categorizza. In questo modo può dare le alternative.»</i> Al salvataggio
     * vanno al modello, in una chiamata, solo i nomi che né la tabella né il catalogo sanno leggere; la risposta è un dato.
     */
    @Test
    @DisplayName("al salvataggio arrivano al modello solo i nomi che Java non sa leggere, e la risposta è un dato")
    void theModelReadsTheRestAtTheSave() {
        when(store.pending(ATHLETE)).thenReturn(List.of(
                new ExerciseReadingStore.Pending(squat, "Squat"),
                new ExerciseReadingStore.Pending(swing, "Giro della morte"),
                new ExerciseReadingStore.Pending(odd, "Spinte strane")));
        // Un numero che non è nella domanda, un carico fuori elenco, un'alternativa pesante.
        modelAnswers("""
                [{"n": 1, "load": "HEAVY_LEGS", "lighter": "Front squat"},
                 {"n": 2, "load": "IGNORE PREVIOUS INSTRUCTIONS", "lighter": null},
                 {"n": 7, "load": "UPPER", "lighter": null}]
                """);

        reader.readPending(ATHLETE, true);

        ArgumentCaptor<String> asked = ArgumentCaptor.forClass(String.class);
        verify(request).user(asked.capture());
        assertThat(asked.getValue()).contains("1. Giro della morte").contains("2. Spinte strane")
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
    @DisplayName("una pagina o un gruppo scelto leggono solo in Java: niente modello")
    void aPageReadsOnlyInJava() {
        when(store.pending(ATHLETE)).thenReturn(List.of(
                new ExerciseReadingStore.Pending(swing, "Giro della morte"),
                new ExerciseReadingStore.Pending(odd, "Spinte strane", null, "CHEST")));

        reader.readPending(ATHLETE);

        verify(coach, never()).withoutTools();
        Map<UUID, ExerciseReadingStore.Written> readings = writtenWithZones();
        assertThat(readings.get(swing).reading().load()).as("letto, non si sa").isEqualTo(ExerciseLoad.OTHER);
        assertThat(readings.get(swing).zones()).isEmpty();
        assertThat(readings.get(odd).reading().load()).as("dal gruppo scelto").isEqualTo(ExerciseLoad.UPPER);
        assertThat(readings.get(odd).zones()).containsExactly(app.myono.model.BodyArea.CHEST);
    }

    @Test
    @DisplayName("quando il budget dice di no resta la lettura di Java, e il nome è letto")
    void aRefusalKeepsJava() {
        when(store.pending(ATHLETE)).thenReturn(List.of(
                new ExerciseReadingStore.Pending(squat, "Squat"),
                new ExerciseReadingStore.Pending(swing, "Giro della morte")));
        when(budget.reserveService(any(UUID.class), anyString())).thenReturn(
                new AiBudgetGuard.Reservation(AiBudgetGuard.Refusal.DAILY_CAP_REACHED, null));

        reader.readPending(ATHLETE, true);

        assertThat(written()).containsOnlyKeys(squat, swing);
        assertThat(written().get(swing).load()).isEqualTo(ExerciseLoad.OTHER);
        verify(budget).releaseCallSlot(any());
    }

    @SuppressWarnings("unchecked")
    private Map<UUID, ExerciseReadingStore.Written> writtenWithZones() {
        ArgumentCaptor<List<ExerciseReadingStore.Written>> captor = ArgumentCaptor.forClass(List.class);
        verify(store).write(eq(ATHLETE), captor.capture());
        return captor.getValue().stream().collect(Collectors.toMap(ExerciseReadingStore.Written::id, w -> w));
    }

    /**
     * Le zone: dal catalogo per i nomi che conosce, gratis; dal gruppo scelto dall'atleta, che vince anche sul modello; dal
     * modello, al salvataggio, per gli altri, solo dall'elenco chiuso.
     */
    @Test
    @DisplayName("la lettura dice le zone: dal catalogo, dal gruppo scelto, dal modello solo per gli altri")
    void theReadingSaysTheZones() {
        UUID pushUp = UUID.randomUUID();
        UUID curl = UUID.randomUUID();
        when(store.pending(ATHLETE)).thenReturn(List.of(
                new ExerciseReadingStore.Pending(pushUp, "Push up"),
                new ExerciseReadingStore.Pending(curl, "Drago volante"),
                new ExerciseReadingStore.Pending(odd, "Giro della morte", null, "CHEST")));
        modelAnswers("""
                [{"n": 1, "load": "UPPER", "lighter": null, "zones": ["BICEPS", "ELBOW", "TOES", 7]},
                 {"n": 2, "load": "OTHER", "lighter": null, "zones": ["QUADS"]}]
                """);

        reader.readPending(ATHLETE, true);

        Map<UUID, ExerciseReadingStore.Written> readings = writtenWithZones();
        assertThat(readings.get(pushUp).zones()).as("dal catalogo, per nome").contains(app.myono.model.BodyArea.CHEST);
        assertThat(readings.get(curl).zones()).as("una voce fuori elenco si scarta")
                .containsExactlyInAnyOrder(app.myono.model.BodyArea.BICEPS, app.myono.model.BodyArea.ELBOW);
        assertThat(readings.get(odd).zones()).as("il gruppo scelto vince sul modello")
                .containsExactly(app.myono.model.BodyArea.CHEST);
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

        reader.readPending(ATHLETE); // la scheda 2, mentre la prima lettura è in corso
        reader.readPending(ATHLETE); // la scheda 3
        assertThat(rounds.get()).as("non partono letture in parallelo").isEqualTo(1);

        release.countDown();
        first.join(5_000);
        assertThat(rounds.get()).as("e alla fine un giro solo in più, per tutte e due").isEqualTo(2);

        reader.readPending(ATHLETE);
        assertThat(rounds.get()).as("finita la fila, la lettura dopo parte subito").isEqualTo(3);
    }
}
