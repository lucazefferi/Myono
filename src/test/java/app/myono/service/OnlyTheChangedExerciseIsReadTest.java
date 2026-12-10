package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;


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
    private ExerciseReader reader;

    private final UUID squat = UUID.randomUUID();
    private final UUID odd = UUID.randomUUID();

    @BeforeEach
    void aReader() {
        reader = new ExerciseReader(store, CATALOG);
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
    @DisplayName("un esercizio del catalogo prende il carico dal catalogo: niente tabella dei nomi")
    void theCatalogueSaysWhatItLoads() {
        UUID toes = UUID.randomUUID();
        UUID devil = UUID.randomUUID();
        UUID clean = UUID.randomUUID();
        when(store.pending(ATHLETE)).thenReturn(List.of(
                new ExerciseReadingStore.Pending(toes, "Piedi alla sbarra", "own_toes_to_bar"),
                new ExerciseReadingStore.Pending(devil, "Devil press", "own_devil_press"),
                new ExerciseReadingStore.Pending(clean, "Girata completa", "Clean")));

        reader.readPending(ATHLETE);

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
    @DisplayName("i nomi comuni li legge la tabella")
    void theTableReadsTheCommonNames() {
        when(store.pending(ATHLETE)).thenReturn(List.of(
                new ExerciseReadingStore.Pending(squat, "Squat")));

        reader.readPending(ATHLETE);

        assertThat(written().get(squat).load()).isEqualTo(ExerciseLoad.HEAVY_LEGS);
    }

    @SuppressWarnings("unchecked")
    private Map<UUID, ExerciseReadingStore.Written> writtenWithZones() {
        ArgumentCaptor<List<ExerciseReadingStore.Written>> captor = ArgumentCaptor.forClass(List.class);
        verify(store).write(eq(ATHLETE), captor.capture());
        return captor.getValue().stream().collect(Collectors.toMap(ExerciseReadingStore.Written::id, w -> w));
    }

    /**
     * 10/12, Davide: <i>«quando un utente inserisce un esercizio a mano, togliamo del tutto il richiamo al modello di AI. Se
     * riesci a interpretarlo già va bene»</i>, e per ogni esercizio scritto a mano si chiede il gruppo muscolare. Le zone
     * vengono dal gruppo scelto; senza, dal catalogo per il nome; senza nessuno dei due, letto e non si sa - niente modello.
     */
    @Test
    @DisplayName("senza modello: le zone dal gruppo scelto, o dal catalogo per nome, o letto senza zone")
    void theReadingSaysTheZonesWithoutTheModel() {
        UUID pushUp = UUID.randomUUID();
        UUID mine = UUID.randomUUID();
        when(store.pending(ATHLETE)).thenReturn(List.of(
                new ExerciseReadingStore.Pending(pushUp, "Push up"),
                new ExerciseReadingStore.Pending(mine, "Spinte strane", null, "CHEST"),
                new ExerciseReadingStore.Pending(odd, "Il giro della morte")));

        reader.readPending(ATHLETE);

        Map<UUID, ExerciseReadingStore.Written> readings = writtenWithZones();
        assertThat(readings.get(pushUp).zones()).as("dal catalogo, per nome").contains(app.myono.model.BodyArea.CHEST);
        assertThat(readings.get(mine).zones()).as("dal gruppo scelto").containsExactly(app.myono.model.BodyArea.CHEST);
        assertThat(readings.get(mine).reading().load()).isEqualTo(ExerciseLoad.UPPER);
        assertThat(readings.get(odd).zones()).as("letto, non si sa").isEmpty();
        assertThat(readings.get(odd).reading().load()).isEqualTo(ExerciseLoad.OTHER);
    }

    /**
     * <i>«Mettile in fila.»</i> Due salvataggi mentre una lettura è ancora in corso: senza la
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
