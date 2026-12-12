package app.myono.dto;

import java.util.List;
import java.util.Optional;

import app.myono.model.SportType;

/**
 * What the athlete asked for a run or trail card written by Myono (12/12, Luca: <i>«Le schede devono potersi fare anche di
 * corsa e trail running, da Myono scritte o upload»</i>, and the model writes them): the kind of session, how long - in
 * minutes or in kilometres, one of the two (<i>«box per inserire km con tendina, anche il tempo, e selezionando uno l'altro
 * diventa grigio»</i>) - and their own words.
 *
 * @param sport   {@link SportType#RUNNING} or {@link SportType#TRAIL}
 * @param kind    the session; {@link Kind#ANY} lets Myono choose
 * @param minutes how long it should last, one of {@link #MINUTES}, or null when it is given in kilometres
 * @param km      how far it should go, one of {@link #KM}, or null when it is given in minutes
 * @param wishes  the athlete's words, clipped to {@link TextLimits#RUN_WISHES}; empty when none
 */
public record RunBrief(SportType sport, Kind kind, Integer minutes, Integer km, String wishes) {

    /** The lengths the page offers, in minutes. */
    public static final List<Integer> MINUTES = List.of(20, 30, 45, 60, 75, 90, 105, 120, 150, 180, 240);

    /** The distances the page offers, in kilometres. */
    public static final List<Integer> KM = List.of(3, 5, 6, 8, 10, 12, 15, 18, 21, 25, 30, 35, 42, 50);

    /** The sports a card can be written for. */
    public static final List<SportType> SPORTS = List.of(SportType.RUNNING, SportType.TRAIL);

    /**
     * The sessions on offer. {@code ZONE2} (12/12, Luca: <i>«mettere anche sedute di corsa zona 2 in base a dati
     * dell'utente»</i>) runs on the athlete's heart rate, from their maximum.
     */
    public enum Kind {
        ZONE2, EASY, LONG, PROGRESSIVE, THRESHOLD, INTERVALS, FARTLEK, HILLS, ANY;

        /** The sessions of a sport, in the order the page shows them. */
        public static List<Kind> of(SportType sport) {
            return sport == SportType.TRAIL
                    ? List.of(ZONE2, EASY, LONG, HILLS, ANY)
                    : List.of(ZONE2, EASY, LONG, PROGRESSIVE, THRESHOLD, INTERVALS, FARTLEK, HILLS, ANY);
        }

        /** The kind a page sent, if it is one of the sport's. */
        public static Optional<Kind> read(String sent, SportType sport) {
            return of(sport).stream().filter(kind -> kind.name().equalsIgnoreCase(sent == null ? "" : sent.strip()))
                    .findFirst();
        }
    }

    public RunBrief {
        String clipped = wishes == null ? null : TextLimits.clip(wishes, TextLimits.RUN_WISHES);
        wishes = clipped == null ? "" : clipped.strip();
    }

    /** Whether the length is given in kilometres. */
    public boolean byDistance() {
        return km != null;
    }

    /**
     * The brief a page sent, read: the brief, or the key of the sentence that refuses it. A missing kind is {@link Kind#ANY};
     * the length must be one of the two, minutes or kilometres, and one of those on offer.
     */
    public static Read read(SportType sport, String kind, String minutes, String km, String wishes) {
        if (!SPORTS.contains(sport)) {
            return Read.refused("run.write.error.brief");
        }
        Kind chosen = kind == null || kind.isBlank() ? Kind.ANY : Kind.read(kind, sport).orElse(null);
        if (chosen == null) {
            return Read.refused("run.write.error.brief");
        }
        boolean timed = minutes != null && !minutes.isBlank();
        boolean far = km != null && !km.isBlank();
        if (timed == far) {
            return Read.refused("run.write.error.length");
        }
        Integer length = offered(timed ? minutes : km, timed ? MINUTES : KM);
        if (length == null) {
            return Read.refused("run.write.error.brief");
        }
        return new Read(new RunBrief(sport, chosen, timed ? length : null, timed ? null : length, wishes), null);
    }

    private static Integer offered(String sent, List<Integer> offer) {
        String value = sent.strip();
        if (!value.matches("\\d{1,3}")) {
            return null;
        }
        int number = Integer.parseInt(value);
        return offer.contains(number) ? number : null;
    }

    /**
     * A brief read from a page.
     *
     * @param brief    the brief, or null when refused
     * @param errorKey the sentence of the refusal, or null
     */
    public record Read(RunBrief brief, String errorKey) {

        static Read refused(String errorKey) {
            return new Read(null, errorKey);
        }
    }
}
