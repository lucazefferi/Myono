package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.PlannedSessionRepository;

/**
 * «Annulla» in chat sul database vero (08/12): l'atleta chiede di spostare, aggiungere o togliere una seduta, il server lo fa
 * alla fine del turno, e «Annulla» la rimette com'era - con gli strumenti veri del coach, chiamati come li chiama il modello.
 * Una proposta che non cita le parole dell'atleta resta una domanda; una seduta toccata dopo non si rimette.
 */
@SpringBootTest
@RequiresDocker
class ACoachChangeIsUndoneIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private CoachOperations operations;
    @Autowired private CoachActionTurns turns;
    @Autowired private CoachPendingActions pending;
    @Autowired private CoachUndo undo;
    @Autowired private AthleteClock clock;
    @Autowired private PlannedSessionRepository sessions;
    @Autowired private PlannedSessionService planned;

    private UUID athlete;
    private UUID conversation;
    private LocalDate tomorrow;

    private void anAthlete(String tag) {
        athlete = app.myono.ItUsers.insert(jdbc, tag);
        conversation = UUID.randomUUID();
        jdbc.update("INSERT INTO chat_conversations (id, user_id, title, created_at) VALUES (?, ?, 'La corsa', now())",
                conversation, athlete);
        // Il lunedì della settimana prossima, non domani: le prove spostano fino a tre giorni avanti, e una seduta si sposta
        // solo dentro la sua settimana. Con «domani» erano rosse il venerdì, il sabato e la domenica (trovato sabato 12/12).
        tomorrow = clock.today(athlete).with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY));
    }

    @AfterEach
    void forget() {
        if (athlete != null) {
            jdbc.update("DELETE FROM users WHERE id = ?", athlete);
        }
    }

    private UUID aRunTomorrow() {
        PlannedSession run = new PlannedSession(athlete);
        run.describe(SportType.RUNNING, tomorrow, null, new BigDecimal("8"), null, null, "Corsa lenta");
        return sessions.save(run).getId();
    }

    private ToolContext turn(String message) {
        return new ToolContext(Map.of(CoachTools.USER_ID_KEY, athlete, CoachOperations.CONVERSATION_ID_KEY, conversation,
                CoachTools.USER_MESSAGE_KEY, message));
    }

    /** Quello che fa la chat alla fine del turno: la proposta chiesta si applica, e il «Fatto» si salva con l'inverso. */
    private UUID doneAtTheEndOfTheTurn() {
        CoachPendingActions.Pending live = pending.current(athlete, conversation, Instant.now()).orElseThrow();
        CoachActionTurns.ResolvedAction done = turns.doWhatWasAsked(athlete, conversation, live).orElseThrow();
        assertThat(done.undo()).as("fatta, con il suo «Annulla»").isNotNull();
        UUID message = UUID.randomUUID();
        jdbc.update("INSERT INTO chat_messages (id, conversation_id, user_id, role, content, undo, done_card)"
                + " VALUES (?, ?, ?, 'ASSISTANT', ?, ?, ?)", message, conversation, athlete, done.markdown(), done.undo(),
                done.doneCard());
        return message;
    }

    private LocalDate dayOf(UUID session) {
        return jdbc.queryForObject("SELECT planned_on FROM planned_sessions WHERE id = ?", LocalDate.class, session);
    }

    @Test
    @DisplayName("«spostami la corsa a dopodomani»: spostata subito, e «Annulla» la rimette a domani una volta sola")
    void aMoveAskedForIsDoneAndUndone() {
        anAthlete("undo-move");
        UUID run = aRunTomorrow();
        Map<String, Object> proposed = operations.proposePlannedSessionChange("MOVE", run.toString(),
                tomorrow.plusDays(1).toString(), null, null, "spostami la corsa a dopodomani",
                turn("Spostami la corsa a dopodomani"));
        assertThat(proposed.get("status")).as("%s", proposed).isEqualTo("done_at_the_end_of_the_turn");

        UUID message = doneAtTheEndOfTheTurn();
        assertThat(dayOf(run)).isEqualTo(tomorrow.plusDays(1));
        assertThat(pending.current(athlete, conversation, Instant.now())).as("niente da confermare").isEmpty();

        assertThat(undo.undo(athlete, conversation, message)).isEqualTo(CoachUndo.Outcome.UNDONE);
        assertThat(dayOf(run)).isEqualTo(tomorrow);
        assertThat(jdbc.queryForObject("SELECT undo IS NULL AND undone_at IS NOT NULL FROM chat_messages WHERE id = ?",
                Boolean.class, message)).as("il bottone se ne va, l'ora resta").isTrue();
        assertThat(undo.undo(athlete, conversation, message)).isEqualTo(CoachUndo.Outcome.NOTHING);
    }

    @Test
    @DisplayName("una seduta aggiunta su richiesta se ne va con «Annulla»; una tolta torna da fare")
    void anAddAndACancelAreUndone() {
        anAthlete("undo-add");
        operations.proposePlannedSessionChange("ADD", null, tomorrow.plusDays(2).toString(), "RUNNING", "5",
                "aggiungi una corsa", turn("Aggiungi una corsa da 5 km sabato"));
        UUID added = doneAtTheEndOfTheTurn();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE user_id = ?", Integer.class, athlete))
                .isEqualTo(1);
        assertThat(undo.undo(athlete, conversation, added)).isEqualTo(CoachUndo.Outcome.UNDONE);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE user_id = ?", Integer.class, athlete))
                .isZero();

        UUID run = aRunTomorrow();
        operations.proposePlannedSessionChange("CANCEL", run.toString(), null, null, null, "togli la corsa",
                turn("Togli la corsa di domani"));
        UUID cancelled = doneAtTheEndOfTheTurn();
        assertThat(jdbc.queryForObject("SELECT status FROM planned_sessions WHERE id = ?", String.class, run))
                .isEqualTo("SKIPPED");
        assertThat(undo.undo(athlete, conversation, cancelled)).isEqualTo(CoachUndo.Outcome.UNDONE);
        assertThat(jdbc.queryForObject("SELECT status FROM planned_sessions WHERE id = ?", String.class, run))
                .isEqualTo("PLANNED");
    }

    @Test
    @DisplayName("proposta dal coach, senza le parole dell'atleta: resta da confermare, niente fatto")
    void aSuggestionWaitsForConfirm() {
        anAthlete("undo-suggested");
        UUID run = aRunTomorrow();
        operations.proposePlannedSessionChange("MOVE", run.toString(), tomorrow.plusDays(1).toString(), null, null, null,
                turn("Come sto messo questa settimana?"));

        CoachPendingActions.Pending live = pending.current(athlete, conversation, Instant.now()).orElseThrow();
        assertThat(live.asked()).isFalse();
        assertThat(turns.doWhatWasAsked(athlete, conversation, live)).isEmpty();
        assertThat(dayOf(run)).isEqualTo(tomorrow);
    }

    @Test
    @DisplayName("spostata di nuovo a mano dopo: «Annulla» non la tocca, e il bottone sparisce")
    void aSessionMovedAfterIsLeftAlone() {
        anAthlete("undo-changed");
        UUID run = aRunTomorrow();
        operations.proposePlannedSessionChange("MOVE", run.toString(), tomorrow.plusDays(1).toString(), null, null,
                "spostami la corsa", turn("Spostami la corsa a dopodomani"));
        UUID message = doneAtTheEndOfTheTurn();
        planned.moveAll(athlete, Map.of(run, tomorrow.plusDays(3)));

        assertThatThrownBy(() -> undo.undo(athlete, conversation, message))
                .isInstanceOfSatisfying(CoachUndo.NotUndone.class,
                        refused -> assertThat(refused.outcome()).isEqualTo(CoachUndo.Outcome.CHANGED));
        assertThat(dayOf(run)).isEqualTo(tomorrow.plusDays(3));
        undo.forget(athlete, message);
        assertThat(jdbc.queryForObject("SELECT undo IS NULL FROM chat_messages WHERE id = ?", Boolean.class, message))
                .isTrue();
    }

    /**
     * Un pacchetto si annulla tutto o niente anche sul database vero (revisione del 08/12): l'ultima parte, rimessa per
     * prima, torna al suo giorno; la prima non si può, perché l'atleta l'ha spostata dopo, e allora anche l'altra resta dov'è.
     * Senza il rollback la seconda corsa tornava indietro da sola, e «Annulla» spariva lasciando la settimana a metà.
     */
    @Test
    @DisplayName("un pacchetto con una parte cambiata dopo non si annulla a metà")
    void aBundleIsUndoneWholeOrNotAtAll() {
        anAthlete("undo-bundle");
        UUID first = aRunTomorrow();
        UUID second = aRunTomorrow();
        operations.proposePlannedSessionChange("MOVE", first.toString(), tomorrow.plusDays(1).toString(), null, null,
                "spostami la corsa", turn("Spostami la corsa a dopodomani"));
        UUID firstDone = doneAtTheEndOfTheTurn();
        operations.proposePlannedSessionChange("MOVE", second.toString(), tomorrow.plusDays(2).toString(), null, null,
                "spostami l'altra corsa", turn("Spostami l'altra corsa a sabato"));
        UUID secondDone = doneAtTheEndOfTheTurn();
        String bundle = CoachUndo.together(app.myono.TestJson.mapper(), java.util.List.of(
                jdbc.queryForObject("SELECT undo FROM chat_messages WHERE id = ?", String.class, firstDone),
                jdbc.queryForObject("SELECT undo FROM chat_messages WHERE id = ?", String.class, secondDone)));
        UUID message = UUID.randomUUID();
        jdbc.update("INSERT INTO chat_messages (id, conversation_id, user_id, role, content, undo)"
                + " VALUES (?, ?, ?, 'ASSISTANT', 'Fatto', ?)", message, conversation, athlete, bundle);
        planned.moveAll(athlete, Map.of(first, tomorrow.plusDays(3)));

        assertThatThrownBy(() -> undo.undo(athlete, conversation, message))
                .isInstanceOfSatisfying(CoachUndo.NotUndone.class,
                        refused -> assertThat(refused.outcome()).isEqualTo(CoachUndo.Outcome.CHANGED));
        assertThat(dayOf(second)).as("la parte rimessa per prima resta spostata: tutto o niente").isEqualTo(tomorrow.plusDays(2));
        assertThat(dayOf(first)).isEqualTo(tomorrow.plusDays(3));
    }
}
