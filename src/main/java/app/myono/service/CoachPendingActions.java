package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.model.ChatConversation;
import app.myono.model.ChatMessage;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Durable proposal state for operational coach tools.
 *
 * <p>One pending action per conversation is intentional: "sì" can only refer to one exact thing.
 * Proposals are never silently replaced while they are the visible question; the athlete confirms or cancels that one
 * first. <b>Una proposta che il coach ha lasciato indietro invece cede il posto</b> (09/11, {@link #passedOver}): dopo
 * un'altra risposta del coach la chat non le mette più i bottoni, e lasciata viva fermava ogni proposta nuova per 24 ore
 * - «risulta ancora in sospeso una proposta precedente», su una proposta che Luca non vedeva e non poteva chiudere.
 *
 * <p><b>E più proposte dello stesso giro del modello sono un pacchetto</b> (09/11, Luca: <i>«Deve poter eseguire doppie
 * azioni assieme»</i>): {@link #TOGETHER}, con i riepiloghi numerati e un sì solo, che le applica tutte o nessuna
 * ({@code CoachOperations.confirmPendingChange}). Il sì vale ancora per una cosa sola: il pacchetto.
 */
@Service
public class CoachPendingActions {

    static final Duration LIFETIME = Duration.ofHours(24);

    /** Il tipo di un pacchetto di proposte dello stesso giro, confermate con un sì (09/11). */
    public static final String TOGETHER = "ACTIONS_TOGETHER";

    /** Quante proposte al più in un pacchetto: oltre, un riepilogo non si legge più prima di dire sì. */
    static final int MOST_TOGETHER = 5;

    /**
     * Le proposte che non entrano in un pacchetto, né come prima né come seconda: quelle che chiedono una risposta loro
     * (il numero di un dolore, le due strade, l'allenamento di una foto e la sua lettura), la settimana riorganizzata, che
     * si disegna con le sue frecce e ha il suo annulla, e la nota riscritta, che scrive dopo il commit.
     */
    private static final Set<String> ALONE = Set.of(CoachOperations.PAIN_RATE, CoachOperations.PAIN_CHOICE,
            CoachOperations.PAIN_CHECK,
            CoachOperations.WORKOUT_PHOTO, CoachOperations.WORKOUT_PHOTO_CHOICE, CoachOperations.WEEK_REARRANGE,
            CoachOperations.NOTE_REWRITE);

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Una proposta dentro a un pacchetto: il suo tipo, il suo contenuto e il suo riepilogo, come se fosse sola. */
    public record Part(String type, String payload, String summary) {
    }

    private final ChatRepository conversations;
    private final ChatMessageRepository messages;

    public CoachPendingActions(ChatRepository conversations, ChatMessageRepository messages) {
        this.conversations = conversations;
        this.messages = messages;
    }

    /**
     * Se il coach ha detto altro dopo la proposta: l'ultima cosa che ha scritto non la contiene (13/10).
     *
     * <p>Ogni domanda che il server scrive su una proposta porta il suo riepilogo intero (il «Confermi?», la lettura di
     * una foto con la domanda sotto, «quanto fa male?», «prima c'è da chiudere la proposta ancora aperta»). Una risposta
     * del modello scritta dopo no, e un sì o un no detto lì risponde a lei: con una proposta aperta il coach aveva
     * chiesto «Vuoi che lasciamo la seduta com'è, senza sostituirla?», Luca aveva risposto «No», e il server aveva
     * annullato la proposta - il contrario di quello che voleva. Senza un messaggio del coach fra gli ultimi letti,
     * niente da dire: falso, e vale com'era.
     */
    @Transactional(readOnly = true)
    public boolean spokenSince(UUID userId, UUID conversationId, Pending proposal) {
        if (proposal == null || proposal.summary() == null || proposal.summary().isBlank()) {
            return false;
        }
        return messages.findByConversationIdAndUserIdOrderByCreatedAtDesc(conversationId, userId,
                        PageRequest.of(0, LOOK_BACK)).stream()
                .filter(said -> said.getRole() == ChatMessage.Role.ASSISTANT)
                .findFirst()
                .map(last -> last.getContent() == null || !last.getContent().contains(proposal.summary()))
                .orElse(false);
    }

    /**
     * Se il coach ha lasciato indietro la proposta: ha scritto dopo di lei, e l'ultima cosa che ha scritto non la contiene
     * (09/11). È {@link #spokenSince} con una condizione in più, il tempo: due proposte nello stesso giro del modello hanno
     * dietro l'ultima risposta del giro prima, che non contiene nemmeno la prima - ma la prima non è stata ancora detta, e la
     * seconda non deve prenderle il posto. Una proposta passata così non ha più i bottoni sotto, e non si può più né
     * confermare né chiudere: la proposta nuova la sostituisce.
     */
    boolean passedOver(UUID userId, UUID conversationId, Pending proposal) {
        if (proposal == null || proposal.summary() == null || proposal.summary().isBlank() || proposal.createdAt() == null) {
            return false;
        }
        return lastCoachWord(userId, conversationId)
                .map(last -> last.getCreatedAt() != null && last.getCreatedAt().isAfter(proposal.createdAt())
                        && (last.getContent() == null || !last.getContent().contains(proposal.summary())))
                .orElse(false);
    }

    /**
     * Se la proposta non è ancora stata detta: il coach non ha scritto niente dopo di lei. È il giro del modello in cui è
     * nata - o la domanda del server che arriva subito dopo - e una proposta nuova in questo momento le si aggiunge.
     */
    boolean unsaid(UUID userId, UUID conversationId, Pending proposal) {
        if (proposal == null || proposal.createdAt() == null) {
            return false;
        }
        return lastCoachWord(userId, conversationId)
                .map(last -> last.getCreatedAt() == null || !last.getCreatedAt().isAfter(proposal.createdAt()))
                .orElse(true);
    }

    private Optional<ChatMessage> lastCoachWord(UUID userId, UUID conversationId) {
        return messages.findByConversationIdAndUserIdOrderByCreatedAtDesc(conversationId, userId,
                        PageRequest.of(0, LOOK_BACK)).stream()
                .filter(said -> said.getRole() == ChatMessage.Role.ASSISTANT)
                .findFirst();
    }

    /**
     * La proposta di quel tipo ancora scritta sulla conversazione e rimasta senza risposta: lasciata indietro dal coach
     * ({@link #passedOver}) o scaduta. Vuoto se la conversazione ne tiene un'altra, nessuna, o una ancora davanti
     * all'atleta. Per chi deve richiederla (16/11, «com'è adesso?»: la carta lasciata indietro torna il giorno dopo).
     */
    @Transactional(readOnly = true)
    public Optional<Pending> unanswered(UUID userId, UUID conversationId, String type, Instant now) {
        return conversations.findByIdAndUserId(conversationId, userId)
                .filter(conversation -> type.equals(conversation.getPendingActionType()))
                .map(conversation -> conversation.hasActivePendingAction(now, LIFETIME)
                        ? (passedOver(userId, conversationId, Pending.of(conversation)) ? Pending.of(conversation) : null)
                        : Pending.of(conversation));
    }

    /**
     * Se l'atleta ha davanti una proposta nata da poco - da meno di {@code within} - ancora viva e non lasciata indietro
     * (08/12, {@code CoachNudgeRound}): è in chat, a metà di una decisione. Un messaggio scritto adesso la lascerebbe indietro, e
     * il suo «Sì» risponderebbe «è ancora aperta»; una carta del dolore la sostituirebbe.
     */
    @Transactional(readOnly = true)
    public boolean awaitsAnAnswer(UUID userId, Instant now, Duration within) {
        Optional<ChatConversation> found = conversations.findMostRecent(userId);
        if (found.isEmpty() || !found.get().hasActivePendingAction(now, LIFETIME)) {
            return false;
        }
        Pending proposal = Pending.of(found.get());
        if (proposal.createdAt() == null || !proposal.createdAt().isAfter(now.minus(within))) {
            return false;
        }
        return !passedOver(userId, found.get().getId(), proposal);
    }

    /** Quanti messaggi si leggono per trovare l'ultimo del coach: il suo, e la domanda dell'atleta prima. */
    private static final int LOOK_BACK = 4;

    @Transactional(readOnly = true)
    public Optional<Pending> current(UUID userId, UUID conversationId, Instant now) {
        return conversations.findByIdAndUserId(conversationId, userId)
                .filter(conversation -> conversation.hasActivePendingAction(now, LIFETIME))
                .map(Pending::of);
    }

    /**
     * Stores the proposal unless another live one is already visible in this thread. One the coach has passed over
     * ({@link #passedOver}) is not visible any more, and gives way.
     *
     * <p>The row lock closes the race between two tool calls in the same model turn.
     */
    @Transactional
    public Proposed propose(UUID userId, UUID conversationId, String type, String payload,
            String summary, Instant now) {
        return propose(userId, conversationId, type, payload, summary, now, part -> false);
    }

    /**
     * La stessa, per una proposta che ne rende superflue altre dello stesso giro (14/11): le parti non ancora dette che
     * {@code superseded} riconosce escono dal pacchetto mentre lei entra. Luca aveva davanti tre passi - spostare il test
     * dei 5 km sul giorno della soglia («il test prende il posto della seduta, che si toglie dal calendario»), annullare la
     * soglia, aggiungere una corsa da 5 km - e al «Sì» <i>«Non ho applicato niente»</i>: il primo toglieva la seduta che il
     * secondo cercava. Il pacchetto dice solo i passi veri, così «tutti o nessuno» resta la garanzia contro una proposta
     * scaduta e non inciampa in una proposta scritta due volte. Chi sa quali parti sono superflue è chi propone: qui si
     * tolgono soltanto. Una proposta già detta non si tocca: l'atleta l'ha letta così.
     */
    @Transactional
    public Proposed propose(UUID userId, UUID conversationId, String type, String payload,
            String summary, Instant now, Predicate<Part> superseded) {
        return propose(userId, conversationId, type, payload, summary, now, superseded, false);
    }

    /**
     * La stessa, per una modifica che l'atleta ha chiesto con parole sue (08/12, {@code asked}): sola, si fa alla fine del
     * turno con «Annulla» sotto ({@link CoachActionTurns#doWhatWasAsked}); dentro a un pacchetto di più passi torna a chiedere
     * «Confermo», come tutto quello che cambia più cose insieme.
     */
    @Transactional
    public Proposed propose(UUID userId, UUID conversationId, String type, String payload,
            String summary, Instant now, Predicate<Part> superseded, boolean asked) {
        ChatConversation conversation = conversations.lockByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Coach action executed outside its athlete conversation"));
        if (conversation.hasActivePendingAction(now, LIFETIME)) {
            Pending live = Pending.of(conversation);
            if (unsaid(userId, conversationId, live) && !ALONE.contains(live.type()) && !ALONE.contains(type)) {
                return together(conversation, live, new Part(type, payload, summary), superseded);
            }
            if (!passedOver(userId, conversationId, live)) {
                return new Proposed(false, live);
            }
        }
        conversation.clearPendingAction();
        conversation.proposeAction(type, payload, summary, now);
        if (asked) {
            conversation.markPendingActionAsked();
        }
        return new Proposed(true, Pending.of(conversation));
    }

    /**
     * La proposta nuova aggiunta a quella non ancora detta: un pacchetto, con i riepiloghi numerati e il momento della
     * prima. La stessa proposta chiamata due volte resta una; oltre {@link #MOST_TOGETHER} la nuova aspetta. Le parti che
     * la nuova rende superflue ({@code superseded}) escono prima che lei entri, e se resta sola è una proposta sola, senza
     * numeri.
     */
    private Proposed together(ChatConversation conversation, Pending live, Part added, Predicate<Part> superseded) {
        List<Part> before = partsOf(live);
        List<Part> parts = new ArrayList<>(before.stream().filter(superseded.negate()).toList());
        boolean again = parts.stream().anyMatch(part -> part.type().equals(added.type())
                && part.payload().equals(added.payload()));
        if (again && parts.size() == before.size()) {
            return new Proposed(true, live);
        }
        if (!again && parts.size() >= MOST_TOGETHER) {
            return new Proposed(false, live);
        }
        if (!again) {
            parts.add(added);
        }
        conversation.clearPendingAction();
        if (parts.size() == 1) {
            Part only = parts.get(0);
            conversation.proposeAction(only.type(), only.payload(), only.summary(), live.createdAt());
            return new Proposed(true, Pending.of(conversation));
        }
        StringBuilder summary = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            summary.append(i == 0 ? "" : "\n").append(i + 1).append(". ").append(parts.get(i).summary());
        }
        conversation.proposeAction(TOGETHER, JSON.writeValueAsString(parts), summary.toString(), live.createdAt());
        return new Proposed(true, Pending.of(conversation));
    }

    /**
     * Le parti della proposta di questo stesso giro del modello: quella in attesa non ancora detta, da sola o in un
     * pacchetto. Una proposta di un giro prima non conta: l'atleta non l'ha confermata, e niente di quello che farebbe è
     * successo. Serve a chi propone per vedere cosa lo stesso giro ha già chiesto - una seduta annullata che libera un
     * giorno (09/11), un test spostato che toglie già una seduta (14/11).
     */
    @Transactional(readOnly = true)
    public List<Part> unsaidParts(UUID userId, UUID conversationId) {
        if (conversationId == null) {
            return List.of();
        }
        Optional<Pending> live = current(userId, conversationId, Instant.now());
        return live.isEmpty() || !unsaid(userId, conversationId, live.get()) ? List.of() : partsOf(live.get());
    }

    /** Le proposte di un pacchetto, nell'ordine in cui sono nate; una proposta sola è un pacchetto di una. */
    public static List<Part> partsOf(Pending proposal) {
        if (!TOGETHER.equals(proposal.type())) {
            return List.of(new Part(proposal.type(), proposal.payload(), proposal.summary()));
        }
        return partsOf(proposal.payload());
    }

    /** Le proposte scritte nel contenuto di un pacchetto. */
    static List<Part> partsOf(String payload) {
        return JSON.readValue(payload, new TypeReference<List<Part>>() { });
    }

    /**
     * Clears a proposal that must not remain confirmable, such as one produced during a provider
     * turn whose final answer was rejected before the athlete could see its summary.
     */
    @Transactional
    public void clear(UUID userId, UUID conversationId) {
        conversations.lockByIdAndUserId(conversationId, userId)
                .ifPresent(ChatConversation::clearPendingAction);
    }

    /**
     * La proposta viva, con il suo tipo: da lui la chat sa quali bottoni mettere sotto (05/10, il dolore).
     */
    public record Pending(String type, String summary, Instant createdAt, String payload, boolean asked) {

        /** Proposta dall'app: chiede «Confermo» (08/12, {@link ChatConversation#isPendingActionAsked}). */
        public Pending(String type, String summary, Instant createdAt, String payload) {
            this(type, summary, createdAt, payload, false);
        }

        /** Senza il contenuto: quello che conta per i bottoni è il tipo. */
        public Pending(String type, String summary, Instant createdAt) {
            this(type, summary, createdAt, null);
        }

        static Pending of(ChatConversation conversation) {
            return new Pending(conversation.getPendingActionType(), conversation.getPendingActionSummary(),
                    conversation.getPendingActionCreatedAt(), conversation.getPendingActionPayload(),
                    conversation.isPendingActionAsked());
        }

        /** Una proposta che sposta sedute della settimana: sotto, le due file con le frecce. */
        public boolean movesSessions() {
            return CoachOperations.WEEK_REARRANGE.equals(type);
        }

        public Instant expiresAt() {
            return createdAt.plus(LIFETIME);
        }

        /** «Quanto fa male, da 0 a 10?»: sotto, le undici pillole e non Sì e No. */
        public boolean asksARating() {
            return CoachOperations.PAIN_RATE.equals(type);
        }

        /** «Com'è adesso?» su un dolore o un infortunio aperto: «Migliorato», «Peggiorato», «Passato» (16/11). */
        public boolean checksAPain() {
            return CoachOperations.PAIN_CHECK.equals(type);
        }

        /** Un dolore forte: «Toglile», «Riducile», «No». */
        public boolean offersTwoWays() {
            return CoachOperations.PAIN_CHOICE.equals(type);
        }

        /** Un allenamento da una foto con un dubbio: «Aggiungili a quello», «È un altro allenamento», «No» (10/10). */
        public boolean offersAWorkoutChoice() {
            return CoachOperations.WORKOUT_PHOTO_CHOICE.equals(type);
        }

        /**
         * Una proposta che arriva sotto la lettura del coach, e non al suo posto: un allenamento da una foto (10/10). La
         * lettura dello screen è quello che l'atleta ha chiesto, e la domanda in fondo dice lo stesso che cosa conferma.
         *
         * <p>E la domanda del numero di un dolore (16/10): un dolore detto dentro a una domanda - «correndo di mesopiede mi
         * si strina il polpaccio, di tallone sovraccarico il ginocchio» - perdeva la risposta, e dopo il numero arrivava
         * solo «Segnato». Luca, con accanto la risposta di un altro assistente: <i>«La vedi la differenza?»</i>. La scala
         * non conferma niente che la risposta possa confondere: è un numero da toccare.
         */
        public boolean keepsTheReading() {
            return CoachOperations.WORKOUT_PHOTO.equals(type) || CoachOperations.PAIN_RATE.equals(type)
                    || offersAWorkoutChoice() || checksAPain();
        }
    }

    public record Proposed(boolean stored, Pending pending) {
    }
}
