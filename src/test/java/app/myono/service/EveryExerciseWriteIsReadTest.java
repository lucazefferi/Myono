package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;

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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import app.myono.dto.PlanSaveForm;
import app.myono.dto.ScannedSchedule;
import app.myono.event.PlanExercisesWritten;
import app.myono.model.TrainingPlan;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;

/**
 * Ogni scrittura che può aggiungere o rinominare un esercizio chiede che venga letto.
 *
 * <p>Chiesto così: <i>«ogni nuovo inserimento di un esercizio in una scheda viene letto,
 * interpretato e salvato per il futuro»</i>. Le strade per scrivere un esercizio sono sei in
 * {@link TrainingPlanService} e una nella seduta (l'esercizio tenuto a fine allenamento); quella che
 * se lo dimentica lascia un esercizio mai letto, e l'avviso delle gambe pesanti tace su di lui.
 *
 * <p>Il salvataggio, la creazione e le schede del builder si eseguono davvero; per le altre la prova è
 * un fatto sul sorgente: ogni metodo pubblico che chiama {@code addExercise(}, salva i campi della
 * scheda o chiama un privato che lo fa pubblica l'evento. L'unica eccezione è il segnaposto, che non è
 * ancora un nome.
 */
class EveryExerciseWriteIsReadTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final TrainingPlanService service =
            new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(), events, NO_CATALOG, CatalogLinks.NO_SWAPS, CatalogLinks.NO_HISTORY,
                org.mockito.Mockito.mock(app.myono.repository.MacroCycleDayRepository.class));

    private static PlanSaveForm aFormWith(String exercise) {
        PlanSaveForm.ExerciseRow row = new PlanSaveForm.ExerciseRow();
        row.setName(exercise);
        PlanSaveForm form = new PlanSaveForm();
        form.setName("Gambe A");
        form.setExercises(new java.util.ArrayList<>(List.of(row)));
        return form;
    }

    /**
     * Il segnaposto non si legge, un nome scritto sì - e un salvataggio che non cambia un nome no: la carta della scheda
     * si salva a ogni campo lasciato (05/10), e un carico scritto non ha niente da far leggere (critica dell'architetto).
     */
    @Test
    @DisplayName("salvare un nome chiede la lettura; il segnaposto e un salvataggio senza nomi nuovi no")
    void savingAsksForTheReading() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Gambe A");
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));

        UUID added = service.addExercise(ATHLETE, plan.getId()).orElseThrow();
        verify(events, never()).publishEvent(any(Object.class));

        PlanSaveForm named = aFormWith("Squat");
        named.getExercises().get(0).setId(added);
        service.saveAll(ATHLETE, plan.getId(), named);
        verify(events).publishEvent(new PlanExercisesWritten(ATHLETE));

        service.saveAll(ATHLETE, plan.getId(), named);
        verify(events, org.mockito.Mockito.times(1)).publishEvent(new PlanExercisesWritten(ATHLETE));
    }

    @Test
    @DisplayName("creare una scheda chiede la lettura")
    void creatingAsksForTheReading() {
        service.createStarted(ATHLETE, aFormWith("Squat"));
        verify(events).publishEvent(new PlanExercisesWritten(ATHLETE));
    }

    @Test
    @DisplayName("le schede del builder chiedono la lettura, tutte con un evento")
    void theBuilderCardsAskForTheReading() {
        ScannedSchedule.ScannedExercise squat = new ScannedSchedule.ScannedExercise("Squat",
                List.of(new ScannedSchedule.ScannedSet("8", null, null)), null);
        service.createBuilderPlans(ATHLETE, List.of(
                new TrainingPlanService.CoachPlanDraft("Gambe A", "Perché.", List.of(squat)),
                new TrainingPlanService.CoachPlanDraft("Gambe B", "Perché.", List.of(squat))));
        verify(events).publishEvent(new PlanExercisesWritten(ATHLETE));
    }

    @Test
    @DisplayName("ogni metodo che scrive esercizi pubblica l'evento")
    void everyWriterPublishes() throws IOException {
        String source = Files.readString(Path.of(
                "src/main/java/app/myono/service/TrainingPlanService.java"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
        // I metodi, pubblici e privati: dal 04/10 le schede della chat e quelle del builder passano da un
        // privato solo (createDrafted), e chi guardava i pubblici non vedeva più chi scrive.
        Matcher method = Pattern.compile("(public|private) [^=;{]+? (\\w+)\\([^)]*\\)\\s*\\{").matcher(source);
        Map<String, String> bodies = new LinkedHashMap<>();
        Set<String> publics = new HashSet<>();
        while (method.find()) {
            int end = source.indexOf("\n    }\n", method.end());
            bodies.put(method.group(2), source.substring(method.end(), end));
            if (method.group(1).equals("public")) {
                publics.add(method.group(2));
            }
        }
        // Scrive chi chiama addExercise o salva i campi, e chi chiama un privato che lo fa: il privato non
        // pubblica per forza (mergeFields lo lascia a saveAll), ma ogni pubblico sopra di lui sì.
        Set<String> writers = new HashSet<>();
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Map.Entry<String, String> entry : bodies.entrySet()) {
                String name = entry.getKey();
                String body = entry.getValue();
                boolean writes = body.contains(".addExercise(") || body.contains("mergeFields(")
                        || writers.stream().filter(writer -> !publics.contains(writer))
                                .anyMatch(writer -> Pattern.compile("\\b" + writer + "\\(").matcher(body).find());
                if (writes && !name.equals("addExercise") && writers.add(name)) {
                    grew = true;
                }
            }
        }
        // E pubblica chi chiama exercisesWritten, o un privato che lo chiama: createCoachPlans e
        // createBuilderPlans lo lasciano a createDrafted, che scrive per tutti e due.
        Set<String> publishers = new HashSet<>();
        grew = true;
        while (grew) {
            grew = false;
            for (Map.Entry<String, String> entry : bodies.entrySet()) {
                String body = entry.getValue();
                boolean publishes = body.contains("exercisesWritten(userId)")
                        || publishers.stream().filter(publisher -> !publics.contains(publisher))
                                .anyMatch(publisher -> Pattern.compile("\\b" + publisher + "\\(").matcher(body).find());
                if (publishes && publishers.add(entry.getKey())) {
                    grew = true;
                }
            }
        }
        int publicWriters = 0;
        for (String writer : writers) {
            if (!publics.contains(writer)) {
                continue;
            }
            publicWriters++;
            assertThat(publishers).as(writer).contains(writer);
        }
        assertThat(publicWriters)
                .as("createStarted, createCoachPlans, createBuilderPlans, saveAll, appendScanned (la foto di una scheda nuova "
                        + "passa da createStarted dal 19/10)")
                .isGreaterThanOrEqualTo(5);

        String session = Files.readString(Path.of(
                "src/main/java/app/myono/service/WorkoutSessionService.java"), StandardCharsets.UTF_8);
        assertThat(session).as("l'esercizio tenuto a fine allenamento")
                .contains("events.publishEvent(new PlanExercisesWritten(userId))");
    }
}
