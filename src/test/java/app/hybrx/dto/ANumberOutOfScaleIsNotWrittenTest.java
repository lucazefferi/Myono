package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un carico o un recupero fuori scala non si legge come un numero.
 *
 * <p>Giro 3 dello scan (C-01 dello schema). Il campo del peso di una serie si salva da solo uscendo
 * dal campo, e quel salvataggio parte dall'{@code <input>}: il browser i suoi {@code min} e
 * {@code max} li guarda solo quando invia un modulo. In palestra «102,5» diventa «1025», il server
 * lo passava com'era, il vincolo della colonna lo rifiutava e tutto l'esercizio rispondeva 500 - in
 * silenzio, e finché il numero restava lì nessuna serie di quell'esercizio si salvava più. I limiti
 * sono quelli del costruttore delle schede, scritti una volta sola.
 *
 * <p><b>Questa prova diceva «non arriva al database», ed era falso</b> (26/09): {@code parse} legge
 * il fuori scala come {@code null}, e il servizio scriveva quel {@code null} sopra al carico che la
 * serie aveva - 62,5 diventava NULL, uscendo dalle ripetizioni. La premessa di S-159 («con
 * hx-validate ci arriva solo una richiesta che il browser non ha mandato») non reggeva: le ripetizioni
 * non avevano {@code hx-validate}. Adesso chi scrive chiede prima {@link SetFields#anyUnreadable} e
 * rifiuta tutto il salvataggio; che non si scriva niente lo prova, sul servizio vero,
 * {@code AFigureTheServerCannotTakeWritesNothingTest}. Qui resta la lettura.
 */
class ANumberOutOfScaleIsNotWrittenTest {

    private static final UUID SET = UUID.randomUUID();

    private static SetFields parsed(String weight, String rest) {
        return SetFields.parse(Map.of("weight-" + SET, weight, "rest-" + SET, rest),
                id -> new SetFields(null, null, null)).get(SET);
    }

    @Test
    @DisplayName("1025 kg, -5 kg, 5000 secondi e -1 secondo non si leggono, e sono illeggibili")
    void outOfScaleIsNotWritten() {
        assertThat(SetFields.unreadableWeight("1025")).isTrue();
        assertThat(SetFields.unreadableRest("5000")).isTrue();
        assertThat(SetFields.unreadableWeight("")).as("vuoto e' un corpo libero, non un rifiuto").isFalse();
        assertThat(SetFields.unreadableRest(null)).isFalse();
        assertThat(SetFields.anyUnreadable(Map.of("weight-" + SET, "1025", "reps-" + SET, "8"))).isTrue();
        assertThat(SetFields.anyUnreadable(Map.of("weight-" + SET, "62,5", "rest-" + SET, "90",
                "_csrf", "1025", "weight-nonunid", "abc"))).as("solo i campi delle serie").isFalse();
        assertThat(parsed("1025", "5000").weightKg()).isNull();
        assertThat(parsed("1025", "5000").restSeconds()).isNull();
        assertThat(parsed("-5", "-1").weightKg()).isNull();
        assertThat(parsed("-5", "-1").restSeconds()).isNull();
    }

    @Test
    @DisplayName("102,5 kg e 90 secondi sì, e il limite stesso anche")
    void inScaleIsWritten() {
        assertThat(parsed("102,5", "90").weightKg()).isEqualByComparingTo(new BigDecimal("102.5"));
        assertThat(parsed("102,5", "90").restSeconds()).isEqualTo((short) 90);
        assertThat(parsed("1000", "3600").weightKg()).isEqualByComparingTo(new BigDecimal("1000"));
        assertThat(parsed("1000", "3600").restSeconds()).isEqualTo((short) 3600);
    }

    /**
     * La stessa regola sui moduli delle discipline, degli obiettivi e del profilo (scan, giro 3,
     * S-161 e S-187). I limiti c'erano nel template - cioè nel browser - e sulle discipline anche
     * in {@code @Min/@Max} che nessun gestore faceva scattare: una richiesta scritta a mano con 99
     * sedute a settimana arrivava al {@code CHECK} e tornava un 500. Fuori scala è «non detto», come
     * per il passo; i tre giri del profilo li rifiuta la validazione, che il controller già legge.
     */
    @Test
    @DisplayName("sedute, anni e chilometri della disciplina, ostacoli e km dell'obiettivo: fuori scala non si scrivono")
    void theDisciplineAndGoalFormsKeepTheColumnsLimits() {
        DisciplineChoice run = new DisciplineChoice(app.hybrx.model.SportType.RUNNING);
        run.setSelected(true);
        run.setWeeklySessions(99);
        run.setYearsTraining(200);
        run.setWeeklyKm(new BigDecimal("5000"));
        AthleteDiscipline saved = run.toDiscipline();
        assertThat(saved.weeklySessions()).isNull();
        assertThat(saved.weeklyKm()).isNull();
        assertThat(saved.level().yearsTraining()).isNull();

        GoalsForm goals = new GoalsForm();
        GoalsForm.Row row = new GoalsForm.Row(app.hybrx.model.AthleteGoal.RUN_10K, true);
        row.setObstacles(250);
        row.setDistanceKm(0);
        goals.setGoals(new java.util.ArrayList<>(java.util.List.of(row)));
        var selected = goals.selectedWithDetails().get(0);
        assertThat(selected.obstacles()).isNull();
        assertThat(selected.distanceKm()).isNull();
    }

    @Test
    @DisplayName("vita, collo e fianchi fuori dal vincolo della colonna sono un errore del modulo")
    void theProfileRefusesCircumferencesOutOfScale() {
        ProfileForm form = new ProfileForm();
        form.setWaistCm(new BigDecimal("300"));
        form.setNeckCm(new BigDecimal("1000"));
        form.setHipCm(new BigDecimal("10"));
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            assertThat(factory.getValidator().validate(form))
                    .extracting(violation -> violation.getPropertyPath().toString())
                    .contains("waistCm", "neckCm", "hipCm");
        }
    }
}
