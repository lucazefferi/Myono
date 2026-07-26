package app.koraei.service;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import app.koraei.dto.MemoryEntry;
import app.koraei.model.MemorySource;
import app.koraei.repository.AiMemoryRepository;
import app.koraei.util.IdGenerator;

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

    /** Memories fed to the model per question (spec §9.5). */
    private static final int RETRIEVE_LIMIT = 5;

    /** Longest memory accepted, matching the spec's tool contract. */
    public static final int MAX_CONTENT_LENGTH = 500;

    /** Ceiling per athlete; beyond it, the oldest generated insights are pruned. */
    private static final int MAX_MEMORIES_PER_USER = 500;

    private final AiMemoryRepository memories;
    private final ObjectProvider<EmbeddingModel> embeddingModel;
    private final IdGenerator idGenerator;
    private final double maxDistance;

    public MemoryService(
            AiMemoryRepository memories,
            ObjectProvider<EmbeddingModel> embeddingModel,
            IdGenerator idGenerator,
            @Value("${app.ai.memory.similarity-threshold:0.70}") double similarityThreshold) {
        this.memories = memories;
        // Injected lazily: with no API key configured there is no embedding model, and the rest of
        // the application must still start and work (spec §9.10).
        this.embeddingModel = embeddingModel;
        this.idGenerator = idGenerator;
        // Callers think in similarity (1 = identical); pgvector measures distance (0 = identical).
        this.maxDistance = 1.0 - similarityThreshold;
    }

    /**
     * Finds what the coach knows that is relevant to a question.
     *
     * @return up to five memories, closest first; empty when nothing is relevant enough, when the
     *     athlete has no memories yet, or when the AI provider is unavailable. An empty result is
     *     always safe: the coach simply answers without that context
     */
    public List<MemoryEntry> recall(UUID userId, String question) {
        EmbeddingModel model = embeddingModel.getIfAvailable();
        if (model == null || question == null || question.isBlank()) {
            return List.of();
        }
        try {
            float[] questionVector = model.embed(question);
            return memories.findSimilar(userId, questionVector, maxDistance, RETRIEVE_LIMIT);
        } catch (RuntimeException e) {
            // Losing memory degrades the answer; failing the request would lose it entirely.
            log.warn("Memory recall failed for user {}: {}", userId, e.toString());
            return List.of();
        }
    }

    /**
     * Remembers something about an athlete.
     *
     * @param content a single short sentence; longer text is rejected rather than truncated, since
     *                half a sentence can change its meaning
     * @return true when it was stored
     */
    public boolean remember(UUID userId, String content, MemorySource source) {
        EmbeddingModel model = embeddingModel.getIfAvailable();
        if (model == null) {
            return false;
        }
        String cleaned = content == null ? "" : content.strip();
        if (cleaned.isBlank() || cleaned.length() > MAX_CONTENT_LENGTH) {
            return false;
        }

        try {
            memories.save(idGenerator.newId(), userId, cleaned, model.embed(cleaned), source);
            pruneIfNeeded(userId);
            return true;
        } catch (RuntimeException e) {
            log.warn("Could not store memory for user {}: {}", userId, e.toString());
            return false;
        }
    }

    /** Everything the coach remembers, for the athlete to review and delete (RF-11). */
    public List<MemoryEntry> listAll(UUID userId) {
        return memories.findAll(userId, MAX_MEMORIES_PER_USER);
    }

    /**
     * Forgets one memory at the athlete's request.
     *
     * @return true when something was deleted; false covers both "no such memory" and "not yours"
     */
    public boolean forget(UUID memoryId, UUID userId) {
        return memories.deleteByIdAndUserId(memoryId, userId);
    }

    /** Keeps the memory of one athlete bounded, dropping the oldest generated insights first. */
    private void pruneIfNeeded(UUID userId) {
        if (memories.countFor(userId) > MAX_MEMORIES_PER_USER) {
            int removed = memories.pruneOldestInsights(userId, MAX_MEMORIES_PER_USER);
            log.debug("Pruned {} old insights for user {}", removed, userId);
        }
    }
}
