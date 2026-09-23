package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import app.hybrx.dto.PlanSaveForm;
import app.hybrx.event.PlanExercisesWritten;
import app.hybrx.model.TrainingPlan;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.util.IdGenerator;

/**
 * Ogni scrittura che può aggiungere o rinominare un esercizio chiede che venga letto.
 *
 * <p>Chiesto così: <i>«ogni nuovo inserimento di un esercizio in una scheda viene letto,
 * interpretato e salvato per il futuro»</i>. Le strade per scrivere un esercizio sono cinque in
 * {@link TrainingPlanService} e una nella seduta (l'esercizio tenuto a fine allenamento); quella che
 * se lo dimentica lascia un esercizio mai letto, e l'avviso delle gambe pesanti tace su di lui.
 *
 * <p>Il salvataggio e la creazione si eseguono davvero; per le altre la prova è un fatto sul
 * sorgente: ogni metodo pubblico che chiama {@code addExercise(} o salva i campi della scheda
 * pubblica l'evento. L'unica eccezione è il segnaposto, che non è ancora un nome.
 */
class EveryExerciseWriteIsReadTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final TrainingPlanService service =
            new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(), events);

    private static PlanSaveForm aFormWith(String exercise) {
        PlanSaveForm.ExerciseRow row = new PlanSaveForm.ExerciseRow();
        row.setName(exercise);
        PlanSaveForm form = new PlanSaveForm();
        form.setName("Gambe A");
        form.setExercises(List.of(row));
        return form;
    }

    @Test
    @DisplayName("salvare la scheda chiede la lettura, e il segnaposto no")
    void savingAsksForTheReading() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Gambe A");
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));

        service.addExercise(ATHLETE, plan.getId());
        verify(events, never()).publishEvent(any(Object.class));

        service.saveAll(ATHLETE, plan.getId(), aFormWith("Squat"));
        verify(events).publishEvent(new PlanExercisesWritten(ATHLETE));
    }

    @Test
    @DisplayName("creare una scheda chiede la lettura")
    void creatingAsksForTheReading() {
        service.createStarted(ATHLETE, aFormWith("Squat"));
        verify(events).publishEvent(new PlanExercisesWritten(ATHLETE));
    }

    @Test
    @DisplayName("ogni metodo che scrive esercizi pubblica l'evento")
    void everyWriterPublishes() throws IOException {
        String source = Files.readString(Path.of(
                "src/main/java/app/hybrx/service/TrainingPlanService.java"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
        Matcher method = Pattern.compile("public [^=;{]+? (\\w+)\\([^)]*\\)\\s*\\{").matcher(source);
        int writers = 0;
        while (method.find()) {
            String name = method.group(1);
            int end = source.indexOf("\n    }\n", method.end());
            String body = source.substring(method.end(), end);
            boolean writesExercises = body.contains(".addExercise(") || body.contains("mergeFields(")
                    || body.contains("applySnapshot(");
            if (!writesExercises || name.equals("addExercise")) {
                continue;
            }
            writers++;
            assertThat(body).as(name).contains("exercisesWritten(userId)");
        }
        assertThat(writers).as("createStarted, createCoachPlans, saveAll, createScanned, appendScanned")
                .isGreaterThanOrEqualTo(5);

        String session = Files.readString(Path.of(
                "src/main/java/app/hybrx/service/WorkoutSessionService.java"), StandardCharsets.UTF_8);
        assertThat(session).as("l'esercizio tenuto a fine allenamento")
                .contains("events.publishEvent(new PlanExercisesWritten(userId))");
    }
}
