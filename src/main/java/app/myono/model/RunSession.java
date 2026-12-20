package app.myono.model;

import java.util.Locale;

/**
 * What a running day of a marathon or half block is, finer than its {@link SessionKind}: the session the guide names.
 * The kind says how hard the day is and where it may move; this says which workout it is, so the calendar and the
 * programme page name it and a block reads like a coach's, not like the same three sessions twelve times (20/12).
 */
public enum RunSession {

    /** An easy run at conversation pace. */
    EASY,

    /** A short, very easy run the day after a hard one. */
    RECOVERY,

    /** An easy run closed by short fast strides. */
    STRIDES,

    /** The second longest run of the week, still easy. */
    MEDIUM,

    /** The long run, easy and steady. */
    LONG,

    /** The long run with its last kilometres at race pace. */
    LONG_FINISH,

    /** Threshold repeats, in minutes. */
    THRESHOLD,

    /** VO2max intervals, in metres. */
    INTERVALS,

    /** One minute fast, one minute easy. */
    FARTLEK,

    /** Short hill repeats. */
    HILLS;

    /** The key in the bundle: {@code programme.session.long_finish} and its sisters. */
    public String messageSuffix() {
        return name().toLowerCase(Locale.ROOT);
    }
}
