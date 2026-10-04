package app.hybrx.dto;

import java.time.Instant;
import java.util.UUID;

import app.hybrx.model.MemorySource;

/**
 * One thing the coach remembers about an athlete (RF-11).
 *
 * @param content    the memory itself, a single short sentence
 * @param source     how it came to be known
 * @param createdAt  when it started being true
 * @param updatedAt  when its content or lifecycle state last changed
 * @param resolvedAt when it stopped being true, or null while it still is. The ordinary lifecycle
 *                   keeps the row so the athlete can review or reopen it; explicit deletion remains
 *                   a separate, tenant-scoped action
 * @param hiddenAt   when the athlete said «non è così» about a habit, or null. A hidden habit stays
 *                   and stays current, and leaves every prompt (V129); always null for a note
 * @param habitDetail the numbers behind a habit («7 sedute di forza saltate su 12 in agenda, ultime 4
 *                    settimane»), written by the night in the athlete's language (V131); null for a
 *                    note, and for a habit whose count carries no figure
 */
public record MemoryEntry(
        UUID id,
        String content,
        MemorySource source,
        Instant createdAt,
        Instant updatedAt,
        Instant resolvedAt,
        Instant hiddenAt,
        String habitDetail) {

    /** A row without the numbers of a habit: the shape every caller had before V131. */
    public MemoryEntry(UUID id, String content, MemorySource source, Instant createdAt,
            Instant updatedAt, Instant resolvedAt, Instant hiddenAt) {
        this(id, content, source, createdAt, updatedAt, resolvedAt, hiddenAt, null);
    }

    /** A note or habit nobody hid: the shape every caller had before V129. */
    public MemoryEntry(UUID id, String content, MemorySource source, Instant createdAt,
            Instant updatedAt, Instant resolvedAt) {
        this(id, content, source, createdAt, updatedAt, resolvedAt, null, null);
    }

    /** Still true, and therefore still binding on every recommendation. */
    public boolean isOpen() {
        return resolvedAt == null;
    }

    /** Derived from the athlete's record by the night, with a key: «cosa il coach ha capito di te». */
    public boolean isHabit() {
        return source == MemorySource.INSIGHT;
    }

    /**
     * Quanti caratteri una nota mostra intera, prima di piegarsi a quattro righe che si aprono toccandole (Luca,
     * 04/10: «il testo deve essere espandibile»). Centoventi: a 360 punti le quattro righe ne portano circa
     * centodieci, perché le prime due lasciano il posto alla penna e alla X.
     */
    public static final int FOLDS_AFTER = 120;

    /** Vero quando la nota è più lunga di {@link #FOLDS_AFTER}: sulla pagina si piega, e toccandola si apre. */
    public boolean folds() {
        return content != null && content.length() > FOLDS_AFTER;
    }

    /** A habit the athlete has set aside with «non è così». */
    public boolean isHidden() {
        return hiddenAt != null;
    }
}
