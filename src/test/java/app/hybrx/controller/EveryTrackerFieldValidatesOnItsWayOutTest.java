package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.SetFields;
import app.hybrx.dto.WorkoutExerciseLogView;
import app.hybrx.dto.WorkoutSessionView;
import app.hybrx.dto.WorkoutSetLogView;

/**
 * I campi del tracker che si salvano da soli, resi dal controller vero (26/09).
 *
 * <p>Tre difetti, tutti riprodotti nel browser prima della correzione:
 * <ul>
 *   <li><b>P4</b>: le ripetizioni non avevano {@code hx-validate}, e htmx lo legge sull'elemento che
 *       parte: uscendo dalle ripetizioni partiva il modulo intero senza controllo, con il «1025»
 *       scritto nel carico accanto - che il server scriveva {@code NULL} sopra al 62,5;</li>
 *   <li><b>P2</b>: il recupero aveva {@code step="15"}, e una scheda con un recupero da 20 - che il
 *       foglio della scheda salva - fermava ogni spunta di quella serie, con e senza script;</li>
 *   <li><b>la virgola</b>: il carico era {@code type="number"}, e in Chromium «62,5» scritto con la
 *       tastiera diventava 625 - valido, e salvato da solo all'uscita.</li>
 * </ul>
 */
class EveryTrackerFieldValidatesOnItsWayOutTest {

    private final TrackerPages pages = new TrackerPages();

    /** Una serie da 20 s e una da 61,25: valori che il server prende e il foglio della scheda salva. */
    private WorkoutSessionView withOddValues() {
        WorkoutSetLogView twenty = new WorkoutSetLogView(UUID.randomUUID(), "8",
                new BigDecimal("61.25"), (short) 20, "8", new BigDecimal("61.25"), (short) 20, false);
        WorkoutExerciseLogView squat = new WorkoutExerciseLogView(UUID.randomUUID(), "Squat", null, null,
                false, null, false, List.of(twenty, TrackerPages.serie(false)));
        return new WorkoutSessionView(UUID.randomUUID(), "Forza B", java.time.Instant.parse("2026-09-26T09:00:00Z"),
                null, null, null, false, List.of(squat, TrackerPages.aggiunto()), null);
    }

    private static List<String> tags(String html, String marker) {
        Matcher tag = Pattern.compile("<input\\b[^>]*" + marker + "[^>]*>").matcher(html);
        List<String> found = new java.util.ArrayList<>();
        while (tag.find()) {
            found.add(tag.group());
        }
        return found;
    }

    private static String attr(String tag, String name) {
        Matcher value = Pattern.compile("\\s" + name + "=\"([^\"]*)\"").matcher(tag);
        return value.find() ? value.group(1) : null;
    }

    @Test
    @DisplayName("ogni campo che si salva da solo porta hx-validate, nella pagina e nella carta di una spunta")
    void everyAutosavedFieldValidates() {
        WorkoutSessionView workout = withOddValues();
        pages.with(workout);
        UUID added = workout.exercises().get(1).id();

        String card = pages.save(workout.id(), added, null, Map.of(), true).html();
        List<String> fields = tags(card, "data-autosave-field");
        assertThat(fields).as("il nome dell'esercizio aggiunto e le tre caselle della sua serie")
                .hasSize(4);
        assertThat(fields).allSatisfy(field -> assertThat(field).contains("hx-validate=\"true\""));
        // E la frase che app.js mette sotto la griglia su un 422 la scrive il server sul modulo: senza,
        // il rifiuto del server tornerebbe muto (M30 delle mutazioni, verde prima di questa riga).
        assertThat(card).containsPattern("<form[^>]*class=\"session-exercise-form\"[^>]*"
                + "data-refused=\"Un numero di questo esercizio non si può salvare");
    }

    @Test
    @DisplayName("il recupero accetta i secondi che il server prende, e il carico la virgola e i centesimi")
    void theStepsAcceptWhatTheServerTakes() {
        WorkoutSessionView workout = withOddValues();
        pages.with(workout);
        UUID squat = workout.exercises().get(0).id();
        String card = pages.save(workout.id(), squat, null, Map.of(), true).html();

        for (String rest : tags(card, "name=\"rest-")) {
            BigDecimal step = new BigDecimal(attr(rest, "step"));
            BigDecimal value = new BigDecimal(attr(rest, "value"));
            assertThat(value.remainder(step).signum())
                    .as("nessun recupero della scheda fuori passo: " + rest).isZero();
        }
        String load = tags(card, "name=\"weight-").get(0);
        assertThat(attr(load, "type")).as("un campo di testo: in un numerico la virgola si perde").isEqualTo("text");
        assertThat(attr(load, "inputmode")).isEqualTo("decimal");
        assertThat(attr(load, "pattern")).as("la forma che legge il server").isEqualTo(SetFields.WEIGHT_PATTERN);
        assertThat(attr(load, "maxlength")).isEqualTo(String.valueOf(app.hybrx.dto.TextLimits.SET_WEIGHT));
        assertThat(attr(load, "title")).as("la frase per chi sbaglia").contains("virgola");
        // Nella forma della lingua, come il numero del piano sopra (26/09, ridisegno): deve passare il
        // pattern, o il browser fermerebbe l'uscita dal campo su un valore che l'atleta non ha toccato.
        assertThat(attr(load, "value")).as("il valore con la virgola, come il piano").isEqualTo("61,25")
                .matches(SetFields.WEIGHT_PATTERN);
        assertThat(attr(load, "min")).isNull();
        assertThat(attr(load, "step")).isNull();
    }

    /**
     * La forma del carico, nel browser e nel server: il browser la legge come un'espressione di
     * JavaScript sull'intero valore, il server come una di Java con {@code matches}. Per questa forma -
     * cifre, una classe, gruppi e quantificatori - le due lingue dicono lo stesso; nel browser la si
     * è provata con la tastiera (62,5 e 62.5 salvati, 62,5,1 e abc e 1025 fermati).
     */
    @Test
    @DisplayName("la forma del carico: 62,5 e 62.5 e 0,5 e 1000 sì; 62,5,1, abc, 1025, 62,555, -1 no")
    void theLoadPatternSaysWhatTheServerTakes() {
        Pattern shape = Pattern.compile(SetFields.WEIGHT_PATTERN);
        for (String good : List.of("62,5", "62.5", "0,5", ",5", "1000", "1000,00", "102,5", "61,25", "7")) {
            assertThat(shape.matcher(good).matches()).as(good).isTrue();
            assertThat(SetFields.weightKg(good)).as(good).isNotNull();
        }
        for (String bad : List.of("62,5,1", "abc", "1025", "62,555", "-1", "1000,5", "1.000", "1e2", ",")) {
            assertThat(shape.matcher(bad).matches()).as(bad).isFalse();
            assertThat(SetFields.unreadableWeight(bad)).as(bad).isTrue();
        }
    }
}
