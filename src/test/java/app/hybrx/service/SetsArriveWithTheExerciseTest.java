package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import app.hybrx.dto.PlanSaveForm;
import app.hybrx.model.TrainingPlan;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.util.IdGenerator;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Le serie di un esercizio appena aggiunto arrivano insieme all'esercizio.
 *
 * <p><i>"Quando inserisco un nuovo esercizio deve esserci un comando rapido per impostare
 * immediatamente il numero di serie senza dover ogni volta cliccare aggiungi serie"</i>. La prima
 * risposta e' stata un contatore - «quante serie?» - che apriva quel numero di righe vuote da
 * riempire una per una dentro alla scheda. Adesso il modulo e' quello della creazione guidata e le
 * righe arrivano gia' scritte: <i>"il widget aggiungi esercizio in una scheda gia' creata deve
 * essere come aggiungi esercizio nel flusso di crea scheda"</i>. La regola tenuta ferma qui e'
 * sempre la stessa - un esercizio completo in una pressione sola - e in piu' che i valori digitati
 * ci arrivino davvero.
 *
 * <p>Un test che esegue il metodo e guarda le serie che ne escono, non che legge il sorgente per
 * vedere se una riga c'e'. Due correzioni di fila, in questo stesso progetto, sono state spedite
 * rotte con dei test verdi che leggevano il file: la riga c'era, ed era sbagliata.
 */
class SetsArriveWithTheExerciseTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private TrainingPlanRepository plans;
    private TrainingPlanService service;
    private TrainingPlan plan;

    @BeforeEach
    void setUp() {
        plans = Mockito.mock(TrainingPlanRepository.class);
        service = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod());
        plan = new TrainingPlan(PLAN, ATHLETE, "Push Day");
        // Solo questa coppia risponde: la proprieta' sta dentro alla query, quindi la scheda di un
        // altro atleta non e' semplicemente trovata e il metodo non scrive niente.
        when(plans.findByIdAndUserId(PLAN, ATHLETE)).thenReturn(Optional.of(plan));
    }

    private static PlanSaveForm.SetRow row(String reps, String weight, String rest) {
        PlanSaveForm.SetRow set = new PlanSaveForm.SetRow();
        set.setReps(reps);
        set.setWeightKg(weight);
        set.setRestSeconds(rest);
        return set;
    }

    private static List<PlanSaveForm.SetRow> blankRows(int howMany) {
        List<PlanSaveForm.SetRow> rows = new ArrayList<>(howMany);
        for (int i = 0; i < howMany; i++) {
            rows.add(row(null, null, null));
        }
        return rows;
    }

    @Test
    @DisplayName("le righe mandate sono le serie che nascono con l'esercizio")
    void createsTheSetsSent() {
        service.addExercise(ATHLETE, PLAN, "Panca piana", null, blankRows(3));

        assertThat(plan.getExercises()).hasSize(1);
        assertThat(plan.getExercises().get(0).getSets())
                .as("tre serie in una pressione sola")
                .hasSize(3);
    }

    @Test
    @DisplayName("quello che e' stato scritto nella riga arriva nella serie")
    void whatWasTypedIsWhatIsStored() {
        service.addExercise(ATHLETE, PLAN, "Panca piana", "Scapole strette",
                List.of(row("8", "60.5", "90"), row("6", "65", "120")));

        assertThat(plan.getExercises().get(0).getNotes()).isEqualTo("Scapole strette");
        assertThat(plan.getExercises().get(0).getSets()).satisfiesExactly(
                first -> {
                    assertThat(first.getReps()).isEqualTo("8");
                    assertThat(first.getWeightKg()).isEqualByComparingTo(new BigDecimal("60.5"));
                    assertThat(first.getRestSeconds()).isEqualTo((short) 90);
                },
                second -> {
                    assertThat(second.getReps()).isEqualTo("6");
                    assertThat(second.getWeightKg()).isEqualByComparingTo(new BigDecimal("65"));
                    assertThat(second.getRestSeconds()).isEqualTo((short) 120);
                });
    }

    @Test
    @DisplayName("una riga lasciata in bianco resta una serie, vuota")
    void aBlankRowIsStillASet() {
        service.addExercise(ATHLETE, PLAN, "Panca piana", null, blankRows(2));

        assertThat(plan.getExercises().get(0).getSets()).allSatisfy(set -> {
            assertThat(set.getReps()).isNull();
            assertThat(set.getWeightKg()).isNull();
            assertThat(set.getRestSeconds())
                    .as("il recupero del manuale arriva al salvataggio, non prima:"
                            + " tre righe che dicono solo 90s non sono tre serie")
                    .isNull();
        });
    }

    /**
     * Un campo mezzo digitato - "42." - non deve far fallire la richiesta: e' la stessa lettura di
     * createStarted, dove illeggibile vuol dire vuoto e non errore.
     */
    @Test
    @DisplayName("un numero illeggibile vale come campo vuoto, non come errore")
    void unreadableMeansEmpty() {
        service.addExercise(ATHLETE, PLAN, "Panca piana", null,
                List.of(row("8", "quarantadue", "presto")));

        assertThat(plan.getExercises().get(0).getSets()).singleElement().satisfies(set -> {
            assertThat(set.getReps()).isEqualTo("8");
            assertThat(set.getWeightKg()).isNull();
            assertThat(set.getRestSeconds()).isNull();
        });
    }

    @Test
    @DisplayName("il + apre una riga vergine in fondo, senza portare campi")
    void thePlusOpensOneMoreBlankRow() {
        service.addExercise(ATHLETE, PLAN, "Panca piana", null, blankRows(1));
        service.addSet(ATHLETE, PLAN, plan.getExercises().get(0).getId());

        assertThat(plan.getExercises().get(0).getSets()).hasSize(2);
        assertThat(plan.getExercises().get(0).getSets().get(1).getRestSeconds())
                .as("vergine come quelle aperte dal modulo")
                .isNull();
    }

    @Test
    @DisplayName("nessuna riga vuol dire nessuna serie, e l'esercizio nasce lo stesso")
    void noneWhenNotAsked() {
        service.addExercise(ATHLETE, PLAN, "Panca piana", null, null);

        assertThat(plan.getExercises()).hasSize(1);
        assertThat(plan.getExercises().get(0).getSets()).isEmpty();
    }

    /**
     * Le righe arrivano da un modulo che qualcuno puo' gonfiare: la risposta onesta a novecento
     * serie sono le dodici che questa scheda ammette, non una pagina di errore.
     */
    @Test
    @DisplayName("un elenco assurdo si taglia al massimo della scheda, non diventa un errore")
    void clampsInsteadOfRefusing() {
        service.addExercise(ATHLETE, PLAN, "Panca piana", null, blankRows(900));
        service.addExercise(ATHLETE, PLAN, "Squat", null, List.of());

        assertThat(plan.getExercises().get(0).getSets()).hasSize(12);
        assertThat(plan.getExercises().get(1).getSets()).isEmpty();
    }

    @Test
    @DisplayName("una riga nulla in mezzo non porta giu' le altre")
    void aNullRowIsSkipped() {
        service.addExercise(ATHLETE, PLAN, "Panca piana", null,
                Arrays.asList(row("8", null, null), null, row("6", null, null)));

        assertThat(plan.getExercises().get(0).getSets()).hasSize(2);
    }
}
