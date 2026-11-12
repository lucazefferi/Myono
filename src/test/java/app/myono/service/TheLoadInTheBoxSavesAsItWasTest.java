package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.SetFields;
import app.myono.dto.WorkoutSessionView;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.service.WorkoutSessionService.ExerciseSave;
import app.myono.util.IdGenerator;
import app.myono.view.TemplatePages;

/**
 * Il carico nella scatola del tracker si scrive come si legge nella lingua della pagina: «62,5» in
 * italiano, come il numero del piano sopra di lei (deciso il 26/09, con il ridisegno del tracker).
 *
 * <p><b>Prima.</b> Il campo era diventato di testo (la virgola persa in un {@code type="number"}:
 * «62,5» faceva 625), ma il {@code value} era rimasto col punto: sopra, piccolo, il piano diceva «62,5»
 * e sotto, grande, la scatola «62.5» - lo stesso numero scritto in due modi uno sopra l'altro.
 *
 * <p><b>Il giro intero, sul servizio vero</b>: la carta resa per nome di vista dalla seduta che il
 * servizio legge, i campi del modulo presi dal markup come li manderebbe il browser, e il salvataggio
 * senza toccare niente. Il carico deve tornare quello che era: il server legge la virgola
 * ({@code SetFields}), e il {@code pattern} del campo la accetta, o il browser fermerebbe l'uscita dal
 * campo.
 */
class TheLoadInTheBoxSavesAsItWasTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();
    private final WorkoutSession session = new WorkoutSession(sessionId, athlete, UUID.randomUUID(), "Forza B");
    private final WorkoutExerciseLog squat = session.addExercise(UUID.randomUUID(), null, "Squat");
    private final List<WorkoutSetLog> sets = List.of(
            squat.addSet(UUID.randomUUID(), "8", new BigDecimal("62.50"), (short) 90),
            squat.addSet(UUID.randomUUID(), "8", new BigDecimal("102.5"), (short) 90),
            squat.addSet(UUID.randomUUID(), "8", new BigDecimal("61.25"), (short) 90),
            squat.addSet(UUID.randomUUID(), "8", new BigDecimal("60.00"), (short) 90));
    private final WorkoutSessionRepository repository = mock(WorkoutSessionRepository.class);

    private WorkoutSessionService service() {
        when(repository.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        return new WorkoutSessionService(repository, mock(TrainingPlanRepository.class),
                mock(IdGenerator.class), mock(GymCoachService.class), mock(InAppWorkoutHistory.class),
                TestClocks.utc(), new TransactionTemplate(mock(PlatformTransactionManager.class)),
                new LoadProgression(), mock(SelfReportNotes.class), mock(DailyCheckInService.class),
                mock(HeavyLegs.class), mock(ApplicationEventPublisher.class), NO_CATALOG, org.mockito.Mockito.mock(GymPain.class), mock(app.myono.service.GymCandidates.class));
    }

    /** La carta come la manda il server a HTMX. */
    private String card(WorkoutSessionService service) {
        return card(service, java.util.Locale.ITALIAN);
    }

    private String card(WorkoutSessionService service, java.util.Locale locale) {
        WorkoutSessionView workout = service.find(athlete, sessionId).orElseThrow();
        Map<String, Object> model = new HashMap<>();
        model.put("workout", workout);
        model.put("exercise", workout.exercises().get(0));
        model.put("exerciseNumber", 1);
        model.put("trends", Map.of());
        return TemplatePages.view("fragments/workout-tracker :: exerciseCard", model, locale);
    }

    /** I campi delle serie come li manda il browser: nome e valore di ogni casella. */
    private static Map<String, String> fields(String html) {
        Map<String, String> out = new HashMap<>();
        Matcher input = Pattern.compile("<input\\b[^>]*>").matcher(html);
        while (input.find()) {
            Matcher name = Pattern.compile("\\bname=\"((?:reps|weight|rest)-[0-9a-f-]{36})\"").matcher(input.group());
            if (name.find()) {
                Matcher value = Pattern.compile("\\bvalue=\"([^\"]*)\"").matcher(input.group());
                out.put(name.group(1), value.find() ? value.group(1) : "");
            }
        }
        return out;
    }

    @Test
    @DisplayName("la scatola mostra «62,5», come il piano sopra: mai «62.5» né «62,50»")
    void theBoxSpeaksTheLanguage() {
        Map<String, String> fields = fields(card(service()));

        assertThat(List.of(fields.get("weight-" + sets.get(0).getId()), fields.get("weight-" + sets.get(1).getId()),
                fields.get("weight-" + sets.get(2).getId()), fields.get("weight-" + sets.get(3).getId())))
                .containsExactly("62,5", "102,5", "61,25", "60");
        for (String typed : fields.values()) {
            assertThat(typed).as("il browser lo lascia uscire dal campo").matches(SetFields.WEIGHT_PATTERN + "|\\d+");
        }
    }

    @Test
    @DisplayName("salvare senza toccare niente non cambia il carico")
    void savingUntouchedChangesNothing() {
        WorkoutSessionService service = service();
        Map<String, String> fields = fields(card(service));
        assertThat(fields).hasSize(12);

        ExerciseSave saved = service.saveExercise(athlete, sessionId, squat.getId(), fields, null, null, null);

        assertThat(saved).isEqualTo(ExerciseSave.SAVED);
        assertThat(sets.get(0).getWeightKg()).isEqualByComparingTo("62.5");
        assertThat(sets.get(1).getWeightKg()).isEqualByComparingTo("102.5");
        assertThat(sets.get(2).getWeightKg()).isEqualByComparingTo("61.25");
        assertThat(sets.get(3).getWeightKg()).isEqualByComparingTo("60");
    }

    /**
     * In inglese la scatola scrive il punto, «62.5», e deve passare lo stesso pattern e salvarsi
     * uguale (verifica delle prove, 26/09: la prova girava solo in italiano).
     */
    @Test
    @DisplayName("in inglese la scatola mostra «62.5», e salvare senza toccarla non cambia niente")
    void inEnglishThePointSavesAsItWas() {
        WorkoutSessionService service = service();
        Map<String, String> fields = fields(card(service, java.util.Locale.ENGLISH));

        assertThat(fields.get("weight-" + sets.get(0).getId())).isEqualTo("62.5");
        assertThat(fields.get("weight-" + sets.get(2).getId())).isEqualTo("61.25");
        for (Map.Entry<String, String> typed : fields.entrySet()) {
            String shape = typed.getKey().startsWith("rest-") ? SetFields.REST_PATTERN
                    : typed.getKey().startsWith("weight-") ? SetFields.WEIGHT_PATTERN : ".*";
            assertThat(typed.getValue()).as("il browser lo lascia uscire dal campo").matches(shape);
        }

        assertThat(service.saveExercise(athlete, sessionId, squat.getId(), fields, null, null, null))
                .isEqualTo(ExerciseSave.SAVED);
        assertThat(sets.get(0).getWeightKg()).isEqualByComparingTo("62.5");
        assertThat(sets.get(2).getWeightKg()).isEqualByComparingTo("61.25");
    }
}
