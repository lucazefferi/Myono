package app.myono.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

import app.myono.model.AppSection;

/**
 * Resolves the second turn of a write request without asking the model to choose a tool again.
 *
 * <p>The model is useful for understanding the original request and preparing the exact immutable
 * proposal. It is deliberately not the authority for the later one-word answer. When this
 * conversation has one live proposal, an exact confirmation or cancellation is classified and
 * executed here before another provider call can happen. That makes "sì" apply the summary that was
 * shown instead of occasionally making the model propose the same change a second time.
 *
 * <p>Two ways in: a typed word ({@link #resolve}, only while a proposal is alive, otherwise the word is
 * an ordinary question) and the buttons under the proposal ({@link #decide}, which never become a
 * question: with no live proposal the caller answers a fixed sentence, 26/09). Since 05/10 the buttons
 * are also the eleven pills of «quanto fa male?» and the two ways of a strong pain, and the typed answer
 * may be a number or «passato»: none of them reaches the model. Since 10/10 also the two ways of a workout read from a
 * photo, when it is not clear which workout it is.
 */
@Service
public class CoachActionTurns {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(CoachActionTurns.class);

    /** La carta di un «Fatto» in JSON: testi, una sezione e righe di testi, niente che chieda un modulo. */
    private static final tools.jackson.databind.ObjectMapper JSON = new tools.jackson.databind.ObjectMapper();

    /** I valori dei bottoni sotto una proposta ({@link #tapOf}); un numero da 0 a 10 è il quinto. */
    public static final String TAP_YES = "yes";
    public static final String TAP_NO = "no";
    /** Un dolore forte: togliere le sedute dei primi tre giorni. */
    public static final String TAP_DROP = "drop";
    /** Un dolore forte: ridurle. */
    public static final String TAP_REDUCE = "reduce";
    /** Un allenamento da una foto, con un dubbio: i numeri sopra a quello scritto a mano (10/10). */
    public static final String TAP_ATTACH = "attach";
    /** Lo stesso: un allenamento nuovo. */
    public static final String TAP_NEW = "new";
    /** «Com'è adesso?» su un dolore o un infortunio aperto (16/11): migliorato, peggiorato, passato. */
    public static final String TAP_BETTER = "better";
    /** Lo stesso: peggiorato. */
    public static final String TAP_WORSE = "worse";
    /** Lo stesso: passato. */
    public static final String TAP_GONE = "gone";

    private final CoachPendingActions pending;
    private final CoachOperations operations;
    private final AthleteLanguage language;
    private final MessageSource messages;
    private final ProposalCards cards;

    public CoachActionTurns(CoachPendingActions pending, CoachOperations operations,
            AthleteLanguage language, MessageSource messages, ProposalCards cards) {
        this.pending = pending;
        this.operations = operations;
        this.language = language;
        this.messages = messages;
        this.cards = cards;
    }

    /**
     * Whether a message reads as an answer to a proposal - a yes or no, a number, «passato», one of the two ways - the words
     * {@link #resolve} decides on. A spoken turn asks it: those words said aloud do not decide, anything else lets the
     * proposal go like a written message (21/12, Luca: «Non devono bloccare azioni successive»).
     */
    public static boolean readsAsAnAnswer(String message) {
        return CoachOperations.decisionOf(message) != CoachOperations.PendingDecision.NONE
                || CoachOperations.typedRating(message) != null || CoachOperations.typedWay(message) != null
                || CoachOperations.typedWorkoutWay(message) != null || CoachOperations.typedCheck(message) != null;
    }

