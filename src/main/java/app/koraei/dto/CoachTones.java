package app.koraei.dto;

import app.koraei.model.CoachTone;

/**
 * How direct the athlete has asked the coach to be, on each of the two subjects.
 *
 * <p>Its own record rather than two more fields on {@link AthleteProfile}: it is read on exactly one
 * path — building the prompt for a question — and on exactly one page, and every field added to the
 * profile record is one more thing every caller of it carries around.
 *
 * @param coach     the training coach's tone
 * @param nutrition the tone for anything about eating, which is a separate choice on purpose
 */
public record CoachTones(CoachTone coach, CoachTone nutrition) {

    /** What everyone gets before they choose, and what an unreadable row falls back to. */
    public static CoachTones balanced() {
        return new CoachTones(CoachTone.DEFAULT, CoachTone.DEFAULT);
    }
}
