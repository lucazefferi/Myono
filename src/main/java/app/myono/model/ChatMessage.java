package app.myono.model;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A single message in a conversation, with what it cost.
 *
 * <p>Token counts are stored per message on purpose (spec §6.3): it turns cost control from an
 * estimate into a measurement. The daily cap and the spend metric are then a query away, with no
 * dependency on the provider's dashboard, and an athlete whose usage looks abnormal can be
 * identified without guessing.
 */
@Entity
@Table(name = "chat_messages")
public class ChatMessage {

    /** Who produced the message. */
    public enum Role {
        USER,
        ASSISTANT
    }

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "conversation_id", nullable = false, updatable = false)
    private UUID conversationId;

    /** Denormalized so usage can be counted per athlete without a join. */
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 10)
    private Role role;

    @Column(name = "content", nullable = false)
    private String content;

    @Column(name = "prompt_tokens")
    private Integer promptTokens;

    @Column(name = "completion_tokens")
    private Integer completionTokens;

    /**
     * The sections the coach offered under this reply, as {@link AppSection} names separated by
     * commas — empty on every other message.
     *
     * <p>Stored rather than worked out when the thread is drawn: the choice belongs to the answer
     * the coach gave that day, and recomputing it would mean asking the model again to re-read a
     * conversation that has already been paid for.
     */
    @Column(name = "links", length = 120)
    private String links;

    /**
     * What the coach looked at for this reply, as the server wrote it under the answer ({@code LookedAt},
     * V134): «Risposta generata guardando il riassunto degli ultimi 6 mesi e, nel dettaglio, le ultime 5
     * sedute (dal 28/09 al 03/10).». Null on every message the model did not write.
     *
     * <p>A column of its own and not a line in {@link #content}: the content is what goes back to the model
     * as history, and a server line inside its own answers is a line it would learn to copy.
     */
    @Column(name = "looked_at", length = LOOKED_AT_LENGTH)
    private String lookedAt;

    /** The width of {@code looked_at} in V134. */
    public static final int LOOKED_AT_LENGTH = 400;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    /**
     * La carta di quello che questo «Fatto» ha cambiato (V277, 08/12), scritta prima di applicarlo: dopo, le sedute sono già
     * nel giorno nuovo, e la carta direbbe «giovedì → giovedì». JSON del server ({@code CoachUndo.DoneCard}), mai del modello.
     */
    @Column(name = "done_card", columnDefinition = "text")
    private String doneCard;

    /**
     * Come rimettere com'era quello che questo messaggio ha fatto (V277, {@code CoachUndo}): il bottone «Annulla» c'è finché
     * c'è lui. Scritto dal server con quello che ogni passo si aspetta di trovare, perché si annulla solo se è ancora così.
     */
    @Column(name = "undo", columnDefinition = "text")
    private String undo;

    /** Quando è stato annullato (V277): la carta resta, sbiadita, con l'ora. */
    @Column(name = "undone_at")
    private Instant undoneAt;

    protected ChatMessage() {
    }

    public ChatMessage(UUID id, UUID conversationId, UUID userId, Role role, String content) {
        this.id = id;
        this.conversationId = conversationId;
        this.userId = userId;
        this.role = role;
        this.content = content;
    }

    /**
     * Quello che questo messaggio ha fatto (08/12): la carta, se si disegna, e come tornare indietro, se si può. Due valori
     * scritti dal server ({@code CoachUndo}); null lascia la colonna vuota.
     */
    public void recordWhatWasDone(String card, String undo) {
        this.doneCard = card;
        this.undo = undo;
    }

    /** La conversazione del messaggio: «Annulla» lo cerca solo dentro quella dell'atleta. */
    public UUID conversationId() {
        return conversationId;
    }

    public String doneCard() {
        return doneCard;
    }

    public String undo() {
        return undo;
    }

    public Instant undoneAt() {
        return undoneAt;
    }

    /** Annullato adesso: il bottone sparisce, la carta resta con l'ora. */
    public void undone(Instant at) {
        this.undo = null;
        this.undoneAt = at;
    }

    /** Non si può più annullare - è cambiato dopo -, e non è stato annullato: il bottone sparisce e basta. */
    public void noLongerUndoable() {
        this.undo = null;
    }

    /**
     * Records the sections offered under this reply.
     *
     * <p>Takes the sections themselves rather than their names, so nothing that is not one of them
     * can be written here — and joins them in the order the coach chose, which is the order they
     * are shown in.
     */
    public void offerSections(List<AppSection> sections) {
        this.links = sections == null || sections.isEmpty()
                ? null
                : sections.stream().map(Enum::name).collect(Collectors.joining(","));
    }

    /** Il segno della data da correggere, in {@link #links} accanto alle sezioni: lo scrive solo il server. */
    private static final String EVENT_LINK = "EVENT:";

    /**
     * Mette sotto questa risposta il bottone che apre il foglio di una data (04/11, Luca: <i>«dopo conferma utente aprirgli
     * il form per poterle modificare in caso di errore»</i>). Accanto alle sezioni, nella stessa colonna: un id che il
     * server ha appena scritto per questo atleta, mai un indirizzo che sceglie il modello.
     */
    public void offerEventToEdit(UUID eventId) {
        if (eventId == null) {
            return;
        }
        String mark = EVENT_LINK + eventId;
        this.links = links == null || links.isBlank() ? mark : links + "," + mark;
    }

    /** The athlete's message a meal is read from, beside the sections: written by the server only. */
    private static final String MEAL_LINK = "MEAL:";

    /**
     * Opens the meal sheet under this reply with the meal the athlete said (21/12): the id of their message, which
     * the meal page reads again for that athlete, never the words in an address.
     */
    public void offerMealFrom(UUID askedId) {
        if (askedId == null) {
            return;
        }
        String mark = MEAL_LINK + askedId;
        this.links = links == null || links.isBlank() ? mark : links + "," + mark;
    }

    /** The athlete's message whose meal the link under this reply types in the sheet, or null. */
    public UUID mealFrom() {
        return marked(MEAL_LINK);
    }

    /** Il segno del test di cui scrivere il risultato, accanto alle sezioni: lo scrive solo il server. */
    private static final String RESULT_LINK = "RESULT:";

    /**
     * Mette sotto questo messaggio il bottone che apre il foglio del risultato di un test (06/11, Davide, sotto «Non vedo un
     * allenamento per «Test di forza»»: «Collegamento e inserimento risultati test»). Come la data da correggere: un id che il
     * server ha letto per questo atleta, mai un indirizzo.
     */
    public void offerResultFor(UUID eventId) {
        if (eventId == null) {
            return;
        }
        String mark = RESULT_LINK + eventId;
        this.links = links == null || links.isBlank() ? mark : links + "," + mark;
    }

    /**
     * Quale messaggio della giornata è questo (10/11): il buongiorno, la buonanotte o la risposta al check-up, scritti dal
     * coach da solo ({@code DayBookends}). La chat li richiama in cima, perché ogni messaggio nuovo li spinge in su (Luca: «con
     * chat corta ogni nuovo messaggio lo manda indietro e si perdono»).
     */
    public enum OfTheDay {
        OPENING("sun"), CLOSING("moon"),
        /**
         * La risposta al check-up e il messaggio sul sonno, che dal 01/12 non si scrivono più (DECISIONI 2026-12-01 (14)):
         * restano per i messaggi già scritti, che portano il segno e si leggono per nome ({@link #markedAs}).
         */
        CHECKUP("check"), SLEEP("moon");

        private final String icon;

        OfTheDay(String icon) {
            this.icon = icon;
        }

        /** La sagoma della pastiglia, da {@code fragments/icons}. */
        public String icon() {
            return icon;
        }
    }

    /** Il segno del messaggio della giornata, accanto alle sezioni: lo scrive solo il server. */
    private static final String DAY_LINK = "DAY:";

    /** Il segno che {@link #markOfTheDay} scrive fra i collegamenti, per chi cerca il messaggio della giornata (23/11). */
    public static String markOf(OfTheDay which) {
        return DAY_LINK + which.name();
    }

    /** Segna questo messaggio come uno della giornata. */
    public void markOfTheDay(OfTheDay which) {
        if (which == null) {
            return;
        }
        String mark = markOf(which);
        this.links = links == null || links.isBlank() ? mark : links + "," + mark;
    }

    /** Il segno della nota della diagnosi, accanto alle sezioni: lo scrive solo il server. */
    private static final String NOTE_LINK = "NOTE:";

    /**
     * Mette sotto questa risposta la nota della diagnosi, nella lingua in cui la risposta è scritta (01/12, Luca: <i>«togli
     * la regola su diagnosi, mettiamo un messaggio come questo sotto»</i>; dal pomeriggio sotto ogni risposta del modello,
     * <i>«interessa tutelarci legalmente»</i>), mai sotto una frase del server. Un segno fra i collegamenti e non una colonna, come il
     * messaggio della giornata; e non una riga in {@link #content}, che torna al modello come storia (vedi {@link #lookedAt}).
     */
    public void noteTheDiagnosis(SupportedLanguage language) {
        if (language == null) {
            return;
        }
        String mark = NOTE_LINK + language.name();
        this.links = links == null || links.isBlank() ? mark : links + "," + mark;
    }

    /** La lingua della nota della diagnosi sotto questa risposta, o null se non ce l'ha. */
    public SupportedLanguage noteIn() {
        return markedAs(NOTE_LINK, SupportedLanguage::valueOf);
    }

    /** Quale messaggio della giornata è, o null. */
    public OfTheDay ofTheDay() {
        return markedAs(DAY_LINK, OfTheDay::valueOf);
    }

    /** Il test di cui il bottone sotto questo messaggio apre il risultato, o null. */
    public UUID resultFor() {
        return marked(RESULT_LINK);
    }

    /** La data che il bottone sotto questa risposta apre, o null. */
    public UUID eventToEdit() {
        return marked(EVENT_LINK);
    }

    private UUID marked(String prefix) {
        return markedAs(prefix, UUID::fromString);
    }

    /** Il primo segno del server con quel prefisso in {@link #links}, letto; null se non c'è o non si legge. */
    private <T> T markedAs(String prefix, java.util.function.Function<String, T> read) {
        if (links == null) {
            return null;
        }
        return Arrays.stream(links.split(",")).map(String::strip).filter(part -> part.startsWith(prefix))
                .map(part -> {
                    try {
                        return read.apply(part.substring(prefix.length()));
                    } catch (IllegalArgumentException unreadable) {
                        return null;
                    }
                })
                .filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    /**
     * The sections offered under this reply, skipping any name that is no longer one.
     *
     * <p>A constant can be renamed or dropped between two releases, and rows written before that
     * still hold the old name. Skipping is the whole handling: one fewer link under an old message
     * is not worth a failing page.
     */
    public List<AppSection> offeredSections() {
        if (links == null || links.isBlank()) {
            return List.of();
        }
        return Arrays.stream(links.split(","))
                .map(AppSection::named)
                .flatMap(Optional::stream)
                .toList();
    }

    /**
     * Records what the coach looked at for this reply; null for none. Cut to the column, so a sentence a
     * little too long is a sentence a little shorter and not a failed save after a paid answer.
     */
    public void sayWhatItLookedAt(String sentence) {
        this.lookedAt = sentence == null || sentence.isBlank() ? null
                : sentence.length() <= LOOKED_AT_LENGTH ? sentence : sentence.substring(0, LOOKED_AT_LENGTH);
    }

    /** What the coach looked at for this reply, or null. */
    public String lookedAt() {
        return lookedAt;
    }

    /** Records what the exchange cost, when the provider reports it. */
    public void recordTokens(Integer promptTokens, Integer completionTokens) {
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
    }

    /** The row's id: what the context the model was given for this reply hangs from (V136). */
    public UUID getId() {
        return id;
    }

    /** L'atleta della riga: chi la annuncia (le notifiche, 27/11) lo dice con il messaggio. */
    public UUID getUserId() {
        return userId;
    }

    public Role getRole() {
        return role;
    }

    public String getContent() {
        return content;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
