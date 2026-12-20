package app.myono.dto;

import app.myono.model.SessionKind;

/**
 * The colour of a session in the calendar, by what it is (19/12, Luca, on the mock of «Attività programmate»: «Belli i
 * colori», with the discipline's shape inside): the gym blue, an easy run green, the long run violet, a hard run orange, a
 * workout of stations teal, a race red, anything else grey. A test is yellow, said by the calendar, which knows the day's
 * test. Fixed in every palette, like the kinds of a plan's blocks: a colour that changed with the theme would say nothing.
 */
public final class SessionTint {

    private SessionTint() {
    }

    /** The tint of a discipline (the lowercase {@code SportType} name) and, where it is known, the session's kind. */
    public static String of(String sport, SessionKind kind) {
        if (kind == SessionKind.RACE) {
            return "race";
        }
        if (sport == null) {
            return "other";
        }
        return switch (sport) {
            case "strength" -> "gym";
            case "running", "trail" -> kind == SessionKind.LONG_RUN ? "long"
                    : kind == SessionKind.QUALITY ? "hard" : "easy";
            case "hyrox", "crossfit", "ocr" -> "metcon";
            default -> "other";
        };
    }
}
