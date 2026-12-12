package app.myono.dto;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import app.myono.model.SportType;

/**
 * What the athlete asked for a card of a sport the app does not have (12/12, Luca: <i>«deve esserci anche tessera "altro"
 * per permettere a utente di inserire la disciplina a mano, e modello deve capire che disciplina e creare delle schede
 * opportune»</i>): the sport as they wrote it, how long, what to train, their level in it, and their own words. Each is one
 * screen of «Me la scrive Myono», like the onboarding.
 *
 * @param sportName the sport, as written, clipped to {@link TextLimits#OTHER_SPORT_NAME}
 * @param minutes   one of {@link #MINUTES}
 * @param focus     what to train; {@link Focus#ANY} lets Myono choose
 * @param level     the athlete's level in that sport
 * @param wishes    the athlete's words, clipped to {@link TextLimits#SPORT_CARD_WISHES}; empty when none
 */
public record SportCardBrief(String sportName, int minutes, Focus focus, Level level, String wishes) {

    /** The lengths on the slider: 30 to 120 minutes, every 15. */
    public static final List<Integer> MINUTES = List.of(30, 45, 60, 75, 90, 105, 120);

    /** The length the slider starts on. */
    public static final int MINUTES_FIRST = 60;

    /** The quick picks under the name field, in the order the page shows them. */
    public static final List<String> PICKS = List.of("Nuoto", "Bici", "Calcio", "MMA", "Tennis", "Boxe");

    /** What the session trains. */
    public enum Focus { ANY, TECHNIQUE, ENDURANCE, STRENGTH, POWER, RECOVERY }

    /** The athlete's level in the sport. */
    public enum Level { BEGINNER, INTERMEDIATE, ADVANCED }

    public SportCardBrief {
        sportName = nameOf(sportName);
        String clipped = wishes == null ? null : TextLimits.clip(wishes, TextLimits.SPORT_CARD_WISHES);
        wishes = clipped == null ? "" : clipped.strip();
    }

    /** A written sport name, stripped and clipped; null when there is none. */
    public static String nameOf(String written) {
        if (written == null || written.isBlank()) {
            return null;
        }
        String clipped = TextLimits.clip(written.strip().replaceAll("\\s+", " "), TextLimits.OTHER_SPORT_NAME);
        return clipped == null || clipped.isBlank() ? null : clipped.strip();
    }

    /**
     * The sport of ours a written name means, if it is one (12/12, the mock: «corsa a ostacoli» is OCR, not «Altro»): a
     * card of ours has its own creation, with Myono's writer where there is one. Calisthenics is the gym with its place, said
     * by {@link Ours#place}. The words are whole words of the name, accents and case aside.
     */
    public static Optional<Ours> ours(String written) {
        String plain = plain(written);
        if (plain.isEmpty()) {
            return Optional.empty();
        }
        for (Map.Entry<String, Ours> word : OURS) {
            if ((" " + plain + " ").contains(" " + word.getKey() + " ")) {
                return Optional.of(word.getValue());
            }
        }
        return Optional.empty();
    }

    /**
     * A sport of ours a name was read as.
     *
     * @param sport the sport
     * @param place the gym's place ({@code calisthenics}), or null
     */
    public record Ours(SportType sport, String place) {
    }

    /** The names of our sports, the longest first: «corsa a ostacoli» before «corsa». */
    private static final List<Map.Entry<String, Ours>> OURS = List.of(
            Map.entry("corsa a ostacoli", new Ours(SportType.OCR, null)),
            Map.entry("obstacle course", new Ours(SportType.OCR, null)),
            Map.entry("obstacle race", new Ours(SportType.OCR, null)),
            Map.entry("spartan race", new Ours(SportType.OCR, null)),
            Map.entry("ocr", new Ours(SportType.OCR, null)),
            Map.entry("trail running", new Ours(SportType.TRAIL, null)),
            Map.entry("trail", new Ours(SportType.TRAIL, null)),
            Map.entry("corsa", new Ours(SportType.RUNNING, null)),
            Map.entry("running", new Ours(SportType.RUNNING, null)),
            Map.entry("hyrox", new Ours(SportType.HYROX, null)),
            Map.entry("crossfit", new Ours(SportType.CROSSFIT, null)),
            Map.entry("calisthenics", new Ours(SportType.STRENGTH, "calisthenics")),
            Map.entry("palestra", new Ours(SportType.STRENGTH, null)),
            Map.entry("pesi", new Ours(SportType.STRENGTH, null)),
            Map.entry("gym", new Ours(SportType.STRENGTH, null)));

    private static String plain(String written) {
        if (written == null) {
            return "";
        }
        return Normalizer.normalize(written, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ").strip();
    }

    /**
     * The brief a page sent, read: the brief, or the key of the sentence that refuses it. A missing focus is
     * {@link Focus#ANY}; a missing level is {@link Level#INTERMEDIATE}; the minutes must be one of those on offer.
     */
    public static Read read(String sportName, String minutes, String focus, String level, String wishes) {
        String name = nameOf(sportName);
        if (name == null) {
            return new Read(null, "sportCard.error.name");
        }
        Integer length = minutes != null && minutes.strip().matches("\\d{1,3}") ? Integer.valueOf(minutes.strip()) : null;
        if (length == null || !MINUTES.contains(length)) {
            return new Read(null, "sportCard.error.brief");
        }
        Focus chosenFocus = focus == null || focus.isBlank() ? Focus.ANY : named(Focus.class, focus);
        Level chosenLevel = level == null || level.isBlank() ? Level.INTERMEDIATE : named(Level.class, level);
        if (chosenFocus == null || chosenLevel == null) {
            return new Read(null, "sportCard.error.brief");
        }
        return new Read(new SportCardBrief(name, length, chosenFocus, chosenLevel, wishes), null);
    }

    private static <E extends Enum<E>> E named(Class<E> type, String sent) {
        for (E value : type.getEnumConstants()) {
            if (value.name().equalsIgnoreCase(sent.strip())) {
                return value;
            }
        }
        return null;
    }

    /**
     * A brief read from a page.
     *
     * @param brief    the brief, or null when refused
     * @param errorKey the sentence of the refusal, or null
     */
    public record Read(SportCardBrief brief, String errorKey) {
    }
}
