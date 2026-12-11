package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.AthleteEventRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * Luca, 14/11 sera, in chat: <i>«Inseriscilo settimana prossima al posto di una seduta di corsa»</i>, <i>«La soglia»</i>. Il
 * coach ha proposto tre passi - spostare il test dei 5 km a lunedì («il test prende il posto della seduta di corsa, che si
 * toglie dal calendario»), annullare la corsa di lunedì, aggiungere una corsa da 5 km lunedì - e al «Sì» ha risposto
 * <i>«Non ho applicato niente: questa non si può più fare»</i>, nominando il secondo. <i>«È così difficile?»</i>
 *
 * <p>Il primo passo toglie già la corsa che il secondo annulla (e dall'11/12 al suo posto mette la seduta del test): al «Sì» il secondo non la trovava più, e con «tutti o
 * nessuno» tornava indietro anche il primo. Qui sul database vero, con gli strumenti veri del coach chiamati come li ha
 * chiamati il modello: la proposta che esce è un passo solo, e il «Sì» fa quello che dice. Nei due ordini, perché il modello
 * non ne promette uno.
 */
@SpringBootTest
@RequiresDocker
class ATestMovedOntoASessionIsOneStepIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private CoachOperations operations;
    @Autowired private CoachGestures gestures;
    @Autowired private CoachPendingActions pending;
    @Autowired private AthleteClock clock;
    @Autowired private PlannedSessionRepository sessions;
    @Autowired private AthleteEventRepository marked;

    private UUID athlete;
    private UUID conversation;
    private LocalDate testDay;
    private LocalDate monday;
    private UUID test;
    private UUID threshold;
    private UUID gym;

    /**
     * Il calendario di Luca: il test dei 5 km con la sua seduta già annullata («Nulla il test di corsa di oggi»), e nel giorno
     * nuovo la soglia da 10,5 km e una palestra. Domani e fra tre giorni, e non oggi: una prova a cavallo della mezzanotte
     * non trova il test nel passato.
     */
    private void lucasWeek(String tag) {
        athlete = app.myono.ItUsers.insert(jdbc, tag);
        conversation = UUID.randomUUID();
        jdbc.update("INSERT INTO chat_conversations (id, user_id, title, created_at) VALUES (?, ?, 'Il test', now())",
                conversation, athlete);
        testDay = clock.today(athlete).plusDays(1);
        monday = testDay.plusDays(2);
        PlannedSession own = session(SportType.RUNNING, testDay, new BigDecimal("5"), "Test dei 5 km");
        own.skip();
        sessions.save(own);
        threshold = sessions.save(session(SportType.RUNNING, monday, new BigDecimal("10.5"), "Soglia")).getId();
        gym = sessions.save(session(SportType.STRENGTH, monday, null, "Busto")).getId();
        test = marked.save(new AthleteEvent(athlete, testDay, EventKind.TEST, "Test dei 5 km", null, SportType.RUNNING))
                .getId();
    }

    private PlannedSession session(SportType sport, LocalDate day, BigDecimal km, String note) {
        PlannedSession session = new PlannedSession(athlete);
        session.describe(sport, day, null, km, km == null ? (short) 45 : null, null, note);
        return session;
    }

    private ToolContext turn(String message) {
        return new ToolContext(Map.of(CoachTools.USER_ID_KEY, athlete, CoachOperations.CONVERSATION_ID_KEY, conversation,
                CoachTools.USER_MESSAGE_KEY, message));
    }

    private CoachPendingActions.Pending proposal() {
        return pending.current(athlete, conversation, Instant.now()).orElseThrow();
    }

    /** Dopo il «Sì»: il test è lunedì, la soglia non c'è più, nessuna corsa in più, la palestra dov'era. */
    private void theTestHasTakenTheThresholdsPlace(Map<String, Object> answer) {
        assertThat(answer.get("status")).as("il «Sì» applica quello che la proposta dice: %s", answer).isEqualTo("applied");
        assertThat(jdbc.queryForObject("SELECT event_on FROM athlete_events WHERE id = ?", LocalDate.class, test))
                .as("il test è nel giorno nuovo").isEqualTo(monday);
        assertThat(jdbc.queryForList("SELECT id FROM planned_sessions WHERE id = ?", UUID.class, threshold))
                .as("la soglia se n'è andata: il test ha preso il suo posto").isEmpty();
        // Dall'11/12 il test ha sempre la sua seduta (Luca: «Il test VALE come una seduta!»): quel giorno una corsa sola, la sua.
        assertThat(jdbc.queryForList("SELECT note FROM planned_sessions WHERE user_id = ? AND planned_on = ?"
                + " AND sport_type = 'RUNNING'", String.class, athlete, monday))
                .as("nessuna corsa accanto al test: quel giorno la corsa è lui").containsExactly("Test dei 5 km");
        assertThat(jdbc.queryForObject("SELECT planned_on FROM planned_sessions WHERE id = ?", LocalDate.class, gym))
                .as("un'altra disciplina resta").isEqualTo(monday);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("sposta il test, annulla la seduta che il test già toglie, aggiungi una corsa: un passo solo, e il «Sì» lo applica")
    void theMoveThenTheCancelAndTheAdd() {
        lucasWeek("test-one-step");
        ToolContext asked = turn("La soglia");

        gestures.proposeEventChange(test.toString(), monday.toString(), null, null, asked);
        Map<String, Object> cancel = operations.proposePlannedSessionChange("CANCEL", threshold.toString(), null, null,
                null, asked);
        Map<String, Object> add = operations.proposePlannedSessionChange("ADD", null, monday.toString(), "RUNNING", "5",
                asked);

        assertThat(cancel.get("status")).as("la seduta la toglie già il test: %s", cancel)
                .isEqualTo("already_in_the_proposal");
        assertThat(add.get("status")).as("la corsa di quel giorno è il test: %s", add).isEqualTo("already_in_the_proposal");
        assertThat(CoachPendingActions.partsOf(proposal())).as("la proposta mostrata dice un passo, quello vero")
                .extracting(CoachPendingActions.Part::type).isEqualTo(List.of(CoachGestures.EVENT_CHANGE));
        assertThat(proposal().summary()).doesNotStartWith("1.");

        theTestHasTakenTheThresholdsPlace(operations.confirmPendingChange(turn("Sì")));
    }

    @Test
    @DisplayName("nell'altro ordine - prima annulla e aggiungi, poi sposta il test - resta lo stesso passo solo")
    void theCancelAndTheAddThenTheMove() {
        lucasWeek("test-one-step-back");
        ToolContext asked = turn("La soglia");

        operations.proposePlannedSessionChange("CANCEL", threshold.toString(), null, null, null, asked);
        operations.proposePlannedSessionChange("ADD", null, monday.toString(), "RUNNING", "5", asked);
        // Un'altra cosa chiesta insieme resta nel pacchetto: solo i passi che il test rende superflui escono.
        operations.proposePlannedSessionChange("CANCEL", gym.toString(), null, null, null, asked);
        gestures.proposeEventChange(test.toString(), monday.toString(), null, null, asked);

        assertThat(CoachPendingActions.partsOf(proposal())).as("la palestra annullata, e il test spostato")
                .extracting(CoachPendingActions.Part::type)
                .isEqualTo(List.of(CoachOperations.WEEK_SESSION_EDIT, CoachGestures.EVENT_CHANGE));
        assertThat(proposal().summary()).startsWith("1.").contains("\n2.").doesNotContain("\n3.");

        Map<String, Object> answer = operations.confirmPendingChange(turn("Sì"));

        assertThat(jdbc.queryForObject("SELECT status FROM planned_sessions WHERE id = ?", String.class, gym))
                .as("la palestra annullata nello stesso pacchetto").isEqualTo("SKIPPED");
        theTestHasTakenTheThresholdsPlace(answer);
    }

    /**
     * Dopo il test, uno spostamento sul suo giorno nuovo (revisione indipendente, 14/11): la soglia è ancora da fare, ma il test
     * dello stesso giro la toglie. Prima la mossa era rifiutata con «giorno occupato, annulla prima», e l'annullamento rispondeva
     * «è già nella proposta»: il modello non aveva una strada.
     */
    @Test
    @DisplayName("dopo il test, una seduta d'altro spostata sul giorno del test non trova il giorno occupato dalla soglia")
    void aMoveOntoTheTestsNewDayAfterTheTest() {
        lucasWeek("test-then-move");
        // La bici nella stessa settimana del giorno nuovo del test: con il giorno dopo, quando quel giorno è una domenica (le
        // prove lanciate di giovedì, 26/11) la bici stava nella settimana dopo, e la mossa era rifiutata per quello.
        LocalDate bikeDay = monday.getDayOfWeek() == DayOfWeek.SUNDAY ? monday.minusDays(1) : monday.plusDays(1);
        UUID bike = sessions.save(session(SportType.CYCLING, bikeDay, null, "Bici")).getId();
        ToolContext asked = turn("Il test lunedì al posto della soglia, togli la palestra e porta la bici a lunedì");

        gestures.proposeEventChange(test.toString(), monday.toString(), null, null, asked);
        operations.proposePlannedSessionChange("CANCEL", gym.toString(), null, null, null, asked);
        Map<String, Object> move = operations.proposePlannedSessionChange("MOVE", bike.toString(), monday.toString(), null,
                null, asked);

        assertThat(move.get("status")).as("il giorno lo libera il test: %s", move).isNotEqualTo("rejected");
        Map<String, Object> answer = operations.confirmPendingChange(turn("Sì"));
        assertThat(jdbc.queryForObject("SELECT planned_on FROM planned_sessions WHERE id = ?", LocalDate.class, bike))
                .as("la bici è lunedì, accanto al test").isEqualTo(monday);
        assertThat(jdbc.queryForObject("SELECT status FROM planned_sessions WHERE id = ?", String.class, gym))
                .isEqualTo("SKIPPED");
        jdbc.update("UPDATE planned_sessions SET planned_on = ? WHERE id = ?", monday.plusDays(1), bike);
        theTestHasTakenTheThresholdsPlace(answer);
    }
}
