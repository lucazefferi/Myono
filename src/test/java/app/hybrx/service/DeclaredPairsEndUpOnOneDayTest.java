package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.model.PlanProposal;
import app.hybrx.model.PlanProposalSession;
import app.hybrx.model.SportType;

/**
 * Le discipline dichiarate "insieme a" finiscono sulla stessa data, qualunque cosa risponda il
 * modello.
 *
 * <p><b>Perché in codice e non nel prompt.</b> Il prompt lo chiede in due posti — il blocco HOW THE
 * WEEK DIVIDES INTO DAYS fra i fatti e la regola 2b fra le regole — ed è stato scavalcato lo stesso:
 * <i>"non considera l'insieme a"</i>, riferito una seconda volta con palestra il martedì e camminata
 * il mercoledì, poi palestra il sabato e camminata la domenica. Le sedute erano il numero giusto; le
 * giornate erano quattro invece di due.
 *
 * <p>Questa è la funzione dove essere scavalcati costa — un piano generato male viene
 * <em>seguito</em> — e le altre regole che contano hanno già tutte un controllo in Java dopo la
 * risposta. Un test che verificasse solo la frase nel prompt verificherebbe che abbiamo chiesto, che
 * è esattamente ciò che si è già dimostrato insufficiente due volte.
 */
class DeclaredPairsEndUpOnOneDayTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 14);

    /** Il modulo dello screenshot: corsa da sola 3, palestra 2 e camminata 2 insieme. */
    private static final List<AthleteDiscipline> DECLARED = List.of(
            new AthleteDiscipline(SportType.RUNNING, new BigDecimal("15"), 3, null),
            new AthleteDiscipline(SportType.STRENGTH, null, 2, SportType.WALKING),
            new AthleteDiscipline(SportType.WALKING, null, 2, SportType.STRENGTH));

    private static PlanProposal weekOf(Object... sportThenOffset) {
        PlanProposal proposal = new PlanProposal(UUID.randomUUID(), "x");
        for (int i = 0; i < sportThenOffset.length; i += 2) {
            proposal.add(new PlanProposalSession((SportType) sportThenOffset[i],
                    MONDAY.plusDays((Integer) sportThenOffset[i + 1]), null, null, null, null));
        }
        return proposal;
    }

    /** I giorni su cui una disciplina è finita, ordinati. */
    private static List<LocalDate> daysOf(PlanProposal proposal, SportType sport) {
        List<LocalDate> days = new ArrayList<>();
        for (PlanProposalSession session : proposal.getSessions()) {
            if (session.getSport() == sport) {
                days.add(session.getPlannedOn());
            }
        }
        return days.stream().sorted().toList();
    }

    /**
     * La settimana dello screenshot, riparata.
     *
     * <p>Lunedì corsa, martedì palestra, mercoledì camminata, venerdì corsa, sabato palestra,
     * domenica camminata. La camminata deve raggiungere la palestra e le giornate di allenamento
     * scendere da sei a quattro.
     */
    @Test
    @DisplayName("la settimana riferita: la camminata raggiunge la palestra")
    void theReportedWeekIsRepaired() {
        PlanProposal week = weekOf(
                SportType.RUNNING, 0,
                SportType.STRENGTH, 1,
                SportType.WALKING, 2,
                SportType.RUNNING, 4,
                SportType.STRENGTH, 5,
                SportType.WALKING, 6);

        PlanProposalService.joinDeclaredPairs(week, DECLARED);

        assertThat(daysOf(week, SportType.STRENGTH))
                .as("la palestra non si muove: è l'ancora, ha lo stesso numero di sedute ed è la"
                        + " prima dichiarata")
                .containsExactly(MONDAY.plusDays(1), MONDAY.plusDays(5));
        assertThat(daysOf(week, SportType.WALKING))
                .as("e la camminata va sulle sue stesse date, non su quelle vicine")
                .containsExactly(MONDAY.plusDays(1), MONDAY.plusDays(5));
        assertThat(daysOf(week, SportType.RUNNING))
                .as("la corsa, che è su un giorno suo, non viene toccata")
                .containsExactly(MONDAY, MONDAY.plusDays(4));

        assertThat(week.getSessions().stream().map(PlanProposalSession::getPlannedOn).distinct())
                .as("quattro giornate di allenamento invece di sei")
                .hasSize(4);
    }

    /** Nessuna seduta si perde e nessuna si inventa: si spostano soltanto. */
    @Test
    @DisplayName("il numero di sedute per disciplina non cambia")
    void nothingIsAddedOrDropped() {
        PlanProposal week = weekOf(
                SportType.RUNNING, 0, SportType.STRENGTH, 1, SportType.WALKING, 2,
                SportType.RUNNING, 4, SportType.STRENGTH, 5, SportType.WALKING, 6);

        PlanProposalService.joinDeclaredPairs(week, DECLARED);

        assertThat(week.getSessions()).hasSize(6);
        assertThat(daysOf(week, SportType.WALKING)).hasSize(2);
        assertThat(daysOf(week, SportType.STRENGTH)).hasSize(2);
    }

    /**
     * Due sedute della stessa disciplina non finiscono mai sullo stesso giorno.
     *
     * <p>È il modo ovvio di sbagliare questa riparazione: spostare ogni camminata sulla giornata più
     * vicina in assoluto e ritrovarsene due il martedì e nessuna il sabato.
     */
    @Test
    @DisplayName("due camminate non si accavallano sulla stessa data")
    void twoSessionsNeverLandOnTheSameDay() {
        // Tutte e due le camminate partono vicinissime al martedì.
        PlanProposal week = weekOf(
                SportType.STRENGTH, 1, SportType.STRENGTH, 5,
                SportType.WALKING, 0, SportType.WALKING, 2);

        PlanProposalService.joinDeclaredPairs(week, DECLARED);

        assertThat(daysOf(week, SportType.WALKING))
                .as("la seconda prende il sabato, che è l'unica giornata del gruppo rimasta")
                .containsExactly(MONDAY.plusDays(1), MONDAY.plusDays(5));
    }

    /** Una seduta già al posto giusto se lo tiene, e nessuna la scalza. */
    @Test
    @DisplayName("chi è già sulla giornata giusta non viene spostato")
    void oneAlreadyInPlaceKeepsItsDay() {
        PlanProposal week = weekOf(
                SportType.STRENGTH, 1, SportType.STRENGTH, 5,
                SportType.WALKING, 5, SportType.WALKING, 3);

        PlanProposalService.joinDeclaredPairs(week, DECLARED);

        assertThat(daysOf(week, SportType.WALKING))
                .as("il sabato resta a chi ce l'aveva; l'altra prende il martedì")
                .containsExactly(MONDAY.plusDays(1), MONDAY.plusDays(5));
    }

    /** Il membro con meno sedute non trascina l'altro: l'ancora è quello che ne ha di più. */
    @Test
    @DisplayName("è la disciplina con più sedute a dettare le giornate")
    void theBusierDisciplineIsTheAnchor() {
        List<AthleteDiscipline> threeAndOne = List.of(
                new AthleteDiscipline(SportType.STRENGTH, null, 3, SportType.WALKING),
                new AthleteDiscipline(SportType.WALKING, null, 1, null));
        PlanProposal week = weekOf(
                SportType.STRENGTH, 0, SportType.STRENGTH, 2, SportType.STRENGTH, 4,
                SportType.WALKING, 6);

        PlanProposalService.joinDeclaredPairs(week, threeAndOne);

        assertThat(daysOf(week, SportType.STRENGTH))
                .as("le tre sedute di palestra restano dove sono")
                .containsExactly(MONDAY, MONDAY.plusDays(2), MONDAY.plusDays(4));
        assertThat(daysOf(week, SportType.WALKING))
                .as("e la camminata raggiunge la più vicina, che è il venerdì")
                .containsExactly(MONDAY.plusDays(4));
    }

    /**
     * Una sola delle due discipline proposta: non c'è nessuna coppia da unire.
     *
     * <p>Inventare la seduta mancante sarebbe questa applicazione che scrive allenamento e lo
     * attribuisce al coach.
     */
    @Test
    @DisplayName("se manca una delle due, non si inventa niente")
    void aMissingHalfIsNotInvented() {
        PlanProposal week = weekOf(SportType.STRENGTH, 1, SportType.STRENGTH, 5);

        PlanProposalService.joinDeclaredPairs(week, DECLARED);

        assertThat(week.getSessions()).hasSize(2);
        assertThat(daysOf(week, SportType.STRENGTH))
                .containsExactly(MONDAY.plusDays(1), MONDAY.plusDays(5));
    }

    /** Senza coppie dichiarate non si tocca niente. */
    @Test
    @DisplayName("chi non ha dichiarato coppie si tiene la settimana che il coach ha scritto")
    void withoutPairingNothingMoves() {
        List<AthleteDiscipline> none = List.of(
                new AthleteDiscipline(SportType.RUNNING, null, 2, null),
                new AthleteDiscipline(SportType.STRENGTH, null, 2, null));
        PlanProposal week = weekOf(
                SportType.RUNNING, 0, SportType.STRENGTH, 1,
                SportType.RUNNING, 3, SportType.STRENGTH, 4);

        PlanProposalService.joinDeclaredPairs(week, none);

        assertThat(daysOf(week, SportType.RUNNING)).containsExactly(MONDAY, MONDAY.plusDays(3));
        assertThat(daysOf(week, SportType.STRENGTH))
                .containsExactly(MONDAY.plusDays(1), MONDAY.plusDays(4));
    }
}