    /**
     * Applies or cancels the proposal bound to this athlete and conversation, when the whole message
     * is an explicit decision. A normal question returns empty and continues through the coach.
     */
    public Optional<ResolvedAction> resolve(
            UUID userId, UUID conversationId, String currentMessage) {
        if (conversationId == null) {
            return Optional.empty();
        }

        CoachOperations.PendingDecision decision = operations.pendingDecision(currentMessage);
        Integer rating = CoachOperations.typedRating(currentMessage);
        Boolean drop = CoachOperations.typedWay(currentMessage);
        Boolean attach = CoachOperations.typedWorkoutWay(currentMessage);
        CoachOperations.PainCheck check = CoachOperations.typedCheck(currentMessage);
        if (decision == CoachOperations.PendingDecision.NONE && rating == null && drop == null && attach == null
                && check == null) {
            return Optional.empty();
        }
        Optional<CoachPendingActions.Pending> live = pending.current(userId, conversationId, Instant.now());
        if (live.isEmpty()) {
            return Optional.empty();
        }
        // Una risposta per la proposta, dopo che il coach ha detto altro: vale per l'ultima domanda, non per lei, e il
        // server la ripete invece di applicarla o annullarla (13/10, il «No» che annullava).
        boolean answersIt = live.get().asksARating() && rating != null || live.get().offersTwoWays() && drop != null
                || live.get().offersAWorkoutChoice() && attach != null || live.get().checksAPain() && check != null
                || decision != CoachOperations.PendingDecision.NONE;
        if (answersIt && pending.spokenSince(userId, conversationId, live.get())) {
            return Optional.of(restated(userId, live.get()));
        }
        // Un dolore: la risposta è un numero, o una delle due strade. Un «sì» lì non vuol dire niente, e non chiude
        // la domanda; un numero sotto un'altra proposta è una domanda qualunque.
        if (live.get().asksARating() && rating != null) {
            return Optional.of(replyFor(userId, operations.ratePain(userId, conversationId, rating)));
        }
        if (live.get().offersTwoWays() && drop != null) {
            return Optional.of(replyFor(userId, operations.choosePain(userId, conversationId, drop)));
        }
        if (live.get().offersAWorkoutChoice() && attach != null) {
            return Optional.of(replyFor(userId, operations.chooseWorkout(userId, conversationId, attach)));
        }
        // «Com'è adesso?» (16/11): «migliorato», «peggio», «passato» scritti invece di toccati valgono come il tocco, e il
        // modello non entra. Sotto un'altra proposta sono parole qualunque.
        if (live.get().checksAPain() && check != null) {
            return Optional.of(replyFor(userId, operations.answerPainCheck(userId, conversationId, check)));
        }
        if (decision == CoachOperations.PendingDecision.CONFIRM && answeredWithButtons(live.get())) {
            return Optional.of(new ResolvedAction(message(userId, live.get().asksARating() ? "pain.rate.needNumber"
                    : live.get().offersAWorkoutChoice() ? "workout.photo.pick"
                    : live.get().checksAPain() ? "pain.check.pick" : "pain.choice.pick"), List.of()));
        }
        if (decision == CoachOperations.PendingDecision.NONE) {
            return Optional.empty();
        }

        ToolContext context = new ToolContext(Map.of(
                CoachTools.USER_ID_KEY, userId,
                CoachOperations.CONVERSATION_ID_KEY, conversationId,
                CoachTools.USER_MESSAGE_KEY, currentMessage));
        String card = decision == CoachOperations.PendingDecision.CONFIRM ? doneCardOf(userId, live.get()) : null;
        Map<String, Object> result = decision == CoachOperations.PendingDecision.CONFIRM
                ? confirmed(userId, context)
                : operations.cancelPendingChange(context);
        return Optional.of(withWhatWasDone(replyFor(userId, result), card, result));
    }

    /**
     * La modifica che l'atleta ha chiesto nel turno appena finito, fatta senza chiedere «Confermo» (08/12, Luca: «le azioni
     * richieste dall'utente vengono immediatamente eseguite con un bottone per annullarle se non vanno bene»): solo una, di un
     * tipo che si fa così ({@link CoachUndo#DONE_WHEN_ASKED}), segnata come chiesta, e con il suo inverso. Il messaggio dice
     * «Fatto» con il riepilogo, la carta la disegna la chat, e sotto c'è «Annulla». Vuota quando non si fa: la proposta resta,
     * e chiede «Confermo» come prima.
     */
    public Optional<ResolvedAction> doWhatWasAsked(UUID userId, UUID conversationId, CoachPendingActions.Pending live) {
        if (conversationId == null || live == null || !live.asked() || !CoachUndo.DONE_WHEN_ASKED.contains(live.type())) {
            return Optional.empty();
        }
        String card = doneCardOf(userId, live);
        Map<String, Object> result = operations.applyAsked(userId, conversationId);
        if (!"applied".equals(result.get("status"))) {
            return Optional.empty();
        }
        ResolvedAction done = new ResolvedAction(message(userId, "chat.action.doneAsked", live.summary()), THE_WEEK);
        return Optional.of(withWhatWasDone(done, card, result));
    }

