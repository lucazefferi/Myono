package app.myono.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.ProposalCard;
import app.myono.model.AppSection;
import app.myono.model.ChatConversation;
import app.myono.model.ChatMessage;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * «Annulla» sotto quello che il coach ha fatto in chat (08/12): rimette com'era, senza il modello, solo se è ancora come il
 * gesto l'ha lasciato.
 *
 * <p>Luca, con la cattura di un'altra app: <i>«le azioni richieste dall'utente vengono immediatamente eseguite con un bottone
 * per annullarle se non vanno bene, mentre le azioni [...] proposte dall'app invece chiedono conferma»</i>, e poi <i>«dev
 * essere tutto reversibile e annullabile sempre»</i>. Una modifica chiesta si fa alla fine del turno
 * ({@link CoachActionTurns#doWhatWasAsked}); una proposta dall'app chiede «Confermo». Tutte e due, fatte, hanno «Annulla».
 *
 * <p>L'inverso lo scrive chi applica, nel momento in cui applica ({@code CoachOperations.applied}): com'era la seduta prima,
 * e come il gesto l'ha lasciata. Sta sul messaggio «Fatto» ({@link ChatMessage#undo}) e non sulla conversazione come
 * proposta: un «sì» detto dopo a un'altra domanda lo applicherebbe (`src/main/java/app/myono/service/CLAUDE.md`, «l'inverso non è mai una proposta in
 * attesa»). Un bottone per messaggio, finché c'è l'inverso: anche dopo giorni, perché il controllo è sullo stato e non sul
 * tempo. Tutto o niente, come la settimana: un passo che non si può rimettere ferma tutti gli altri.
 *
 * <p>Una classe sua perché nessuna ha questa responsabilità: {@code CoachOperations} propone e applica, e annullare un
 * pacchetto vuol dire tornare indietro su gesti di tipi diversi.
 */
@Service
public class CoachUndo {

    private static final Logger log = LoggerFactory.getLogger(CoachUndo.class);

    /** La chiave dell'inverso nel risultato di un'applicazione ({@code CoachOperations.applied}). */
    public static final String RESULT_KEY = "undo";

    /** Una seduta spostata o saltata: rimessa com'era ({@link PlannedSessionService#putBack}). */
    static final String SESSION = "SESSION";
    /** Una seduta aggiunta: tolta ({@link PlannedSessionService#removeAdded}). */
    static final String SESSION_ADDED = "SESSION_ADDED";
    /** La settimana riorganizzata, o le due strade di un dolore: i passi dell'inverso, tutti o nessuno. */
    static final String WEEK = "WEEK";
    /** Un pacchetto di più passi: gli inversi delle parti, al contrario. */
    static final String TOGETHER = "TOGETHER";

    /**
     * Le modifiche che si fanno alla fine del turno quando le chiede l'atleta (08/12): una seduta spostata, tolta o aggiunta.
     * Il resto - una settimana intera, un piano, più passi insieme - chiede «Confermo» anche chiesto, e ha «Annulla» dopo
     * (decisione di Luca: «Fai 1 2 e 3»).
     */
    static final java.util.Set<String> DONE_WHEN_ASKED = java.util.Set.of(CoachOperations.WEEK_SESSION_EDIT);

    /** Come rimettere: il tipo e il suo contenuto, JSON del server. */
    public record Undo(String kind, String payload) {
    }

    /** Una seduta com'era, e come il gesto l'ha lasciata: si rimette solo se è ancora così. */
    public record SessionBack(PlannedSession.Before before, LocalDate expectedDay, PlannedStatus expectedStatus) {
    }

    /** Una seduta aggiunta, e il giorno su cui deve stare ancora per essere tolta. */
    public record Added(UUID sessionId, LocalDate day) {
    }

    /**
     * La carta di un «Fatto», scritta prima di applicare: le righe di com'era e come diventa, e dove vederlo. Senza la
     * settimana con le linee, che si disegna dallo stato di adesso.
     */
    public record DoneCard(String title, List<ProposalCard.Row> rows, AppSection link, String linkText) {

        public DoneCard {
            rows = rows == null ? null : Collections.unmodifiableList(new ArrayList<>(rows));
        }

        /** La carta da disegnare: tutta, senza paragrafi intorno. */
        public ProposalCard drawn() {
            return new ProposalCard(title, rows, null, link, linkText, "", "", false);
        }
    }

    /** Annullato, o perché no. */
    public enum Outcome {
        /** Rimesso com'era. */
        UNDONE,
        /** Non c'era niente da annullare: già annullato, o un messaggio senza «Annulla». */
        NOTHING,
        /** È cambiato dopo: non si tocca niente, e il bottone sparisce. */
        CHANGED,
        /** Rimetterlo vorrebbe dire scrivere su un giorno passato o su una seduta definitiva. */
        PAST
    }

    /** Un passo che non si rimette: la transazione torna indietro, anche sui passi già rimessi di un pacchetto. */
    static final class NotUndone extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final transient Outcome outcome;

        NotUndone(Outcome outcome) {
            super(outcome.name(), null, false, false);
            this.outcome = outcome;
        }

        Outcome outcome() {
            return outcome;
        }
    }

    private final ChatMessageRepository messages;
    private final ChatRepository conversations;
    private final PlannedSessionService planned;
    private final WeekRearrangementService rearrangements;
    private final AthleteClock clock;
    private final ObjectMapper json;

    public CoachUndo(ChatMessageRepository messages, ChatRepository conversations, PlannedSessionService planned,
            WeekRearrangementService rearrangements, AthleteClock clock, ObjectMapper json) {
        this.messages = messages;
        this.conversations = conversations;
        this.planned = planned;
        this.rearrangements = rearrangements;
        this.clock = clock;
        this.json = json;
    }

    // ---------- scrivere l'inverso, chi applica ----------

    static String sessionBack(ObjectMapper json, PlannedSession.Before before, LocalDate expectedDay,
            PlannedStatus expectedStatus) {
        return write(json, SESSION, new SessionBack(before, expectedDay, expectedStatus));
    }

    static String sessionAdded(ObjectMapper json, UUID sessionId, LocalDate day) {
        return sessionId == null ? null : write(json, SESSION_ADDED, new Added(sessionId, day));
    }

    /** L'inverso di una settimana, già scritto come {@code RearrangePayload} (quello che la conversazione tiene da V106). */
    static String week(ObjectMapper json, String inverse) {
        return inverse == null ? null : json.writeValueAsString(new Undo(WEEK, inverse));
    }

    static String together(ObjectMapper json, List<String> inverses) {
        return inverses.isEmpty() ? null : write(json, TOGETHER, inverses);
    }

    private static String write(ObjectMapper json, String kind, Object payload) {
        return json.writeValueAsString(new Undo(kind, json.writeValueAsString(payload)));
    }

    // ---------- annullare ----------

    /**
     * Rimette com'era quello che il messaggio ha fatto, tutto o niente, sotto il lucchetto della conversazione: due tocchi
     * insieme annullano una volta. Un passo che non si rimette fa tornare indietro tutto ({@link NotUndone}).
     *
     * @return {@link Outcome#UNDONE}, o {@link Outcome#NOTHING} quando non c'è niente da annullare
     * @throws NotUndone quando qualcosa è cambiato dopo: chi chiama toglie il bottone con {@link #forget}
     */
    @Transactional
    public Outcome undo(UUID userId, UUID conversationId, UUID messageId) {
        // Prima il lucchetto della conversazione, poi il messaggio: due tocchi insieme lo leggono uno dopo l'altro, e il
        // secondo lo trova già annullato.
        ChatConversation conversation = conversationId == null ? null
                : conversations.lockByIdAndUserId(conversationId, userId).orElse(null);
        ChatMessage message = conversation == null || messageId == null ? null
                : messages.findByIdAndUserId(messageId, userId)
                        .filter(found -> conversation.getId().equals(found.conversationId())).orElse(null);
        if (message == null || message.undo() == null) {
            return Outcome.NOTHING;
        }
        Undo undo;
        try {
            undo = json.readValue(message.undo(), Undo.class);
        } catch (JacksonException unreadable) {
            throw new NotUndone(Outcome.CHANGED);
        }
        apply(userId, conversation, undo);
        message.undone(Instant.now());
        messages.save(message);
        log.info("Coach change undone for user {}", userId);
        return Outcome.UNDONE;
    }

    /** Toglie il bottone a un «Fatto» che non si può più annullare (dopo un {@link NotUndone}). */
    @Transactional
    public void forget(UUID userId, UUID messageId) {
        messages.findByIdAndUserId(messageId, userId).ifPresent(message -> {
            message.noLongerUndoable();
            messages.save(message);
        });
    }

    private void apply(UUID userId, ChatConversation conversation, Undo undo) {
        try {
            switch (undo.kind() == null ? "" : undo.kind()) {
                case SESSION -> {
                    SessionBack back = json.readValue(undo.payload(), SessionBack.class);
                    refuseOn(planned.putBack(userId, back.before(), back.expectedDay(), back.expectedStatus()));
                }
                case SESSION_ADDED -> {
                    Added added = json.readValue(undo.payload(), Added.class);
                    refuseOn(planned.removeAdded(userId, added.sessionId(), added.day()));
                }
                case WEEK -> {
                    CoachOperations.RearrangePayload week =
                            json.readValue(undo.payload(), CoachOperations.RearrangePayload.class);
                    // Solo da oggi in avanti: un giorno passato non si riapre (06/10), come l'annulla proposto.
                    List<WeekRearrangementService.Step> steps =
                            WeekRearrangementService.fromToday(week.steps(), clock.today(userId));
                    if (steps.isEmpty()) {
                        throw new NotUndone(Outcome.PAST);
                    }
                    WeekRearrangementService.Applied applied = week.pain() == null
                            ? rearrangements.apply(userId, steps)
                            : rearrangements.apply(userId, steps, week.pain());
                    if (applied.problem() != null) {
                        throw new NotUndone(Outcome.CHANGED);
                    }
                    // La settimana è com'era: l'annulla che il coach può ancora proporre non ha più niente da rimettere - se è
                    // quello di questa riorganizzazione. Quello di una venuta dopo resta suo (revisione del 08/12).
                    if (undo.payload().equals(conversation.getRearrangementUndo())) {
                        conversation.rememberUndo(null, Instant.now());
                    }
                }
                case TOGETHER -> {
                    List<String> parts = new ArrayList<>(List.of(json.readValue(undo.payload(), String[].class)));
                    Collections.reverse(parts);
                    for (String part : parts) {
                        apply(userId, conversation, json.readValue(part, Undo.class));
                    }
                }
                default -> throw new NotUndone(Outcome.CHANGED);
            }
        } catch (JacksonException unreadable) {
            throw new NotUndone(Outcome.CHANGED);
        }
    }

    private static void refuseOn(String problem) {
        if (problem == null) {
            return;
        }
        throw new NotUndone(PlannedSessionService.UNDO_PAST.equals(problem) || PlannedSessionService.FINAL.equals(problem)
                ? Outcome.PAST : Outcome.CHANGED);
    }
}
