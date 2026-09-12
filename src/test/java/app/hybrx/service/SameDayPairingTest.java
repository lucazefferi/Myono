package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.DisciplineChoice;
import app.hybrx.dto.TrainingLoadForm;
import app.hybrx.model.SportType;

/**
 * Two disciplines the athlete does on the same day, joined so the coach plans them together.
 *
 * <p>"Io faccio palestra e poi sessione di camminata sempre nello stesso giorno, perciò devo poterle
 * unire in modo che la programmazione capisca che deve metterle nello stesso giorno."
 *
 * <p>It is stored beside the discipline rather than on the form that asks for a week, because it is
 * not a fact about one week: it is how that person trains. Which is also what makes the dangerous
 * case the one this test spends most of its length on — three separate pages write the discipline
 * list, and only one of them asks about pairing.
 */
class SameDayPairingTest {

    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V54__disciplines_on_the_same_day.sql");
    private static final Path REPOSITORY =
            Path.of("src/main/java/app/hybrx/repository/UserDisciplineRepository.java");
    private static final Path FORM = Path.of("src/main/resources/templates/training/planned.html");
    private static final Path PROMPT =
            Path.of("src/main/java/app/hybrx/service/PlanProposalService.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("a row carries its partner, and refuses itself or a sport nobody can declare")
    void theFormRowResolvesThePartner() {
        DisciplineChoice walk = new DisciplineChoice(SportType.WALKING);
        walk.setSelected(true);
        walk.setSameDayAs(SportType.STRENGTH.id());
        assertThat(walk.toDiscipline().sameDayAs()).isEqualTo(SportType.STRENGTH);

        // Con se stessa non e' un'affermazione, ed e' anche cio' che il vincolo nel database vieta.
        walk.setSameDayAs(SportType.WALKING.id());
        assertThat(walk.toDiscipline().sameDayAs()).isNull();

        // Un valore inventato costa nulla all'atleta: nessun abbinamento, non un modulo rifiutato.
        walk.setSameDayAs("\" onload=alert(1) x=\"");
        assertThat(walk.toDiscipline().sameDayAs()).isNull();
        walk.setSameDayAs("");
        assertThat(walk.toDiscipline().sameDayAs()).isNull();
    }

    @Test
    @DisplayName("the form comes back with the pairing already chosen")
    void theFormIsPrefilled() {
        TrainingLoadForm form = TrainingLoadForm.of(List.of(
                new AthleteDiscipline(SportType.WALKING, null, 2, SportType.STRENGTH),
                new AthleteDiscipline(SportType.STRENGTH, null, 2)));

        DisciplineChoice walk = form.getDisciplines().stream()
                .filter(row -> SportType.WALKING.id().equals(row.getSport()))
                .findFirst().orElseThrow();
        assertThat(walk.getSameDayAs()).isEqualTo(SportType.STRENGTH.id());

        DisciplineChoice gym = form.getDisciplines().stream()
                .filter(row -> SportType.STRENGTH.id().equals(row.getSport()))
                .findFirst().orElseThrow();
        assertThat(gym.getSameDayAs()).as("the arrow points one way only").isNull();
    }

    /**
     * The one that would go wrong silently.
     *
     * <p>Three pages write the whole discipline list — the goals page, the guided setup, and the
     * form that asks for a week — and only the last of them asks about pairing. Without this, saving
     * the goals page would clear a pairing declared elsewhere, and nothing on screen would say so.
     */
    @Test
    @DisplayName("saving the discipline list somewhere else does not clear the pairing")
    void thePairingSurvivesASaveThatDoesNotAskAboutIt() throws IOException {
        String repository = read(REPOSITORY);

        assertThat(repository)
                .as("what was stored is read before the delete, and re-applied after the insert")
                .contains("for (AthleteDiscipline stored : findFor(userId)) {")
                .contains("SportType partner = discipline.sameDayAs() != null\n"
                        + "                    ? discipline.sameDayAs()\n"
                        + "                    : pairing.get(discipline.sport());");
        assertThat(repository)
                .as("and an arrow pointing at a discipline that is no longer selected is dropped")
                .contains("if (partner == null || !keeping.contains(partner) "
                        + "|| partner == discipline.sport()) {");
    }

    @Test
    @DisplayName("the column exists, cannot point at itself, and reaches the coach's prompt")
    void theColumnAndThePrompt() throws IOException {
        assertThat(read(MIGRATION))
                .contains("ALTER TABLE user_disciplines ADD COLUMN same_day_as VARCHAR(20);")
                .contains("CHECK (same_day_as IS NULL OR same_day_as <> discipline)");

        assertThat(read(FORM))
                .as("one dropdown per discipline, never itself")
                .contains("th:field=\"*{disciplines[__${i.index}__].sameDayAs}\"")
                .contains("th:if=\"${other.name() != row.sport}\"");

        /*
          Che la coppia arrivi al prompt, non con quali parole - e soprattutto NON in un ordine.

          Diceva "SESSIONS THAT MUST SHARE A DAY" e stampava "prima X, poi Y". Due difetti in una
          riga: l'ordine dentro la giornata l'atleta non l'ha mai dichiarato, e una coppia scritta da
          tutte e due le parti - che il modulo permette, ed e' quello che l'atleta aveva fatto -
          produceva due righe opposte che si contraddicevano. Adesso e' un gruppo solo e senza ordine;
          il conto delle giornate e le due frasi che ne escono sono di HowTheDaysDivideTest, che le
          esegue invece di leggerle.
        */
        assertThat(read(PROMPT))
                .as("la coppia arriva al coach come una giornata condivisa")
                .contains("TOGETHER ON THE SAME DAY");
        assertThat(read(PROMPT))
                .as("e senza un ordine dentro la giornata, che l'atleta non ha mai dichiarato")
                .doesNotContain(" first, then ");
    }
}
