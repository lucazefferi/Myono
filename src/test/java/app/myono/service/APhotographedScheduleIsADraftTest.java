package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import app.myono.dto.PlanDraftView;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;

/**
 * Una scheda fotografata e' una bozza per l'editor, non una scheda (Luca, 19/10: <i>«deve sempre chiedermi di fargli un
 * titolo e scegliere alla fine se salvarla o modificarla come quando la scrivo io»</i>). Prima la foto creava subito
 * «Scheda»; adesso {@link TrainingPlanService#scannedDraft} riempie il passo «Nome ed esercizi» con i tetti di una scheda,
 * e la scheda nasce solo con «Crea scheda».
 */
class APhotographedScheduleIsADraftTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static TrainingPlanService service(TrainingPlanRepository plans) {
        ExerciseCatalog catalog = new ExerciseCatalog(app.myono.TestJson.mapper());
        return new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(), mock(ApplicationEventPublisher.class),
                CatalogLinks.on(catalog), new GymCandidates(catalog), CatalogLinks.NO_HISTORY,
                mock(app.myono.repository.MacroCycleDayRepository.class));
    }

    @Test
    @DisplayName("la bozza ha il nome vuoto, gli esercizi letti, il recupero che manca, e niente si salva")
    void aPhotoIsADraftWithNoName() {
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        List<ScannedExercise> read = List.of(
                new ScannedExercise("Calf raise in piedi", List.of(new ScannedSet("15", new BigDecimal("60"), (short) 60),
                        new ScannedSet("12", null, null)), "talloni giu'"),
                new ScannedExercise("  ", List.of(new ScannedSet("8", null, null)), null),
                new ScannedExercise("Plank", List.of(), null));

        PlanDraftView draft = service(plans).scannedDraft(ATHLETE, read).orElseThrow();

        assertThat(draft.name()).as("il nome lo scrive l'atleta").isEmpty();
        assertThat(draft.exercises()).extracting(ScannedExercise::name)
                .as("una riga senza nome non e' un esercizio").containsExactly("Calf raise in piedi", "Plank");
        assertThat(draft.exercises().get(0).sets().get(0)).isEqualTo(new ScannedSet("15", new BigDecimal("60"), (short) 60));
        assertThat(draft.exercises().get(0).sets().get(1).restSeconds()).as("il recupero che la foto non dice")
                .isNotNull();
        assertThat(draft.exercises().get(0).notes()).isEqualTo("talloni giu'");
        assertThat(draft.exercises().get(1).sets()).as("un esercizio senza serie ne ha una da scrivere").hasSize(1);
        verify(plans, never()).save(any());
    }

    @Test
    @DisplayName("i tetti di una scheda, e niente bozza al tetto delle schede o senza esercizi")
    void theLimitsOfASchedule() {
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        List<ScannedSet> manySets = new ArrayList<>(IntStream.range(0, 40).mapToObj(n -> new ScannedSet("10", null, null))
                .toList());
        List<ScannedExercise> many = IntStream.range(0, 60)
                .mapToObj(n -> new ScannedExercise("Esercizio " + n, manySets, null)).toList();

        PlanDraftView draft = service(plans).scannedDraft(ATHLETE, many).orElseThrow();
        assertThat(draft.exercises().size()).isLessThan(60);
        assertThat(draft.exercises().get(0).sets().size()).isLessThan(40);

        assertThat(service(plans).scannedDraft(ATHLETE, List.of(new ScannedExercise("", List.of(), null)))).isEmpty();
        when(plans.countByUserIdAndFromWorkoutIsNull(ATHLETE)).thenReturn(50L);
        assertThat(service(plans).isFull(ATHLETE)).isTrue();
        assertThat(service(plans).scannedDraft(ATHLETE, many)).as("al tetto delle schede").isEmpty();
    }
}
