package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.context.support.StaticMessageSource;

import app.myono.model.AppSection;
import app.myono.model.SupportedLanguage;

class CoachActionTurnsTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID conversation = UUID.randomUUID();
    private final CoachPendingActions pending = mock(CoachPendingActions.class);
    private final CoachOperations operations = mock(CoachOperations.class);
    private final AthleteLanguage language = mock(AthleteLanguage.class);
    private final StaticMessageSource messages = messages();
    private final CoachActionTurns turns =
            new CoachActionTurns(pending, operations, language, messages, org.mockito.Mockito.mock(ProposalCards.class));

    @Test
    @DisplayName("an exact yes applies the live proposal and returns its deterministic section link")
    void confirmationIsExecutedWithoutAnotherModelTurn() {
        CoachPendingActions.Pending action = new CoachPendingActions.Pending(
                "GOALS_UPDATE", "Impostare obiettivo 5 km.", Instant.now());
        when(operations.pendingDecision("Sì")).thenReturn(CoachOperations.PendingDecision.CONFIRM);
        when(pending.current(eq(athlete), eq(conversation), any(Instant.class)))
                .thenReturn(Optional.of(action));
        when(operations.confirmPendingChange(any(ToolContext.class)))
                .thenReturn(Map.of("status", "applied", "action", "goals_updated"));
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);

        CoachActionTurns.ResolvedAction resolved =
                turns.resolve(athlete, conversation, "Sì").orElseThrow();

        assertThat(resolved.markdown()).isEqualTo("Fatto: ho aggiornato i tuoi obiettivi.");
        assertThat(resolved.sections()).containsExactly(AppSection.GOALS);
        verify(operations).confirmPendingChange(any(ToolContext.class));
        verify(operations, never()).cancelPendingChange(any());
    }

    @Test
    @DisplayName("«è migliorato» scritto sotto «com'è adesso?» vale come il tocco, senza il modello; sotto un'altra no")
    void aTypedCheckIsTheTap() {
        when(operations.pendingDecision(any())).thenReturn(CoachOperations.PendingDecision.NONE);
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        when(pending.current(eq(athlete), eq(conversation), any(Instant.class))).thenReturn(Optional.of(
                new CoachPendingActions.Pending(CoachOperations.PAIN_CHECK,
                        "Femorale, lato sinistro: com'è adesso rispetto all'ultima volta?", Instant.now())));
        when(operations.answerPainCheck(athlete, conversation, CoachOperations.PainCheck.BETTER))
                .thenReturn(Map.of("status", "rated", "reply", "Bene che vada meglio."));

        assertThat(turns.resolve(athlete, conversation, "È migliorato").orElseThrow().markdown())
                .contains("Bene che vada meglio.");
        verify(operations).answerPainCheck(athlete, conversation, CoachOperations.PainCheck.BETTER);

        when(pending.current(eq(athlete), eq(conversation), any(Instant.class))).thenReturn(Optional.of(
                new CoachPendingActions.Pending("GOALS_UPDATE", "Impostare obiettivo 5 km.", Instant.now())));
        assertThat(turns.resolve(athlete, conversation, "peggio")).as("sotto un'altra proposta").isEmpty();
        verify(operations, never()).answerPainCheck(athlete, conversation, CoachOperations.PainCheck.WORSE);
    }

    @Test
    @DisplayName("the first turn is always the exact stored summary followed by one confirmation")
    void confirmationQuestionComesFromTheServer() {
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        CoachPendingActions.Pending action = new CoachPendingActions.Pending("GYM_PLAN_CREATE",
                "Tre allenamenti: lunedì, mercoledì, sabato.",
                Instant.now());

        assertThat(turns.confirmationPrompt(athlete, action))
                .isEqualTo("Riepilogo:\n\nTre allenamenti: lunedì, mercoledì, sabato.\n\nConfermi?");
    }

    @Test
    @DisplayName("normal chat text is not consumed by the confirmation resolver")
    void ordinaryMessageContinuesToTheCoach() {
        when(operations.pendingDecision("Come sto andando?"))
                .thenReturn(CoachOperations.PendingDecision.NONE);

        assertThat(turns.resolve(athlete, conversation, "Come sto andando?")).isEmpty();
        verify(pending, never()).current(any(), any(), any());
    }

    /**
     * Una proposta a cui il messaggio non risponde si chiude (09/11, Luca: «Le richieste di intervento ignorate se appare una
     * nuova richiesta in chat devono chiuderli automaticamente ed eventualmente richiederlo»).
     */
    @Test
    @DisplayName("una proposta lasciata senza risposta si chiude; senza proposta non si tocca niente")
    void anIgnoredProposalIsLetGo() {
        CoachPendingActions.Pending open = new CoachPendingActions.Pending("SESSION_CHANGE",
                "Annullare Corsa 9 km di martedì 10/11.", Instant.now());
        when(pending.current(eq(athlete), eq(conversation), any(Instant.class))).thenReturn(Optional.of(open));

        assertThat(turns.letGoOfTheIgnored(athlete, conversation)).isTrue();
        verify(pending).clear(athlete, conversation);

        UUID quiet = UUID.randomUUID();
        when(pending.current(eq(athlete), eq(quiet), any(Instant.class))).thenReturn(Optional.empty());
        assertThat(turns.letGoOfTheIgnored(athlete, quiet)).isFalse();
        verify(pending, never()).clear(athlete, quiet);
    }

    // ---------- un dolore (05/10) ----------

    private CoachPendingActions.Pending live(String type) {
        CoachPendingActions.Pending action = new CoachPendingActions.Pending(type, "polpaccio: quanto?", Instant.now());
        when(pending.current(eq(athlete), eq(conversation), any(Instant.class))).thenReturn(Optional.of(action));
        when(operations.pendingDecision(any())).thenCallRealMethod();
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        return action;
    }

    @Test
    @DisplayName("«6» o «passato» scritti sotto «quanto fa male?» sono la risposta, senza il modello")
    void aTypedNumberAnswersThePainQuestion() {
        live(CoachOperations.PAIN_RATE);
        when(operations.ratePain(athlete, conversation, 6)).thenReturn(Map.of("status", "rated", "reply", "Segnato."));
        when(operations.ratePain(athlete, conversation, 0)).thenReturn(Map.of("status", "rated", "reply", "Passato."));

        assertThat(turns.resolve(athlete, conversation, "6/10").orElseThrow().markdown()).isEqualTo("Segnato.");
        assertThat(turns.resolve(athlete, conversation, "Passato!").orElseThrow().markdown()).isEqualTo("Passato.");
        verify(operations, never()).confirmPendingChange(any());
    }

    @Test
    @DisplayName("un «sì» sotto «quanto fa male?» chiede il numero e non chiude la domanda")
    void aYesUnderThePainQuestionAsksForTheNumber() {
        live(CoachOperations.PAIN_RATE);

        assertThat(turns.resolve(athlete, conversation, "sì").orElseThrow().markdown())
                .isEqualTo("Dimmi quanto fa male con un numero da 1 a 10.");
        assertThat(turns.decide(athlete, conversation, CoachActionTurns.TAP_YES)).as("il bottone di una pagina vecchia")
                .isEmpty();
        verify(operations, never()).confirmPendingChange(any());
        verify(operations, never()).ratePain(any(), any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("un numero sotto un'altra proposta è una domanda qualunque")
    void aNumberUnderAnotherProposalIsAQuestion() {
        live("GOALS_UPDATE");

        assertThat(turns.resolve(athlete, conversation, "6")).isEmpty();
        verify(operations, never()).ratePain(any(), any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("«Riducile» tocca la strada giusta")
    void theTwoWaysAreTaps() {
        live(CoachOperations.PAIN_CHOICE);
        when(operations.choosePain(athlete, conversation, false))
                .thenReturn(Map.of("status", "applied", "action", "week_rearranged"));

        assertThat(turns.decide(athlete, conversation, CoachActionTurns.TAP_REDUCE)).isPresent();
        verify(operations).choosePain(athlete, conversation, false);
    }

    @Test
    @DisplayName("un tocco è uno dei valori dei bottoni, e nient'altro")
    void onlyOurValuesAreTaps() {
        assertThat(CoachActionTurns.tapOf("yes")).isEqualTo("yes");
        assertThat(CoachActionTurns.tapOf("reduce")).isEqualTo("reduce");
        assertThat(CoachActionTurns.tapOf("0")).isEqualTo("0");
        assertThat(CoachActionTurns.tapOf("10")).isEqualTo("10");
        assertThat(CoachActionTurns.tapOf("11")).isNull();
        assertThat(CoachActionTurns.tapOf("-1")).isNull();
        assertThat(CoachActionTurns.tapOf("6 ")).isNull();
        assertThat(CoachActionTurns.tapOf("Sì")).isNull();
        assertThat(CoachActionTurns.tapOf(null)).isNull();
    }

    // ---------- un allenamento da una foto (10/10) ----------

    @Test
    @DisplayName("sotto il dubbio di una foto: i due tocchi vanno alle due strade, e un «sì» chiede quale")
    void theWorkoutChoiceIsTapped() {
        live(CoachOperations.WORKOUT_PHOTO_CHOICE);
        when(operations.chooseWorkout(athlete, conversation, true))
                .thenReturn(Map.of("status", "applied", "action", "workout_attached"));
        when(operations.chooseWorkout(athlete, conversation, false))
                .thenReturn(Map.of("status", "applied", "action", "workout_saved"));

        assertThat(turns.decide(athlete, conversation, CoachActionTurns.TAP_ATTACH).orElseThrow().sections())
                .containsExactly(AppSection.HISTORY);
        verify(operations).chooseWorkout(athlete, conversation, true);
        assertThat(turns.resolve(athlete, conversation, "È un altro allenamento")).isPresent();
        verify(operations).chooseWorkout(athlete, conversation, false);

        assertThat(turns.resolve(athlete, conversation, "sì").orElseThrow().markdown())
                .isEqualTo("Tocca una delle due strade.");
        assertThat(turns.decide(athlete, conversation, CoachActionTurns.TAP_YES)).isEmpty();
        verify(operations, never()).confirmPendingChange(any());
        assertThat(CoachActionTurns.tapOf("attach")).isEqualTo("attach");
        assertThat(CoachActionTurns.tapOf("new")).isEqualTo("new");
    }

    @Test
    @DisplayName("il dubbio di una foto è già una domanda, e non chiede «Confermi?»; il «sì» e il «no» sì")
    void theWorkoutChoiceIsItsOwnQuestion() {
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        CoachPendingActions.Pending choice = new CoachPendingActions.Pending(CoachOperations.WORKOUT_PHOTO_CHOICE,
                "Dalla foto: corsa. Li aggiungo a quello, o è un altro allenamento?", Instant.now());
        CoachPendingActions.Pending plain = new CoachPendingActions.Pending(CoachOperations.WORKOUT_PHOTO,
                "Dalla foto: corsa.", Instant.now());

        assertThat(turns.confirmationPrompt(athlete, choice)).isEqualTo(choice.summary());
        assertThat(turns.confirmationPrompt(athlete, plain)).isEqualTo("Riepilogo:\n\nDalla foto: corsa.\n\nConfermi?");
        assertThat(choice.keepsTheReading()).isTrue();
        assertThat(plain.keepsTheReading()).isTrue();
        assertThat(new CoachPendingActions.Pending("GOALS_UPDATE", "x", Instant.now()).keepsTheReading()).isFalse();
    }

    // ---------- un sì o un no detto dopo un'altra domanda (13/10) ----------

    /**
     * Luca, 13/10, in chat: con una proposta aperta il coach ha chiesto a parole sue «Vuoi che lasciamo la seduta com'è,
     * senza sostituirla?», Luca ha risposto «No» - cioè sostituiscila - e il server ha annullato la proposta: «Va bene,
     * ho annullato la modifica proposta». Il contrario. Un sì o un no vale per la proposta solo se l'ultima cosa che il
     * coach ha detto è la proposta; altrimenti il server la ripete, e chiede.
     */
    @Test
    @DisplayName("«No» scritto dopo un'altra domanda del coach non annulla: la proposta si ripete")
    void aNoAfterAnotherQuestionDoesNotCancel() {
        CoachPendingActions.Pending action = new CoachPendingActions.Pending(
                "SESSION_CHANGE", "Accorciare la corsa di oggi a 4 km.", Instant.now());
        when(operations.pendingDecision("No")).thenReturn(CoachOperations.PendingDecision.CANCEL);
        when(pending.current(eq(athlete), eq(conversation), any(Instant.class))).thenReturn(Optional.of(action));
        when(pending.spokenSince(athlete, conversation, action)).thenReturn(true);
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);

        CoachActionTurns.ResolvedAction resolved = turns.resolve(athlete, conversation, "No").orElseThrow();

        assertThat(resolved.markdown()).startsWith("È ancora aperta questa proposta.")
                .contains("Accorciare la corsa di oggi a 4 km.").endsWith("Confermi?");
        verify(operations, never()).cancelPendingChange(any());
        verify(operations, never()).confirmPendingChange(any());
    }

    @Test
    @DisplayName("e i bottoni nemmeno: «Sì» o «No» sotto un'altra domanda ripetono la proposta")
    void theButtonsNeither() {
        CoachPendingActions.Pending action = new CoachPendingActions.Pending(
                "SESSION_CHANGE", "Accorciare la corsa di oggi a 4 km.", Instant.now());
        when(pending.current(eq(athlete), eq(conversation), any(Instant.class))).thenReturn(Optional.of(action));
        when(pending.spokenSince(athlete, conversation, action)).thenReturn(true);
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);

        for (String tap : java.util.List.of(CoachActionTurns.TAP_YES, CoachActionTurns.TAP_NO)) {
            assertThat(turns.decide(athlete, conversation, tap).orElseThrow().markdown())
                    .contains("Accorciare la corsa di oggi a 4 km.").endsWith("Confermi?");
        }
        verify(operations, never()).cancelPendingChange(any());
        verify(operations, never()).confirmPendingChange(any());
    }

    /**
     * <b>La conferma dice la settimana giusta</b> (Luca, 15/11: <i>«Se la frase è sbagliata, che dice "adesso conta nella
     * tua settimana", facciamo in modo che la frase sia giusta. Quindi dice "è registrato nella settimana scorsa"»</i>).
     * Con le frasi vere, nelle due lingue: una chiave per caso, non un pezzo di frase dentro a un'altra.
     */
    @Test
    @DisplayName("il sì a un allenamento scritto in chat: «adesso conta nella tua settimana» o «è registrato nella settimana scorsa»")
    void aWorkoutWrittenInTheChatSaysItsWeek() {
        org.springframework.context.support.ResourceBundleMessageSource bundle =
                new org.springframework.context.support.ResourceBundleMessageSource();
        bundle.setBasename("messages");
        bundle.setDefaultEncoding("UTF-8");
        bundle.setFallbackToSystemLocale(false);
        CoachActionTurns real = new CoachActionTurns(pending, operations, language, bundle, org.mockito.Mockito.mock(ProposalCards.class));
        when(pending.current(eq(athlete), eq(conversation), any(Instant.class))).thenReturn(Optional.of(
                new CoachPendingActions.Pending("MANUAL_WORKOUT", "Segnare l'allenamento di ieri.", Instant.now())));
        when(operations.confirmPendingChange(any(ToolContext.class)))
                .thenReturn(Map.of("status", "applied", "action", "manual_workout_saved"))
                .thenReturn(Map.of("status", "applied", "action", "manual_workout_saved_last_week"))
                .thenReturn(Map.of("status", "applied", "action", "manual_workout_saved"))
                .thenReturn(Map.of("status", "applied", "action", "manual_workout_saved_last_week"));

        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        assertThat(real.decide(athlete, conversation, CoachActionTurns.TAP_YES).orElseThrow().markdown())
                .isEqualTo("Fatto: l'allenamento è nel tuo storico. Adesso conta nella tua settimana.");
        assertThat(real.decide(athlete, conversation, CoachActionTurns.TAP_YES).orElseThrow().markdown())
                .isEqualTo("Fatto: l'allenamento è nel tuo storico. È registrato nella settimana scorsa.");
        when(language.of(athlete)).thenReturn(SupportedLanguage.ENGLISH);
        assertThat(real.decide(athlete, conversation, CoachActionTurns.TAP_YES).orElseThrow().markdown())
                .isEqualTo("Done: the workout is in your history. It now counts towards your week.");
        assertThat(real.decide(athlete, conversation, CoachActionTurns.TAP_YES).orElseThrow().markdown())
                .isEqualTo("Done: the workout is in your history. It counts towards last week.");
    }

    private static StaticMessageSource messages() {
        StaticMessageSource source = new StaticMessageSource();
        source.addMessage("chat.action.applied", java.util.Locale.ITALIAN, "Fatto: ho applicato la modifica.");
        source.addMessage("chat.action.doneAsked", java.util.Locale.ITALIAN, "Fatto:\n\n{0}");
        for (String key : List.of("chat.action.eventChanged", "chat.action.testsReplaced", "chat.action.sessionUpdated",
                "chat.action.sessionReopened", "chat.action.planPaused", "chat.action.weightApplied")) {
            if (source.getMessage(key, null, null, java.util.Locale.ITALIAN) == null) {
                source.addMessage(key, java.util.Locale.ITALIAN, "Fatto.");
            }
        }
        source.addMessage("pain.rate.needNumber", java.util.Locale.ITALIAN,
                "Dimmi quanto fa male con un numero da 1 a 10.");
        source.addMessage("chat.action.goalsApplied", java.util.Locale.ITALIAN,
                "Fatto: ho aggiornato i tuoi obiettivi.");
        source.addMessage("chat.action.confirmation", java.util.Locale.ITALIAN,
                "Riepilogo:\n\n{0}\n\nConfermi?");
        source.addMessage("workout.photo.pick", java.util.Locale.ITALIAN, "Tocca una delle due strade.");
        source.addMessage("chat.action.workoutSaved", java.util.Locale.ITALIAN, "Fatto: nel tuo storico.");
        source.addMessage("chat.action.workoutAttached", java.util.Locale.ITALIAN, "Fatto: sullo scritto a mano.");
        source.addMessage("chat.action.stillOpen", java.util.Locale.ITALIAN, "È ancora aperta questa proposta.");
        source.addMessage("chat.action.eventCreated", java.util.Locale.ITALIAN, "Fatto: la data è segnata.");
        source.addMessage("chat.action.eventRemoved", java.util.Locale.ITALIAN, "Fatto: la data è tolta.");
        source.addMessage("chat.action.confirmYes", java.util.Locale.ITALIAN, "Sì");
        source.addMessage("chat.action.noteRewritten", java.util.Locale.ITALIAN, "Fatto: ho riscritto la nota.");
        source.addMessage("chat.action.painGoneApplied", java.util.Locale.ITALIAN, "Fatto: ho tolto il dolore.");
        return source;
    }

    /**
     * La nota riscritta (04/11, DA-FARE §54) paga un embedding: la conferma la chiude sotto il lucchetto, e la scrittura
     * viene dopo il suo commit, non dentro alla transazione (DECISIONI 2026-08-25).
     */
    @Test
    @DisplayName("il sì a una nota riscritta: prima la conferma, poi la scrittura fuori dalla transazione")
    void aRewrittenNoteIsWrittenAfterTheYes() {
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        when(pending.current(eq(athlete), eq(conversation), any(Instant.class))).thenReturn(Optional.of(
                new CoachPendingActions.Pending("NOTE_REWRITE", "Riscrivere la nota.", Instant.now())));
        Map<String, Object> confirmed = Map.of("status", CoachOperations.AFTER_THE_YES);
        when(operations.confirmPendingChange(any(ToolContext.class))).thenReturn(confirmed);
        when(operations.writeAfterTheYes(athlete, confirmed))
                .thenReturn(Map.of("status", "applied", "action", "note_rewritten"));

        CoachActionTurns.ResolvedAction resolved = turns.decide(athlete, conversation, CoachActionTurns.TAP_YES)
                .orElseThrow();

        assertThat(resolved.markdown()).isEqualTo("Fatto: ho riscritto la nota.");
        assertThat(resolved.sections()).containsExactly(AppSection.NOTES);
        verify(operations).writeAfterTheYes(athlete, confirmed);
    }

    @Test
    @DisplayName("un dolore tolto dalla chat dice sotto «Fatto» le sedute che tornano")
    void aPainRemovedSaysWhatCameBack() {
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        when(operations.pendingDecision("Sì")).thenReturn(CoachOperations.PendingDecision.CONFIRM);
        when(pending.current(eq(athlete), eq(conversation), any(Instant.class))).thenReturn(Optional.of(
                new CoachPendingActions.Pending("PAIN_GONE", "Togliere il dolore.", Instant.now())));
        when(operations.confirmPendingChange(any(ToolContext.class))).thenReturn(Map.of("status", "applied",
                "action", "pain_forgotten", "back", "\n\nGinocchio: tornano come erano:\n- Corsa, sabato 07/11: 10 km"));

        assertThat(turns.resolve(athlete, conversation, "Sì").orElseThrow().markdown())
                .isEqualTo("Fatto: ho tolto il dolore.\n\nGinocchio: tornano come erano:\n- Corsa, sabato 07/11: 10 km");
        verify(operations, never()).writeAfterTheYes(any(), any());
    }

    /**
     * Dopo il sì a una data segnata o cambiata, sotto «Fatto» il bottone che apre il suo foglio (04/11, Luca: «dopo conferma
     * utente aprirgli il form per poterle modificare in caso di errore»); dopo una tolta, la pagina delle date.
     */
    @Test
    @DisplayName("una data segnata dalla chat lascia sotto «Fatto» il suo foglio da aprire; una tolta, la pagina delle date")
    void aMarkedDateOffersItsSheet() {
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        when(operations.pendingDecision("Sì")).thenReturn(CoachOperations.PendingDecision.CONFIRM);
        when(pending.current(eq(athlete), eq(conversation), any(Instant.class))).thenReturn(Optional.of(
                new CoachPendingActions.Pending("EVENT_CREATE", "Segnare Gara.", Instant.now())));
        UUID eventId = UUID.randomUUID();
        when(operations.confirmPendingChange(any(ToolContext.class)))
                .thenReturn(Map.of("status", "applied", "action", "event_created", "eventId", eventId));

        CoachActionTurns.ResolvedAction resolved = turns.resolve(athlete, conversation, "Sì").orElseThrow();
        assertThat(resolved.eventToEdit()).isEqualTo(eventId);
        assertThat(resolved.markdown()).isEqualTo("Fatto: la data è segnata.");

        when(operations.confirmPendingChange(any(ToolContext.class)))
                .thenReturn(Map.of("status", "applied", "action", "event_removed"));
        CoachActionTurns.ResolvedAction removed = turns.resolve(athlete, conversation, "Sì").orElseThrow();
        assertThat(removed.eventToEdit()).isNull();
        assertThat(removed.sections()).containsExactly(AppSection.DATES, AppSection.THIS_WEEK, AppSection.REPLAN);
    }

    /**
     * Sotto ogni «sì» che cambia il calendario, la settimana della Home e «Riorganizza la settimana» (13/11, Luca: «quando un
     * utente approva una modifica deve fornirgli il link alla sezione della settimana e quello a riorganizzazione così vede
     * utente e nel caso modifica»). Un sì che non tocca il calendario - il peso - non li porta.
     */
    @Test
    @DisplayName("un sì che cambia il calendario porta la settimana e «Riorganizza»; il peso no")
    void aChangeToTheWeekLinksTheWeek() {
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        when(operations.pendingDecision("Sì")).thenReturn(CoachOperations.PendingDecision.CONFIRM);
        when(pending.current(eq(athlete), eq(conversation), any(Instant.class))).thenReturn(Optional.of(
                new CoachPendingActions.Pending("EVENT_CHANGE", "Spostare il test.", Instant.now())));
        for (String action : List.of("event_created", "event_changed", "session_moved", "session_cancelled", "session_added",
                "load_changed", "tests_replaced", "session_updated", "session_reopened", "plan_pause", "week_rearranged",
                "week_restored")) {
            when(operations.confirmPendingChange(any(ToolContext.class)))
                    .thenReturn(Map.of("status", "applied", "action", action));
            assertThat(turns.resolve(athlete, conversation, "Sì").orElseThrow().sections())
                    .as(action).contains(AppSection.THIS_WEEK, AppSection.REPLAN);
        }
        when(operations.confirmPendingChange(any(ToolContext.class)))
                .thenReturn(Map.of("status", "applied", "action", "weight_recorded"));
        assertThat(turns.resolve(athlete, conversation, "Sì").orElseThrow().sections())
                .doesNotContain(AppSection.THIS_WEEK, AppSection.REPLAN);
    }

    /**
     * Una seduta spostata, tolta o aggiunta che l'atleta ha chiesto si fa alla fine del turno, con l'inverso per «Annulla»
     * (08/12); una proposta del coach, o una settimana intera chiesta, aspetta «Confermo».
     */
    @Test
    @DisplayName("chiesta: fatta alla fine del turno con il suo «Annulla»; proposta, o una settimana intera, aspetta")
    void whatWasAskedIsDone() {
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        when(operations.applyAsked(athlete, conversation)).thenReturn(Map.of("status", "applied", "action", "session_moved",
                CoachUndo.RESULT_KEY, "{\"kind\":\"SESSION\"}"));
        var asked = new CoachPendingActions.Pending(CoachOperations.WEEK_SESSION_EDIT, "Corsa lenta da mercoledì a giovedì.",
                Instant.now(), "{}", true);

        CoachActionTurns.ResolvedAction done = turns.doWhatWasAsked(athlete, conversation, asked).orElseThrow();

        assertThat(done.markdown()).isEqualTo("Fatto:\n\nCorsa lenta da mercoledì a giovedì.");
        assertThat(done.undo()).isEqualTo("{\"kind\":\"SESSION\"}");
        assertThat(done.sections()).contains(AppSection.THIS_WEEK);

        var proposed = new CoachPendingActions.Pending(CoachOperations.WEEK_SESSION_EDIT, "Corsa lenta a giovedì.",
                Instant.now(), "{}", false);
        var wholeWeek = new CoachPendingActions.Pending("WEEK_REARRANGE", "Riorganizzo la settimana.", Instant.now(), "{}",
                true);
        assertThat(turns.doWhatWasAsked(athlete, conversation, proposed)).as("proposta dal coach").isEmpty();
        assertThat(turns.doWhatWasAsked(athlete, conversation, wholeWeek)).as("una settimana intera").isEmpty();
        verify(operations, org.mockito.Mockito.times(1)).applyAsked(athlete, conversation);
    }

    /**
     * Una carta che non si disegna non rompe la chat (revisione del 16/11): un errore dentro {@link ProposalCards} era un 500
     * sulla pagina intera. Resta la frase del riepilogo, com'era, e una riga nel registro.
     */
    @Test
    @DisplayName("una carta che solleva un errore lascia la frase: niente 500")
    void aCardThatFailsLeavesTheSentence() {
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        ProposalCards failing = mock(ProposalCards.class);
        when(failing.of(any(), any(), any())).thenThrow(new IllegalStateException("una seduta senza giorno"));
        CoachActionTurns withAFailingCard = new CoachActionTurns(pending, operations, language, messages, failing);
        var proposal = new CoachPendingActions.Pending("WEEK_REARRANGE", "Riorganizzo la settimana.", Instant.now(), "{}");

        assertThat(withAFailingCard.cardOf(athlete, proposal, "<p>Riorganizzo la settimana.</p>")).isEmpty();
    }
}
