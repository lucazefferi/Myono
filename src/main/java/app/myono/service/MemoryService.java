package app.myono.service;

import app.myono.dto.TextLimits;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.stereotype.Service;

import app.myono.dto.MemoryEntry;
import app.myono.event.NoteToRemember;
import app.myono.model.MemorySource;
import app.myono.repository.AiMemoryRepository;
import app.myono.util.IdGenerator;

/**
 * The only way in or out of the coach's memory (RF-11, spec §9.5).
 *
 * <p>Everything that reads or writes memories goes through here, which is what makes the tenant
 * filter enforceable: there is exactly one place to get it wrong, and it is this one.
 *
 * <p>Memories are single sentences rather than transcripts. A short, self-contained fact makes one
 * clean embedding and retrieves precisely; a paragraph averages several ideas into a vector that
 * matches everything vaguely and nothing well.
 */
@Service
public class MemoryService {

    private static final Logger log = LoggerFactory.getLogger(MemoryService.class);

    /** Memories retrieved by similarity to the question (spec §9.5). */
    private static final int RETRIEVE_LIMIT = 5;

    /**
     * Memories always included, most recent first, whatever the question is about.
     *
     * <p>This exists because similarity alone does not make a coach that remembers. Asked "what do
     * you know about me?", no stored note resembles the question, so nothing was retrieved and the
     * coach appeared to have forgotten everything it had just been told. The same gap hid a
     * reported injury from every question that was not phrased about that injury — which is exactly
     * when it most needs mentioning.
     *
     * <p>Three, not more: the recent notes are context, not the answer, and a system prompt padded
     * with old chatter both costs tokens and dilutes the question.
     */
    private static final int ALWAYS_INCLUDE_RECENT = 3;

    /** Longest memory accepted, matching the spec's tool contract. */
    public static final int MAX_CONTENT_LENGTH = TextLimits.MEMORY_NOTE;

    /**
     * How close two notes have to be before the second one is treated as a repeat.
     *
     * <p>Cosine distance, so 0.12 is a similarity of 0.88 — near-paraphrase territory. Deliberately
     * far tighter than the recall threshold: recall wants everything on the subject, this wants only
     * "we have already said this", and a loose value here would suppress a real new observation for
     * sharing a topic with an old one.
     */
    private static final double DUPLICATE_DISTANCE = 0.12;

    /**
     * How many neighbours inside {@link #DUPLICATE_DISTANCE} are looked at: enough to find one that
     * lasts as long as the new note behind a few that do not (see {@code storeUnlessSaid}).
     */
    private static final int DUPLICATES_LOOKED_AT = 5;

    /**
     * How many notes are read back at most, in {@link #listAll} and {@link #listOpen}. A ceiling on
     * the read, not on the table: the pruning is {@link #MAX_GENERATED_PER_USER}'s.
     */
    private static final int MAX_MEMORIES_PER_USER = 500;

    /**
     * How many machine-written memories one athlete keeps.
     *
     * <p>Below {@link #MAX_MEMORIES_PER_USER} on purpose: that one bounds what is read back, this
     * one bounds what the application writes, and leaving room between them means an athlete's own
     * notes are never crowded out by a year of nightly insights.
     */
    static final int MAX_GENERATED_PER_USER = 300;

    private final AiMemoryRepository memories;
    /** Carries {@link #rememberAfterCommit} past the caller's transaction. */
    private final ApplicationEventPublisher events;
    private final ObjectProvider<EmbeddingModel> embeddingModel;
    private final AiBudgetGuard budget;
    private final IdGenerator idGenerator;
    private final double maxDistance;

    public MemoryService(
            AiMemoryRepository memories,
            ObjectProvider<EmbeddingModel> embeddingModel,
            AiBudgetGuard budget,
            IdGenerator idGenerator,
            @Value("${app.ai.memory.similarity-threshold:0.70}") double similarityThreshold,
            ApplicationEventPublisher events) {
        this.events = events;
        this.memories = memories;
        // Injected lazily: with no API key configured there is no embedding model, and the rest of
        // the application must still start and work (spec §9.10).
        this.embeddingModel = embeddingModel;
        this.budget = budget;
        this.idGenerator = idGenerator;
        // Callers think in similarity (1 = identical); pgvector measures distance (0 = identical).
        this.maxDistance = 1.0 - similarityThreshold;
    }

    /**
     * What the coach should have in mind for this question.
     *
     * <p>Two sources, deliberately. The most recent notes are always included, because a coach that
     * only recalls what resembles the question is not one an athlete would recognise: it could not
     * answer "what do you know about me?", and it would stay silent about an injury reported
     * yesterday unless the next question happened to be phrased about that injury. On top of those
     * come the notes most similar to what was actually asked, which is what makes a note from eight
     * months ago surface at the right moment.
     *
     * <p>Both queries are per-athlete and indexed — {@code (user_id, created_at DESC)} for the
     * recent ones, the HNSW index for the similar ones — so this is two cheap reads, not a scan.
     *
     * @return up to {@value #ALWAYS_INCLUDE_RECENT} recent memories plus up to
     *     {@value #RETRIEVE_LIMIT} relevant ones, without duplicates: the recent ones first, open
     *     notes before closed ones and newest first among each; then the relevant ones, closest to
     *     the question first. Empty when the athlete has no memories at all. An empty result is
     *     always safe: the coach simply answers without that context
     */
    public List<MemoryEntry> recall(UUID userId, String question) {
        // Kept in insertion order and de-duplicated by id: a note can be both recent and relevant,
        // and sending it twice would only waste tokens and make it look doubly important.
        Map<UUID, MemoryEntry> selected = new LinkedHashMap<>();

        // The open ones: a habit set aside with «Non è così», or a note closed, leaves every prompt,
        // and the coach's search is a prompt too (analisi del 03/10).
        for (MemoryEntry recent : memories.findOpen(userId, ALWAYS_INCLUDE_RECENT)) {
            selected.put(recent.id(), recent);
        }
        for (MemoryEntry relevant : findRelevant(userId, question)) {
            selected.putIfAbsent(relevant.id(), relevant);
        }
        return List.copyOf(selected.values());
    }

    /**
     * The notes closest to the question, or none when the question cannot be embedded.
     *
     * <p>Separate from {@link #recall} so that losing the embedding model — no key, provider down —
     * costs the similarity search and nothing else. The recent notes still reach the coach.
     */
    private List<MemoryEntry> findRelevant(UUID userId, String question) {
        EmbeddingModel model = embeddingModel.getIfAvailable();
        if (model == null || question == null || question.isBlank()) {
            return List.of();
        }
        // Recorded, never refused. An embedding is a billed call, so it belongs in the ledger -
        // it went to the provider unmetered until recently, and the cap could not bound what it
        // could not see. But it is part of an interaction that has already passed the gate, never
        // an interaction of its own, so the cap has no business stopping it: refusing here would
        // mean paying for a completion and then discarding what it needed to be any good.
        //
        // Nothing unbounded follows from that. A recall only happens inside a completion, and
        // completions are what the daily cap counts - so capping those bounds these too.
        budget.recordCall(userId, AiBudgetGuard.UNCAPPED_PREFIX + "recall");
        try {
            return memories.findSimilar(userId, model.embed(question), maxDistance, RETRIEVE_LIMIT);
        } catch (RuntimeException e) {
            // Losing memory degrades the answer; failing the request would lose it entirely.
            log.warn("Memory recall failed for user {}: {}", userId, e.toString());
            return List.of();
        }
    }

