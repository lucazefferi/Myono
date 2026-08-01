package app.koraei.dto;

/**
 * One question an athlete asked under a dashboard box, and the answer it got.
 *
 * <p>The two travel together because the page draws them together: an answer on its own is
 * unreadable a few hours later, when nobody remembers what was asked.
 *
 * @param question what the athlete typed, stored verbatim and rendered escaped
 * @param answer   the coach's reply, already through {@code CoachReplyRenderer} — this is the
 *                 sanitised HTML, and it is the only field on this record written with th:utext
 */
public record BoxExchange(String question, String answer) {

    /** The first few words of the question, for the fold-away summary. */
    public String shortQuestion() {
        String trimmed = question.strip();
        return isTruncated() ? trimmed.substring(0, SUMMARY_CHARS).stripTrailing() + "…" : trimmed;
    }

    /**
     * Whether the summary is missing anything.
     *
     * <p>What the open panel uses to decide whether to repeat the question. Most questions are
     * short enough to fit the summary whole, and printing the identical sentence twice, one line
     * apart, reads as a rendering fault.
     */
    public boolean isTruncated() {
        return question.strip().length() > SUMMARY_CHARS;
    }

    /** Enough of the question to recognise it in a collapsed row, on a phone. */
    private static final int SUMMARY_CHARS = 60;
}
