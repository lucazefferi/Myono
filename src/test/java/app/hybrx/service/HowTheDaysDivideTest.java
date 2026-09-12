package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.model.SportType;

/**
 * Lo smistamento delle discipline nei giorni, che è quello che era sbagliato.
 *
 * <p><b>Il report.</b> L'atleta aveva scelto corsa <i>"giorno suo"</i>, palestra e camminata
 * <i>"insieme"</i>, tre sedute per ciascuna, e aveva anche scritto <i>"riposo un giorno alla
 * settimana, solitamente domenica"</i>. Si è ritrovato la corsa appaiata alla palestra il lunedì,
 * alla camminata il mercoledì e di nuovo alla palestra il venerdì, con tre giorni di riposo:
 * <i>"sono in totale 6 giornate di allenamento ma ha comunque sbagliato lo smistamento"</i>.
 *
 * <p>Le tre cause erano tutte nel prompt e nessuna era il modello che disobbediva: "giorno suo" non
 * produceva nessuna frase, la coppia dichiarata da tutte e due le parti ne produceva due opposte, e
 * il conto delle giornate non lo faceva nessuno.
 *
 * <p>Il test ricostruisce esattamente quella configurazione e legge il testo che sarebbe arrivato al
 * modello. Non un mock: la frase è il prodotto, e un modello finto verificherebbe il finto.
 */
class HowTheDaysDivideTest {

    /** Esattamente il modulo dello screenshot, frecce reciproche comprese. */
    private static final List<AthleteDiscipline> AS_REPORTED = List.of(
            new AthleteDiscipline(SportType.RUNNING, new BigDecimal("20"), 3, null),
            new AthleteDiscipline(SportType.STRENGTH, null, 3, SportType.WALKING),
            new AthleteDiscipline(SportType.WALKING, null, 3, SportType.STRENGTH));

    private static String divide(List<AthleteDiscipline> declared, int daysInWindow) {
        StringBuilder text = new StringBuilder();
        PlanProposalService.appendHowTheDaysDivide(text, declared, daysInWindow);
        return text.toString();
    }

    /**
     * Due frecce opposte fra le stesse due discipline sono <b>un</b> gruppo, non due coppie.
     *
     * <p>Il modulo lascia dichiarare "palestra insieme a camminata" e "camminata insieme a palestra",
     * ed è quello che l'atleta aveva fatto. Il prompt ne faceva due righe ordinate e opposte, cioè si
     * contraddiceva da solo prima ancora che il modello leggesse.
     */
    @Test
    @DisplayName("una coppia dichiarata da tutte e due le parti resta una coppia sola")
    void reciprocalArrowsAreOneGroup() {
        List<PlanProposalService.DayGroup> groups = PlanProposalService.dayGroups(AS_REPORTED);

        assertThat(groups).as("corsa da sola, e palestra con camminata").hasSize(2);
        assertThat(groups.get(0).members()).containsExactly(SportType.RUNNING);
        assertThat(groups.get(1).members())
                .as("le due frecce opposte si fondono invece di litigare")
                .containsExactly(SportType.STRENGTH, SportType.WALKING);
    }

    /** Le giornate di un gruppo sono la più alta delle sedute, non la somma. */
    @Test
    @DisplayName("palestra tre volte e camminata due volte insieme fanno tre giornate, non cinque")
    void aSharedDayIsCountedOnce() {
        List<PlanProposalService.DayGroup> groups = PlanProposalService.dayGroups(List.of(
                new AthleteDiscipline(SportType.STRENGTH, null, 3, SportType.WALKING),
                new AthleteDiscipline(SportType.WALKING, null, 2, null)));

        assertThat(groups).hasSize(1);
        assertThat(groups.get(0).days()).isEqualTo(3);
    }

    /**
     * Il conto che l'atleta aveva già fatto a mano, e che adesso il prompt consegna fatto.
     *
     * <p>Tre corse da sole più tre giornate di palestra-e-camminata fanno sei giornate su sette,
     * quindi un riposo — che è precisamente il numero che l'atleta aveva scritto nel riquadro delle
     * novità e che si è visto disatteso.
     */
    @Test
    @DisplayName("sei giornate su sette, un giorno di riposo, detto in cifre")
    void theArithmeticIsHandedOverDone() {
        String text = divide(AS_REPORTED, 7);

        assertThat(text).contains("6 TRAINING DAY(S) OUT OF 7").contains("LEAVES 1 REST DAY(S)");
        assertThat(text)
                .as("e vince sul default di due riposi, che è quello che aveva prodotto tre riposi")
                .contains("BEATS the two-rest-days default in rule 5");
    }

