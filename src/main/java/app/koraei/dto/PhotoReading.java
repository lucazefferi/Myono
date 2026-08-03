package app.koraei.dto;

/**
 * What the coach saw in an image the athlete sent, and what it proposes to remember about it.
 *
 * <p>Two fields rather than one because they are read in two places and have different lifetimes.
 * The <em>reading</em> is what the athlete is told now — "this is a leg schedule: squat, affondi,
 * leg press" — and it is thrown away with the request. The <em>note</em> is the one line worth
 * keeping in the athlete's memory, and it has to survive being read back to the coach months later,
 * so it is a single self-contained sentence rather than a paragraph.
 *
 * <p>The image itself is never stored. Neither is this record: it lives for one request, and only
 * the note reaches the database, once the athlete has confirmed it.
 *
 * @param reading     one or two lines describing what is in the image, already sanitised
 * @param note        the line proposed for the athlete's notes, or empty when there is nothing worth
 *                    keeping — a screenshot of a leaderboard says nothing about this athlete
 * @param messageKey  why there is no reading, or null when there is one
 */
public record PhotoReading(String reading, String note, String messageKey) {

    public static PhotoReading read(String reading, String note) {
        return new PhotoReading(reading, note == null ? "" : note, null);
    }

    public static PhotoReading unavailable(String messageKey) {
        return new PhotoReading("", "", messageKey);
    }

    /** True when the coach answered and there is something to show. */
    public boolean isRead() {
        return messageKey == null && !reading.isBlank();
    }

    /**
     * Whether the coach thinks this is worth remembering.
     *
     * <p>Its own question, and the coach's to answer rather than ours: a photograph of a knee brace
     * or of a race number changes how the athlete should be trained for weeks, and a screenshot of
     * somebody else's split changes nothing. Deciding here, from the length of the text or from
     * keywords, would be guessing at meaning we have in front of us.
     */
    public boolean worthRemembering() {
        return isRead() && !note.isBlank();
    }
}
