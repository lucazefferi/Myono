package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.model.GymFocus;
import app.hybrx.model.GymSplit;
import app.hybrx.model.SportType;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import tools.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The schedule Hybrx writes for an athlete who has not got one.
 *
 * <p>Reported from the setup: it offered to photograph a schedule or to type one in, and somebody who
 * has never had a schedule can do neither — so "gym" in their proposed week was a word with no session
 * behind it. This is the third door.
 *
 * <p>What has to hold, and each of these is a way a generated schedule does harm:
 *
 * <ul>
 *   <li><b>no weights, ever.</b> Nobody can name the load a stranger should press, and a number on the
 *       card is one the athlete will try. The prompt says so and this strips whatever comes back anyway
 *       — checked in the browser against a stub that ignored the rule and put 30 kg on a shoulder press;
 *   <li><b>as many days as were asked for</b>, no more. A reply with six days for an athlete who asked
 *       for two is six cards to delete by hand;
 *   <li><b>an empty day is dropped.</b> A card with no exercises in it is worse in the tracker than one
 *       fewer card.
 * </ul>
 */
class GymPlanWriterTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private UserService users;
    private GymPlanWriter writer;

    @BeforeEach
    void setUp() {
        users = mock(UserService.class);
        writer = new GymPlanWriter(mock(CoachClient.class), mock(AiBudgetGuard.class),
                mock(AiMetrics.class), mock(AthleteLanguage.class), users,
                mock(TrainingPlanService.class), app.hybrx.TestJson.mapper(), mock(AthleteClock.class),
                new CoachTopicPolicy(), SecondChecks.off(), mock(AthletePortrait.class));
    }

    private static String reply(String days) {
        return "{\"days\":[" + days + "]}";
    }

    @Test
    @DisplayName("the days, their names and their exercises come back as written")
    void readsTheDays() {
        List<GymPlanWriter.Day> days = writer.parse(reply("""
                {"name":"Spinta","exercises":[
                  {"name":"Panca piana","sets":[{"reps":"8","weightKg":null,"restSeconds":90}]}]},
                {"name":"Gambe","exercises":[
                  {"name":"Squat","sets":[{"reps":"5","weightKg":null,"restSeconds":180}]}]}
                """), 3);

        assertThat(days).hasSize(2);
        assertThat(days.get(0).name()).isEqualTo("Spinta");
        assertThat(days.get(0).exercises()).hasSize(1);
        assertThat(days.get(0).exercises().get(0).name()).isEqualTo("Panca piana");
        assertThat(days.get(1).name()).isEqualTo("Gambe");
    }

    /**
     * La scheda arriva con il suo perché, e ogni esercizio con come si esegue.
     *
     * <p><b>Chiesto così:</b> <i>"quando Hybrx crea la scheda sarebbe bello avere anche una breve
     * spiegazione della scheda che ti ha creato, e ogni esercizio nel campo note deve avere una
     * breve spiegazione di come eseguire l'esercizio"</i>.
     *
     * <p>Le note finiscono nella colonna {@code notes} della scheda, cioè nello stesso campo che
     * l'atleta può riscrivere dal costruttore: non sono un testo a parte, sono le note di quella
     * scheda, scritte da qualcuno invece che lasciate vuote. E la ragione per cui servono è la
     * stessa per cui esiste tutta questa funzione — una scheda per chi non ne ha mai avuta una è
     * anche la prima volta che fa quei movimenti, e un nome di esercizio da solo lo manda a
     * cercare come si fa da qualche altra parte.
     */
    @Test
    @DisplayName("la spiegazione della scheda e le note di esecuzione arrivano")
    void theSummaryAndTheHowToNotesComeBack() {
        List<GymPlanWriter.Day> days = writer.parse(reply("""
                {"name":"Spinta","summary":"Spinge torace e spalle, la panca per prima.",
                 "exercises":[{"name":"Panca piana","notes":"Scapole strette, il bilanciere scende allo sterno.",
                   "sets":[{"reps":"8","weightKg":null,"restSeconds":90}]}]}
                """), 1);

        assertThat(days).hasSize(1);
        assertThat(days.get(0).summary()).isEqualTo("Spinge torace e spalle, la panca per prima.");
        assertThat(days.get(0).exercises().get(0).notes())
                .isEqualTo("Scapole strette, il bilanciere scende allo sterno.");
    }

    /**
     * <b>Una risposta che non li scrive resta una risposta buona.</b> Il contratto li chiede, e un
     * contratto non è una garanzia: se il blocco mancasse e la scheda venisse buttata per questo,
     * l'atleta resterebbe senza scheda per un paragrafo. Null, e la pagina non disegna il blocco
     * invece di disegnarlo vuoto.
     */
    @Test
    @DisplayName("senza spiegazione e senza note la scheda vale lo stesso")
    void aReplyWithoutThemIsStillAGoodSchedule() {
        List<GymPlanWriter.Day> days = writer.parse(reply("""
                {"name":"Spinta","exercises":[
                  {"name":"Panca piana","sets":[{"reps":"8","weightKg":null,"restSeconds":90}]}]}
                """), 1);

        assertThat(days).hasSize(1);
        assertThat(days.get(0).summary()).isNull();
        assertThat(days.get(0).exercises().get(0).notes()).isNull();
    }

    /** The one that can hurt somebody. */
    @Test
    @DisplayName("a weight in the reply is stripped, whatever the reply says")
    void neverStoresAWeight() {
        List<GymPlanWriter.Day> days = writer.parse(reply("""
                {"name":"Spinta","exercises":[
                  {"name":"Lento avanti","sets":[{"reps":"10","weightKg":30,"restSeconds":90}]}]}
                """), 1);

        assertThat(days.get(0).exercises().get(0).sets())
                .allSatisfy(set -> assertThat(set.weightKg()).isNull());
        assertThat(days.get(0).exercises().get(0).sets().get(0).reps())
                .as("the rest of the set is kept - it is only the load that is not ours to name")
                .isEqualTo("10");
        assertThat(days.get(0).exercises().get(0).sets().get(0).restSeconds())
                .isEqualTo((short) 90);
    }

    /** Luca, 02/11: «I rest nelle schede devono sempre andare a intervalli di 30 secondi, da un minimo di 60» a 300. */
    @Test
    @DisplayName("ogni recupero della risposta va sulla griglia delle schede: 45 è 60, 75 è 90, 400 è 300")
    void everyRestIsOnTheGrid() {
        List<GymPlanWriter.Day> days = writer.parse(reply("""
                {"name":"Spinta","exercises":[
                  {"name":"Panca piana","sets":[{"reps":"8","restSeconds":45},{"reps":"8","restSeconds":75},
                    {"reps":"8","restSeconds":400},{"reps":"8","restSeconds":120},{"reps":"8"}]}]}
                """), 1);

        assertThat(days.get(0).exercises().get(0).sets()).extracting(set -> set.restSeconds())
                .containsExactly((short) 60, (short) 90, (short) 300, (short) 120, null);
    }

    @Test
    @DisplayName("more days than were asked for are cut")
    void capsTheDays() {
        String four = String.join(",", java.util.Collections.nCopies(4,
                "{\"name\":\"Giorno\",\"exercises\":[{\"name\":\"Squat\",\"sets\":[{\"reps\":\"5\"}]}]}"));

        assertThat(writer.parse(reply(four), 2)).hasSize(2);
        assertThat(writer.parse(reply(four), 99))
                .as("and never past the service's own ceiling either")
                .hasSizeLessThanOrEqualTo(GymPlanWriter.MOST_DAYS);
    }

    @Test
    @DisplayName("a day with no exercises is not a card")
    void dropsEmptyDays() {
        List<GymPlanWriter.Day> days = writer.parse(reply("""
                {"name":"Vuoto","exercises":[]},
                {"name":"Gambe","exercises":[{"name":"Squat","sets":[{"reps":"5"}]}]}
                """), 3);

        assertThat(days).hasSize(1);
        assertThat(days.get(0).name()).isEqualTo("Gambe");
    }

    @Test
    @DisplayName("prose, a fenced answer and nonsense all read as nothing rather than as a schedule")
    void survivesABadReply() {
        assertThat(writer.parse("Certo! Ecco la tua scheda...", 3)).isEmpty();
        assertThat(writer.parse("{\"giorni\":[]}", 3)).isEmpty();
        assertThat(writer.parse("", 3)).isEmpty();
        assertThat(writer.parse(null, 3)).isEmpty();
        assertThat(writer.parse("```json\n" + reply(
                "{\"name\":\"Spinta\",\"exercises\":[{\"name\":\"Panca\",\"sets\":[{\"reps\":\"8\"}]}]}")
                + "\n```", 1))
                .as("a code fence is an ordinary reply, not a failure")
                .hasSize(1);
    }

    /**
     * How many days the button offers: the athlete's own declared figure.
     *
     * <p>Not a guess, because it is the same number the proposed week is built from — a four-day split
     * for somebody who told us they train twice would have them either doing twice what they intended or
     * leaving half of it unopened.
     */
    @Test
    @DisplayName("the default number of days is the one the athlete declared")
    void suggestsTheirOwnFigure() {
        when(users.getDisciplines(ATHLETE)).thenReturn(List.of(
                new AthleteDiscipline(SportType.RUNNING, new BigDecimal("40"), 3),
                new AthleteDiscipline(SportType.STRENGTH, null, 4)));
        assertThat(writer.suggestedDays(ATHLETE)).isEqualTo(4);

        when(users.getDisciplines(ATHLETE)).thenReturn(List.of(
                new AthleteDiscipline(SportType.RUNNING, new BigDecimal("40"), 3)));
        assertThat(writer.suggestedDays(ATHLETE))
                .as("and a sensible three when they have not said")
                .isEqualTo(GymPlanWriter.DEFAULT_DAYS);
    }

    /** With no provider there is no button, and pressing one anyway spends nothing. */
    @Test
    @DisplayName("no model configured means no call and no charge")
    void refusesWithoutAProvider() {
        CoachClient coach = mock(CoachClient.class);
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(coach.withoutTools()).thenReturn(Optional.empty());
        GymPlanWriter offline = new GymPlanWriter(coach, budget, mock(AiMetrics.class),
                mock(AthleteLanguage.class), users, mock(TrainingPlanService.class),
                app.hybrx.TestJson.mapper(), mock(AthleteClock.class),
                new CoachTopicPolicy(), SecondChecks.off(), mock(AthletePortrait.class));

        assertThat(offline.isAvailable()).isFalse();

        GymPlanWriter.Written written = offline.write(ATHLETE, null, 3, GymSplit.COACH_DECIDES,
                GymFocus.COACH_DECIDES);
        assertThat(written.failed()).isTrue();
        assertThat(written.errorKey()).isEqualTo("plan.write.error.unavailable");
        verify(budget, never()).recordCall(any(), any());
    }
}