    /**
     * "Giorno suo" adesso è una frase, e prima non lo era.
     *
     * <p>Nel modulo è la voce vuota della tendina: chi la sceglie e chi non tocca la tendina
     * producono lo stesso dato. Il prompt elencava le coppie e taceva sul resto, quindi la corsa non
     * aveva nessuna riga che le impedisse di finire in compagnia — ed è finita in compagnia tre volte
     * su tre.
     */
    @Test
    @DisplayName("la disciplina lasciata sola porta il divieto di appaiarla")
    void anOwnDayIsStated() {
        String text = divide(AS_REPORTED, 7);

        assertThat(text).contains("RUNNING ON ITS OWN: 3 day(s)");
        assertThat(text)
                .as("detto come divieto e non come descrizione: è la riga che mancava")
                .contains("it is the ONLY session")
                .contains("Never put another discipline on a day with it");
    }

    /** E la coppia porta il divieto opposto: mai divise, e mai in compagnia di una terza. */
    @Test
    @DisplayName("la coppia deve restare unita, e da sola")
    void aPairIsStated() {
        assertThat(divide(AS_REPORTED, 7))
                .contains("STRENGTH + WALKING TOGETHER ON THE SAME DAY: 3 day(s)")
                .contains("never split them across two days")
                .contains("never put any other discipline on those days");
    }

    /**
     * Più giornate di quante la settimana ne abbia: detto, invece che taciuto.
     *
     * <p>Tre discipline separate da tre sedute l'una fanno nove giornate. Il modello se ne
     * accorgerebbe comunque, e la cosa peggiore che può fare è risolverlo in silenzio — togliendo
     * sedute a caso o appaiando proprio quelle che l'atleta aveva tenuto separate.
     */
    @Test
    @DisplayName("quando le preferenze non ci stanno in sette giorni, lo dice")
    void anImpossibleWeekIsNamed() {
        String text = divide(List.of(
                new AthleteDiscipline(SportType.RUNNING, null, 3, null),
                new AthleteDiscipline(SportType.STRENGTH, null, 3, null),
                new AthleteDiscipline(SportType.WALKING, null, 3, null)), 7);

        assertThat(text).contains("9 TRAINING DAYS, WHICH IS MORE THAN THE SEVEN");
        assertThat(text)
                .as("e dice cosa tagliare: le sedute, non le separazioni che l'atleta ha chiesto")
                .contains("cut sessions rather than merging disciplines they kept apart")
                .contains("SAY IN THE RATIONALE");
    }

    /** Una disciplina sola non ha nessuno smistamento da spiegare, e non si porta dietro una riga. */
    @Test
    @DisplayName("chi allena una disciplina sola non legge niente di tutto questo")
    void oneDisciplineSaysNothing() {
        assertThat(divide(List.of(
                new AthleteDiscipline(SportType.RUNNING, new BigDecimal("40"), 3, null)), 7))
                .isEmpty();
    }

    /**
     * Sul resto di una settimana già cominciata la struttura vale e il conto no.
     *
     * <p>Le giornate rimaste sono meno di sette, e il numero giusto è lo "still owes" che sta già nel
     * prompt: ripeterlo con un altro nome è come è nata la confusione che il blocco della quota
     * esiste per chiudere.
     */
    @Test
    @DisplayName("su una settimana parziale restano le coppie, sparisce il conto dei sette giorni")
    void aPartWeekKeepsTheGroupsAndDropsTheTotal() {
        String text = divide(AS_REPORTED, 3);

        assertThat(text).contains("RUNNING ON ITS OWN").contains("TOGETHER ON THE SAME DAY");
        assertThat(text).doesNotContain("OUT OF 7").doesNotContain("REST DAY(S)");
    }

    /** Una freccia verso una disciplina che l'atleta non allena non lega niente. */
    @Test
    @DisplayName("una coppia che punta a una disciplina non allenata viene ignorata")
    void anArrowToSomethingUntrainedIsIgnored() {
        List<PlanProposalService.DayGroup> groups = PlanProposalService.dayGroups(List.of(
                new AthleteDiscipline(SportType.RUNNING, null, 3, SportType.CYCLING),
                new AthleteDiscipline(SportType.STRENGTH, null, 2, null)));

        assertThat(groups).hasSize(2);
        assertThat(groups).allSatisfy(group -> assertThat(group.members()).hasSize(1));
    }

    /** Il blocco è citato dalla regola che gli cede il passo, e i due nomi devono coincidere. */
    @Test
    @DisplayName("la regola 5 cede il passo proprio a questo blocco, chiamandolo con il suo nome")
    void ruleFiveNamesTheBlock() throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/app/hybrx/service/PlanProposalService.java"),
                StandardCharsets.UTF_8);

        assertThat(divide(AS_REPORTED, 7))
                .as("il titolo che il blocco stampa")
                .contains("HOW THE WEEK DIVIDES INTO DAYS");
        assertThat(source)
                .as("è lo stesso titolo con cui la regola 5 lo cita: due nomi diversi e la regola"
                        + " rimanderebbe a un blocco che nel prompt non esiste")
                .contains("unless a block headed HOW THE WEEK DIVIDES INTO\n                   DAYS");
    }
}