    /**
     * The text of a note the application writes, as it is stored: stripped, and without pain scores
     * ({@link DurableNote#withoutPainScores}, 22/10). Not for a note the athlete edits by hand: those are their words.
     */
    private static String written(String content) {
        return content == null ? "" : DurableNote.withoutPainScores(content.strip());
    }

    /**
     * Remembers something about an athlete.
     *
     * @param content a single short sentence; longer text is rejected rather than truncated, since
     *                half a sentence can change its meaning
     * @return true when it was stored
     */
    public boolean remember(UUID userId, String content, MemorySource source) {
        return remember(userId, content, source, NoteMerging.NONE);
    }

    /**
     * The same, and a note on the subject of older ones takes their place ({@link NoteMerging}, 22/10): the nightly
     * summary of the chat.
     */
    public boolean remember(UUID userId, String content, MemorySource source, NoteMerging merging) {
        EmbeddingModel model = embeddingModel.getIfAvailable();
        if (model == null) {
            // Detto, come fa rememberIfNew: era l'unico modo in cui una nota non si salvava senza
            // lasciare nessuna traccia, e da fuori non si distingueva da un rifiuto del coach.
            log.warn("Memory for user {} not stored: no embedding model is configured", userId);
            return false;
        }
        String cleaned = written(content);
        if (cleaned.isBlank() || cleaned.length() > MAX_CONTENT_LENGTH) {
            return false;
        }
        // Recorded, never refused - and here the reason is sharper than for recall. Every caller
        // reaches this line having just paid for a completion whose answer is the thing being
        // stored. Refusing the embedding would throw away a call already billed, which is worse
        // for the budget than making it.
        budget.recordCall(userId, AiBudgetGuard.UNCAPPED_PREFIX + "write");

        try {
            store(userId, model, cleaned, model.embed(cleaned), source, merging);
            return true;
        } catch (RuntimeException e) {
            log.warn("Could not store memory for user {}: {}", userId, e.toString());
            return false;
        }
    }

