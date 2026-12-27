package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.myono.dto.PlanBlockView;
import app.myono.dto.PlanExerciseView;
import app.myono.dto.PlanSetView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock;

/**
 * A schedule in words, for the share button of the schedules' list (27/12, Davide with another app's list: «Sezione elenco
 * schede ecc le voglio simile a questa»; mock B). What the phone shares is what the server wrote, in the athlete's language,
 * with the decimals as the athlete writes them.
 */
class PlanAsTextTest {

    private static final PlanAsText TEXT = new PlanAsText(messages(), new ExerciseCatalog(app.myono.TestJson.mapper()));

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        return messages;
    }

    private static PlanSetView set(String reps, String kg, Integer rest) {
        return new PlanSetView(UUID.randomUUID(), (short) 1, reps, kg == null ? null : new BigDecimal(kg),
                rest == null ? null : rest.shortValue());
    }

    private static PlanExerciseView exercise(String name, PlanSetView... sets) {
        return new PlanExerciseView(UUID.randomUUID(), name, null, List.of(sets), null, null, false, null);
    }

    private static TrainingPlanView gym() {
        return new TrainingPlanView(UUID.randomUUID(), "Upper body A", null, List.of(
                exercise("Panca piana", set("10", "62.50", 90), set("10", "62.5", 90), set("10", "62.50", 90)),
                exercise("Rematore", set("10", "40", 90), set("8", "45", 90)),
                exercise("Plank")), 5);
    }

    @Test
    @DisplayName("una scheda di palestra: il nome, poi un esercizio per riga, con serie, chili e recupero")
    void aGymSchedule() {
        assertThat(TEXT.of(gym(), Locale.ITALIAN)).isEqualTo("""
                Upper body A
                1. Panca piana: 3 × 10 · 62,5 kg · recupero 1:30
                2. Rematore: 10 × 40 kg, 8 × 45 kg · recupero 1:30
                3. Plank""");
    }

    @Test
    @DisplayName("in inglese le parole e i decimali dell'inglese")
    void inEnglish() {
        assertThat(TEXT.of(gym(), Locale.ENGLISH)).contains("1. Panca piana: 3 × 10 · 62.5 kg · rest 1:30");
    }

    @Test
    @DisplayName("una scheda a blocchi: il tipo di ogni blocco, la misura, il passo, il recupero e il totale")
    void aBlocksSchedule() {
        PlanBlockView warmUp = new PlanBlockView(UUID.randomUUID(), TrainingPlanBlock.Kind.WARMUP,
                TrainingPlanBlock.Measure.DISTANCE, null,
                List.of(new PlanBlockView.SetView(2000, null, "6:00/km", null, null, null)), TrainingPlanBlock.Measure.TIME);
        PlanBlockView.SetView rep = new PlanBlockView.SetView(1000, null, "4:38/km", 90, null, TrainingPlanBlock.Recovery.JOGGING);
        PlanBlockView work = new PlanBlockView(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK,
                TrainingPlanBlock.Measure.DISTANCE, null, List.of(rep, rep, rep, rep, rep, rep), TrainingPlanBlock.Measure.TIME);
        PlanBlockView coolDown = new PlanBlockView(UUID.randomUUID(), TrainingPlanBlock.Kind.COOLDOWN,
                TrainingPlanBlock.Measure.TIME, null,
                List.of(new PlanBlockView.SetView(null, 600, null, null, null, null)), TrainingPlanBlock.Measure.TIME);
        TrainingPlanView plan = new TrainingPlanView(UUID.randomUUID(), "Ripetute 6×1000", null, List.of(), 0,
                SportType.RUNNING, List.of(warmUp, work, coolDown));

        String text = TEXT.of(plan, Locale.ITALIAN);
        assertThat(text).startsWith("""
                Ripetute 6×1000
                Riscaldamento: 2 km a 6:00/km
                Lavoro: 6 × 1000 m a 4:38/km, recupero 1:30 corsa lenta
                Defaticamento: 10:00
                """);
        assertThat(text.lines().toList().getLast()).as("il totale, come sotto il nome della scheda").contains("8 km");
    }
}