    /**
     * La carta di quello che una proposta fa, come «Fatto» (08/12): il titolo al passato, senza la settimana con le linee, in
     * JSON per il messaggio. Null quando la proposta non ha una carta, o non la dice tutta.
     */
    private String doneCardOf(UUID userId, CoachPendingActions.Pending live) {
        java.util.Locale locale = language.of(userId).toLocale();
        try {
            return cards.of(userId, live, locale).filter(app.myono.dto.ProposalCard::complete)
                    .map(card -> cards.done(card, locale))
                    .map(card -> JSON.writeValueAsString(new CoachUndo.DoneCard(card.title(), card.rows(), card.link(),
                            card.linkText())))
                    .orElse(null);
        } catch (RuntimeException failed) {
            // Come la carta della proposta: un suo errore lascia la frase, e non ferma il «Fatto».
            log.warn("Done card not drawn for {}: {}", live.type(), failed.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * La risposta di un'applicazione, con la carta e «Annulla» quando c'è l'inverso (08/12). Senza inverso resta la risposta
     * di sempre: una carta senza «Annulla» prenderebbe il posto di frasi che dicono altro (una data da correggere).
     */
    private static ResolvedAction withWhatWasDone(ResolvedAction reply, String card, Map<String, Object> result) {
        if (!"applied".equals(result.get("status")) || !(result.get(CoachUndo.RESULT_KEY) instanceof String inverse)) {
            return reply;
        }
        return reply.withWhatWasDone(card, inverse);
    }

    /**
     * Applies or cancels the live proposal for one of the two buttons under it, or returns empty when
     * there is none to decide: the caller answers that with a fixed sentence and no provider call.
     *
     * <p>The word travels as the athlete's message, in their language from the bundle - the same one
     * the button shows - because {@link CoachOperations#confirmPendingChange} checks it again under the
     * conversation's lock: a context without the word answers {@code explicit_confirmation_required},
     * and nothing would ever be applied (taglio 7, critica del server E1).
     *
     * <p>A proposal found alive here and closed under the lock is empty too, like one never found. The
     * check above reads without the lock: two taps on «Sì» without the script, 150 ms apart, both see
     * it alive, the first applies it, and the second found it gone and wrote «Non ho potuto applicare
     * la proposta. Chiedimi di prepararla di nuovo.» into the thread for good - under a proposal that
     * had just been applied, inviting a second paid request for it (verifica del server, D1, 27/09).
     */
    public Optional<ResolvedAction> decide(UUID userId, UUID conversationId, String tap) {
        return decide(userId, conversationId, tap, true);
    }

    /**
     * Il numero di un dolore toccato sulla home o nella pagina «Dolori e infortuni», sulla domanda che lo stesso tocco ha
     * appena messo in attesa ({@link #askNewPain}). Come {@link #decide}, ma senza chiedersi se il
     * coach ha detto altro dopo la domanda: la domanda l'ha fatta la pagina, non la chat, e nella conversazione non c'è -
     * l'ultima frase del coach è sempre un'altra. Con quel controllo, il 14/10, «È passato» del polpaccio dopo il numero
     * del ginocchio rispondeva «È ancora aperta questa proposta» e non chiudeva niente.
     */
    public Optional<ResolvedAction> answerFromPage(UUID userId, UUID conversationId, String tap) {
        return decide(userId, conversationId, tap, false);
    }

    private Optional<ResolvedAction> decide(UUID userId, UUID conversationId, String tap, boolean askedInTheChat) {
        Optional<CoachPendingActions.Pending> live = conversationId == null ? Optional.empty()
                : pending.current(userId, conversationId, Instant.now());
        if (live.isEmpty()) {
            return Optional.empty();
        }
        // Un bottone di una pagina rimasta aperta, dopo che il coach ha detto altro: la proposta si ripete (13/10). Solo
        // per una domanda fatta in chat: quella della home non c'è nella conversazione (answerFromPage).
        if (askedInTheChat && pending.spokenSince(userId, conversationId, live.get())) {
            return Optional.of(restated(userId, live.get()));
        }
        // La carta di quello che il tocco fa, scritta adesso: dopo, le sedute sono già cambiate (08/12, «Annulla»).
        String card = doneCardOf(userId, live.get());
        Map<String, Object> result;
        if (TAP_DROP.equals(tap) || TAP_REDUCE.equals(tap)) {
            result = operations.choosePain(userId, conversationId, TAP_DROP.equals(tap));
        } else if (TAP_ATTACH.equals(tap) || TAP_NEW.equals(tap)) {
            result = operations.chooseWorkout(userId, conversationId, TAP_ATTACH.equals(tap));
        } else if (TAP_BETTER.equals(tap) || TAP_WORSE.equals(tap) || TAP_GONE.equals(tap)) {
            result = operations.answerPainCheck(userId, conversationId, TAP_GONE.equals(tap) ? CoachOperations.PainCheck.GONE
                    : TAP_WORSE.equals(tap) ? CoachOperations.PainCheck.WORSE : CoachOperations.PainCheck.BETTER);
        } else if (TAP_YES.equals(tap) || TAP_NO.equals(tap)) {
            if (TAP_YES.equals(tap) && answeredWithButtons(live.get())) {
                // Un «Sì» di una pagina rimasta aperta, sotto una domanda che vuole un numero o una strada.
                return Optional.empty();
            }
            ToolContext context = new ToolContext(Map.of(
                    CoachTools.USER_ID_KEY, userId,
                    CoachOperations.CONVERSATION_ID_KEY, conversationId,
                    CoachTools.USER_MESSAGE_KEY, wordFor(userId, tap)));
            result = TAP_YES.equals(tap)
                    ? confirmed(userId, context)
                    : operations.cancelPendingChange(context);
        } else {
            result = operations.ratePain(userId, conversationId, Integer.parseInt(tap));
        }
        if (closedMeanwhile(result)) {
            return Optional.empty();
        }
        return Optional.of(withWhatWasDone(replyFor(userId, result), card, result));
    }

    /** Un dolore nuovo dalla pagina «Dolori e infortuni»: la domanda del numero in attesa ({@link CoachOperations#askNew}). */
    public Optional<CoachOperations.AskedAgain> askNewPain(UUID userId, UUID conversationId,
            app.myono.model.BodyArea area, app.myono.model.BodyArea.Side side) {
        return operations.askNew(userId, conversationId, area, side);
    }

    /** Al settimo giorno, dalla home: la proposta dell'infortunio ({@link CoachOperations#proposeInjuryFromPain}). */
    public Optional<String> proposeInjuryFromPain(UUID userId, UUID conversationId, app.myono.model.BodyArea area,
            app.myono.model.BodyArea.Side side) {
        return operations.proposeInjuryFromPain(userId, conversationId, area, side);
    }

    /**
     * Le sedute aggiunte dopo un dolore, dalla home: la proposta e le due righe
     * ({@link CoachOperations#proposeAddedSessions}).
     */
    public Optional<CoachOperations.HomeTurn> proposeAddedSessions(UUID userId, UUID conversationId,
            app.myono.model.BodyArea area, app.myono.model.BodyArea.Side side) {
        return operations.proposeAddedSessions(userId, conversationId, area, side);
    }

    /** Il numero di un dolore toccato sulla home, che resta sulla home ({@link CoachOperations#recordPainNumber}). */
    public Optional<CoachOperations.PainNumber> recordPainNumber(UUID userId, app.myono.model.BodyArea area,
            app.myono.model.BodyArea.Side side, int rating) {
        return operations.recordPainNumber(userId, area, side, rating);
    }

    /** La X di un dolore in «Dolori e infortuni», con le sedute che tornano ({@link CoachOperations#forgetPain}). */
    public Optional<CoachOperations.SessionsBack> forgetPain(UUID userId, app.myono.model.BodyArea area,
            app.myono.model.BodyArea.Side side) {
        return operations.forgetPain(userId, area, side);
    }

    /**
     * Le sedute che un messaggio della giornata consiglia di annullare, proposte con la loro carta (27/11,
     * {@link CoachOperations#proposeCancelsFromTheDay}): la domanda con il riepilogo, che il server scrive sotto il messaggio,
     * o vuoto quando nessuna seduta si può proporre.
     */
    public Optional<String> proposeCancelsFromTheDay(UUID userId, UUID conversationId, List<UUID> sessionIds) {
        return operations.proposeCancelsFromTheDay(userId, conversationId, sessionIds)
                .map(proposal -> confirmationPrompt(userId, proposal));
    }

    /** Il quadro dei dolori detti sulla home, con la proposta se ce n'è una ({@link CoachOperations#painRound}). */
    public CoachOperations.HomeTurn painRound(UUID userId, UUID conversationId,
            List<CoachOperations.PainNumber> answers) {
        return operations.painRound(userId, conversationId, answers);
    }

    /** I DOMS dalla home: la proposta e le due righe ({@link CoachOperations#proposeDoms}). */
    public Optional<CoachOperations.HomeTurn> proposeDoms(UUID userId, UUID conversationId) {
        return operations.proposeDoms(userId, conversationId);
    }

    /** La riga dell'atleta per il bottone del settimo giorno: «Segnalo fra gli infortuni: ginocchio, lato destro.» */
    public String injuryWord(UUID userId, app.myono.model.BodyArea area, app.myono.model.BodyArea.Side side) {
        return message(userId, "pain.home.injury",
                PainAdaptation.label(messages, area, side, language.of(userId).toLocale()));
    }

    /** La riga dell'atleta per un numero dato sulla home: «Ginocchio, lato destro: 6 su 10.», o «è passato». */
    public String painWord(UUID userId, String where, int rating) {
        return rating == 0 ? message(userId, "pain.home.passed", where)
                : message(userId, "pain.home.rated", where, rating);
    }

    /** Una domanda a cui si risponde con un numero o con una delle due strade, non con un «sì». */
    private static boolean answeredWithButtons(CoachPendingActions.Pending live) {
        return live.asksARating() || live.offersTwoWays() || live.offersAWorkoutChoice() || live.checksAPain();
    }

    /**
     * Il valore di un bottone sotto una proposta, o null quando non è uno dei nostri: Sì, No, le due strade di un
     * dolore, le due di un allenamento da una foto, o un numero da 0 a 10. Un valore scritto a mano nel modulo non è un
     * tocco.
     */
    public static String tapOf(String decision) {
        if (decision == null) {
            return null;
        }
        return switch (decision) {
            case TAP_YES, TAP_NO, TAP_DROP, TAP_REDUCE, TAP_ATTACH, TAP_NEW, TAP_BETTER, TAP_WORSE, TAP_GONE -> decision;
            default -> decision.matches("10|[0-9]") ? decision : null;
        };
    }


    /**
     * Il sì, applicato: {@link CoachOperations#confirmPendingChange} sotto il lucchetto, e dopo il suo commit la scrittura
     * che chiama il fornitore, quando la proposta ne ha una (04/11, la nota riscritta: {@link CoachOperations#writeAfterTheYes}).
     */
    private Map<String, Object> confirmed(UUID userId, ToolContext context) {
        Map<String, Object> result = operations.confirmPendingChange(context);
        return result != null && CoachOperations.AFTER_THE_YES.equals(result.get("status"))
                ? operations.writeAfterTheYes(userId, result) : result;
    }

    /** The proposal was closed between the unlocked check and the lock: another request decided it. */
    private static boolean closedMeanwhile(Map<String, Object> result) {
        return "no_live_proposal".equals(result.get("reason"))
                || "nothing_to_cancel".equals(result.get("status"));
    }

    /**
     * What the button says, in the athlete's language, and the turn written for it: «Sì», «No», «Toglile»,
     * «Riducile», «Aggiungili a quello», «È un altro allenamento», or the number itself.
     */
    public String wordFor(UUID userId, String tap) {
        return switch (tap) {
            case TAP_YES -> message(userId, "chat.action.confirmYes");
            case TAP_NO -> message(userId, "chat.action.confirmNo");
            case TAP_DROP -> message(userId, "chat.action.painDrop");
            case TAP_REDUCE -> message(userId, "chat.action.painReduce");
            case TAP_ATTACH -> message(userId, "chat.action.workoutAttach");
            case TAP_NEW -> message(userId, "chat.action.workoutNew");
            case TAP_BETTER -> message(userId, "chat.action.checkBetter");
            case TAP_WORSE -> message(userId, "chat.action.checkWorse");
            case TAP_GONE -> message(userId, "chat.action.checkGone");
            default -> tap;
        };
    }

    /** The live proposal, used to guarantee that its exact summary is the first-turn reply. */
    public Optional<CoachPendingActions.Pending> current(UUID userId, UUID conversationId) {
        return conversationId == null ? Optional.empty()
                : pending.current(userId, conversationId, Instant.now());
    }

    /** Quante sedute cambia la proposta di questo dolore, o 0 ({@link CoachOperations#sessionsProposedFor}). */
    public int sessionsProposedFor(CoachPendingActions.Pending proposal, app.myono.model.BodyArea area,
            app.myono.model.BodyArea.Side side) {
        return operations.sessionsProposedFor(proposal, area, side);
    }

    /**
     * La settimana che la proposta disegna sotto di sé, con le frecce di «Riorganizza» (F6 di DA-FARE §49, 31/10): solo per
     * una proposta che sposta sedute dentro una settimana.
     */
    public Optional<app.myono.dto.AdaptedWeek> weekOf(UUID userId, CoachPendingActions.Pending proposal) {
        return operations.weekOf(userId, proposal, language.of(userId).toLocale());
    }

    /**
     * La carta della proposta in chat, come la vetrina (16/11): le sedute toccate in righe, le linee della settimana quando si
     * spostano, il collegamento alla sezione; dentro al messaggio che la porta ({@code html}, com'è disegnato), al posto del
     * primo paragrafo del riepilogo. Vuota per le proposte che non toccano sedute né date, e per una carta che non si
     * disegna: resta la frase.
     */
    public Optional<app.myono.dto.ProposalCard> cardOf(UUID userId, CoachPendingActions.Pending proposal, String html) {
        java.util.Locale locale = language.of(userId).toLocale();
        try {
            return cards.of(userId, proposal, locale).map(card -> cards.placed(card, html, proposal, locale));
        } catch (RuntimeException failed) {
            // La carta è un modo di disegnare una frase che c'è già: un suo errore lascia la frase, e non fa della chat un 500
            // (revisione del 16/11). Nel registro il tipo della proposta e la classe dell'errore, niente dell'atleta.
            log.warn("Proposal card not drawn for {}: {}", proposal.type(), failed.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    /** A deterministic, localised first-turn response: exact summary, then one clear question. */
    public String confirmationPrompt(UUID userId, CoachPendingActions.Pending proposal) {
        // La domanda del dolore è già una domanda, e non chiede «Confermi?»; il dubbio di una foto nemmeno.
        return proposal.asksARating() || proposal.offersAWorkoutChoice() || proposal.checksAPain() ? proposal.summary()
                : message(userId, "chat.action.confirmation", proposal.summary());
    }

    /**
     * Se un sì o un no varrebbe per questa proposta: solo se l'ultima cosa che il coach ha detto è lei
     * ({@link CoachPendingActions#spokenSince}). La chat mette i bottoni sotto solo allora.
     */
    public boolean answerable(UUID userId, UUID conversationId, CoachPendingActions.Pending proposal) {
        return !pending.spokenSince(userId, conversationId, proposal);
    }

    /** La proposta ancora aperta, ripetuta con la sua domanda: il prossimo sì o no vale per lei. */
    private ResolvedAction restated(UUID userId, CoachPendingActions.Pending proposal) {
        return new ResolvedAction(message(userId, "chat.action.stillOpen") + "\n\n" + confirmationPrompt(userId, proposal),
                List.of());
    }

    /**
     * Chiude la proposta aperta a cui il messaggio di adesso non risponde (09/11). Luca, con la chat davanti: il coach
     * chiedeva «Confermi?» per annullare la corsa di domani, lui ha scritto «Sposta la palestra a domani e annulla corsa di
     * domani», e il coach ha risposto che non poteva preparare la modifica perché era «ancora in sospeso la proposta di
     * annullare la corsa» - <i>«Le richieste di intervento ignorate se appare una nuova richiesta in chat devono chiuderli
     * automaticamente ed eventualmente richiederlo»</i>. Un messaggio che arriva qui non era un sì, un no, un numero o una
     * delle strade ({@link #resolve} l'avrebbe preso), quindi la proposta è stata lasciata: si chiude, e il modello, che ha
     * davanti la conversazione, la propone di nuovo se il messaggio la chiede ancora - con le cose nuove, in un pacchetto.
     * Si chiude prima del giro del modello: è nel giro in cui nasce la prima proposta che il server scrive il riepilogo con
     * la domanda, e una proposta vecchia ancora viva lo farebbe saltare.
     *
     * @return se c'era una proposta da chiudere
     */
    public boolean letGoOfTheIgnored(UUID userId, UUID conversationId) {
        if (conversationId == null || pending.current(userId, conversationId, Instant.now()).isEmpty()) {
            return false;
        }
        pending.clear(userId, conversationId);
        return true;
    }

    /** Removes a proposal created by a provider turn whose output had to be rejected. */
    public void clear(UUID userId, UUID conversationId) {
        if (conversationId != null) {
            pending.clear(userId, conversationId);
        }
    }

    private ResolvedAction replyFor(UUID userId, Map<String, Object> result) {
        String status = String.valueOf(result.get("status"));
        if ("rated".equals(status)) {
            return new ResolvedAction(String.valueOf(result.get("reply")), List.of());
        }
        if ("cancelled".equals(status)) {
            return new ResolvedAction(message(userId, "chat.action.cancelled"), List.of());
        }
        if ("already_recorded".equals(result.get("reason"))) {
            // Un dispositivo è arrivato fra la domanda e il «sì»: vince lui (10/10), e lo si dice.
            return new ResolvedAction(message(userId, "chat.action.workoutAlreadyRecorded"), List.of(AppSection.HISTORY));
        }
        if (!"applied".equals(status) && result.get("step") != null) {
            // Un pacchetto (09/11): non si è applicato niente, e si dice quale proposta l'ha fermato.
            return new ResolvedAction(message(userId, "chat.action.togetherNotApplied", result.get("step")), List.of());
        }
        if (!"applied".equals(status)) {
            return new ResolvedAction(message(userId, "chat.action.notApplied"), List.of());
        }

        String action = String.valueOf(result.get("action"));
        return switch (action) {
            // Più azioni con un sì (09/11): «Fatto, tutte e 2:» e i riepiloghi.
            case "actions_together" -> new ResolvedAction(message(userId, "chat.action.togetherApplied",
                    result.get("count"), result.get("summary")), List.of());
            case "goals_updated" -> new ResolvedAction(
                    message(userId, "chat.action.goalsApplied"), List.of(AppSection.GOALS));
            case "gym_plans_created" -> new ResolvedAction(
                    message(userId, "chat.action.gymApplied"), List.of(AppSection.GYM_PLANS));
            case "workout_saved" -> new ResolvedAction(
                    message(userId, "chat.action.workoutSaved"), List.of(AppSection.HISTORY));
            case "workout_attached" -> new ResolvedAction(
                    message(userId, "chat.action.workoutAttached"), List.of(AppSection.HISTORY));
            // 04/11 (DA-FARE §54): quello che l'atleta faceva a mano, con il link alla pagina dove si vede.
            case "pain_forgotten" -> new ResolvedAction(message(userId, "chat.action.painGoneApplied")
                    + String.valueOf(result.getOrDefault("back", "")), List.of());
            case "injury_healed" -> new ResolvedAction(message(userId, "chat.action.injuryHealedApplied"), List.of());
            case "note_rewritten" -> new ResolvedAction(
                    message(userId, "chat.action.noteRewritten"), List.of(AppSection.NOTES));
            case "race_result_recorded" -> new ResolvedAction(
                    message(userId, "chat.action.raceResultApplied"), List.of());
            case "weight_recorded" -> new ResolvedAction(
                    message(userId, "chat.action.weightApplied"), List.of(AppSection.WEIGHT));
            // Il secondo giro (04/11, CoachGestures).
            // Una data segnata o cambiata (04/11): sotto «Fatto» il bottone che apre il suo foglio, con ogni campo da
            // correggere; una tolta porta a «Gare, eventi e obiettivi».
            case "event_created", "event_changed" -> new ResolvedAction(message(userId, "event_created".equals(action)
                    ? "chat.action.eventCreated" : "chat.action.eventChanged"), THE_WEEK,
                    result.get("eventId") instanceof UUID id ? id : null);
            case "event_removed" -> new ResolvedAction(
                    message(userId, "chat.action.eventRemoved"), withTheWeek(AppSection.DATES));
            // Dei test sostituiti con le sedute normali (07/11): il calendario, dove si vedono.
            case "tests_replaced" -> new ResolvedAction(
                    message(userId, "chat.action.testsReplaced"), withTheWeek(AppSection.SCHEDULED));
            case "session_reopened" -> new ResolvedAction(
                    message(userId, "chat.action.sessionReopened"), withTheWeek(AppSection.SCHEDULED));
            case "session_updated" -> new ResolvedAction(
                    message(userId, "chat.action.sessionUpdated"), withTheWeek(AppSection.SCHEDULED));
            // Le sedute spostate, tolte, aggiunte o alleggerite (13/11): «Fatto», e la settimana dove vederle.
            case "session_moved", "session_cancelled", "session_added", "load_changed", "week_rearranged", "week_restored"
                    -> new ResolvedAction(
                    message(userId, "chat.action.applied"), THE_WEEK);
            case "plan_pause" -> new ResolvedAction(message(userId, "chat.action.planPaused"), THE_WEEK);
            case "plan_resume" -> new ResolvedAction(message(userId, "chat.action.planResumed"), THE_WEEK);
            case "plan_close" -> new ResolvedAction(message(userId, "chat.action.planClosed"), THE_WEEK);
            // In che settimana è andato (15/11): «Adesso conta nella tua settimana» era falso per un giorno della settimana
            // prima. Una frase per caso.
            case "manual_workout_saved" -> new ResolvedAction(
                    message(userId, "chat.action.manualWorkoutSaved"), List.of(AppSection.HISTORY));
            case "manual_workout_saved_last_week" -> new ResolvedAction(
                    message(userId, "chat.action.manualWorkoutSaved.lastWeek"), List.of(AppSection.HISTORY));
            case "exercise_added", "exercise_replaced", "exercise_removed" -> new ResolvedAction(
                    message(userId, "chat.action.exerciseChanged"), List.of(AppSection.GYM_PLANS));
            default -> new ResolvedAction(
                    message(userId, "chat.action.applied"), List.of());
        };
    }

    /**
     * Sotto ogni «sì» che cambia il calendario, la settimana della Home e «Riorganizza la settimana» (13/11, Luca: «quando un
     * utente approva una modifica deve fornirgli il link alla sezione della settimana e quello a riorganizzazione così vede
     * utente e nel caso modifica»).
     */
    private static final List<AppSection> THE_WEEK = List.of(AppSection.THIS_WEEK, AppSection.REPLAN);

    /** Una pagina della risposta, e poi la settimana e «Riorganizza». */
    private static List<AppSection> withTheWeek(AppSection first) {
        return List.of(first, AppSection.THIS_WEEK, AppSection.REPLAN);
    }

    private String message(UUID userId, String key, Object... arguments) {
        return messages.getMessage(key, arguments, language.of(userId).toLocale());
    }

    /**
     * Text stored as the assistant reply and server-owned destinations drawn directly below it; and since 08/12 the card of
     * what it did and how to undo it, when there is one ({@link CoachUndo}).
     */
    public record ResolvedAction(String markdown, List<AppSection> sections, UUID eventToEdit, String doneCard,
            String undo) {

        public ResolvedAction {
            markdown = markdown == null ? "" : markdown;
            sections = sections == null ? List.of() : List.copyOf(sections);
        }

        public ResolvedAction(String markdown, List<AppSection> sections, UUID eventToEdit) {
            this(markdown, sections, eventToEdit, null, null);
        }

        /** Senza una data da correggere: tutte le risposte tranne quelle di una data segnata o cambiata. */
        public ResolvedAction(String markdown, List<AppSection> sections) {
            this(markdown, sections, null);
        }

        /** La stessa risposta, con la carta di quello che ha fatto e «Annulla» (08/12). */
        ResolvedAction withWhatWasDone(String card, String inverse) {
            return new ResolvedAction(markdown, sections, eventToEdit, card, inverse);
        }
    }
}