    /**
     * Una nota nuova che riunisce le vecchie sullo stesso argomento (22/10): il testo, e quali vecchie sostituisce.
     */
    public record Merge(List<Piece> pieces, List<UUID> replaces) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Merge {
            pieces = pieces == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(pieces));
            replaces = replaces == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(replaces));
        }

        /** Una nota sola, che viene dalla nuova: la forma di prima del 09/11. */
        public Merge(String note, List<UUID> replaces) {
            this(List.of(new Piece(note, true, List.of())), replaces);
        }
    }

    /**
     * Una delle note che prendono il posto delle vecchie, su un argomento solo (09/11): il testo, se viene dalla nota nuova,
     * e da quali vecchie. Da lì la sua data: la nuova vale adesso, una vecchia sola vale il giorno in cui era stata detta.
     */
    public record Piece(String note, boolean fromTheNew, List<UUID> fromOlder) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Piece {
            fromOlder = fromOlder == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(fromOlder));
        }
    }

    /**
     * Chi decide se una nota nuova parla della stessa cosa di quelle vicine, e scrive quella che le unisce.
     *
     * <p>Luca, 22/10, con tre riassunti sullo stesso ginocchio: <i>«una nuova osservazione sullo stesso argomento di una
     * precedente deve sostituirla»</i>. Lo decide il modello ({@link NoteMerger}), perché «lo stesso argomento» è un salto
     * di significato che una regola non sa fare; e qui arriva come funzione, passata dallo scrittore che il modello lo
     * chiama già, perché questo servizio sta sotto agli strumenti del coach e non può dipendere dal modello
     * (src/main/java/CLAUDE.md, i cicli fra bean). Vuoto: niente da unire, la nota nuova si salva com'è.
     */
    @FunctionalInterface
    public interface NoteMerging {

        /**
         * Il budget ha detto no all'unione o alla divisione (27/11): la nota si salva com'è, e l'atleta torna fra quelli che
         * il riordino della notte riprende ({@code AiMemoryRepository.markToTidy}). Non un «niente da unire»: quello vuol
         * dire che il modello ha guardato.
         */
        class NotNow extends RuntimeException {
            public NotNow(String why) {
                super(why, null, false, false);
            }
        }


        /** Nessuna unione: chi scrive una nota senza un modello a portata di mano. */
        NoteMerging NONE = (note, older) -> Optional.empty();

        Optional<Merge> merge(String note, List<MemoryEntry> older);

        /**
         * Una nota che parla di più cose divisa in una per argomento, o vuoto (09/11). Di default niente: chi non ha il
         * modello non divide.
         */
        default Optional<List<String>> split(String note) {
            return Optional.empty();
        }
    }

    /**
     * Se una nota mescola più argomenti, a vedere da Java (09/11): due parti del corpo, o una parte del corpo e un testo
     * lungo. Luca, con la pagina delle note: «ginocchio e soleo destro [...] tono colloquiale e diretto [...] focaccia ai
     * fichi d'India», una nota sola. Una nota con due zone non si chiude per una sola (2026-11-04 (6)), e restava aperta
     * con un dolore passato dentro. Il modello decide come dividerla; qui si decide solo se chiederglielo.
     */
    static boolean mixed(String note) {
        if (note == null || note.isBlank()) {
            return false;
        }
        int zones = app.myono.model.BodyArea.namedIn(note).size();
        return zones >= 2 || (zones == 1 && note.strip().split("\\s+").length > MIXED_WORDS);
    }

    /** Oltre quante parole una nota su una parte del corpo probabilmente parla anche d'altro. */
    static final int MIXED_WORDS = 40;

    /** Il perché scritto su una nota divisa in note per argomento: in «Riunite in altre note» (27/11), e si ripristina. */
    static final String SPLIT = "split";

    /**
     * Quanto lontane possono stare due note per essere chieste al modello come «forse lo stesso argomento». Larga di
     * proposito, più del richiamo: chi decide è il modello, e una soglia stretta lascerebbe due note sullo stesso
     * ginocchio scritte con parole diverse. Il costo è una chiamata in più quando una nota vicina c'è.
     */
    static final double SAME_SUBJECT_DISTANCE = 0.45;

    /** Quante note vicine si danno al modello: le più vicine, abbastanza per un argomento. */
    static final int SAME_SUBJECT_LOOKED_AT = 6;

    /**
     * Il perché scritto su una nota chiusa da una più recente: la pagina la mostra in «Riunite in altre note» (27/11; fino ad
     * allora in «Non più vere», accanto alla nota aperta che diceva la stessa cosa).
     */
    static final String SUPERSEDED = "superseded";

    /** Il perché scritto su una nota chiusa da un dolore passato (07/11): in «Non più vere» anche lei. */
    static final String PAIN_GONE = "pain_gone";

    /** Le note che un dolore passato può chiudere: quelle dette dall'atleta o lette dalle sue parole, non l'obiettivo. */
    private static final java.util.Set<MemorySource> SAID = java.util.EnumSet.of(MemorySource.SELF_REPORT,
            MemorySource.CHAT_SUMMARY, MemorySource.CHAT_NOTE);

    /**
     * Chiude le note aperte su un dolore che l'atleta ha detto passato (07/11, Luca: <i>«ogni volta che un'azione
     * dell'utente le smentisce»</i>): il check-up o il giro dei dolori con «0», la X di un dolore, il sì al coach, un
     * infortunio guarito. Prima toglievano la riga del dolore e rimettevano le sedute, e la nota «dolore al ginocchio
     * destro» restava aperta, letta dal coach come vera. Quale nota lo decide {@link NotesAPainCloses}; si chiude e non si
     * cancella.
     *
     * @return quante note ha chiuso
     */
    public int closeNotesAboutAPainGone(UUID userId, app.myono.model.BodyArea area, app.myono.model.BodyArea.Side side) {
        return closeNotesAboutAPainGone(userId, area, side, true);
    }

    /**
     * Lo stesso, e per una nota che nomina quella zona insieme ad altre chiede se dividerla (27/11, {@code askToSplit}). La
     * regola del 04/11 resta: una nota con due zone non si chiude per una sola. Ma restava aperta così com'era, e il dolore
     * passato restava dentro: «fastidio agli ischiocrurali sinistri [...] tensione al polpaccio destro» dopo «ho tolto il
     * dolore (polpaccio, lato destro)», e il buongiorno dopo parlava ancora del polpaccio (segnalato il 27/11: <i>«note
     * annullate ma rimaste altre con stessi dolori»</i>). Questa classe non ha il modello: pubblica
     * {@link MixedNoteOnAPainGone}, e chi lo ha la divide ({@link #splitAndClose}). Falso quando la chiusura viene da lì,
     * perché una nota che il modello non ha saputo dividere non si richiede in un giro.
     */
    private int closeNotesAboutAPainGone(UUID userId, app.myono.model.BodyArea area, app.myono.model.BodyArea.Side side,
            boolean askToSplit) {
        if (userId == null || area == null) {
            return 0;
        }
        app.myono.model.BodyArea.Side which = side == null ? app.myono.model.BodyArea.Side.NONE : side;
        int closed = 0;
        for (MemoryEntry note : memories.findOpen(userId, MAX_MEMORIES_PER_USER)) {
            if (note.isHabit() || !SAID.contains(note.source())) {
                continue;
            }
            if (NotesAPainCloses.closes(note.content(), area, which)) {
                if (memories.closeNote(note.id(), userId, PAIN_GONE)) {
                    closed++;
                }
            } else if (askToSplit && NotesAPainCloses.namesItAmongOthers(note.content(), area, which)) {
                events.publishEvent(new MixedNoteOnAPainGone(userId, note.id(), area, which));
            }
        }
        if (closed > 0) {
            log.info("Closed {} notes of user {} about a pain that has passed", closed, userId);
        }
        return closed;
    }

    /**
     * Una nota aperta che nomina un dolore appena passato insieme ad altre zone (27/11): da dividere, e poi chiudere il pezzo
     * sul dolore passato. Lo riceve chi ha il modello ({@code SelfReportNotes}), dopo il commit della chiusura.
     */
    public record MixedNoteOnAPainGone(UUID userId, UUID noteId, app.myono.model.BodyArea area,
            app.myono.model.BodyArea.Side side) {
    }

    /**
     * Divide una nota aperta in una nota per argomento, come il riordino di notte ({@link #tidyOnce}: con la sua data e la sua
     * fonte, chiusa con {@link #SPLIT}), e poi chiude i pezzi sul dolore passato (27/11). Niente se la nota non c'è più, non
     * è più aperta, o il modello non la divide: resta com'era, e la regola del 04/11 la tiene aperta.
     *
     * @return quante note sul dolore passato ha chiuso dopo la divisione
     */
    public int splitAndClose(UUID userId, UUID noteId, NoteMerging merging, app.myono.model.BodyArea area,
            app.myono.model.BodyArea.Side side) {
        EmbeddingModel model = embeddingModel.getIfAvailable();
        if (model == null || merging == NoteMerging.NONE) {
            return 0;
        }
        MemoryEntry note = memories.findOpen(userId, MAX_MEMORIES_PER_USER).stream()
                .filter(open -> open.id().equals(noteId)).findFirst().orElse(null);
        if (note == null || note.isHabit()) {
            return 0;
        }
        Optional<List<String>> pieces = merging.split(note.content());
        if (pieces.isEmpty()) {
            log.info("A note of user {} naming a pain that has passed was not split; it stays open", userId);
            return 0;
        }
        List<Piece> asPieces = pieces.get().stream().map(text -> new Piece(text, true, List.<UUID>of())).toList();
        if (asPieces.stream().anyMatch(piece -> written(piece.note()).isBlank()
                || written(piece.note()).length() > MAX_CONTENT_LENGTH)) {
            return 0;
        }
        memories.saveReplacing(userId, dated(userId, model, asPieces, note.createdAt(), List.of(), note.source()),
                List.of(note.id()), SPLIT);
        return closeNotesAboutAPainGone(userId, area, side, false);
    }

    /**
     * Lo stesso, da quello che l'atleta ha scritto (07/11, Luca: <i>«se in chat scrive che non ha più quel dolore»</i>):
     * per ogni zona che le parole dicono passata - «non mi fa più male», «è guarito» - e non in una frase che dice che
     * migliora o fa ancora male, con le regole che il coach già usa per proporre una chiusura ({@link NoteCloseEvidence}).
     * «Il ginocchio va meglio» non chiude niente; «il ginocchio non mi fa più male, la spalla ancora sì» chiude il ginocchio.
     *
     * @return quante note ha chiuso
     */
    public int closeNotesTheWordsSayPassed(UUID userId, String words) {
        if (userId == null || words == null || words.isBlank()) {
            return 0;
        }
        int closed = 0;
        for (app.myono.model.BodyArea zone : app.myono.model.BodyArea.namedIn(words)) {
            java.util.Set<app.myono.model.BodyArea> one = java.util.EnumSet.of(zone);
            if (NoteCloseEvidence.saysItPassed(one, words) && NoteCloseEvidence.refusal(one, words).isEmpty()) {
                closed += closeNotesAboutAPainGone(userId, zone, app.myono.model.BodyArea.Side.namedIn(words));
            }
        }
        return closed;
    }

    /**
     * La riga: la nota com'è, o quella che riunisce le vecchie al loro posto. Le vecchie si chiudono e non si cancellano:
     * restano in «Riunite in altre note», e si ripristinano. Una nota unita al posto di una che l'atleta aveva chiesto di
     * ricordare è
     * {@link MemorySource#CHAT_NOTE} anche lei (07/11): fuori dalla potatura come le parole che sostituisce.
     */
    private void store(UUID userId, EmbeddingModel model, String cleaned, float[] embedding, MemorySource source,
            NoteMerging merging) {
        // Una nota nuova che mescola più argomenti si divide prima (09/11): ogni pezzo si salva da sé, con le sue vicine.
        if (merging != NoteMerging.NONE && mixed(cleaned)) {
            Optional<List<String>> pieces;
            try {
                pieces = merging.split(cleaned);
            } catch (NoteMerging.NotNow notNow) {
                memories.save(idGenerator.newId(), userId, cleaned, embedding, source);
                toTidy(userId, notNow);
                pruneIfNeeded(userId);
                return;
            }
            if (pieces.isPresent()) {
                NoteMerging noFurtherSplit = merging::merge;
                for (String piece : pieces.get()) {
                    String text = written(piece);
                    if (!text.isBlank() && text.length() <= MAX_CONTENT_LENGTH) {
                        budget.recordCall(userId, AiBudgetGuard.UNCAPPED_PREFIX + "write");
                        storeOne(userId, model, text, model.embed(text), source, noFurtherSplit);
                    }
                }
                return;
            }
        }
        storeOne(userId, model, cleaned, embedding, source, merging);
    }

    /** Una nota sola: com'è, o con le vecchie sullo stesso argomento al suo posto. */
    private void storeOne(UUID userId, EmbeddingModel model, String cleaned, float[] embedding, MemorySource source,
            NoteMerging merging) {
        Optional<Merged> merge;
        try {
            merge = merging == NoteMerging.NONE ? Optional.empty()
                    : mergeWithNeighbours(userId, cleaned, embedding, merging);
        } catch (NoteMerging.NotNow notNow) {
            merge = Optional.empty();
            toTidy(userId, notNow);
        }
        if (merge.isPresent()) {
            MemorySource kept = merge.get().replacesAnAskedNote() ? MemorySource.CHAT_NOTE : source;
            List<Piece> pieces = merge.get().merge().pieces();
            if (pieces.size() == 1 && pieces.get(0).fromTheNew()) {
                String merged = written(pieces.get(0).note());
                budget.recordCall(userId, AiBudgetGuard.UNCAPPED_PREFIX + "write");
                memories.saveReplacing(idGenerator.newId(), userId, merged, model.embed(merged), kept,
                        merge.get().merge().replaces(), SUPERSEDED);
            } else {
                memories.saveReplacing(userId, dated(userId, model, pieces, null, merge.get().near(), kept),
                        merge.get().merge().replaces(), SUPERSEDED);
            }
            log.info("Memory for user {} stored in place of {} older on the same subject", userId,
                    merge.get().merge().replaces().size());
        } else {
            memories.save(idGenerator.newId(), userId, cleaned, embedding, source);
        }
        pruneIfNeeded(userId);
    }

    /**
     * Le note da scrivere, ognuna con la sua data (09/11): quella della nota nuova se viene da lei, altrimenti la più
     * recente delle vecchie da cui viene. Fino al 09/11 la nota unita era di quella notte anche quando diceva solo cose di
     * ottobre: non invecchiava mai, e il coach non chiedeva mai se valeva ancora.
     *
     * @param newSaid la data della nota nuova; null vuol dire adesso
     */
    private List<app.myono.repository.AiMemoryRepository.DatedNote> dated(UUID userId, EmbeddingModel model,
            List<Piece> pieces, java.time.Instant newSaid, List<MemoryEntry> near, MemorySource source) {
        Map<UUID, MemoryEntry> byId = new LinkedHashMap<>();
        near.forEach(entry -> byId.put(entry.id(), entry));
        List<app.myono.repository.AiMemoryRepository.DatedNote> notes = new java.util.ArrayList<>();
        for (Piece piece : pieces) {
            String text = written(piece.note());
            java.time.Instant said = piece.fromTheNew() ? newSaid : piece.fromOlder().stream()
                    .map(byId::get).filter(java.util.Objects::nonNull).map(MemoryEntry::createdAt)
                    .max(java.util.Comparator.naturalOrder()).orElse(newSaid);
            budget.recordCall(userId, AiBudgetGuard.UNCAPPED_PREFIX + "write");
            notes.add(new app.myono.repository.AiMemoryRepository.DatedNote(idGenerator.newId(), text,
                    model.embed(text), source, said));
        }
        return notes;
    }

    /** Un'unione tenuta, e se fra le note che chiude ce n'è una che l'atleta aveva chiesto di ricordare. */
    private record Merged(Merge merge, boolean replacesAnAskedNote, List<MemoryEntry> near) {
    }

    /**
     * Le note aperte vicine, e quello che il modello ne fa. Si tiene solo una risposta che sostituisce note fra quelle
     * date, con un testo che si può salvare: il resto è «niente da unire».
     *
     * <p>Fra le vicine anche le note che l'atleta aveva chiesto di ricordare ({@link MemorySource#CHAT_NOTE}, scritte
     * fino al 03/10). Dal 22/10 al 07/11 restavano fuori, perché parole sue; e restavano aperte accanto a quello che
     * l'atleta diceva dopo sullo stesso argomento - Luca, 07/11: <i>«tiene a memoria delle note vecchissime e superate
     * da altre note o da messaggi miei»</i>. Si chiudono come le altre, non si cancellano, e la nota che le sostituisce
     * resta fuori dalla potatura come loro ({@link #store}).
     */
    private Optional<Merged> mergeWithNeighbours(UUID userId, String cleaned, float[] embedding, NoteMerging merging) {
        List<MemoryEntry> near = memories
                .findSimilar(userId, embedding, SAME_SUBJECT_DISTANCE, SAME_SUBJECT_LOOKED_AT).stream()
                // Non l'obiettivo e le abitudini, che hanno la loro regola.
                .filter(entry -> entry.source() != MemorySource.PROFILE && entry.source() != MemorySource.INSIGHT)
                .toList();
        if (near.isEmpty()) {
            return Optional.empty();
        }
        java.util.Set<UUID> offered = near.stream().map(MemoryEntry::id).collect(java.util.stream.Collectors.toSet());
        java.util.Set<UUID> asked = near.stream().filter(entry -> entry.source() == MemorySource.CHAT_NOTE)
                .map(MemoryEntry::id).collect(java.util.stream.Collectors.toSet());
        return merging.merge(cleaned, near)
                .filter(merge -> holds(merge, offered))
                .map(merge -> new Merged(merge, merge.replaces().stream().anyMatch(asked::contains), near));
    }

    /**
     * Un'unione che si può salvare: sostituisce note fra quelle date, e ogni nota che scrive ha un testo che sta nella
     * colonna e viene da note date.
     */
    private boolean holds(Merge merge, java.util.Set<UUID> offered) {
        return merge.pieces() != null && !merge.pieces().isEmpty() && merge.replaces() != null
                && !merge.replaces().isEmpty() && offered.containsAll(merge.replaces())
                && merge.pieces().stream().allMatch(piece -> piece.note() != null
                        && !written(piece.note()).isBlank() && written(piece.note()).length() <= MAX_CONTENT_LENGTH
                        && offered.containsAll(piece.fromOlder()));
    }

    /** La nota è salvata senza che il modello l'abbia guardata: il riordino della notte la riprende (27/11). */
    private void toTidy(UUID userId, NoteMerging.NotNow why) {
        memories.markToTidy(userId);
        log.info("A note of user {} was stored without being merged ({}): the night tidies it", userId, why.getMessage());
    }

    /** Quante note di un atleta il riordino guarda in una notte: tutte quelle di un atleta normale. */
    static final int TIDY_AT_MOST = 120;

    /** Gli atleti con note già superate ancora da riordinare, al più {@code limit} (V219). */
    public List<UUID> athletesWithNotesToTidy(int limit) {
        return memories.athletesWithNotesToTidy(limit);
    }

    /**
     * Le note già superate da altre, riunite una volta sola (Luca, 07/11: <i>«tiene a memoria delle note vecchissime e
     * superate da altre note»</i>, e <i>«le note chiuderle di notte»</i>).
     *
     * <p>Dal 07/11 una nota nuova prende da sé il posto delle vecchie sullo stesso argomento, comprese quelle che
     * l'atleta aveva chiesto di ricordare ({@link #mergeWithNeighbours}); restavano aperte quelle già superate prima. Dalla
     * più recente: ogni nota con le più vecchie vicine a lei va al modello, e se parlano della stessa cosa la nota che le
     * unisce prende il posto di tutte - di lei e delle vecchie, chiuse in «Riunite in altre note», che si ripristinano. Una nota già
     * riunita non si riusa. La nota unita al posto di una chiesta dall'atleta è {@link MemorySource#CHAT_NOTE} anche lei,
     * come in {@link #store}. Poi i numeri del dolore escono dalle note scritte dall'applicazione che restano
     * ({@link DurableNote#withoutPainScores}). Alla fine l'atleta è segnato, anche quando non c'era niente da riunire. Se
     * la funzione solleva (un no del budget, {@code NoteMerger.Refused}) l'atleta non si segna: quello che è riunito resta
     * chiuso, e la notte dopo si riprende da quello che resta.
     *
     * <p>Lo stesso lavoro del 22/10, tolto il 23/10 a lavoro finito (DECISIONI 2026-10-23 (13)), con le note chieste
     * dall'atleta in più e il segno su {@code users} invece che in una tabella sua.
     *
     * @return quante note riunite sono state scritte
     */
    public int tidyOnce(UUID userId, NoteMerging merging) {
        EmbeddingModel model = embeddingModel.getIfAvailable();
        if (model == null) {
            return 0;
        }
        List<MemoryEntry> notes = memories.openNotesToTidy(userId, TIDY_AT_MOST);
        Map<UUID, MemoryEntry> byId = new LinkedHashMap<>();
        notes.forEach(note -> byId.put(note.id(), note));
        Map<UUID, List<MemoryEntry>> olderNear = new LinkedHashMap<>();
        for (UUID[] pair : memories.nearPairs(userId, SAME_SUBJECT_DISTANCE)) {
            if (byId.containsKey(pair[0]) && byId.containsKey(pair[1])) {
                olderNear.computeIfAbsent(pair[0], id -> new java.util.ArrayList<>()).add(byId.get(pair[1]));
            }
        }
        java.util.Set<UUID> used = new java.util.HashSet<>();
        int written = 0;
        for (MemoryEntry note : notes) {
            if (used.contains(note.id())) {
                continue;
            }
            List<MemoryEntry> near = olderNear.getOrDefault(note.id(), List.of()).stream()
                    .filter(older -> !used.contains(older.id()))
                    .limit(SAME_SUBJECT_LOOKED_AT)
                    .toList();
            if (near.isEmpty()) {
                continue;
            }
            java.util.Set<UUID> offered = near.stream().map(MemoryEntry::id)
                    .collect(java.util.stream.Collectors.toSet());
            Optional<Merge> merge = merging.merge(note.content(), near).filter(m -> holds(m, offered));
            if (merge.isEmpty()) {
                continue;
            }
            List<UUID> replaced = new java.util.ArrayList<>(merge.get().replaces());
            replaced.add(note.id());
            boolean asked = replaced.stream().anyMatch(id -> byId.get(id).source() == MemorySource.CHAT_NOTE);
            // La nota «nuova» qui è una nota che c'è già: i pezzi che vengono da lei hanno la sua data, non quella notte.
            memories.saveReplacing(userId, dated(userId, model, merge.get().pieces(), note.createdAt(), near,
                    asked ? MemorySource.CHAT_NOTE : note.source()), replaced, SUPERSEDED);
            used.addAll(replaced);
            written++;
        }
        // Le note che mescolano più argomenti, e che nessuna unione ha preso, si dividono (09/11): ogni pezzo con la data e
        // la fonte della nota da cui viene.
        for (MemoryEntry note : notes) {
            if (used.contains(note.id()) || !mixed(note.content())) {
                continue;
            }
            Optional<List<String>> pieces = merging.split(note.content());
            if (pieces.isEmpty()) {
                continue;
            }
            List<Piece> asPieces = pieces.get().stream().map(text -> new Piece(text, true, List.<UUID>of())).toList();
            if (asPieces.stream().anyMatch(piece -> written(piece.note()).isBlank()
                    || written(piece.note()).length() > MAX_CONTENT_LENGTH)) {
                continue;
            }
            memories.saveReplacing(userId, dated(userId, model, asPieces, note.createdAt(), List.of(), note.source()),
                    List.of(note.id()), SPLIT);
            used.add(note.id());
            written++;
        }
        for (MemoryEntry note : notes) {
            if (used.contains(note.id()) || !note.source().isGenerated()) {
                continue;
            }
            String without = written(note.content());
            if (!without.isBlank() && !without.equals(note.content().strip())) {
                budget.recordCall(userId, AiBudgetGuard.UNCAPPED_PREFIX + "write");
                memories.updateContent(note.id(), userId, without, model.embed(without));
            }
        }
        memories.markTidied(userId);
        log.info("Notes of user {} tidied: {} merged note(s) written", userId, written);
        return written;
    }

    /**
     * The same as {@link #rememberIfNew}, once the caller's transaction has committed and on another
     * thread, and under the ceiling on notes from a form.
     *
     * <p>For callers inside a transaction. Writing a note means calling the embedding provider, and
     * doing it in the caller's transaction held a pooled connection for the whole call and let a
     * failed insert abort the caller's own save (scan S-038). Nothing is written if the caller rolls
     * back, which is right: the note describes something that then did not happen.
     *
     * <p>Its callers are the forms whose words become a note with no completion in between - a date
     * marked, a skipped session explained - which is why the ceiling is on this route and not on
     * {@link #rememberIfNew}: see {@link #onNoteToRemember}.
     */
    public void rememberAfterCommit(UUID userId, String content, MemorySource source) {
        events.publishEvent(new NoteToRemember(userId, content, source));
    }

    /**
     * Where {@link #rememberAfterCommit} arrives: after the commit, or at once with no transaction.
     *
     * <p>Every note that comes this way was typed in a form - a date marked or corrected, the reason
     * a session was skipped - and has no completion above it, so it passes the ceiling of
     * {@link AiBudgetGuard#reserveFormNote} before its embedding is asked for (scan S-097, reopened
     * in round 3). Past it the note is not written, and only the note: the date stays on the
     * calendar and the skip on the week.
     */
    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void onNoteToRemember(NoteToRemember note) {
        UUID userId = note.userId();
        EmbeddingModel model = embeddingModel.getIfAvailable();
        String cleaned = written(note.content());
        if (whyNot(userId, model, cleaned) != null) {
            return;
        }
        if (budget.reserveFormNote(userId).refused()) {
            log.info("Memory for user {} not stored: the notes from forms are at today's ceiling",
                    userId);
            return;
        }
        storeUnlessSaid(userId, model, cleaned, note.source(), NoteMerging.NONE);
    }

    /**
     * The same, unless the coach has already written something that says it.
     *
     * <p>Reported from production: two observations a day apart, <i>"tende a interrompere
     * frequentemente le sessioni"</i> and <i>"tende a saltare le sessioni di corsa"</i>. Different
     * words, one claim, and both of them wrong — but even a right one twice is a memory list that
     * fills with the same sentence, and a coach that repeats itself.
     *
     * <p>The check is a similarity search, not a string comparison, because that is the failure: a
     * model asked the same question a week apart writes the same thing in different words. The
     * embedding needed to store the note is the one used to look for a neighbour, so this costs
     * nothing beyond the write it was going to do anyway.
     *
     * <p>{@link #DUPLICATE_DISTANCE} is much tighter than the threshold recall uses. Recall wants
     * anything related to the question; this wants "we have already said this", and set loosely it
     * would silence a genuinely new observation for being on the same subject as an old one.
     *
     * @return which of the five things happened, never a bare false — see {@link Remembered}
     */
    public Remembered rememberIfNew(UUID userId, String content, MemorySource source) {
        return rememberIfNew(userId, content, source, NoteMerging.NONE);
    }

    /**
     * The same, and a note on the subject of older ones takes their place ({@link NoteMerging}, 22/10): what the
     * athlete wrote, read for a note.
     */
    public Remembered rememberIfNew(UUID userId, String content, MemorySource source, NoteMerging merging) {
        EmbeddingModel model = embeddingModel.getIfAvailable();
        String cleaned = written(content);
        Remembered unwritable = whyNot(userId, model, cleaned);
        if (unwritable != null) {
            return unwritable;
        }
        // Recorded, never refused: every caller of this method has just paid for the completion
        // that wrote the note. The notes with no completion above them come through
        // onNoteToRemember, which has the ceiling.
        budget.recordCall(userId, AiBudgetGuard.UNCAPPED_PREFIX + "write");
        return storeUnlessSaid(userId, model, cleaned, source, merging);
    }

    /** The embedding, the search for a note that already says it, and the row: the ledger is done. */
    private Remembered storeUnlessSaid(UUID userId, EmbeddingModel model, String cleaned,
            MemorySource source, NoteMerging merging) {
        try {
            float[] embedding = model.embed(cleaned);
            // Only a note that lasts as long counts as saying it. A note the athlete asked to keep is
            // never pruned; an observation the application wrote goes past three hundred; and the
            // sentence about the goals is replaced at the next «Analizza», so it never says anything
            // for another note. Judged a duplicate of one that goes, a sentence was not written and
            // went with it (giri 6, 7 e 8).
            List<MemoryEntry> alreadySaid = memories
                    .findSimilar(userId, embedding, DUPLICATE_DISTANCE, DUPLICATES_LOOKED_AT).stream()
                    .filter(near -> near.source() != MemorySource.PROFILE)
                    .filter(near -> source.isGenerated() || near.source() == MemorySource.CHAT_NOTE)
                    .toList();
            if (!alreadySaid.isEmpty()) {
                log.info("Memory for user {} not stored: it repeats one written on {}",
                        userId, alreadySaid.get(0).createdAt());
                return Remembered.ALREADY_SAID;
            }
            store(userId, model, cleaned, embedding, source, merging);
            return Remembered.STORED;
        } catch (RuntimeException e) {
            log.warn("Could not store memory for user {}: {}", userId, e.toString());
            return Remembered.WRITE_FAILED;
        }
    }

    /**
     * The sentence the athlete wrote about their goals, as a note: one, the latest.
     *
     * <p>It replaces the one before rather than joining it. Each «Analizza» with a different sentence
     * used to add one more {@link MemorySource#PROFILE} note, outside every count; and through
     * {@link #rememberIfNew} a sentence that a coach's observation already resembled was not kept at
     * all, then lost when the observation was pruned (scan, giro 5). Goals written today supersede the
     * ones written last month, so the old sentence goes.
     *
     * <p>Recorded, never refused, like {@link #rememberIfNew}: the completion that read the goals has
     * just been paid, and this is its embedding. No transaction here: the embedding is a call to the
     * provider, and the replacement is one transaction in the repository, after it (giro 6).
     */
    public Remembered rememberGoals(UUID userId, String content) {
        EmbeddingModel model = embeddingModel.getIfAvailable();
        String cleaned = content == null ? "" : content.strip();
        Remembered unwritable = whyNot(userId, model, cleaned);
        if (unwritable != null) {
            return unwritable;
        }
        budget.recordCall(userId, AiBudgetGuard.UNCAPPED_PREFIX + "write");
        try {
            float[] embedding = model.embed(cleaned);
            memories.replaceTheOne(idGenerator.newId(), userId, cleaned, embedding, MemorySource.PROFILE);
            return Remembered.STORED;
        } catch (RuntimeException e) {
            log.warn("Could not store the goals note for user {}: {}", userId, e.toString());
            return Remembered.WRITE_FAILED;
        }
    }

    /** Why this text can never become a note as it stands, said in the log; null when it can. */
    private Remembered whyNot(UUID userId, EmbeddingModel model, String cleaned) {
        if (model == null) {
            log.warn("Memory for user {} not stored: no embedding model is configured, so nothing"
                    + " can be remembered at all", userId);
            return Remembered.NO_EMBEDDING_MODEL;
        }
        if (cleaned.isBlank() || cleaned.length() > MAX_CONTENT_LENGTH) {
            log.info("Memory for user {} not stored: {} to keep",
                    userId, cleaned.isBlank() ? "there was nothing" : "it is too long");
            return Remembered.UNUSABLE_TEXT;
        }
        return null;
    }

    /**
     * Why a note was or was not remembered.
     *
     * <p>This used to be a {@code boolean}, and the false was the problem. Reported as <i>"il
     * sistema non crea più note ai automatiche"</i>, and there was no way to answer it from the
     * outside: "a note saying this already exists" is the system working exactly as designed, and
     * "no embedding model is configured" is the whole of memory being switched off — and both
     * returned false, silently, from the same line. The first is the common case and the second is
     * an outage, so the two of them looking identical means the outage is invisible for as long as
     * nobody happens to notice the absence of something.
     *
     * <p>Five values rather than two, because {@link NightlyJobs} tallies them into the line it
     * writes at the end of the batch. "Nothing written" is not a diagnosis; "eight already said,
     * one duplicate, no embedding model" is.
     */
    public enum Remembered {

        /** It is in the table. */
        STORED,

        /** A note close enough to this one already exists, which is the system working. */
        ALREADY_SAID,

        /** Memory is off: nothing can be stored and nothing can be recalled either. */
        NO_EMBEDDING_MODEL,

        /** Blank, or longer than the column: never a duplicate, and never worth retrying as is. */
        UNUSABLE_TEXT,

        /** The embedding call or the insert threw. Retried the next time the caller runs. */
        WRITE_FAILED;

    }

    /**
     * Not a message: what {@link #editNote} answers for a note that is not this athlete's, or not there any
     * more. Nothing was written or paid, and there is nothing to tell them.
     */
    public static final String NO_SUCH_NOTE = "memory.noSuchNote";

    /**
     * Rewrites a note the athlete is correcting.
     *
     * <p>Any memory may be edited, including one the coach wrote about them. That is the point of
     * the page: an athlete reading "tends to fade after 60 minutes" and knowing it was a bad week is
     * entitled to fix it, and a record you can only delete is one people delete rather than correct.
     *
     * <p>The vector is recomputed with the text — see {@code AiMemoryRepository.updateContent} for
     * why leaving the old one would be worse than refusing the edit.
     *
     * <p><b>The note is read first, and only a change is paid for.</b> The redesign opens the sheet to
     * whoever taps a row to read it, and «Salva» with the same words paid an embedding, wrote a row of
     * the ledger and took one of the twenty-five questions; an id that is not the athlete's paid the same
     * and changed nothing (verifica del server, D2, 27/09). Now the same words are saved as they are, and
     * a note that is not there - not theirs, or deleted in another tab - is {@link #NO_SUCH_NOTE}, which
     * the page answers with the list and no sentence.
     *
     * @return null when it was saved (or already said that), {@link #NO_SUCH_NOTE}, or a message key
     *     explaining why it was not saved
     */
    public String editNote(UUID userId, UUID memoryId, String content) {
        String cleaned = content == null ? "" : content.strip();
        if (cleaned.isBlank()) {
            return "memory.error.empty";
        }
        if (cleaned.length() > MAX_CONTENT_LENGTH) {
            return "memory.error.tooLong";
        }
        Optional<String> stored = memories.contentOf(memoryId, userId);
        if (stored.isEmpty()) {
            return NO_SUCH_NOTE;
        }
        if (stored.get().strip().equals(cleaned)) {
            return null;
        }
        String refusal = refusalFor(userId);
        if (refusal != null) {
            return refusal;
        }

        EmbeddingModel model = embeddingModel.getIfAvailable();
        if (model == null) {
            return "memory.error.unavailable";
        }
        // The note counted among the twenty-five, as one step under the athlete's lock - or why not. It was a check and
        // then a separate write of the row, outside the lock the other callers take (the rule of the audit's M-7): ten
        // saves in parallel at 24 of 25 all passed, and the ledger had 34 rows (scan S-116). The check in refusalFor
        // stays, for the per-minute limit and the fast answer; this is the gate that decides.
        AiBudgetGuard.Reservation reservation = budget.reserve(userId, "note");
        if (reservation.refused()) {
            return refusalKeyOf(reservation.refusal());
        }

        try {
            EmbeddingResponse embedded = model.embedForResponse(List.of(cleaned));
            // Quello che l'embedding è costato, sulla sua riga (revisione del 22/11): senza, la riga pesava la stima di
            // una domanda mentre era in volo e poi niente. Se il fornitore non lo dice resta la stima, finché è in volo.
            budget.recordInputTokens(reservation.callId(), promptTokensOf(embedded));
            // A false return is the note gone between the reading above and here: nothing to explain.
            org.springframework.ai.embedding.Embedding vector = embedded.getResult();
            if (vector == null) {
                // Un embedding senza vettore non si salva: la nota resta com'era, come per un fornitore che non risponde.
                throw new IllegalStateException("The embedding came back without a vector");
            }
            memories.updateContent(memoryId, userId, cleaned, vector.getOutput());
            return null;
        } catch (RuntimeException e) {
            log.warn("Could not edit a note for user {}: {}", userId, e.toString());
            return "memory.error.unavailable";
        }
    }

    /** Cosa dice la pagina di una nota rifiutata dalla prenotazione. */
    private static String refusalKeyOf(AiBudgetGuard.Refusal refusal) {
        if (refusal.planMessageKey() != null) {
            // Un tetto del piano (lotto 4) torna domani, con la settimana o con il rinnovo: «per oggi» direbbe il falso.
            return refusal.planMessageKey();
        }
        return refusal == AiBudgetGuard.Refusal.SYSTEM_BUSY ? "memory.error.unavailable" : "memory.error.dailyLimit";
    }

    /** I token in entrata di un embedding, come li dice il fornitore; null se non li dice. */
    private static Integer promptTokensOf(EmbeddingResponse embedded) {
        return embedded.getMetadata() == null || embedded.getMetadata().getUsage() == null ? null
                : embedded.getMetadata().getUsage().getPromptTokens();
    }

    /**
     * The shared allowance, applied to a note the athlete is writing.
     *
     * <p>One counter for what an athlete asks the application to do with the model — questions and
     * notes. (Photographs have a lane of their own, {@code AiBudgetGuard.PHOTO_PREFIX}.) The
     * alternative was a second limiter here on the
     * grounds that an embedding costs a five-hundredth of a completion, and that would have been
     * cheaper and worse: two limiters mean two places to reason about, two to get wrong, and a
     * feature that can be looped without appearing in the number anybody watches. The daily
     * allowance is generous enough that charging a note as an interaction costs nobody anything.
     *
     * @return a message key when the write should be refused, or null to go ahead
     */
    private String refusalFor(UUID userId) {
        AiBudgetGuard.Refusal refusal = budget.checkAllowance(userId);
        if (refusal == null) {
            return null;
        }
        if (refusal.planMessageKey() != null) {
            return refusal.planMessageKey();
        }
        return refusal == AiBudgetGuard.Refusal.TOO_FAST
                ? "memory.error.tooFast"
                : "memory.error.dailyLimit";
    }

    /** Everything the coach remembers, newest first, for the cards that show one of them (RF-11). */
    public List<MemoryEntry> listAll(UUID userId) {
        return memories.findAll(userId, MAX_MEMORIES_PER_USER);
    }

    /**
     * Only the notes still true: what the coach must not contradict when it advises.
     *
     * <p>Habits the athlete hid («non è così») are left out here and nowhere else: they still
     * exist, the night still rewrites them, the page still shows them greyed, but no prompt reads
     * them.
     */
    public List<MemoryEntry> listOpen(UUID userId) {
        return memories.findOpen(userId, MAX_MEMORIES_PER_USER);
    }

    /**
     * Le note ancora vere prese da {@link #listAll}, già letto dalla pagina, nello stesso ordine di {@link #listOpen}: le
     * aperte stanno in testa all'elenco completo, dalla più nuova (30/11: la Home leggeva le note due volte, una per la pagina
     * e una per l'impronta dei riquadri, TheHomeCountsItsQueriesIT). Null quando l'elenco è arrivato al tetto e potrebbe non
     * averle tutte: allora chi chiama legge {@link #listOpen}.
     */
    public static List<MemoryEntry> openOf(List<MemoryEntry> all) {
        if (all == null || all.size() >= MAX_MEMORIES_PER_USER) {
            return null;
        }
        return all.stream().filter(note -> note.isOpen() && !note.isHidden()).toList();
    }

    /**
     * How many habits the night may write for one athlete.
     *
     * <p>Twenty: an active athlete has ten or fifteen facts the record supports, and twenty of them
     * is a report rather than a person. The prompt reads them all ({@code AthleteNotes.MOST_HABITS}
     * is the same number, so nothing written is unread).
     */
    public static final int MOST_HABITS_PER_ATHLETE = 20;

    /** What one night did to one athlete's habits: rows written or changed, rows taken down. */
    public record HabitsWritten(int written, int dropped) {
    }

    /**
     * One habit as the night hands it over: the sentence, which is the fact and what the home's cache
     * watches, and the detail with the numbers behind it («7 sedute di forza saltate su 12 in agenda,
     * ultime 4 settimane»), which may move every night without the sentence moving (03/10).
     */
    public record HabitText(String sentence, String detail) {
    }

    /** How long a habit's detail may be: the column is {@code varchar(160)}. */
    static final int MAX_DETAIL_LENGTH = 160;

    /**
     * Tonight's habits, and nothing else: one row per key, replaced when the sentence changed,
     * dropped when the key is not among tonight's.
     *
     * <p>No embedding and no call to the provider: a habit has a key, and the duplicate the
     * similarity check used to catch is caught by the key (03/10, Luca: <i>«le note devono diventare
     * delle abitudini [...] ogni tot devono essere messe in discussione se magari non sono più
     * vere»</i>). A row whose sentence is unchanged is not touched at all, so its {@code updated_at}
     * stays and the home's advice fingerprint, which reads it, does not move for nothing.
     *
     * <p>Rows of the old shape — {@code INSIGHT} without a key, written by the model before 03/10 —
     * go the first night: they were the one-sentence-a-night habits this replaces.
     *
     * @param habits the habits to keep, key to sentence and detail in the athlete's language, in the
     *               order the record counted them
     */
    @org.springframework.transaction.annotation.Transactional
    public HabitsWritten replaceHabits(UUID userId, java.util.Map<String, HabitText> habits) {
        int written = 0;
        for (java.util.Map.Entry<String, HabitText> habit : habits.entrySet()) {
            String sentence = habit.getValue() == null || habit.getValue().sentence() == null
                    ? "" : habit.getValue().sentence().strip();
            if (sentence.isEmpty() || sentence.length() > MAX_CONTENT_LENGTH) {
                log.warn("Habit {} of user {} has no sentence or too long a one: not written",
                        habit.getKey(), userId);
                continue;
            }
            String detail = habit.getValue().detail() == null ? null : habit.getValue().detail().strip();
            if (detail != null && (detail.isEmpty() || detail.length() > MAX_DETAIL_LENGTH)) {
                detail = null;
            }
            written += memories.upsertHabit(idGenerator.newId(), userId, habit.getKey(), sentence, detail);
        }
        int dropped = memories.deleteHabitsNotIn(userId, habits.keySet(), HIDDEN_HABIT_GRACE_DAYS);
        return new HabitsWritten(written, dropped);
    }

    /**
     * How long a habit set aside with «Non è così» survives the data dropping it.
     *
     * <p>Twenty-eight days, the window the counts use: a key sitting on a threshold goes and comes
     * back within days, and the athlete who just said «non è così» must not find it back in their
     * face the next morning. Past the grace, a hidden habit the data no longer support is deleted,
     * and if it becomes true again it comes back visible as a new row (Luca, 03/10: <i>«le abitudini
     * possono cambiare, quindi anche quelle scartate devono poter tornare se tornano vere»</i>).
     */
    static final int HIDDEN_HABIT_GRACE_DAYS = 28;

    /**
     * The keys of the habits that hold tonight and the athlete has not hidden: what Java reads when
     * it acts — {@code WeekRearranger} through {@code WeekHabits}, tomorrow the pyramid of DA-FARE
     * §25 — so «tenute in considerazione quando fa le azioni» holds for the actions the model never
     * sees. One read of the rows the night wrote, not a recount.
     */
    public java.util.Set<String> habitKeys(UUID userId) {
        return memories.findHabitKeys(userId);
    }

    /**
     * The athlete says «non è così» about a habit: it stays, the night keeps it current, the page
     * shows it greyed, and no prompt and no Java rule reads it until they show it again.
     *
     * @return true when a habit of theirs was hidden; false for a note, somebody else's row, or nothing
     */
    public boolean hideHabit(UUID memoryId, UUID userId) {
        return memories.hideHabit(memoryId, userId);
    }

    /** The reverse of {@link #hideHabit}. */
    public boolean unhideHabit(UUID memoryId, UUID userId) {
        return memories.unhideHabit(memoryId, userId);
    }

    /**
     * Closes one of the athlete's own notes, when they said in chat that it no longer holds.
     *
     * <p>Only notes: a habit is closed by the data, not by a sentence. The row stays, marked, for the
     * page's «No longer true» list, and leaves every prompt (03/10, lotto B6: the coach asked at 56
     * days whether a pain had passed and nothing could record the answer).
     *
     * @return true when an open note of theirs was closed
     */
    public boolean closeNote(UUID memoryId, UUID userId, String because) {
        String why = because == null ? null : because.strip();
        return memories.closeNote(memoryId, userId,
                why == null || why.isEmpty() ? null
                        : why.length() > MAX_CONTENT_LENGTH ? why.substring(0, MAX_CONTENT_LENGTH) : why);
    }

    /** Puts a closed note back among the live ones. */
    public boolean reopen(UUID memoryId, UUID userId) {
        return memories.reopen(memoryId, userId);
    }

    /**
     * Forgets one memory at the athlete's request.
     *
     * <p>From the athlete's own Notes page, and from nowhere else: the coach's tool that deleted
     * notes deleted three for one, and went (scan S-100). The delete is tenant-scoped, so an id that
     * is not this athlete's deletes nothing.
     *
     * @return true when something was deleted; false covers both "no such memory" and "not yours"
     */
    public boolean forget(UUID memoryId, UUID userId) {
        return memories.deleteByIdAndUserId(memoryId, userId);
    }

    /**
     * Keeps what the application writes about an athlete bounded.
     *
     * <p>Only generated memories are counted and only generated memories are dropped. Measuring
     * one set and deleting from another is what made the old version a no-op for anybody whose
     * notes outnumbered their insights: the trigger fired and the delete found nothing past its
     * offset.
     *
     * <p>Notes the athlete asked the coach to remember are outside this entirely. They grow slowly,
     * because each one takes a deliberate act, and no storage limit justifies deleting something a
     * person said to keep.
     */
    private void pruneIfNeeded(UUID userId) {
        if (memories.countGeneratedFor(userId) > MAX_GENERATED_PER_USER) {
            int removed = memories.pruneOldestGenerated(userId, MAX_GENERATED_PER_USER);
            log.debug("Pruned {} generated memories for user {}", removed, userId);
        }
    }
}
